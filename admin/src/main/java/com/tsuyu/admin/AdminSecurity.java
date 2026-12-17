package com.tsuyu.admin;

import android.util.Base64;
import org.json.JSONObject;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.spec.PKCS8EncodedKeySpec;
import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

public final class AdminSecurity {
    // RSA-2048 Private Key. Kept EXCLUSIVELY in Tsuyu Admin!
    // Never included in client applications.
    private static final String PRIV_KEY_B64 =
            "MIIEvgIBADANBgkqhkiG9w0BAQEFAASCBKgwggSkAgEAAoIBAQC24xfOj8kvMdiuubSP1iVzbno+" +
            "Cr7VpxL5+hQEV9DejyJKu6e2pTftOWghl7mMC9W2/AWLymsmSF00MxAXm56i4ZCKX+0nzh4KV8qj" +
            "Rsd+O/q7Nap3YRF5V8MVXTu+pDqrsGRjQjJnQYh9qKVOLoKCBAt6toMKgg+3sKcWkdhIzPpgKCIk" +
            "lljf5g+xWqy9LHi3XPjZ+NnYFlbYoMx1+zDi5tWgUHe/t4useCEkb6/Bl0KZO8upVq3y+IkC7POe" +
            "LwQrtZNHRgcer4AzCWbQ1kI7P4M3TWqKYVpQO7fDUyy4234c4hG87W2ZUIezrAFhyReZjF48zv22" +
            "Df+ZaPqV8gLlAgMBAAECggEAIExeyfYOu6z77W+SecyB9K7QG+Dd7vGAonEN0+6GTqfMkJIvfkwT" +
            "Ymu+/h/Dfv4gEh7UA+oNnkctXqid8O1kyLM5SZbDVUJLf9wdR1SaqqqBD0rc/hRAd8OOClna0UJD" +
            "skqGkBkCucWTC04bU4FXPwrj1Bojblml2PTzrUK4hbKQDLfv5ApLMzbOTiG3c0A8gn/K0K1CHe8t" +
            "8+MH3Pk8yY25DyZ011UZ3DBYY9yGTmlNfCCIqm+vFHlGRl2L6qFUl/XPX1yCFNEMGyGlaVqRBddb" +
            "JU3lyLS20N9y/pJB3tn+kT1ipySOwEFXI54TDhpH+pM5h+LRSWvBdNhkdaAgiQKBgQD/1xCLVO5h" +
            "aZmzXf/9cp/MFKS19etEKWV+U8VOnebRhYJJ0zvgUrL37E4P5UU4bOt9EwUgJVG1yz7BbWqWe9+5" +
            "8K/YmA6+c7Vyo7W2EACvl5FImE9RuNTYZi3iLyOgSK5MTRhF1cffR+XoqWR4Sw/EPfhbLZbFDPNN" +
            "YQqK18rlSwKBgQC3AFsJhLbkL4TRWy8IL7RcPZZNaKyZddyZR9Ur1BLrAPhfdMs/IiAy7m6ImASY" +
            "cZECrCsmmyXN0RoF4LdahSbrLkXul8XfT2GMHkMtkXTzYHnf66Hh/tYsPHY8m0e8iyoFuWfE/YD/" +
            "D3T8cpudhbq9SV6/h3LD6eN4CP6LvpUKjwKBgQDMAI++qnCS2IOo1RGk5VuqfeOA/KEm7uNxQhcY" +
            "wywkchMcDwW1r/vpWVI9tpHllmSIjTwPD/MBxRk7X6YYbJpPSC7PxSAsmVNcIFJq5IPHgFJm0pyd" +
            "C4cdLwzzSKddzda+HNN4DCmeT1Rym2/zw9bEoq2A9u88HUF8uB6R69Rr1QKBgGArB6xQ2evALQP3" +
            "7xdWOmne04WKZGmgznSekx+dKvPkZqGDNuvOey1Irz2I5aFWzOWipGp9TbiDEjHUjYY8Qt+ESavA" +
            "hnN7u79uh88CiXr8UA+kPEYPLW3BuEDROTmTyFmJvUaAEbH35Xpkn/J/vEqMrAXqoBzkZG1IDLxT" +
            "Qu9xAoGBAJgua27Oprd+iYQnw8Q43Bbj/jN2doZ8IiSDUrFY+vCT6cykuw4INvYoI3xeqZml4OcB" +
            "tw4MpXbVEjNiihiw/fmfK1pc8CY+ll81F/W8LN0DS1rnUJixjBfmd/NScKRPs/bY2/FQ9GJC8oKt" +
            "tBQ4Inv4nx/gGNKiDmQ0nSbkwbKt";

    private static PrivateKey rsaPrivateKey;

    private AdminSecurity() {}

    private static synchronized PrivateKey getRsaPrivateKey() throws Exception {
        if (rsaPrivateKey == null) {
            byte[] keyBytes = Base64.decode(PRIV_KEY_B64, Base64.DEFAULT);
            PKCS8EncodedKeySpec spec = new PKCS8EncodedKeySpec(keyBytes);
            KeyFactory kf = KeyFactory.getInstance("RSA");
            rsaPrivateKey = kf.generatePrivate(spec);
        }
        return rsaPrivateKey;
    }

    /**
     * Transparently decrypts encrypted packets from Realtime Database.
     * If the packet is not encrypted (e.g. legacy records), returns the input as is.
     */
    public static JSONObject decryptPacket(JSONObject packet) {
        if (packet == null) return new JSONObject();
        if (!packet.optBoolean("enc", false)) {
            if (packet.has("plain")) {
                try {
                    return new JSONObject(packet.getString("plain"));
                } catch (Throwable ignored) {}
            }
            return packet; // Unencrypted legacy packet
        }

        try {
            String kStr = packet.optString("k", "");
            String ivStr = packet.optString("iv", "");
            String pStr = packet.optString("p", "");

            if (kStr.isEmpty() || ivStr.isEmpty() || pStr.isEmpty()) {
                if (packet.has("plain")) {
                    return new JSONObject(packet.getString("plain"));
                }
                return packet;
            }

            byte[] encAesKey = Base64.decode(kStr, Base64.DEFAULT);
            byte[] iv = Base64.decode(ivStr, Base64.DEFAULT);
            byte[] cipherText = Base64.decode(pStr, Base64.DEFAULT);

            // 1. Decrypt AES key with Admin RSA Private Key
            Cipher rsaCipher = Cipher.getInstance("RSA/ECB/PKCS1Padding");
            rsaCipher.init(Cipher.DECRYPT_MODE, getRsaPrivateKey());
            byte[] aesKey = rsaCipher.doFinal(encAesKey);

            // 2. Decrypt payload with AES-256-CBC
            Cipher aesCipher = Cipher.getInstance("AES/CBC/PKCS5Padding");
            aesCipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(aesKey, "AES"), new IvParameterSpec(iv));
            byte[] plainBytes = aesCipher.doFinal(cipherText);

            String jsonStr = new String(plainBytes, StandardCharsets.UTF_8);
            return new JSONObject(jsonStr);
        } catch (Throwable t) {
            android.util.Log.e("AdminSecurity", "Decryption failed", t);
            if (packet.has("plain")) {
                try {
                    return new JSONObject(packet.getString("plain"));
                } catch (Throwable ignored) {}
            }
            return packet;
        }
    }
}
