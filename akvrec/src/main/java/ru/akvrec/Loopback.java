package ru.akvrec;

import com.sun.jna.*;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.ptr.PointerByReference;
import java.nio.*;
import java.util.UUID;
import java.util.concurrent.*;

/** Windows 10 2004+ "process loopback": the sound of this game only, 48 kHz stereo 16 bit */
final class Loopback implements AutoCloseable {
    public interface Query extends Callback { int invoke(Pointer self, Pointer iid, Pointer out); }
    public interface Count extends Callback { int invoke(Pointer self); }
    public interface Done extends Callback { int invoke(Pointer self, Pointer op); }

    private final CountDownLatch done = new CountDownLatch(1);
    private Pointer client, capture;
    // kept in fields so they are not garbage collected while Windows holds them
    private final Query query = (self, iid, out) -> {
        byte[] id = iid.getByteArray(0, 16);
        for (String s : new String[]{"00000000-0000-0000-C000-000000000046", "94EA2B94-E9CC-49E0-C0FF-EE64CA8F5B90",
                "41D949AB-9862-444A-80F6-C261334DA5EB"}) {
            if (java.util.Arrays.equals(id, guid(s))) { out.setPointer(0, self); return 0; }
        }
        out.setPointer(0, null);
        return 0x80004002;
    };
    private final Count ref = self -> 1;
    private final Done completed = (self, op) -> { done.countDown(); return 0; };
    private final Memory vtbl = new Memory(4L * Native.POINTER_SIZE);
    private final Memory handler = new Memory(Native.POINTER_SIZE);

    private static byte[] guid(String s) {
        UUID u = UUID.fromString(s);
        ByteBuffer b = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN);
        long m = u.getMostSignificantBits();
        b.putInt((int) (m >>> 32)).putShort((short) (m >>> 16)).putShort((short) m);
        b.order(ByteOrder.BIG_ENDIAN).putLong(u.getLeastSignificantBits());
        return b.array();
    }

    private static Memory mem(byte[] data) {
        Memory m = new Memory(data.length);
        m.write(0, data, 0, data.length);
        return m;
    }

    private static void call(Pointer obj, int index, Object... args) {
        Object[] all = new Object[args.length + 1];
        all[0] = obj;
        System.arraycopy(args, 0, all, 1, args.length);
        int hr = Function.getFunction(obj.getPointer(0).getPointer((long) index * Native.POINTER_SIZE)).invokeInt(all);
        if (hr < 0) throw new IllegalStateException("WASAPI " + index + ": 0x" + Integer.toHexString(hr));
    }

    Loopback() throws InterruptedException {
        Function.getFunction("ole32", "CoInitializeEx").invokeInt(new Object[]{null, 0});
        Callback[] methods = {query, ref, ref, completed};
        for (int i = 0; i < 4; i++) vtbl.setPointer((long) i * Native.POINTER_SIZE, CallbackReference.getFunctionPointer(methods[i]));
        handler.setPointer(0, vtbl);

        Memory params = new Memory(12);
        params.setInt(0, 1);                                   // process loopback
        params.setInt(4, (int) ProcessHandle.current().pid());
        params.setInt(8, 0);                                   // this process tree
        Memory variant = new Memory(24);
        variant.clear();
        variant.setShort(0, (short) 65);                       // VT_BLOB
        variant.setInt(8, 12);
        variant.setPointer(16, params);
        PointerByReference op = new PointerByReference();
        int hr = Function.getFunction("Mmdevapi", "ActivateAudioInterfaceAsync").invokeInt(new Object[]{
                new WString("VAD\\Process_Loopback"), mem(guid("1CB9AD4C-DBFA-4c32-B178-C2F568A703B2")), variant, handler, op});
        if (hr < 0) throw new IllegalStateException("Activate 0x" + Integer.toHexString(hr));
        if (!done.await(3, TimeUnit.SECONDS)) throw new IllegalStateException("Activate timeout");
        IntByReference result = new IntByReference();
        PointerByReference out = new PointerByReference();
        call(op.getValue(), 3, result, out);
        if (result.getValue() < 0) throw new IllegalStateException("Activate 0x" + Integer.toHexString(result.getValue()));
        client = out.getValue();

        ByteBuffer f = ByteBuffer.allocate(18).order(ByteOrder.LITTLE_ENDIAN);
        f.putShort((short) 1).putShort((short) 2).putInt(48000).putInt(192000).putShort((short) 4).putShort((short) 16).putShort((short) 0);
        call(client, 3, 0, 0x80020000, 2_000_000L, 0L, mem(f.array()), null);   // loopback + convert
        PointerByReference cap = new PointerByReference();
        call(client, 14, mem(guid("C8ADBD64-E71E-48a0-A4DE-185C395CD317")), cap);
        capture = cap.getValue();
        call(client, 10);
    }

    /** hands every waiting packet to the sink as interleaved samples */
    void read(java.util.function.Consumer<short[]> sink) {
        IntByReference size = new IntByReference(), frames = new IntByReference(), flags = new IntByReference();
        PointerByReference data = new PointerByReference();
        call(capture, 5, size);
        while (size.getValue() > 0) {
            call(capture, 3, data, frames, flags, null, null);
            int n = frames.getValue() * 2;
            sink.accept((flags.getValue() & 2) != 0 ? new short[n] : data.getValue().getShortArray(0, n));
            call(capture, 4, frames.getValue());
            call(capture, 5, size);
        }
    }

    @Override
    public void close() { if (client != null) call(client, 11); }
}
