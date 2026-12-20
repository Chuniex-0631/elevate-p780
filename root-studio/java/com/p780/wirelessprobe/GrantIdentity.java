package com.p780.wirelessprobe;

/** Compare only independently resolved Android identities. */
final class GrantIdentity {
    private GrantIdentity() {}

    static boolean matches(int uid, String pkg, String digest,
                           int otherUid, String otherPkg, String otherDigest) {
        return uid >= 0 && uid == otherUid && pkg != null && !pkg.isEmpty()
                && pkg.equals(otherPkg) && digest != null
                && digest.matches("[0-9a-f]{64}") && digest.equals(otherDigest);
    }
}
