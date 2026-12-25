#include "mein_libmpegh.h"

#define _POSIX_C_SOURCE 200809L
#include <stdlib.h>
#include <string.h>

/* Ittiam headers typedef ptrdiff_t/intptr_t as int, conflicting with
 * system headers on LP64; rename theirs (unused in the API surface). */
#define ptrdiff_t mein_ia_ptrdiff_t
#define intptr_t mein_ia_intptr_t
#include "impeghd_api.h"
#include "impeghd_config_params.h"
#include "impeghd_memory_standards.h"
#undef ptrdiff_t
#undef intptr_t

struct MeinMpegh {
  ia_mpeghd_api_struct api;
  uint8_t *queue;
  size_t queue_len;
  size_t queue_cap;
  int pcm_bits;
  int init_done;
  int fatal;
};

static void *mein_malloc(UWORD32 size, UWORD32 alignment) {
  /* Ittiam contract (see its testbench malloc_global): the decoder
   * aligns the returned pointer UP by up to `alignment` bytes inside
   * the block (mem_ptr = base + alignment - base % alignment, even
   * when already aligned) and then uses `size` bytes from there.
   * The allocation must therefore be size + alignment; an exact-size
   * posix_memalign block overflows by `alignment` bytes on every
   * buffer (ASan-verified heap-buffer-overflow in ia_mpegh_dec_create,
   * the 360RA playback SIGSEGV). */
  return malloc((size_t)size + alignment);
}
static void mein_free(void *ptr) { free(ptr); }

static int queue_append(MeinMpegh *ctx, const uint8_t *data, size_t len) {
  if (len == 0) return 1;
  if (!data || len > (size_t)4 * 1024 * 1024 ||
      ctx->queue_len > (size_t)4 * 1024 * 1024 - len) return 0;
  if (ctx->queue_len + len > ctx->queue_cap) {
    size_t cap = ctx->queue_cap ? ctx->queue_cap : 65536;
    while (cap < ctx->queue_len + len) cap *= 2;
    uint8_t *next = (uint8_t *)realloc(ctx->queue, cap);
    if (!next) return 0;
    ctx->queue = next;
    ctx->queue_cap = cap;
  }
  memcpy(ctx->queue + ctx->queue_len, data, len);
  ctx->queue_len += len;
  return 1;
}

static void queue_consume(MeinMpegh *ctx, size_t len) {
  if (len >= ctx->queue_len) {
    ctx->queue_len = 0;
    return;
  }
  memmove(ctx->queue, ctx->queue + len, ctx->queue_len - len);
  ctx->queue_len -= len;
}

MeinMpegh *mein_mpegh_create(int pcm_bits, int raw,
                             const uint8_t *config, int config_len) {
  MeinMpegh *ctx = (MeinMpegh *)calloc(1, sizeof(MeinMpegh));
  if (!ctx) return NULL;
  ctx->pcm_bits = (pcm_bits == 32) ? 32 : 24;

  ia_input_config *in = &ctx->api.input_config;
  ia_output_config *out = &ctx->api.output_config;
  in->ui_mhas_flag = IMPEGHD_CONFIG_PARAM_MHAS_FLAG_DFLT_VAL;
  in->ui_raw_flag = raw ? 1 : 0;
  in->ui_pcm_wd_sz = (UWORD32)ctx->pcm_bits;
  in->ui_cicp_layout_idx = 2; /* stereo */
  in->ui_effect = IMPEGHD_CONFIG_PARAM_EFFECT_TYPE_DFLT_VAL;
  in->i_preset_id = IMPEGHD_CONFIG_PARAM_PRESET_ID_DFLT_VAL;
  out->malloc_mpegh = &mein_malloc;
  out->free_mpegh = &mein_free;

  if (ia_mpegh_dec_create((pVOID)in, (pVOID)out) != 0) {
    free(ctx);
    return NULL;
  }
  if (raw && config && config_len > 0) {
    if (!queue_append(ctx, config, (size_t)config_len)) {
      mein_mpegh_destroy(ctx);
      return NULL;
    }
  }
  return ctx;
}

int mein_mpegh_sample_rate(MeinMpegh *ctx) {
  return ctx ? ctx->api.output_config.i_samp_freq : 0;
}
int mein_mpegh_channels(MeinMpegh *ctx) {
  return ctx ? ctx->api.output_config.i_num_chan : 0;
}

void mein_mpegh_destroy(MeinMpegh *ctx) {
  if (!ctx) return;
  ia_mpegh_dec_delete((pVOID)&ctx->api.output_config);
  free(ctx->queue);
  free(ctx);
}

