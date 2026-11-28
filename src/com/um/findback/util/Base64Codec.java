package com.um.findback.util;

/**
 * Pure-Java RFC 4648 Base64 encoder and decoder implemented from scratch
 * using plain primitive arrays and bit manipulation only.
 */
public final class Base64Codec {

    private static final char[] ENCODE_TABLE =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/".toCharArray();

    private static final int[] DECODE_TABLE = new int[128];

    static {
        for (int i = 0; i < DECODE_TABLE.length; i++) {
            DECODE_TABLE[i] = -1;
        }
        for (int i = 0; i < ENCODE_TABLE.length; i++) {
            DECODE_TABLE[ENCODE_TABLE[i]] = i;
        }
        // Also tolerate URL-safe alphabet characters on decode
        DECODE_TABLE['-'] = 62;
        DECODE_TABLE['_'] = 63;
    }

    private Base64Codec() {
        // Static utility class; do not instantiate.
    }

    /**
     * Strips an optional {@code data:image/...;base64,} (or generic {@code data:...;base64,})
     * URI prefix from a Base64 payload string.
     *
     * @param input raw Base64 or data-URI string
     * @return raw Base64 content without any data-URI header, or {@code ""} if input is null
     */
    public static String stripDataUriPrefix(String input) {
        if (input == null) {
            return "";
        }
        String trimmed = input.trim();
        if (trimmed.length() >= 5 && trimmed.substring(0, 5).equalsIgnoreCase("data:")) {
            int commaIndex = trimmed.indexOf(',');
            if (commaIndex != -1) {
                return trimmed.substring(commaIndex + 1).trim();
            }
        }
        return trimmed;
    }

    /**
     * Encodes raw bytes into a standard RFC 4648 Base64 string with {@code '='} padding.
     *
     * @param data raw byte array to encode
     * @return Base64-encoded string (empty string if {@code data} is null or empty)
     */
    public static String encode(byte[] data) {
        if (data == null || data.length == 0) {
            return "";
        }
        int len = data.length;
        int outLen = ((len + 2) / 3) * 4;
        StringBuilder sb = new StringBuilder(outLen);

        int i = 0;
        while (i < len) {
            int b0 = data[i++] & 0xFF;
            boolean hasB1 = i < len;
            int b1 = hasB1 ? (data[i++] & 0xFF) : 0;
            boolean hasB2 = i < len;
            int b2 = hasB2 ? (data[i++] & 0xFF) : 0;

            int triple = (b0 << 16) | (b1 << 8) | b2;

            sb.append(ENCODE_TABLE[(triple >>> 18) & 0x3F]);
            sb.append(ENCODE_TABLE[(triple >>> 12) & 0x3F]);
            sb.append(hasB1 ? ENCODE_TABLE[(triple >>> 6) & 0x3F] : '=');
            sb.append(hasB2 ? ENCODE_TABLE[triple & 0x3F] : '=');
        }
        return sb.toString();
    }

    /**
     * Decodes a Base64 string into raw bytes, automatically stripping any
     * {@code data:...;base64,} data-URI prefix and ignoring ASCII whitespace.
     *
     * @param base64 Base64 string or data URI
     * @return decoded byte array (empty array if input is null or blank)
     * @throws IllegalArgumentException if the input contains invalid Base64 characters or length
     */
    public static byte[] decode(String base64) {
        if (base64 == null) {
            return new byte[0];
        }
        String payload = stripDataUriPrefix(base64);
        if (payload.isEmpty()) {
            return new byte[0];
        }

        // Pass 1: filter whitespace and collect valid Base64 sextet values (stop at padding)
        int[] sextets = new int[payload.length()];
        int validCount = 0;
        boolean paddingStarted = false;

        for (int i = 0; i < payload.length(); i++) {
            char ch = payload.charAt(i);
            if (ch == ' ' || ch == '\t' || ch == '\r' || ch == '\n') {
                continue;
            }
            if (ch == '=') {
                paddingStarted = true;
                continue;
            }
            if (paddingStarted) {
                throw new IllegalArgumentException("Unexpected Base64 character after '=' padding: '" + ch + "'.");
            }
            if (ch >= DECODE_TABLE.length || DECODE_TABLE[ch] == -1) {
                throw new IllegalArgumentException("Invalid Base64 character: '" + ch + "'.");
            }
            sextets[validCount++] = DECODE_TABLE[ch];
        }

        if (validCount == 0) {
            return new byte[0];
        }
        int remainder = validCount % 4;
        if (remainder == 1) {
            throw new IllegalArgumentException("Invalid Base64 payload length (" + validCount + " characters).");
        }

        int fullGroups = validCount / 4;
        int extraBytes = (remainder == 2) ? 1 : (remainder == 3) ? 2 : 0;
        byte[] output = new byte[fullGroups * 3 + extraBytes];

        int inIdx = 0;
        int outIdx = 0;

        for (int g = 0; g < fullGroups; g++) {
            int triple = (sextets[inIdx] << 18)
                    | (sextets[inIdx + 1] << 12)
                    | (sextets[inIdx + 2] << 6)
                    | sextets[inIdx + 3];
            inIdx += 4;

            output[outIdx++] = (byte) ((triple >>> 16) & 0xFF);
            output[outIdx++] = (byte) ((triple >>> 8) & 0xFF);
            output[outIdx++] = (byte) (triple & 0xFF);
        }

        if (remainder == 2) {
            int value = (sextets[inIdx] << 6) | sextets[inIdx + 1];
            output[outIdx] = (byte) ((value >>> 4) & 0xFF);
        } else if (remainder == 3) {
            int value = (sextets[inIdx] << 12) | (sextets[inIdx + 1] << 6) | sextets[inIdx + 2];
            output[outIdx++] = (byte) ((value >>> 10) & 0xFF);
            output[outIdx] = (byte) ((value >>> 2) & 0xFF);
        }

        return output;
    }
}
