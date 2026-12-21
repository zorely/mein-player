import com.meinmusicplayer.meta.ByteArrayByteSource
import com.meinmusicplayer.meta.SpecParser
import com.meinmusicplayer.meta.TagExtractor
import java.io.File

fun main(args: Array<String>) {
    val dir = File(args[0])
    dir.listFiles()?.sortedBy { it.name }?.forEach { f ->
        val bytes = f.readBytes()
        val ext = f.extension.lowercase()
        val spec = SpecParser.parse(ByteArrayByteSource(bytes), ext, null)
        val tags = TagExtractor.extract(ByteArrayByteSource(bytes), ext)
        println("${f.name} -> spec=${spec?.label() ?: "null"} lossless=${spec?.isLossless} hiRes=${spec?.isHiRes} atmos=${spec?.isAtmos} appleLossless=${spec?.isAppleLossless} title=${tags?.title} artist=${tags?.artist}")
    }
}
