package ee.eotv.echoes.server.room;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Locale;

final class GameRoomRestoreCode {
    static final int NORMALIZED_LENGTH = 8;

    private static final char[] ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789".toCharArray();
    private static final SecureRandom RANDOM = new SecureRandom();

    private GameRoomRestoreCode() {
    }

    static String generate() {
        StringBuilder raw = new StringBuilder(NORMALIZED_LENGTH);
        for (int i = 0; i < NORMALIZED_LENGTH; i++) {
            raw.append(ALPHABET[RANDOM.nextInt(ALPHABET.length)]);
        }
        return format(raw.toString());
    }

    static String format(String restoreCode) {
        String normalized = normalize(restoreCode);
        StringBuilder formatted = new StringBuilder(normalized.length() + (normalized.length() / 4));
        for (int i = 0; i < normalized.length(); i++) {
            if (i > 0 && i % 4 == 0) {
                formatted.append('-');
            }
            formatted.append(normalized.charAt(i));
        }
        return formatted.toString();
    }

    static String normalize(String restoreCode) {
        if (restoreCode == null) {
            return "";
        }
        StringBuilder normalized = new StringBuilder(NORMALIZED_LENGTH);
        for (int i = 0; i < restoreCode.length(); i++) {
            char ch = Character.toUpperCase(restoreCode.charAt(i));
            if (Character.isLetterOrDigit(ch)) {
                normalized.append(ch);
            }
        }
        return normalized.toString();
    }

    static String hashNormalized(String normalizedCode) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(normalizedCode.toUpperCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(hash.length * 2);
            for (byte value : hash) {
                hex.append(String.format(Locale.ROOT, "%02x", value));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is unavailable.", e);
        }
    }
}
