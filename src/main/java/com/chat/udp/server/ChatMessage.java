package com.chat.udp.server;

/**
 * Structured message delivered to the client UI so normal chat messages,
 * system notifications, and errors are never confused with one another.
 */
public record ChatMessage(Type type, String sender, String timestamp, String text) {
    public enum Type {
        CHAT,
        SYSTEM,
        ERROR
    }

    public static ChatMessage chat(String sender, String timestamp, String text) {
        return new ChatMessage(Type.CHAT, sender, timestamp, text);
    }

    public static ChatMessage system(String text) {
        return new ChatMessage(Type.SYSTEM, "", "", text);
    }

    public static ChatMessage error(String text) {
        return new ChatMessage(Type.ERROR, "", "", text);
    }
}
