package dev.sagron.zerotrustcamera.capture.zt;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * The cryptography of the vault PIN and the decoy vault (see VaultPin.kt), in plain Java so the
 * JVM tests can pin it.
 *
 * - A PIN is kept only as PBKDF2-HMAC-SHA256 of it, with its own random salt.
 * - The decoy vault has its own X25519 key pair. Its private key is sealed with AES-256-GCM under
 *   a key made with HKDF-SHA256 from the main vault's private key, so it can only be opened
 *   right after the fingerprint, face or screen lock opened the main key.
 */
public final class VaultPinMath {
    private VaultPinMath() {}

    public static final int ITERATIONS = 120_000;
    public static final int SALT_BYTES = 16;
    public static final int MIN_PIN = 4;
    public static final int MAX_PIN = 12;
    private static final byte[] DECOY_INFO = "zt/camera/decoy-vault/v1".getBytes(StandardCharsets.UTF_8);
    private static final SecureRandom RANDOM = new SecureRandom();

    /** Whether [pin] can be used: 4 to 12 digits. */
    public static boolean isValid(String pin) {
        if (pin == null || pin.length() < MIN_PIN || pin.length() > MAX_PIN) return false;
        for (int i = 0; i < pin.length(); i++) {
            char c = pin.charAt(i);
            if (c < '0' || c > '9') return false;
        }
        return true;
    }

    public static byte[] newSalt() {
        byte[] salt = new byte[SALT_BYTES];
        RANDOM.nextBytes(salt);
        return salt;
    }

    public static byte[] hash(String pin, byte[] salt, int iterations) throws GeneralSecurityException {
        char[] chars = pin.toCharArray();
        PBEKeySpec spec = new PBEKeySpec(chars, salt, iterations, 256);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } finally {
            spec.clearPassword();
            Arrays.fill(chars, '\0');
        }
    }

    /** Whether [pin] gives [expected], compared in constant time. */
    public static boolean matches(String pin, byte[] salt, byte[] expected, int iterations)
            throws GeneralSecurityException {
        byte[] got = hash(pin, salt, iterations);
        try {
            return MessageDigest.isEqual(got, expected);
        } finally {
            Arrays.fill(got, (byte) 0);
        }
    }

    /** HKDF-SHA256 (RFC 5869) with no salt, 32 bytes out. */
    public static byte[] hkdf(byte[] secret, byte[] info) throws GeneralSecurityException {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(new byte[32], "HmacSHA256"));
        byte[] prk = mac.doFinal(secret);
        mac.init(new SecretKeySpec(prk, "HmacSHA256"));
        mac.update(info);
        mac.update((byte) 1);
        byte[] okm = mac.doFinal();
        Arrays.fill(prk, (byte) 0);
        return okm;
    }

    /** Seals the decoy private key: a 12-byte nonce followed by the AES-GCM output. */
    public static byte[] sealDecoyKey(byte[] mainPrivate, byte[] decoyPrivate) throws GeneralSecurityException {
        byte[] key = hkdf(mainPrivate, DECOY_INFO);
        byte[] nonce = new byte[12];
        RANDOM.nextBytes(nonce);
        try {
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
            c.updateAAD(DECOY_INFO);
            byte[] body = c.doFinal(decoyPrivate);
            byte[] out = new byte[12 + body.length];
            System.arraycopy(nonce, 0, out, 0, 12);
            System.arraycopy(body, 0, out, 12, body.length);
            return out;
        } finally {
            Arrays.fill(key, (byte) 0);
        }
    }

    public static byte[] openDecoyKey(byte[] mainPrivate, byte[] sealed) throws GeneralSecurityException {
        if (sealed.length < 12 + 16) throw new GeneralSecurityException("short");
        byte[] key = hkdf(mainPrivate, DECOY_INFO);
        try {
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, sealed, 0, 12));
            c.updateAAD(DECOY_INFO);
            return c.doFinal(sealed, 12, sealed.length - 12);
        } finally {
            Arrays.fill(key, (byte) 0);
        }
    }
}
