package ru.voicetext;

import org.vosk.LibVosk;
import org.vosk.LogLevel;

/** Speech engine: the JNA-based Vosk jar on computers, a JNI bridge on phones. */
interface Engine {
    interface Rec {
        boolean accept(short[] pcm, int len);
        String result();
        String finalResult();
        void close();
    }

    Rec newRecognizer(float rate) throws Exception;

    /** computers (Windows, Linux, Mac): the normal Vosk Java library */
    final class Jna implements Engine {
        private final org.vosk.Model model;

        Jna(String path) throws Exception {
            LibVosk.setLogLevel(LogLevel.WARNINGS);
            model = new org.vosk.Model(path);
        }

        @Override public Rec newRecognizer(float rate) throws Exception {
            org.vosk.Recognizer r = new org.vosk.Recognizer(model, rate);
            return new Rec() {
                public boolean accept(short[] pcm, int len) { return r.acceptWaveForm(pcm, len); }
                public String result() { return r.getResult(); }
                public String finalResult() { return r.getFinalResult(); }
                public void close() { r.close(); }
            };
        }
    }

    /** phones: libvoskjni.so talks to the Android build of libvosk.so */
    final class Jni implements Engine {
        private final long model;

        Jni(String libVoskPath, String libJniPath, String modelPath) {
            System.load(libJniPath);
            String err = VoskJni.load(libVoskPath);
            if (err != null) throw new IllegalStateException("libvosk: " + err);
            model = VoskJni.modelNew(modelPath);
            if (model == 0) throw new IllegalStateException("модель не открылась: " + modelPath);
        }

        @Override public Rec newRecognizer(float rate) {
            long r = VoskJni.recNew(model, rate);
            if (r == 0) throw new IllegalStateException("не создан распознаватель");
            return new Rec() {
                public boolean accept(short[] pcm, int len) { return VoskJni.accept(r, pcm, len) == 1; }
                public String result() { return VoskJni.result(r); }
                public String finalResult() { return VoskJni.finalResult(r); }
                public void close() { VoskJni.recFree(r); }
            };
        }
    }
}
