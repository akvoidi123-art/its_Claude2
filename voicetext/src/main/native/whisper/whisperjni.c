#include <jni.h>
#include <stdlib.h>
#include <string.h>
#include "whisper.h"

/* JNI bridge to whisper.cpp for the Voice Text mod. */

JNIEXPORT jlong JNICALL Java_ru_voicetext_WhisperJni_init(JNIEnv *e, jclass c, jstring path) {
    const char *p = (*e)->GetStringUTFChars(e, path, 0);
    struct whisper_context_params cp = whisper_context_default_params();
    cp.use_gpu = false;
    struct whisper_context *ctx = whisper_init_from_file_with_params(p, cp);
    (*e)->ReleaseStringUTFChars(e, path, p);
    return (jlong)(intptr_t)ctx;
}

JNIEXPORT void JNICALL Java_ru_voicetext_WhisperJni_free(JNIEnv *e, jclass c, jlong h) {
    if (h) whisper_free((struct whisper_context *)(intptr_t)h);
}

/* returns the recognised text as UTF-8 bytes, or null on failure */
JNIEXPORT jbyteArray JNICALL Java_ru_voicetext_WhisperJni_transcribe(JNIEnv *e, jclass c, jlong h, jfloatArray pcm,
                                                                     jint n, jstring lang, jint threads) {
    struct whisper_context *ctx = (struct whisper_context *)(intptr_t)h;
    if (!ctx) return NULL;
    const char *l = (*e)->GetStringUTFChars(e, lang, 0);
    jfloat *d = (*e)->GetFloatArrayElements(e, pcm, NULL);

    struct whisper_full_params wp = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    wp.print_progress = false;
    wp.print_realtime = false;
    wp.print_special = false;
    wp.print_timestamps = false;
    wp.translate = false;
    wp.language = l;
    wp.n_threads = threads;
    wp.no_context = true;
    wp.single_segment = true;
    wp.suppress_blank = true;
    wp.temperature_inc = 0.0f;
    wp.no_speech_thold = 0.6f;
    /* the encoder normally looks at 30 s of audio; a shorter window is much faster for short phrases */
    int actx = (int)(((long)n * 1500) / (30L * 16000)) + 128;
    actx = ((actx + 63) / 64) * 64;
    if (actx < 384) actx = 384;
    if (actx > 1500) actx = 1500;
    wp.audio_ctx = actx;

    int rc = whisper_full(ctx, wp, d, n);
    (*e)->ReleaseFloatArrayElements(e, pcm, d, JNI_ABORT);
    (*e)->ReleaseStringUTFChars(e, lang, l);
    if (rc != 0) return NULL;

    int segs = whisper_full_n_segments(ctx);
    size_t cap = 1, len = 0;
    for (int i = 0; i < segs; i++) cap += strlen(whisper_full_get_segment_text(ctx, i));
    char *buf = (char *)malloc(cap);
    if (!buf) return NULL;
    for (int i = 0; i < segs; i++) {
        const char *t = whisper_full_get_segment_text(ctx, i);
        size_t k = strlen(t);
        memcpy(buf + len, t, k);
        len += k;
    }
    jbyteArray out = (*e)->NewByteArray(e, (jsize)len);
    (*e)->SetByteArrayRegion(e, out, 0, (jsize)len, (const jbyte *)buf);
    free(buf);
    return out;
}
