package com.p780.wirelessprobe;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;

import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x509.SubjectPublicKeyInfo;
import org.bouncycastle.cert.X509v3CertificateBuilder;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;

import java.io.ByteArrayInputStream;
import java.math.BigInteger;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.RSAKeyGenParameterSpec;
import java.security.spec.RSAPublicKeySpec;
import java.util.Date;
import java.util.Locale;

/** Per-install ADB RSA key + self-signed TLS client certificate (no embedded key). */
final class AdbCredentials {
    private static final String PREFS = "p780_adb_credentials";
    private static final String K_PRIVATE = "private_pkcs8";
    private static final String K_CERT = "cert_der";
    final RSAPrivateKey key;
    final RSAPublicKey publicKey;
    final X509Certificate cert;
    private AdbCredentials(RSAPrivateKey k, RSAPublicKey p, X509Certificate c) {
        key = k; publicKey = p; cert = c;
    }
    static synchronized AdbCredentials get(Context context) throws Exception {
        SharedPreferences p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String priv = p.getString(K_PRIVATE, null), cert = p.getString(K_CERT, null);
        if (priv != null && cert != null) {
            try {
                KeyFactory kf = KeyFactory.getInstance("RSA");
                RSAPrivateKey key = (RSAPrivateKey) kf.generatePrivate(new PKCS8EncodedKeySpec(Base64.decode(priv, Base64.NO_WRAP)));
                RSAPublicKey pub = (RSAPublicKey) kf.generatePublic(new RSAPublicKeySpec(key.getModulus(), RSAKeyGenParameterSpec.F4));
                X509Certificate xc = (X509Certificate) CertificateFactory.getInstance("X.509")
                        .generateCertificate(new ByteArrayInputStream(Base64.decode(cert, Base64.NO_WRAP)));
                return new AdbCredentials(key, pub, xc);
            } catch (Exception ignored) { /* corrupt local key material: regenerate safely */ }
        }
        KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
        g.initialize(new RSAKeyGenParameterSpec(2048, RSAKeyGenParameterSpec.F4));
        KeyPair kp = g.generateKeyPair();
        RSAPrivateKey key = (RSAPrivateKey) kp.getPrivate();
        RSAPublicKey pub = (RSAPublicKey) kp.getPublic();
        X500Name name = new X500Name("CN=P780 Root Studio");
        long now = System.currentTimeMillis();
        X509v3CertificateBuilder b = new X509v3CertificateBuilder(name, BigInteger.valueOf(now), new Date(now - 86400000L),
                new Date(now + 10L * 365L * 86400000L), Locale.ROOT, name, SubjectPublicKeyInfo.getInstance(pub.getEncoded()));
        byte[] certDer = b.build(new JcaContentSignerBuilder("SHA256withRSA").build(key)).getEncoded();
        X509Certificate xc = (X509Certificate) CertificateFactory.getInstance("X.509")
                .generateCertificate(new ByteArrayInputStream(certDer));
        if (!p.edit().putString(K_PRIVATE, Base64.encodeToString(key.getEncoded(), Base64.NO_WRAP))
                .putString(K_CERT, Base64.encodeToString(certDer, Base64.NO_WRAP)).commit())
            throw new IllegalStateException("cannot persist generated ADB credentials");
        return new AdbCredentials(key, pub, xc);
    }
}
