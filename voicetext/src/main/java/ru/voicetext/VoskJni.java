package ru.voicetext;

/** JNI bridge used on phones (arm64), see src/main/native/voskjni.c. */
final class VoskJni {
    private VoskJni() { }
    static native String load(String libVoskPath);
    static native long modelNew(String path);
    static native void modelFree(long model);
    static native long recNew(long model, float rate);
    static native void recFree(long rec);
    static native int accept(long rec, short[] data, int len);
    static native String result(long rec);
    static native String finalResult(long rec);
}
