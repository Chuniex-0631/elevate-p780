package moe.shizuku.manager.adb;

/**
 * Prototype binding for the ADB SPAKE2 native registration. Loading our bundled
 * arm64 libadb.so is self-contained: no Shizuku app/service is installed or bound.
 */
final class PairingContext {
    static { System.loadLibrary("adb"); }
    private final long nativePtr;
    PairingContext(boolean client, byte[] password) {
        nativePtr = nativeConstructor(client, password);
        if (nativePtr == 0) throw new IllegalStateException("nativeConstructor failed");
    }
    byte[] message() { return nativeMsg(nativePtr); }
    boolean initCipher(byte[] theirMessage) { return nativeInitCipher(nativePtr, theirMessage); }
    byte[] encrypt(byte[] data) { return nativeEncrypt(nativePtr, data); }
    byte[] decrypt(byte[] data) { return nativeDecrypt(nativePtr, data); }
    void destroy() { nativeDestroy(nativePtr); }
    private native byte[] nativeMsg(long ptr);
    private native boolean nativeInitCipher(long ptr, byte[] theirMessage);
    private native byte[] nativeEncrypt(long ptr, byte[] data);
    private native byte[] nativeDecrypt(long ptr, byte[] data);
    private native void nativeDestroy(long ptr);
    private static native long nativeConstructor(boolean client, byte[] password);
}
