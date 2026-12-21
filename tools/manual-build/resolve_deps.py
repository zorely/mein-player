#!/usr/bin/env python3
"""Minimal Maven dependency resolver for manual (Gradle-daemon-free) builds.

The VM blocks direct TCP (Gradle daemon socket), so Mein Player is built
with kotlinc + aapt2 + d8 directly. This script resolves POM transitive
dependencies from Google Maven + Maven Central and downloads AAR/JAR files.
"""
import os, re, sys, urllib.request, xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
CACHE = ROOT / ".deps-cache"
DEPS = ROOT / ".deps"
REPOS = [
    "https://dl.google.com/dl/android/maven2",
    "https://repo.maven.apache.org/maven2",
]
NS = {"m": "http://maven.apache.org/POM/4.0.0"}

DIRECT = [
    ("androidx.core", "core-ktx", "1.15.0"),
    ("androidx.activity", "activity-compose", "1.9.3"),
    ("androidx.lifecycle", "lifecycle-runtime-ktx", "2.8.7"),
    ("androidx.lifecycle", "lifecycle-viewmodel-compose", "2.8.7"),
    ("androidx.compose.ui", "ui", "1.7.6"),
    ("androidx.compose.ui", "ui-graphics", "1.7.6"),
    ("androidx.compose.ui", "ui-tooling-preview", "1.7.6"),
    ("androidx.compose.material3", "material3", "1.3.1"),
    ("androidx.compose.material", "material-icons-extended", "1.7.6"),
    ("androidx.documentfile", "documentfile", "1.0.1"),
    ("androidx.palette", "palette-ktx", "1.0.0"),
    ("androidx.media3", "media3-exoplayer", "1.5.1"),
    ("androidx.media3", "media3-session", "1.5.1"),
    ("androidx.media3", "media3-ui", "1.5.1"),
    ("org.jellyfin.media3", "media3-ffmpeg-decoder", "1.5.0+1"),
    ("org.jetbrains.kotlinx", "kotlinx-coroutines-android", "1.9.0"),
    ("com.google.guava", "guava", "33.3.1-android"),
    ("org.jetbrains.kotlin", "kotlin-stdlib", "2.0.21"),
]
TEST_DIRECT = [
    ("junit", "junit", "4.13.2"),
    ("org.jetbrains.kotlinx", "kotlinx-coroutines-test", "1.9.0"),
]

def fetch(url: str) -> bytes | None:
    for repo in REPOS:
        try:
            req = urllib.request.Request(repo + url, headers={"User-Agent": "mein-manual-build"})
            with urllib.request.urlopen(req, timeout=30) as r:
                return r.read()
        except Exception:
            continue
    return None

def pom_path(g, a, v):
    return f"/{g.replace('.', '/')}/{a}/{v}/{a}-{v}.pom"

_pom_cache = {}
def get_pom(g, a, v):
    key = (g, a, v)
    if key in _pom_cache:
        return _pom_cache[key]
    cache_file = CACHE / f"{g}__{a}__{v}.pom"
    if cache_file.exists():
        data = cache_file.read_bytes()
    else:
        data = fetch(pom_path(g, a, v))
        if data is None:
            _pom_cache[key] = None
            return None
        CACHE.mkdir(parents=True, exist_ok=True)
        cache_file.write_bytes(data)
    try:
        root = ET.fromstring(data)
    except ET.ParseError:
        _pom_cache[key] = None
        return None
    _pom_cache[key] = root
    return root

def text(el, path):
    n = el.find(path, NS)
    return n.text.strip() if n is not None and n.text else None

def subst(value, props):
    if value is None:
        return None
    for _ in range(5):
        m = re.search(r"\$\{([^}]+)\}", value)
        if not m:
            break
        value = value.replace(m.group(0), props.get(m.group(1), ""))
    return value

