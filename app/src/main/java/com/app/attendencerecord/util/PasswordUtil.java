package com.app.attendencerecord.util;
import android.util.Base64;
import java.security.SecureRandom;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

public class PasswordUtil {
    private static final int ITER = 10000, KEY_LEN = 256;

    public static String hash(String password) {
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        return Base64.encodeToString(salt, Base64.NO_WRAP) + ":" +
                Base64.encodeToString(pbkdf2(password, salt), Base64.NO_WRAP);
    }

    public static boolean verify(String password, String stored) {
        String[] p = stored.split(":");
        if (p.length != 2) return false;
        byte[] salt = Base64.decode(p[0], Base64.NO_WRAP);
        byte[] expected = Base64.decode(p[1], Base64.NO_WRAP);
        return java.security.MessageDigest.isEqual(expected, pbkdf2(password, salt));
    }

    private static byte[] pbkdf2(String password, byte[] salt) {
        try {
            PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, ITER, KEY_LEN);
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(spec).getEncoded();
        } catch (Exception e) { throw new RuntimeException(e); }
    }
}
