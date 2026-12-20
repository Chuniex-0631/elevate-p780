package com.p780.wirelessprobe;

import javax.net.ssl.SSLSocket;

final class NativeBridge {
    static { System.loadLibrary("p780export"); }
    static native byte[] exportKeyingMaterial(SSLSocket socket, String label, byte[] context, int length);
}
