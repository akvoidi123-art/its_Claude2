#include <jni.h>
#include <dlfcn.h>
#include <stdlib.h>
#include <string.h>

/* Thin JNI bridge to libvosk.so (Android build), loaded with dlopen. Used on phones where JNA does not work. */

static void *h = NULL;
static void *(*p_model_new)(const char *);
static void (*p_model_free)(void *);
static void *(*p_rec_new)(void *, float);
static void (*p_rec_free)(void *);
static int (*p_accept)(void *, const short *, int);
static const char *(*p_result)(void *);
static const char *(*p_final)(void *);
static void (*p_loglevel)(int);

JNIEXPORT jstring JNICALL Java_ru_voicetext_VoskJni_load(JNIEnv *e, jclass c, jstring path) {
    const char *p = (*e)->GetStringUTFChars(e, path, 0);
    h = dlopen(p, RTLD_NOW | RTLD_GLOBAL);
    (*e)->ReleaseStringUTFChars(e, path, p);
    if (!h) { const char *err = dlerror(); return (*e)->NewStringUTF(e, err ? err : "dlopen failed"); }
    p_model_new = dlsym(h, "vosk_model_new");
    p_model_free = dlsym(h, "vosk_model_free");
    p_rec_new = dlsym(h, "vosk_recognizer_new");
    p_rec_free = dlsym(h, "vosk_recognizer_free");
    p_accept = dlsym(h, "vosk_recognizer_accept_waveform_s");
    p_result = dlsym(h, "vosk_recognizer_result");
    p_final = dlsym(h, "vosk_recognizer_final_result");
    p_loglevel = dlsym(h, "vosk_set_log_level");
    if (!p_model_new || !p_model_free || !p_rec_new || !p_rec_free || !p_accept || !p_result || !p_final)
        return (*e)->NewStringUTF(e, "missing symbols in libvosk.so");
    if (p_loglevel) p_loglevel(-1);
    return NULL;
}

JNIEXPORT jlong JNICALL Java_ru_voicetext_VoskJni_modelNew(JNIEnv *e, jclass c, jstring path) {
    const char *p = (*e)->GetStringUTFChars(e, path, 0);
    void *m = p_model_new(p);
    (*e)->ReleaseStringUTFChars(e, path, p);
    return (jlong)(intptr_t)m;
}
JNIEXPORT void JNICALL Java_ru_voicetext_VoskJni_modelFree(JNIEnv *e, jclass c, jlong m) { if (m) p_model_free((void *)(intptr_t)m); }
JNIEXPORT jlong JNICALL Java_ru_voicetext_VoskJni_recNew(JNIEnv *e, jclass c, jlong m, jfloat rate) {
    return (jlong)(intptr_t)p_rec_new((void *)(intptr_t)m, rate);
}
JNIEXPORT void JNICALL Java_ru_voicetext_VoskJni_recFree(JNIEnv *e, jclass c, jlong r) { if (r) p_rec_free((void *)(intptr_t)r); }
JNIEXPORT jint JNICALL Java_ru_voicetext_VoskJni_accept(JNIEnv *e, jclass c, jlong r, jshortArray data, jint len) {
    jshort *d = (*e)->GetShortArrayElements(e, data, NULL);
    int res = p_accept((void *)(intptr_t)r, (const short *)d, len);
    (*e)->ReleaseShortArrayElements(e, data, d, JNI_ABORT);
    return res;
}
JNIEXPORT jstring JNICALL Java_ru_voicetext_VoskJni_result(JNIEnv *e, jclass c, jlong r) {
    return (*e)->NewStringUTF(e, p_result((void *)(intptr_t)r));
}
JNIEXPORT jstring JNICALL Java_ru_voicetext_VoskJni_finalResult(JNIEnv *e, jclass c, jlong r) {
    return (*e)->NewStringUTF(e, p_final((void *)(intptr_t)r));
}
