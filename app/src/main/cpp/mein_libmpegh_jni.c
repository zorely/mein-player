#include <jni.h>
#include <stdlib.h>
#include <string.h>

#include "mein_libmpegh.h"

/* JNI bridge for com.meinmusicplayer.playback.LibMpeghDecoder. */

JNIEXPORT jlong JNICALL
Java_com_meinmusicplayer_playback_LibMpeghDecoder_nativeCreate(
    JNIEnv *env, jobject thiz, jint pcm_bits, jboolean raw,
    jbyteArray config) {
  (void)thiz;
  uint8_t *cfg = NULL;
  int cfg_len = 0;
  if (config) {
    cfg_len = (int)(*env)->GetArrayLength(env, config);
    if (cfg_len > 0) {
      cfg = (uint8_t *)malloc((size_t)cfg_len);
      if (cfg) (*env)->GetByteArrayRegion(env, config, 0, cfg_len, (jbyte *)cfg);
    }
  }
  MeinMpegh *ctx = mein_mpegh_create(pcm_bits, raw ? 1 : 0, cfg, cfg_len);
  free(cfg);
  return (jlong)(intptr_t)ctx;
}

JNIEXPORT jint JNICALL
Java_com_meinmusicplayer_playback_LibMpeghDecoder_nativeDecode(
    JNIEnv *env, jobject thiz, jlong handle, jobject input, jint input_len,
    jobject output, jint output_capacity) {
  (void)thiz;
  MeinMpegh *ctx = (MeinMpegh *)(intptr_t)handle;
  if (!ctx || !output || input_len < 0 || output_capacity <= 0) return -1;
  const uint8_t *in = input ? (const uint8_t *)(*env)->GetDirectBufferAddress(env, input) : NULL;
  float *out = (float *)(*env)->GetDirectBufferAddress(env, output);
  if (!out || (input_len > 0 && !in)) return -1;
  /* Clamp caller-supplied lengths to the real direct-buffer sizes. */
  jlong in_cap = input ? (*env)->GetDirectBufferCapacity(env, input) : 0;
  jlong out_cap = (*env)->GetDirectBufferCapacity(env, output);
  if (in_cap < 0 || out_cap <= 0) return -1;
  if (input_len > in_cap) input_len = (jint)in_cap;
  if (output_capacity > out_cap) output_capacity = (jint)out_cap;
  return mein_mpegh_decode(ctx, in, input_len, out, output_capacity);
}

JNIEXPORT jint JNICALL
Java_com_meinmusicplayer_playback_LibMpeghDecoder_nativeSampleRate(
    JNIEnv *env, jobject thiz, jlong handle) {
  (void)env; (void)thiz;
  return mein_mpegh_sample_rate((MeinMpegh *)(intptr_t)handle);
}

JNIEXPORT jint JNICALL
Java_com_meinmusicplayer_playback_LibMpeghDecoder_nativeChannels(
    JNIEnv *env, jobject thiz, jlong handle) {
  (void)env; (void)thiz;
  return mein_mpegh_channels((MeinMpegh *)(intptr_t)handle);
}

JNIEXPORT void JNICALL
Java_com_meinmusicplayer_playback_LibMpeghDecoder_nativeDestroy(
    JNIEnv *env, jobject thiz, jlong handle) {
  (void)env; (void)thiz;
  mein_mpegh_destroy((MeinMpegh *)(intptr_t)handle);
}
