/* Mein Player libmpegh (Ittiam) decoder core.
 * Wraps the Ittiam MPEG-H 3D Audio LC decoder (BSD-3-Clause-Clear,
 * license in assets/ITTIAM-LIBMPEGH-LICENSE.txt) behind a small
 * access-unit feed API suitable for a Media3 SimpleDecoder.
 * Coexists with the Fraunhofer decoder; user selects in settings.
 */
#ifndef MEIN_LIBMPEGH_H
#define MEIN_LIBMPEGH_H

#include <stddef.h>
#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

typedef struct MeinMpegh MeinMpegh;

/* pcm_bits: 24 or 32 (native decoder output depth).
 * raw: 1 for mha1 (config = mhaC bytes, fed before first frame),
 *      0 for mhm1 (MHAS packets carry configuration in-band).
 * Stereo rendering (CICP 2). Binaural needs BRIR data which we do not
 * ship, so it is not enabled here. */
MeinMpegh *mein_mpegh_create(int pcm_bits, int raw,
                             const uint8_t *config, int config_len);

/* Feed one access unit; write decoded float32 interleaved PCM into out.
 * Returns bytes written (>=0), or -1 on fatal decoder error. */
int mein_mpegh_decode(MeinMpegh *ctx, const uint8_t *input, int input_len,
                      float *out, int out_capacity_bytes);

int mein_mpegh_sample_rate(MeinMpegh *ctx);
int mein_mpegh_channels(MeinMpegh *ctx);
void mein_mpegh_destroy(MeinMpegh *ctx);

#ifdef __cplusplus
}
#endif
#endif
