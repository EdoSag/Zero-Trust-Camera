package dev.sagron.zerotrustcamera.capture.zt;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Arrays;
import org.junit.Test;

public class VaultPinMathTest {
    // Few iterations keep the tests quick; the app uses VaultPinMath.ITERATIONS.
    private static final int FAST = 1000;

    @Test
    public void pinsAreFourToTwelveDigits() {
        assertTrue(VaultPinMath.isValid("1234"));
        assertTrue(VaultPinMath.isValid("123456789012"));
        assertFalse(VaultPinMath.isValid("123"));
        assertFalse(VaultPinMath.isValid("1234567890123"));
        assertFalse(VaultPinMath.isValid("12a4"));
        assertFalse(VaultPinMath.isValid("12 34"));
        assertFalse(VaultPinMath.isValid(""));
        assertFalse(VaultPinMath.isValid(null));
    }

    @Test
    public void hashMatchesOnlyTheSamePinAndSalt() throws GeneralSecurityException {
        byte[] salt = VaultPinMath.newSalt();
        assertEquals(VaultPinMath.SALT_BYTES, salt.length);
        byte[] hash = VaultPinMath.hash("2468", salt, FAST);
        assertEquals(32, hash.length);
        assertTrue(VaultPinMath.matches("2468", salt, hash, FAST));
        assertFalse(VaultPinMath.matches("2469", salt, hash, FAST));
        assertFalse(VaultPinMath.matches("2468", VaultPinMath.newSalt(), hash, FAST));
        assertFalse(VaultPinMath.matches("2468", salt, hash, FAST + 1));
    }

    @Test
    public void saltsDiffer() {
        assertFalse(Arrays.equals(VaultPinMath.newSalt(), VaultPinMath.newSalt()));
    }

    @Test
    public void hkdfMatchesRfc5869WithNoSalt() throws GeneralSecurityException {
        // RFC 5869 test case 3: IKM = 22 bytes of 0x0b, no salt, no info; first 32 bytes of OKM.
        byte[] ikm = new byte[22];
        Arrays.fill(ikm, (byte) 0x0b);
        byte[] okm = VaultPinMath.hkdf(ikm, new byte[0]);
        assertArrayEquals(hex("8da4e775a563c18f715f802a063c5a31b8a11f5c5ee1879ec3454e5f3c738d2d"), okm);
    }

    @Test
    public void decoyKeyOpensOnlyWithTheMainKey() throws GeneralSecurityException {
        byte[] main = new byte[32];
        Arrays.fill(main, (byte) 7);
        byte[] decoy = "decoy private key, 32 bytes long".getBytes(StandardCharsets.UTF_8);
        byte[] sealed = VaultPinMath.sealDecoyKey(main, decoy);
        assertEquals(12 + decoy.length + 16, sealed.length);
        assertArrayEquals(decoy, VaultPinMath.openDecoyKey(main, sealed));
        // A fresh nonce each time.
        assertNotEquals(Arrays.toString(sealed), Arrays.toString(VaultPinMath.sealDecoyKey(main, decoy)));

        byte[] other = main.clone();
        other[0] ^= 1;
        try {
            VaultPinMath.openDecoyKey(other, sealed);
            fail("opened with the wrong key");
        } catch (GeneralSecurityException expected) {
            // ok
        }
        byte[] tampered = sealed.clone();
        tampered[tampered.length - 1] ^= 1;
        try {
            VaultPinMath.openDecoyKey(main, tampered);
            fail("opened a changed key");
        } catch (GeneralSecurityException expected) {
            // ok
        }
        try {
            VaultPinMath.openDecoyKey(main, new byte[20]);
            fail("opened a short key");
        } catch (GeneralSecurityException expected) {
            // ok
        }
    }

    private static byte[] hex(String s) {
        byte[] out = new byte[s.length() / 2];
        for (int i = 0; i < out.length; i++) out[i] = (byte) Integer.parseInt(s.substring(i * 2, i * 2 + 2), 16);
        return out;
    }
}
