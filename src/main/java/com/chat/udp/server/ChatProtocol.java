package com.chat.udp.server;

import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class ChatProtocol {
    public static final int MAX_PACKET_SIZE = 1400;
    public static final int MAX_CHAT_BYTES = 1024;

    private static final Pattern MESSAGE_HEADER =
            Pattern.compile("^\\[(\\d{2}:\\d{2}:\\d{2})]\\s+(.+)$");

    private ChatProtocol() {}

    public static int utf8Bytes(String text) {
        return text == null ? 0 : text.getBytes(StandardCharsets.UTF_8).length;
    }

    public static ChatMessage parseChatPacket(String payload) {
        int separator = payload.indexOf('|');
        if (separator < 0) {
            return ChatMessage.system(payload);
        }
        String header = payload.substring(0, separator);
        String body = payload.substring(separator + 1);
        Matcher match = MESSAGE_HEADER.matcher(header);
        if (!match.matches()) {
            return ChatMessage.system(header + ": " + body);
        }
        return ChatMessage.chat(match.group(2), match.group(1), body);
    }
}