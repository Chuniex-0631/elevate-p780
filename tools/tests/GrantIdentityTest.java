package com.p780.wirelessprobe;

public class GrantIdentityTest {
    public static void main(String[] args) {
        String digest = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
        assert GrantIdentity.matches(42, "a", digest, 42, "a", digest);
        assert !GrantIdentity.matches(42, "a", digest, 41, "a", digest);
        assert !GrantIdentity.matches(42, "a", digest, 42, "b", digest);
        assert !GrantIdentity.matches(42, "a", digest, 42, "a", "1" + digest.substring(1));
        assert !GrantIdentity.matches(42, "", digest, 42, "", digest);
        for (String invalid : new String[]{null, "", "unavailable", digest.substring(1), digest + "a"}) {
            assert !GrantIdentity.matches(42, "a", invalid, 42, "a", invalid);
        }
    }
}
