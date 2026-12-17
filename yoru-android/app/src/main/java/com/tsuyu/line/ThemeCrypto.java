package com.tsuyu.line;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

public final class ThemeCrypto {
    private static final byte[] MAGIC = "TSUYU256".getBytes(StandardCharsets.UTF_8);

    private ThemeCrypto() {}

    public static byte[] encryptTheme(byte[] plainJson) throws Exception {
        byte[] aesKey = ImgProc.getThemeKey();
        byte[] hmacKey = ImgProc.getThemeHmacKey();

        byte[] iv = new byte[16];
        new SecureRandom().nextBytes(iv);

        Cipher cipher = Cipher.getInstance("AES/CBC/PKCS5Padding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(aesKey, "AES"), new IvParameterSpec(iv));
        byte[] ciphertext = cipher.doFinal(plainJson);

        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(hmacKey, "HmacSHA256"));
        mac.update(MAGIC);
        mac.update(iv);
        mac.update(ciphertext);
        byte[] signature = mac.doFinal();

        ByteArrayOutputStream out = new ByteArrayOutputStream(MAGIC.length + iv.length + signature.length + ciphertext.length);
        out.write(MAGIC);
        out.write(iv);
        out.write(signature);
        out.write(ciphertext);
        return out.toByteArray();
    }

    public static byte[] decryptTheme(byte[] encrypted) throws Exception {
        if (encrypted == null || encrypted.length < (MAGIC.length + 16 + 32 + 16)) {
            throw new SecurityException("Неверный размер или формат файла темы");
        }
        for (int i = 0; i < MAGIC.length; i++) {
            if (encrypted[i] != MAGIC[i]) {
                throw new SecurityException("Файл не является защищённой темой Tsuyu 1.61+");
            }
        }
        int offset = MAGIC.length;
        byte[] iv = Arrays.copyOfRange(encrypted, offset, offset + 16);
        offset += 16;
        byte[] expectedSig = Arrays.copyOfRange(encrypted, offset, offset + 32);
        offset += 32;
        byte[] ciphertext = Arrays.copyOfRange(encrypted, offset, encrypted.length);

        byte[] hmacKey = ImgProc.getThemeHmacKey();
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(hmacKey, "HmacSHA256"));
        mac.update(MAGIC);
        mac.update(iv);
        mac.update(ciphertext);
        byte[] actualSig = mac.doFinal();

        if (!MessageDigest.isEqual(expectedSig, actualSig)) {
            throw new SecurityException("Подпись темы недействительна! Файл модифицирован или повреждён.");
        }

        byte[] aesKey = ImgProc.getThemeKey();
        Cipher cipher = Cipher.getInstance("AES/CBC/PKCS5Padding");
        cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(aesKey, "AES"), new IvParameterSpec(iv));
        return cipher.doFinal(ciphertext);
    }
}
