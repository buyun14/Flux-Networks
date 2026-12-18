package sonar.fluxnetworks;

import java.security.*;
import java.util.HexFormat;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

public final class Password {
    private static final SecureRandom RANDOM = new SecureRandom();
    private Password() {}

    public static String encode(String password) {
        byte[] salt = new byte[16];
        RANDOM.nextBytes(salt);
        return HexFormat.of().formatHex(salt) + ":" + HexFormat.of().formatHex(derive(password, salt));
    }

    public static boolean matches(String password, String encoded) {
        if (password.isBlank() || encoded.length() != 97) return false;
        var hex = HexFormat.of();
        return MessageDigest.isEqual(hex.parseHex(encoded.substring(33)),
                derive(password, hex.parseHex(encoded.substring(0, 32))));
    }

    private static byte[] derive(String password, byte[] salt) {
        var key = new PBEKeySpec(password.toCharArray(), salt, 210000, 256);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(key).getEncoded();
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException(ex);
        } finally {
            key.clearPassword();
        }
    }
}
