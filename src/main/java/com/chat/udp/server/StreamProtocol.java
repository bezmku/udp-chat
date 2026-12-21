package com.chat.udp.server;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Simple wire-format helpers for UDP chat and live text streaming.
 *
 * <p>Stream text is Base64-encoded UTF-8 so newlines, pipe characters ('|'),
 * and Unicode characters always travel safely inside a single datagram.
 */
public final class StreamProtocol {
    public static final int MAX_PACKET_SIZE = 1400;
    public static final int MAX_CHAT_BYTES = 1024;
    public static final int MAX_STREAM_TEXT_BYTES = 750;
    public static final long SNAPSHOT_INTERVAL_MS = 1000;

    public static final String STREAM_REQUEST = "STREAM_REQUEST";
    public static final String STREAM_GRANTED = "STREAM_GRANTED";
    public static final String STREAM_DENIED = "STREAM_DENIED";
    public static final String STREAM_UPDATE = "STREAM_UPDATE";
    public static final String STREAM_STOP = "STREAM_STOP";
    public static final String STREAM_RELEASED = "STREAM_RELEASED";
    public static final String STREAM_STATUS = "STREAM_STATUS";

    private static final Pattern MESSAGE_HEADER =
            Pattern.compile("^\\[(\\d{2}:\\d{2}:\\d{2})]\\s+(.+)$");

    private StreamProtocol() {}

    public static String encodeText(String text) {
        String safe = truncateUtf8(text == null ? "" : text, MAX_STREAM_TEXT_BYTES);
        return Base64.getEncoder().encodeToString(safe.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Decodes a Base64 UTF-8 payload. Returns null if the input is malformed.
     */
    public static String decodeText(String base64) {
        if (base64 == null) {
            return null;
        }
        if (base64.isEmpty()) {
            return "";
        }
        try {
            byte[] decoded = Base64.getDecoder().decode(base64);
            if (decoded.length > MAX_STREAM_TEXT_BYTES + 4) {
                return null;
            }
            return new String(decoded, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /**
     * Truncates text without splitting a multi-byte UTF-8 character or surrogate pair.
     */
    public static String truncateUtf8(String text, int maxBytes) {
        if (text == null || text.isEmpty() || maxBytes <= 0) {
            return "";
        }
        int usedBytes = 0;
        int index = 0;
        while (index < text.length()) {
            int codePoint = text.codePointAt(index);
            int charBytes = utf8Length(codePoint);
            if (usedBytes + charBytes > maxBytes) {
                break;
            }
            usedBytes += charBytes;
            index += Character.charCount(codePoint);
        }
        return text.substring(0, index);
    }

    public static int utf8Bytes(String text) {
        if (text == null || text.isEmpty()) {
            return 0;
        }
        return text.getBytes(StandardCharsets.UTF_8).length;
    }

    private static int utf8Length(int codePoint) {
        if (codePoint <= 0x7F) return 1;
        if (codePoint <= 0x7FF) return 2;
        if (codePoint <= 0xFFFF) return 3;
        return 4;
    }

    public static long parsePositiveLong(String value) {
        if (value == null || value.isEmpty()) {
            return -1;
        }
        try {
            long parsed = Long.parseLong(value);
            return parsed > 0 ? parsed : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    public static long parseNonNegativeLong(String value) {
        if (value == null || value.isEmpty()) {
            return -1;
        }
        try {
            long parsed = Long.parseLong(value);
            return parsed >= 0 ? parsed : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    public static ChatMessage parseChatPacket(String payload) {
        int second = payload.indexOf('|');
        if (second < 0) {
            return ChatMessage.system(payload);
        }
        String header = payload.substring(0, second);
        String body = payload.substring(second + 1);
        Matcher match = MESSAGE_HEADER.matcher(header);
        if (!match.matches()) {
            return ChatMessage.system(header + ": " + body);
        }
        String timestamp = match.group(1);
        String sender = match.group(2);
        return ChatMessage.chat(sender, timestamp, body);
    }

    public static String formatGranted(long sessionId, String owner, long seq) {
        return STREAM_GRANTED + "|" + sessionId + "|" + owner + "|" + seq;
    }

    public static String formatDenied(String owner, String reason) {
        return STREAM_DENIED + "|" + sanitize(owner) + "|" + sanitize(reason);
    }

    public static String formatClientUpdate(long sessionId, long seq, String text) {
        return STREAM_UPDATE + "|" + sessionId + "|" + seq + "|" + encodeText(text);
    }

    public static String formatServerUpdate(long sessionId, long seq, String owner, String text) {
        return STREAM_UPDATE + "|" + sessionId + "|" + seq + "|" + owner + "|" + encodeText(text);
    }

    public static String formatStop(long sessionId) {
        return STREAM_STOP + "|" + sessionId;
    }

    public static String formatReleased(long sessionId, String owner, String reason) {
        return STREAM_RELEASED + "|" + sessionId + "|" + sanitize(owner) + "|" + sanitize(reason);
    }

    public static String formatStatus(boolean active, long sessionId, String owner,
                                      long seq, String text) {
        return STREAM_STATUS + "|" + active + "|" + sessionId + "|"
                + sanitize(owner) + "|" + seq + "|" + encodeText(text);
    }

    private static String sanitize(String value) {
        return value == null ? "" : value.replace('|', ' ').replace('\n', ' ').replace('\r', ' ');
    }
}
