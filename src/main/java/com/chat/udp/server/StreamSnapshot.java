package com.chat.udp.server;

/**
 * Read-only view of the current live stream state delivered to the client UI.
 */
public record StreamSnapshot(
        boolean active,
        long sessionId,
        String owner,
        long seq,
        String text,
        boolean ownedByMe,
        String notice
) {
    public static StreamSnapshot idle(String notice) {
        return new StreamSnapshot(false, 0, "", 0, "", false, notice == null ? "" : notice);
    }
}