/* Convert packed native PCM (24/32-bit little-endian) to float32. */
static int convert_to_float(MeinMpegh *ctx, const uint8_t *pcm, int pcm_bytes,
                            float *out, int out_capacity_bytes) {
  int bytes_per_sample = ctx->pcm_bits / 8;
  int samples = pcm_bytes / bytes_per_sample;
  int max_samples = out_capacity_bytes / (int)sizeof(float);
  if (samples > max_samples) samples = max_samples;
  for (int i = 0; i < samples; i++) {
    const uint8_t *p = pcm + i * bytes_per_sample;
    int32_t v;
    if (ctx->pcm_bits == 24) {
      v = (int32_t)(p[0] | (p[1] << 8) | (p[2] << 16));
      if (v & 0x800000) v |= (int32_t)0xFF000000;
      out[i] = (float)v / 8388608.0f;
    } else {
      uint32_t u = (uint32_t)p[0] | ((uint32_t)p[1] << 8) |
                   ((uint32_t)p[2] << 16) | ((uint32_t)p[3] << 24);
      v = (int32_t)u;
      out[i] = (float)((double)v / 2147483648.0);
    }
  }
  return samples * (int)sizeof(float);
}

int mein_mpegh_decode(MeinMpegh *ctx, const uint8_t *input, int input_len,
                      float *out, int out_capacity_bytes) {
  if (!ctx || ctx->fatal || !out || out_capacity_bytes <= 0 ||
      input_len < 0 || (input_len > 0 && !input)) return -1;
  if (input && input_len > 0 && !queue_append(ctx, input, (size_t)input_len)) {
    ctx->fatal = 1;
    return -1;
  }
  ia_input_config *in = &ctx->api.input_config;
  ia_output_config *out_cfg = &ctx->api.output_config;
  uint8_t *inp_buf =
      (uint8_t *)out_cfg->mem_info_table[IA_MEMTYPE_INPUT].mem_ptr;
  uint8_t *out_buf =
      (uint8_t *)out_cfg->mem_info_table[IA_MEMTYPE_OUTPUT].mem_ptr;
  if (!inp_buf || !out_buf) return -1;

  int written = 0;
  for (int iter = 0; iter < 128; iter++) {
    size_t feed = ctx->queue_len;
    if (feed > out_cfg->ui_inp_buf_size) feed = out_cfg->ui_inp_buf_size;
    if (feed == 0 && ctx->init_done) break;
    if (feed > 0) memcpy(inp_buf, ctx->queue, feed);
    in->num_inp_bytes = (WORD32)feed;
    out_cfg->num_out_bytes = 0;
    out_cfg->i_bytes_consumed = 0;

    IA_ERRORCODE err;
    if (!ctx->init_done) {
      err = ia_mpegh_dec_init(out_cfg->pv_ia_process_api_obj, (pVOID)in,
                              (pVOID)out_cfg);
      if (out_cfg->ui_init_done) ctx->init_done = 1;
    } else {
      err = ia_mpegh_dec_execute(out_cfg->pv_ia_process_api_obj, (pVOID)in,
                                 (pVOID)out_cfg);
      if (out_cfg->num_out_bytes > 0) {
        int room = out_capacity_bytes - written;
        /* Never trust the decoder-reported size past its own buffer. */
        int out_buf_cap = (int)out_cfg->mem_info_table[IA_MEMTYPE_OUTPUT].ui_size;
        if (out_buf_cap > 0 && out_cfg->num_out_bytes > out_buf_cap)
          out_cfg->num_out_bytes = out_buf_cap;
        if (room <= 0) break;
        written += convert_to_float(
            ctx, out_buf, out_cfg->num_out_bytes,
            (float *)((uint8_t *)out + written), room);
      }
    }

    int consumed = out_cfg->i_bytes_consumed;
    if (consumed < 0) consumed = 0;
    if ((size_t)consumed > feed) consumed = (int)feed;
    queue_consume(ctx, (size_t)consumed);

    /* Non-fatal "need more bytes" codes live in the 0x1000 range; the
     * decoder simply wants the next access unit. */
    int produced = ctx->init_done && out_cfg->num_out_bytes > 0;
    if (err != 0 && consumed == 0 && !produced) {
      if ((err & 0xFFFFF000) == 0x1000 || feed == 0) break;
      /* Unknown error with no progress: stop feeding this frame but do
       * not kill playback; drop the queued bytes to resync on next AU. */
      ctx->queue_len = 0;
      break;
    }
    if (consumed == 0 && !produced) break;
    if (ctx->queue_len == 0 && !produced) break;
  }
  return written;
}
