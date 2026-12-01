package com.kmxs.reader.log;

import android.util.Base64;

/**
 * Created by pugq on 9/26/26.
 * <p>
 * One line: HH:mm:ss.SSS [tag] payload.
 * Returns "[tag] payload". Lines without a [tag] are left unchanged by the caller.
 */

public final class GhostLogParser {

    private GhostLogParser() {
    }

    public static String convert(String line) {
        if (line == null || !isHead(line)) {
            return null;
        }
        return bodyOf(line);
    }

    private static boolean isHead(String line) {
        return line.length() > 12 && line.charAt(12) == ' ' && isTime(line);
    }

    /**
     * "[tag] payload", or null when the tag is not wrapped in [].
     */
    private static String bodyOf(String line) {
        if (line.length() < 15 || line.charAt(13) != '[') {
            return null;
        }
        int tagEnd = line.indexOf(']', 14);
        if (tagEnd < 0 || tagEnd + 1 >= line.length() || line.charAt(tagEnd + 1) != ' ') {
            return null;
        }
        return line.substring(13);
    }

    private static boolean isTime(String line) {
        return line.length() >= 12
                && digits(line, 0, 2) && line.charAt(2) == ':'
                && digits(line, 3, 5) && line.charAt(5) == ':'
                && digits(line, 6, 8) && line.charAt(8) == '.'
                && digits(line, 9, 12);
    }

    private static boolean digits(String s, int from, int to) {
        for (int i = from; i < to; i++) {
            char c = s.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return true;
    }


    public static String hexToBase64(String hex) {
        String cleanHex = hex.replaceAll("\\s", "")
                .replaceFirst("(?i)^0x", "");

        if (cleanHex.length() % 2 != 0) {
            throw new IllegalArgumentException("Hex 字符串长度必须是偶数");
        }

        byte[] bytes = new byte[cleanHex.length() / 2];
        for (int i = 0; i < bytes.length; i++) {
            int index = i * 2;
            bytes[i] = (byte) Integer.parseInt(cleanHex.substring(index, index + 2), 16);
        }

        return Base64.encodeToString(bytes, Base64.NO_WRAP);
    }
}
