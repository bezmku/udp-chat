package com.chat.udp.server;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.function.Consumer;

public class UDPServer {
    public static final int PORT = 5001;
    private static final int MAX_PACKET_SIZE = StreamProtocol.MAX_PACKET_SIZE;
    private static final long HEARTBEAT_INTERVAL_MS = 5000;
    private static final long CLIENT_TIMEOUT_MS = 15000;
    private static final DateTimeFormatter TIME =
            DateTimeFormatter.ofPattern("HH:mm:ss");

    private final UDPClientRegistry registry = new UDPClientRegistry();
    private final StreamState streamState = new StreamState();
    private final DatagramSocket socket;
    private volatile boolean running;
    private Consumer<String> eventListener = message -> {};

    public UDPServer(int port) throws IOException {
        socket = new DatagramSocket(port);
        socket.setSoTimeout(1000);
    }

    public void start() {
        running = true;
        System.out.println("UDP server listening on port " + socket.getLocalPort());
        eventListener.accept("UDP server started on port " + socket.getLocalPort());

        Thread heartbeat = new Thread(this::watchInactiveClients, "udp-heartbeat-cleanup");
        heartbeat.setDaemon(true);
        heartbeat.start();

        byte[] buffer = new byte[MAX_PACKET_SIZE];
        while (running) {
            DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
            try {
                socket.receive(packet);
                process(packet);
            } catch (SocketTimeoutException ignored) {
                // Allows the loop to observe shutdown.
            } catch (IOException e) {
                if (running) {
                    System.out.println("[err] receive failed: " + e.getMessage());
                }
            }
        }
        socket.close();
        System.out.println("UDP server stopped");
    }

    private void process(DatagramPacket packet) {
        InetAddress address = packet.getAddress();
        int port = packet.getPort();
        String text;
        try {
            text = new String(packet.getData(), 0, packet.getLength(),
                    StandardCharsets.UTF_8).trim();
        } catch (RuntimeException e) {
            return;
        }
        if (text.isEmpty() || text.length() > MAX_PACKET_SIZE) {
            return;
        }

        int separator = text.indexOf('|');
        String type = separator >= 0 ? text.substring(0, separator) : text;
        String payload = separator >= 0 ? text.substring(separator + 1) : "";

        switch (type) {
            case "JOIN" -> handleJoin(address, port, payload);
            case "MESSAGE" -> handleMessage(address, port, payload);
            case "HEARTBEAT" -> handleHeartbeat(address, port);
            case "LEAVE" -> handleLeave(address, port);
            case StreamProtocol.STREAM_REQUEST -> handleStreamRequest(address, port);
            case StreamProtocol.STREAM_UPDATE -> handleStreamUpdate(address, port, payload);
            case StreamProtocol.STREAM_STOP -> handleStreamStop(address, port, payload);
            default -> System.out.println("[reject] unknown packet from "
                    + address.getHostAddress() + ":" + port);
        }
    }

    private void handleJoin(InetAddress address, int port, String username) {
        username = username.trim();
        if (username.isEmpty() || username.length() > 20
                || username.indexOf('|') >= 0
                || username.chars().anyMatch(Character::isISOControl)) {
            send(address, port, "ERROR|Invalid username");
            return;
        }
        UDPClientRegistry.Client old = registry.get(address, port);
        if (old != null) {
            releaseStreamIfOwner(address, port, "rejoined");
            registry.remove(address, port);
        }
        registry.register(username, address, port);
        broadcast("SYSTEM|" + username + " joined");
        StreamState.StatusSnapshot status = streamState.snapshot();
        send(address, port, StreamProtocol.formatStatus(
                status.active(), status.sessionId(), status.owner(),
                status.seq(), status.text()));
        System.out.println("[join] " + username + " " + address.getHostAddress()
                + ":" + port + " | clients: " + registry.size());
        eventListener.accept(username + " joined");
    }

    private void handleMessage(InetAddress address, int port, String message) {
        UDPClientRegistry.Client client = registry.get(address, port);
        if (client == null) {
            send(address, port, "ERROR|Join first");
            return;
        }
        message = message.trim();
        if (message.isEmpty()) {
            return;
        }
        if (StreamProtocol.utf8Bytes(message) > StreamProtocol.MAX_CHAT_BYTES) {
            send(address, port, "ERROR|Message too long");
            return;
        }
        String formatted = "MESSAGE|[" + LocalTime.now().format(TIME) + "] "
                + client.getUsername() + "|" + message;
        broadcast(formatted);
        System.out.println("[msg] " + formatted);
        eventListener.accept(formatted);
    }

    private void handleHeartbeat(InetAddress address, int port) {
        UDPClientRegistry.Client client = registry.heartbeat(address, port);
        if (client == null) {
            send(address, port, "ERROR|Join first");
        }
    }

    private void handleLeave(InetAddress address, int port) {
        releaseStreamIfOwner(address, port, "left");
        UDPClientRegistry.Client client = registry.remove(address, port);
        if (client != null) {
            broadcast("SYSTEM|" + client.getUsername() + " left");
            System.out.println("[left] " + client.getUsername()
                    + " | clients: " + registry.size());
            eventListener.accept(client.getUsername() + " left");
        }
    }

