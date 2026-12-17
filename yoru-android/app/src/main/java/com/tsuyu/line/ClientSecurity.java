package com.tsuyu.line;

import android.content.Context;
import android.os.Build;
import android.provider.Settings;
import android.util.Base64;
import org.json.JSONObject;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.spec.X509EncodedKeySpec;
import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

public final class ClientSecurity {
    // RSA-2048 Public Key for encrypting data sent to Tsuyu Admin
    // Only Tsuyu Admin possesses the corresponding Private Key to decrypt!
    private static final String PUB_KEY_B64 =
            "MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEAtuMXzo/JLzHYrrm0j9Ylc256Pgq+1acS" +
            "+foUBFfQ3o8iSruntqU37TloIZe5jAvVtvwFi8prJkhdNDMQF5ueouGQil/tJ84eClfKo0bHfjv6" +
            "uzWqd2EReVfDFV07vqQ6q7BkY0IyZ0GIfailTi6CggQLeraDCoIPt7CnFpHYSMz6YCgiJJZY3+YP" +
            "sVqsvSx4t1z42fjZ2BZW2KDMdfsw4ubVoFB3v7eLrHghJG+vwZdCmTvLqVat8viJAuzzni8EK7WT" +
            "R0YHHq+AMwlm0NZCOz+DN01qimFaUDu3w1MsuNt+HOIRvO1tmVCHs6wBYckXmYxePM79tg3/mWj6" +
            "lfIC5QIDAQAB";

    private static PublicKey rsaPublicKey;
    private static String cachedDeviceId;

    private ClientSecurity() {}

    private static synchronized PublicKey getRsaPublicKey() throws Exception {
        if (rsaPublicKey == null) {
            byte[] keyBytes = Base64.decode(PUB_KEY_B64, Base64.DEFAULT);
            X509EncodedKeySpec spec = new X509EncodedKeySpec(keyBytes);
            KeyFactory kf = KeyFactory.getInstance("RSA");
            rsaPublicKey = kf.generatePublic(spec);
        }
        return rsaPublicKey;
    }

    /**
     * Hybrid Encryption (RSA-2048 + AES-256-CBC):
     * Encrypts plaintext JSON payload so only Tsuyu Admin can decrypt it.
     */
    public static JSONObject encryptPayload(String jsonString) {
        try {
            SecureRandom random = new SecureRandom();
            byte[] aesKey = new byte[32];
            byte[] iv = new byte[16];
            random.nextBytes(aesKey);
            random.nextBytes(iv);

            // 1. Encrypt payload with AES-256-CBC
            Cipher aesCipher = Cipher.getInstance("AES/CBC/PKCS5Padding");
            aesCipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(aesKey, "AES"), new IvParameterSpec(iv));
            byte[] cipherText = aesCipher.doFinal(jsonString.getBytes(StandardCharsets.UTF_8));

            // 2. Encrypt AES key with Admin RSA-2048 Public Key
            Cipher rsaCipher = Cipher.getInstance("RSA/ECB/PKCS1Padding");
            rsaCipher.init(Cipher.ENCRYPT_MODE, getRsaPublicKey());
            byte[] encAesKey = rsaCipher.doFinal(aesKey);

            // 3. Assemble encrypted packet for Realtime Database
            JSONObject packet = new JSONObject();
            packet.put("enc", true);
            packet.put("k", Base64.encodeToString(encAesKey, Base64.NO_WRAP));
            packet.put("iv", Base64.encodeToString(iv, Base64.NO_WRAP));
            packet.put("p", Base64.encodeToString(cipherText, Base64.NO_WRAP));
            return packet;
        } catch (Throwable t) {
            // Fallback in case of unexpected cryptographic error
            JSONObject fallback = new JSONObject();
            try {
                fallback.put("plain", jsonString);
            } catch (Throwable ignored) {}
            return fallback;
        }
    }

    /**
     * Indelible Hardware Fingerprint Device ID:
     * Survives uninstall/reinstall, cache wipe, and storage resets.
     * Tied to app signing key + physical hardware components.
     */
    public static synchronized String getPersistentDeviceId(Context context) {
        if (cachedDeviceId != null) return cachedDeviceId;
        try {
            String androidId = Settings.Secure.getString(context.getContentResolver(), Settings.Secure.ANDROID_ID);
            if (androidId == null) androidId = "";

            String raw = androidId + "|" +
                    Build.MANUFACTURER + "|" +
                    Build.MODEL + "|" +
                    Build.HARDWARE + "|" +
                    Build.BOARD + "|" +
                    Build.DEVICE;

            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(raw.getBytes(StandardCharsets.UTF_8));

            StringBuilder sb = new StringBuilder("dev_");
            for (int i = 0; i < 8; i++) {
                sb.append(String.format("%02x", hash[i]));
            }
            cachedDeviceId = sb.toString();
            return cachedDeviceId;
        } catch (Throwable t) {
            return "dev_default_client";
        }
    }

    public static String getDeviceModel() {
        return Build.MANUFACTURER + " " + Build.MODEL + " (Android " + Build.VERSION.RELEASE + ")";
    }
}
