package com.p780.wirelessprobe;

/** Messenger wire contract shared by the app and third-party client SDKs. */
public final class RootBrokerProtocol {
    private RootBrokerProtocol() {}

    public static final String ACTION = "com.p780.wirelessprobe.action.ROOT_BROKER";
    public static final String PACKAGE = "com.p780.wirelessprobe";

    public static final int MSG_QUERY = 1;
    public static final int MSG_REQUEST = 2;
    public static final int MSG_EXEC = 3;

    /** Caller's own approval state. */
    public static final int STATE_UNKNOWN = 0;
    public static final int STATE_PENDING = 1;
    public static final int STATE_GRANTED = 2;
    public static final int STATE_DENIED = 3;

    public static final String K_STATE = "state";
    public static final String K_UID = "uid";
    public static final String K_MESSAGE = "message";
    public static final String K_COMMAND = "command";
    public static final String K_TIMEOUT = "timeoutMs";
    public static final String K_OK = "ok";
    public static final String K_OUTPUT = "output";
    public static final String K_EXIT = "exit";
}
