package com.tsuyu.line;

import org.junit.Test;
import java.nio.charset.StandardCharsets;
import static org.junit.Assert.*;

public class ThemeCryptoTest {
    @Test
    public void testEncryptAndDecrypt() throws Exception {
        String originalJson = "{\"format\":\"tsuyu.theme.v2.aes256\",\"accentColor\":-8355712,\"iconScale\":100,\"cardScale\":100}";
        byte[] encrypted = ThemeCrypto.encryptTheme(originalJson.getBytes(StandardCharsets.UTF_8));

        assertNotNull(encrypted);
        assertTrue(encrypted.length > 56); // MAGIC(8) + IV(16) + HMAC(32) + ciphertext(>0)

        // Verify magic prefix
        assertEquals('T', (char) encrypted[0]);
        assertEquals('S', (char) encrypted[1]);
        assertEquals('U', (char) encrypted[2]);
        assertEquals('Y', (char) encrypted[3]);
        assertEquals('U', (char) encrypted[4]);
        assertEquals('2', (char) encrypted[5]);
        assertEquals('5', (char) encrypted[6]);
        assertEquals('6', (char) encrypted[7]);

        byte[] decrypted = ThemeCrypto.decryptTheme(encrypted);
        String decryptedJson = new String(decrypted, StandardCharsets.UTF_8);
        assertEquals(originalJson, decryptedJson);
    }

    @Test(expected = SecurityException.class)
    public void testTamperedPayloadThrowsSecurityException() throws Exception {
        String originalJson = "{\"test\":\"integrity\"}";
        byte[] encrypted = ThemeCrypto.encryptTheme(originalJson.getBytes(StandardCharsets.UTF_8));

        // Tamper with one byte in ciphertext
        encrypted[encrypted.length - 1] ^= 0x55;

        // Decrypt should immediately fail HMAC verification
        ThemeCrypto.decryptTheme(encrypted);
    }

    @Test(expected = SecurityException.class)
    public void testInvalidMagicThrowsSecurityException() throws Exception {
        byte[] fake = new byte[80];
        ThemeCrypto.decryptTheme(fake);
    }
}