    private void handleStreamRequest(InetAddress address, int port) {
        UDPClientRegistry.Client client = registry.heartbeat(address, port);
        if (client == null) {
            send(address, port, "ERROR|Join first");
            return;
        }
        long sessionId = streamState.tryAcquire(client);
        if (sessionId > 0) {
            send(address, port, StreamProtocol.formatGranted(sessionId, client.getUsername(), 0));
            broadcast(StreamProtocol.formatStatus(true, sessionId, client.getUsername(), 0, ""));
            System.out.println("[stream-start] " + client.getUsername()
                    + " (session " + sessionId + ")");
            eventListener.accept(client.getUsername() + " started live streaming (session "
                    + sessionId + ")");
        } else {
            StreamState.StatusSnapshot status = streamState.snapshot();
            String owner = status.owner();
            send(address, port, StreamProtocol.formatDenied(
                    owner, "Stream already owned by " + owner));
        }
    }

    private void handleStreamUpdate(InetAddress address, int port, String payload) {
        UDPClientRegistry.Client client = registry.get(address, port);
        if (client == null) {
            send(address, port, "ERROR|Join first");
            return;
        }
        String[] parts = payload.split("\\|", 3);
        if (parts.length != 3) {
            return;
        }
        long sessionId = StreamProtocol.parsePositiveLong(parts[0]);
        long seq = StreamProtocol.parsePositiveLong(parts[1]);
        String decoded = StreamProtocol.decodeText(parts[2]);
        if (sessionId < 0 || seq < 0 || decoded == null) {
            return;
        }
        if (streamState.applyUpdate(client, sessionId, seq, decoded)) {
            registry.heartbeat(address, port);
            broadcast(StreamProtocol.formatServerUpdate(
                    sessionId, seq, client.getUsername(), decoded));
        } else {
            StreamState.StatusSnapshot status = streamState.snapshot();
            if (status.active() && !streamState.isOwner(client)) {
                send(address, port, StreamProtocol.formatDenied(
                        status.owner(), "You do not own the active stream"));
            }
        }
    }

    private void handleStreamStop(InetAddress address, int port, String payload) {
        UDPClientRegistry.Client client = registry.get(address, port);
        if (client == null) {
            send(address, port, "ERROR|Join first");
            return;
        }
        long sessionId = StreamProtocol.parsePositiveLong(payload);
        if (sessionId < 0) {
            return;
        }
        StreamState.ReleaseResult released = streamState.releaseByOwner(client, sessionId);
        if (released != null) {
            broadcast(StreamProtocol.formatReleased(released.sessionId(), released.owner(), "stopped"));
            System.out.println("[stream-stop] " + released.owner()
                    + " (session " + released.sessionId() + ")");
            eventListener.accept(released.owner() + " stopped live streaming");
        } else {
            StreamState.StatusSnapshot status = streamState.snapshot();
            if (status.active() && !streamState.isOwner(client)) {
                send(address, port, StreamProtocol.formatDenied(
                        status.owner(), "Only " + status.owner() + " can stop the stream"));
            }
        }
    }

    private void releaseStreamIfOwner(InetAddress address, int port, String reason) {
        StreamState.ReleaseResult released = streamState.releaseIfOwner(address, port);
        if (released != null) {
            broadcast(StreamProtocol.formatReleased(released.sessionId(), released.owner(), reason));
            System.out.println("[stream-release] " + released.owner()
                    + " (" + reason + ", session " + released.sessionId() + ")");
            eventListener.accept(released.owner() + "'s live stream ended (" + reason + ")");
        }
    }

    private void broadcast(String message) {
        for (UDPClientRegistry.Client client : registry.snapshot()) {
            send(client.getAddress(), client.getPort(), message);
        }
    }

    private void send(InetAddress address, int port, String message) {
        byte[] data = message.getBytes(StandardCharsets.UTF_8);
        if (data.length > MAX_PACKET_SIZE) {
            return;
        }
        DatagramPacket packet = new DatagramPacket(data, data.length, address, port);
        try {
            socket.send(packet);
        } catch (IOException e) {
            if (running) {
                System.out.println("[err] send failed to " + address.getHostAddress()
                        + ":" + port);
            }
        }
    }

    private void watchInactiveClients() {
        while (running) {
            try {
                Thread.sleep(HEARTBEAT_INTERVAL_MS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            for (UDPClientRegistry.Client client :
                    registry.removeInactive(CLIENT_TIMEOUT_MS)) {
                releaseStreamIfOwner(client.getAddress(), client.getPort(), "timed out");
                System.out.println("[timeout] " + client.getUsername()
                        + " | clients: " + registry.size());
                broadcast("SYSTEM|" + client.getUsername() + " timed out");
                eventListener.accept(client.getUsername() + " timed out");
            }
        }
    }

    public void shutdown() {
        StreamState.ReleaseResult released = streamState.forceRelease();
        if (released != null && !socket.isClosed()) {
            broadcast(StreamProtocol.formatReleased(
                    released.sessionId(), released.owner(), "server stopped"));
        }
        running = false;
        socket.close();
    }

    public void setEventListener(Consumer<String> eventListener) {
        this.eventListener = eventListener == null ? message -> {} : eventListener;
    }

    public UDPClientRegistry getRegistry() {
        return registry;
    }

    public StreamState.StatusSnapshot getStreamStatus() {
        return streamState.snapshot();
    }

    public boolean isRunning() {
        return running;
    }

    public static void main(String[] args) throws IOException {
        UDPServer server = new UDPServer(PORT);
        Runtime.getRuntime().addShutdownHook(new Thread(server::shutdown));
        server.start();
    }
}
