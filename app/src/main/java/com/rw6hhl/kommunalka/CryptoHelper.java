package com.rw6hhl.kommunalka;

import android.content.Context;
import android.provider.Settings;
import android.util.Base64;

import java.nio.charset.Charset;
import java.security.MessageDigest;
import java.security.SecureRandom;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/** Шифрование паролей на устройстве: AES/CBC с ключом от Android ID. */
public final class CryptoHelper {
    private static final String CHARSET = "UTF-8";
    private static final String TRANSFORMATION = "AES/CBC/PKCS5Padding";

    private CryptoHelper() {
    }

    private static byte[] keyBytes(Context context) {
        String androidId = "unknown";
        try {
            androidId = Settings.Secure.getString(context.getContentResolver(), Settings.Secure.ANDROID_ID);
            if (androidId == null) androidId = "unknown";
        } catch (Exception ignored) {
        }
        String material = androidId + "|" + context.getPackageName() + "|KommunalkaPasswordKey|v1";
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return digest.digest(material.getBytes(Charset.forName(CHARSET)));
        } catch (Exception e) {
            return material.getBytes(Charset.forName(CHARSET));
        }
    }

    public static String encrypt(Context context, String plain) {
        if (plain == null || plain.length() == 0) return "";
        try {
            byte[] key = keyBytes(context);
            byte[] iv = new byte[16];
            new SecureRandom().nextBytes(iv);
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new IvParameterSpec(iv));
            byte[] encrypted = cipher.doFinal(plain.getBytes(Charset.forName(CHARSET)));
            byte[] result = new byte[iv.length + encrypted.length];
            System.arraycopy(iv, 0, result, 0, iv.length);
            System.arraycopy(encrypted, 0, result, iv.length, encrypted.length);
            return Base64.encodeToString(result, Base64.NO_WRAP);
        } catch (Exception e) {
            return "";
        }
    }

    public static String decrypt(Context context, String encoded) {
        if (encoded == null || encoded.length() == 0) return "";
        try {
            byte[] data = Base64.decode(encoded, Base64.NO_WRAP);
            if (data.length < 17) return "";
            byte[] iv = new byte[16];
            byte[] encrypted = new byte[data.length - 16];
            System.arraycopy(data, 0, iv, 0, 16);
            System.arraycopy(data, 16, encrypted, 0, encrypted.length);
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(keyBytes(context), "AES"), new IvParameterSpec(iv));
            return new String(cipher.doFinal(encrypted), Charset.forName(CHARSET));
        } catch (Exception e) {
            return "";
        }
    }
}