def collect(g, a, v, depth=0):
    """Return (props, dep_mgmt dict ga->version, dependencies list, packaging)."""
    root = get_pom(g, a, v)
    if root is None:
        return {}, {}, [], "jar"
    props = {"project.version": v, "pom.version": v, "project.groupId": g, "project.artifactId": a}
    dep_mgmt = {}
    parent = root.find("m:parent", NS)
    if parent is not None and depth < 6:
        pg, pa, pv = text(parent, "m:groupId"), text(parent, "m:artifactId"), text(parent, "m:version")
        if pg and pa and pv:
            pprops, pmgmt, _, _ = collect(pg, pa, pv, depth + 1)
            props.update(pprops)
            dep_mgmt.update(pmgmt)
    props_el = root.find("m:properties", NS)
    if props_el is not None:
        for child in props_el:
            tag = child.tag.split("}")[-1]
            if child.text:
                props[tag] = child.text.strip()
    # dependencyManagement (incl. BOM imports)
    dm = root.find("m:dependencyManagement/m:dependencies", NS)
    if dm is not None:
        for dep in dm.findall("m:dependency", NS):
            dg, da = text(dep, "m:groupId"), text(dep, "m:artifactId")
            dv = subst(text(dep, "m:version"), props)
            scope = text(dep, "m:scope")
            typ = text(dep, "m:type") or "jar"
            if scope == "import" and typ == "pom" and dg and da and dv:
                _, bom_mgmt, _, _ = collect(dg, da, dv, depth + 1)
                for k, val in bom_mgmt.items():
                    dep_mgmt.setdefault(k, val)
            elif dg and da and dv:
                dep_mgmt[(dg, da)] = dv
    deps = []
    deps_el = root.find("m:dependencies", NS)
    if deps_el is not None:
        for dep in deps_el.findall("m:dependency", NS):
            dg, da = text(dep, "m:groupId"), text(dep, "m:artifactId")
            dv = subst(text(dep, "m:version"), props)
            scope = text(dep, "m:scope") or "compile"
            optional = text(dep, "m:optional") == "true"
            typ = text(dep, "m:type") or "jar"
            if not dg or not da:
                continue
            if dv is None:
                dv = dep_mgmt.get((dg, da))
            excl = set()
            excl_el = dep.find("m:exclusions", NS)
            if excl_el is not None:
                for e in excl_el.findall("m:exclusion", NS):
                    eg, ea = text(e, "m:groupId"), text(e, "m:artifactId")
                    if eg and ea:
                        excl.add((eg, ea))
            deps.append((dg, da, dv, scope, optional, typ, excl))
    packaging = text(root, "m:packaging") or "jar"
    return props, dep_mgmt, deps, packaging

def version_key(v):
    parts = re.split(r"[.\-+_]", v)
    out = []
    for p in parts:
        out.append((0, int(p)) if p.isdigit() else (1, p))
    return out

def resolve(direct):
    selected = {}  # (g,a) -> version
    queue = [(g, a, v, frozenset()) for g, a, v in direct]
    packaging = {}
    while queue:
        g, a, v, excl = queue.pop(0)
        if v is None or (g, a) in excl:
            continue
        v = v.strip()
        if v.startswith("[") or v.startswith("("):
            v = re.split(r"[,\)\]]", v.strip("[( )"))[0]
        cur = selected.get((g, a))
        if cur is not None and version_key(cur) >= version_key(v):
            continue
        selected[(g, a)] = v
        _, _, deps, pack = collect(g, a, v)
        packaging[(g, a)] = pack
        for dg, da, dv, scope, optional, typ, dexcl in deps:
            if scope in ("test", "provided", "system") or optional:
                continue
            if typ == "pom":
                continue
            queue.append((dg, da, dv, excl | frozenset(dexcl)))
    return selected, packaging

def download(selected, packaging, subdir):
    out_dir = DEPS / subdir
    out_dir.mkdir(parents=True, exist_ok=True)
    lines = []
    for (g, a), v in sorted(selected.items()):
        pack = packaging.get((g, a), "jar")
        ext = "aar" if pack == "aar" else "jar"
        name = f"{a}-{v}.{ext}"
        dest = out_dir / name
        if not dest.exists() or dest.stat().st_size == 0:
            url = f"/{g.replace('.', '/')}/{a}/{v}/{name}"
            data = fetch(url)
            if data is None and ext == "jar":
                data = fetch(f"/{g.replace('.', '/')}/{a}/{v}/{a}-{v}.aar")
                if data is not None:
                    ext = "aar"; name = f"{a}-{v}.aar"; dest = out_dir / name
            if data is None:
                print(f"MISSING {g}:{a}:{v}", file=sys.stderr)
                continue
            dest.write_bytes(data)
        lines.append(f"{g}:{a}:{v}:{ext}:{dest}")
    (DEPS / f"{subdir}-deps.txt").write_text("\n".join(lines) + "\n")
    return lines

if __name__ == "__main__":
    main_sel, main_pack = resolve(DIRECT)
    lines = download(main_sel, main_pack, "main")
    print(f"main deps: {len(lines)}")
    test_sel, test_pack = resolve(TEST_DIRECT)
    # test deps not already in main
    extra = {k: v for k, v in test_sel.items() if k not in main_sel}
    lines = download(extra, test_pack, "test")
    print(f"test deps: {len(lines)}")
