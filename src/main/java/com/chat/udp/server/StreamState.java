package com.chat.udp.server;

import java.net.InetAddress;

/**
 * Thread-safe server-side owner tracker for the single active live stream.
 *
 * <p>Ownership is bound to the client's address and port (not just username),
 * and every new stream gets a monotonically increasing session ID so delayed
 * packets from an old session can never overwrite a newer session.
 */
public final class StreamState {
    public record StatusSnapshot(boolean active, long sessionId, String owner,
                                 long seq, String text) {}

    public record ReleaseResult(long sessionId, String owner) {}

    private long nextSessionId = 1;
    private boolean active;
    private long sessionId;
    private String ownerUsername = "";
    private InetAddress ownerAddress;
    private int ownerPort;
    private long lastSeq;
    private String currentText = "";

    public synchronized long tryAcquire(UDPClientRegistry.Client client) {
        if (active) {
            return -1;
        }
        active = true;
        sessionId = nextSessionId++;
        ownerUsername = client.getUsername();
        ownerAddress = client.getAddress();
        ownerPort = client.getPort();
        lastSeq = 0;
        currentText = "";
        return sessionId;
    }

    public synchronized boolean applyUpdate(UDPClientRegistry.Client client,
                                            long packetSessionId, long seq, String text) {
        if (!isOwner(client) || packetSessionId != sessionId) {
            return false;
        }
        if (seq <= lastSeq) {
            return false;
        }
        lastSeq = seq;
        currentText = text;
        return true;
    }

    public synchronized ReleaseResult releaseByOwner(UDPClientRegistry.Client client,
                                                     long packetSessionId) {
        if (!isOwner(client) || packetSessionId != sessionId) {
            return null;
        }
        return clear();
    }

    public synchronized ReleaseResult releaseIfOwner(InetAddress address, int port) {
        if (!active || !sameEndpoint(address, port)) {
            return null;
        }
        return clear();
    }

    public synchronized ReleaseResult forceRelease() {
        if (!active) {
            return null;
        }
        return clear();
    }

    public synchronized boolean isOwner(UDPClientRegistry.Client client) {
        return active && client != null
                && sameEndpoint(client.getAddress(), client.getPort());
    }

    public synchronized StatusSnapshot snapshot() {
        return new StatusSnapshot(active, sessionId, ownerUsername, lastSeq, currentText);
    }

    private boolean sameEndpoint(InetAddress address, int port) {
        return ownerAddress != null && ownerPort == port
                && ownerAddress.getHostAddress().equals(address.getHostAddress());
    }

    private ReleaseResult clear() {
        ReleaseResult result = new ReleaseResult(sessionId, ownerUsername);
        active = false;
        sessionId = 0;
        ownerUsername = "";
        ownerAddress = null;
        ownerPort = 0;
        lastSeq = 0;
        currentText = "";
        return result;
    }
}
