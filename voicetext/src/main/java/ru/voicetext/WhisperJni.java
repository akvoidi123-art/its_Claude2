package ru.voicetext;

/** JNI bridge to whisper.cpp, see src/main/native/whisper/whisperjni.c. */
final class WhisperJni {
    private WhisperJni() { }
    static native long init(String modelPath);
    static native void free(long ctx);
    /** @return UTF-8 text, or null on failure */
    static native byte[] transcribe(long ctx, float[] pcm16k, int n, String lang, int threads);
}
