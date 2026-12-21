package com.chat.udp.server;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

public class UDPClient {
    private static final int MAX_PACKET_SIZE = StreamProtocol.MAX_PACKET_SIZE;
    private final DatagramSocket socket;
    private final InetAddress serverAddress;
    private final int serverPort;
    private final String username;
    private volatile boolean connected;
    private Consumer<String> messageListener = message -> System.out.println(message);
    private Consumer<ChatMessage> chatListener = message -> {};
    private Consumer<StreamSnapshot> streamListener = snapshot -> {};

    private final Object streamLock = new Object();
    private boolean streamActive;
    private boolean owningStream;
    private long activeSessionId;
    private long highestSeenSessionId;
    private long lastStreamSeq;
    private long localStreamSeq;
    private String streamOwner = "";
    private String streamText = "";

    private final ScheduledExecutorService snapshotScheduler =
            Executors.newSingleThreadScheduledExecutor(task -> {
                Thread thread = new Thread(task, "udp-stream-snapshot");
                thread.setDaemon(true);
                return thread;
            });
    private ScheduledFuture<?> snapshotTask;

    public UDPClient(String host, int port, String username) throws IOException {
        socket = new DatagramSocket();
        socket.setSoTimeout(1000);
        serverAddress = InetAddress.getByName(host);
        serverPort = port;
        this.username = username;
    }

    public String getUsername() {
        return username;
    }

    public boolean isConnected() {
        return connected;
    }

    public void start() throws IOException {
        send("JOIN|" + username);
        connected = true;
        startNetworkingThreads();
        readConsole();
    }

    public void setMessageListener(Consumer<String> messageListener) {
        this.messageListener = messageListener == null
                ? message -> {}
                : messageListener;
    }

    public void setChatListener(Consumer<ChatMessage> chatListener) {
        this.chatListener = chatListener == null
                ? message -> {}
                : chatListener;
    }

    public void setStreamListener(Consumer<StreamSnapshot> streamListener) {
        this.streamListener = streamListener == null
                ? snapshot -> {}
                : streamListener;
    }

    public void connectForGui() throws IOException {
        send("JOIN|" + username);
        connected = true;
        startNetworkingThreads();
    }

    public boolean sendMessage(String message) {
        if (!connected || message == null || message.trim().isEmpty()) {
            return false;
        }
        if (StreamProtocol.utf8Bytes(message) > StreamProtocol.MAX_CHAT_BYTES) {
            emitError("Message exceeds " + StreamProtocol.MAX_CHAT_BYTES + " bytes");
            return false;
        }
        try {
            send("MESSAGE|" + message);
            return true;
        } catch (IOException e) {
            emitError(e.getMessage());
            return false;
        }
    }

    public boolean requestStream() {
        if (!connected) {
            return false;
        }
        try {
            send(StreamProtocol.STREAM_REQUEST);
            return true;
        } catch (IOException e) {
            emitStreamNotice("Could not request stream: " + e.getMessage());
            return false;
        }
    }

    public boolean sendStreamUpdate(String text) {
        if (!connected) {
            return false;
        }
        String safe = StreamProtocol.truncateUtf8(text == null ? "" : text,
                StreamProtocol.MAX_STREAM_TEXT_BYTES);
        long sessionId;
        long seq;
        synchronized (streamLock) {
            if (!owningStream || activeSessionId <= 0) {
                return false;
            }
            streamText = safe;
            seq = ++localStreamSeq;
            sessionId = activeSessionId;
        }
        try {
            send(StreamProtocol.formatClientUpdate(sessionId, seq, safe));
            return true;
        } catch (IOException e) {
            emitStreamNotice("Stream update failed: " + e.getMessage());
            return false;
        }
    }

    public boolean stopStream() {
        long sessionId;
        synchronized (streamLock) {
            if (!owningStream || activeSessionId <= 0) {
                return false;
            }
            sessionId = activeSessionId;
            stopSnapshotTaskLocked();
            clearStreamStateLocked();
        }
        streamListener.accept(StreamSnapshot.idle("You stopped streaming."));
        if (!connected) {
            return false;
        }
        try {
            send(StreamProtocol.formatStop(sessionId));
            return true;
        } catch (IOException e) {
            emitStreamNotice("Could not stop stream cleanly: " + e.getMessage());
            return false;
        }
    }

    public boolean isStreaming() {
        synchronized (streamLock) {
            return owningStream;
        }
    }

    public StreamSnapshot getStreamSnapshot() {
        synchronized (streamLock) {
            return snapshotLocked("");
        }
    }

    private void startNetworkingThreads() {
        Thread receiver = new Thread(this::receive, "udp-client-receiver");
        receiver.setDaemon(true);
        receiver.start();

        Thread heartbeat = new Thread(this::sendHeartbeats, "udp-client-heartbeat");
        heartbeat.setDaemon(true);
        heartbeat.start();
    }

    private void readConsole() throws IOException {
        try (BufferedReader console =
                     new BufferedReader(new InputStreamReader(System.in))) {
            String line;
            while (connected && (line = console.readLine()) != null) {
                if (line.trim().isEmpty()) {
                    continue;
                }
                if (line.equalsIgnoreCase("/quit")) {
                    break;
                }
                sendMessage(line);
            }
        } finally {
            disconnect();
        }
    }

    private void receive() {
        byte[] buffer = new byte[MAX_PACKET_SIZE];
        while (connected) {
            DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
            try {
                socket.receive(packet);
                String text = new String(packet.getData(), 0, packet.getLength(),
                        StandardCharsets.UTF_8);
                printPacket(text);
            } catch (SocketTimeoutException ignored) {
                // Continue waiting while the client is connected.
            } catch (IOException e) {
                if (connected) {
                    System.out.println("[err] Connection lost: " + e.getMessage());
                    emitError("Connection lost: " + e.getMessage());
                }
                connected = false;
                synchronized (streamLock) {
                    stopSnapshotTaskLocked();
                    clearStreamStateLocked();
                }
                streamListener.accept(StreamSnapshot.idle("Connection lost."));
            }
        }
    }

    private void printPacket(String text) {
        int first = text.indexOf('|');
        if (first < 0) {
            System.out.println(text);
            return;
        }
        String type = text.substring(0, first);
        String payload = text.substring(first + 1);
        switch (type) {
            case "SYSTEM" -> {
                chatListener.accept(ChatMessage.system(payload));
                messageListener.accept("[*] " + payload);
            }
            case "ERROR" -> {
                emitError(payload);
            }
            case "MESSAGE" -> {
                ChatMessage chat = StreamProtocol.parseChatPacket(payload);
                chatListener.accept(chat);
                int second = payload.indexOf('|');
                if (second >= 0) {
                    messageListener.accept(payload.substring(0, second) + ": "
                            + payload.substring(second + 1));
                } else {
                    messageListener.accept(payload);
                }
            }
            case StreamProtocol.STREAM_GRANTED -> handleStreamGranted(payload);
            case StreamProtocol.STREAM_DENIED -> handleStreamDenied(payload);
            case StreamProtocol.STREAM_UPDATE -> handleStreamUpdate(payload);
            case StreamProtocol.STREAM_RELEASED -> handleStreamReleased(payload);
            case StreamProtocol.STREAM_STATUS -> handleStreamStatus(payload);
            default -> messageListener.accept(text);
        }
    }

    private void handleStreamGranted(String payload) {
        String[] parts = payload.split("\\|", 3);
        if (parts.length < 3) {
            return;
        }
        long sessionId = StreamProtocol.parsePositiveLong(parts[0]);
        long seq = StreamProtocol.parseNonNegativeLong(parts[2]);
        if (sessionId < 0 || seq < 0) {
            return;
        }
        StreamSnapshot snapshot;
        synchronized (streamLock) {
            if (sessionId < highestSeenSessionId) {
                return;
            }
            streamActive = true;
            owningStream = true;
            activeSessionId = sessionId;
            highestSeenSessionId = sessionId;
            streamOwner = username;
            lastStreamSeq = seq;
            localStreamSeq = seq;
            streamText = "";
            startSnapshotTaskLocked(sessionId);
            snapshot = snapshotLocked("You are live streaming.");
        }
        streamListener.accept(snapshot);
    }

    private void handleStreamDenied(String payload) {
        String[] parts = payload.split("\\|", 2);
        String reason = parts.length == 2 ? parts[1] : "Stream request denied";
        emitStreamNotice(reason);
    }

    private void handleStreamStatus(String payload) {
        String[] parts = payload.split("\\|", 5);
        if (parts.length != 5) {
            return;
        }
        boolean active = "true".equalsIgnoreCase(parts[0]);
        long sessionId = StreamProtocol.parseNonNegativeLong(parts[1]);
        String owner = parts[2];
        long seq = StreamProtocol.parseNonNegativeLong(parts[3]);
        String decoded = StreamProtocol.decodeText(parts[4]);
        if (sessionId < 0 || seq < 0 || decoded == null) {
            return;
        }
        StreamSnapshot snapshot = null;
        synchronized (streamLock) {
            if (!active) {
                if (sessionId > 0 && sessionId < highestSeenSessionId) {
                    return;
                }
                if (sessionId > highestSeenSessionId) {
                    highestSeenSessionId = sessionId;
                }
                if (owningStream && sessionId >= activeSessionId) {
                    stopSnapshotTaskLocked();
                }
                clearStreamStateLocked();
                snapshot = snapshotLocked("No active stream.");
            } else {
                if (sessionId <= 0 || sessionId < highestSeenSessionId) {
                    return;
                }
                if (!streamActive && sessionId == highestSeenSessionId) {
                    return;
                }
                if (sessionId == activeSessionId && seq < lastStreamSeq) {
                    return;
                }
                if (owningStream && sessionId == activeSessionId) {
                    return;
                }
                stopSnapshotTaskLocked();
                streamActive = true;
                owningStream = false;
                activeSessionId = sessionId;
                highestSeenSessionId = sessionId;
                streamOwner = owner;
                lastStreamSeq = seq;
                streamText = decoded;
                snapshot = snapshotLocked(owner + " is currently streaming.");
            }
        }
        if (snapshot != null) {
            streamListener.accept(snapshot);
        }
    }

    private void handleStreamUpdate(String payload) {
        String[] parts = payload.split("\\|", 4);
        if (parts.length != 4) {
            return;
        }
        long sessionId = StreamProtocol.parsePositiveLong(parts[0]);
        long seq = StreamProtocol.parsePositiveLong(parts[1]);
        String owner = parts[2];
        String decoded = StreamProtocol.decodeText(parts[3]);
        if (sessionId < 0 || seq < 0 || decoded == null) {
            return;
        }
        StreamSnapshot snapshot = null;
        synchronized (streamLock) {
            // Drop delayed packets from any older session.
            if (sessionId < highestSeenSessionId) {
                return;
            }
            // Drop delayed packets from a session that already ended.
            if (!streamActive && sessionId == highestSeenSessionId) {
                return;
            }
            // Drop duplicate or out-of-order packets within the same session.
            if (streamActive && sessionId == activeSessionId && seq <= lastStreamSeq) {
                return;
            }
            // Keep our own local editor text untouched when server echoes our updates.
            if (owningStream && sessionId == activeSessionId) {
                lastStreamSeq = Math.max(lastStreamSeq, seq);
                return;
            }
            stopSnapshotTaskLocked();
            streamActive = true;
            owningStream = false;
            activeSessionId = sessionId;
            highestSeenSessionId = sessionId;
            streamOwner = owner;
            lastStreamSeq = seq;
            streamText = decoded;
            snapshot = snapshotLocked("");
        }
        if (snapshot != null) {
            streamListener.accept(snapshot);
        }
    }

    private void handleStreamReleased(String payload) {
        String[] parts = payload.split("\\|", 3);
        if (parts.length < 2) {
            return;
        }
        long sessionId = StreamProtocol.parsePositiveLong(parts[0]);
        String owner = parts[1];
        String reason = parts.length >= 3 ? parts[2] : "ended";
        if (sessionId < 0) {
            return;
        }
        StreamSnapshot snapshot = null;
        synchronized (streamLock) {
            if (sessionId < highestSeenSessionId) {
                return;
            }
            highestSeenSessionId = Math.max(highestSeenSessionId, sessionId);
            if (sessionId == activeSessionId || !streamActive) {
                stopSnapshotTaskLocked();
                clearStreamStateLocked();
                snapshot = snapshotLocked(owner + "'s stream ended (" + reason + ").");
            }
        }
        if (snapshot != null) {
            streamListener.accept(snapshot);
        }
    }

    private void startSnapshotTaskLocked(long sessionId) {
        stopSnapshotTaskLocked();
        snapshotTask = snapshotScheduler.scheduleAtFixedRate(() -> {
            if (!connected) {
                return;
            }
            long seq;
            String text;
            synchronized (streamLock) {
                if (!owningStream || activeSessionId != sessionId) {
                    return;
                }
                seq = ++localStreamSeq;
                text = streamText;
            }
            try {
                send(StreamProtocol.formatClientUpdate(sessionId, seq, text));
            } catch (IOException ignored) {
                // Heartbeat/receiver handles lost connections.
            }
        }, StreamProtocol.SNAPSHOT_INTERVAL_MS,
                StreamProtocol.SNAPSHOT_INTERVAL_MS, TimeUnit.MILLISECONDS);
    }

    private void stopSnapshotTaskLocked() {
        if (snapshotTask != null) {
            snapshotTask.cancel(false);
            snapshotTask = null;
        }
    }

    private void clearStreamStateLocked() {
        streamActive = false;
        owningStream = false;
        activeSessionId = 0;
        streamOwner = "";
        lastStreamSeq = 0;
        localStreamSeq = 0;
        streamText = "";
    }

    private StreamSnapshot snapshotLocked(String notice) {
        return new StreamSnapshot(streamActive, activeSessionId, streamOwner,
                lastStreamSeq, streamText, owningStream, notice == null ? "" : notice);
    }

    private void emitStreamNotice(String notice) {
        StreamSnapshot snapshot;
        synchronized (streamLock) {
            snapshot = snapshotLocked(notice);
        }
        streamListener.accept(snapshot);
    }

    private void emitError(String text) {
        chatListener.accept(ChatMessage.error(text));
        messageListener.accept("[error] " + text);
    }

    private void sendHeartbeats() {
        while (connected) {
            try {
                Thread.sleep(5000);
                if (connected) {
                    send("HEARTBEAT");
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (IOException e) {
                System.out.println("[err] Heartbeat failed: " + e.getMessage());
                emitError("Connection lost: " + e.getMessage());
                connected = false;
                synchronized (streamLock) {
                    stopSnapshotTaskLocked();
                    clearStreamStateLocked();
                }
                streamListener.accept(StreamSnapshot.idle("Connection lost."));
            }
        }
    }

    private void send(String message) throws IOException {
        byte[] data = message.getBytes(StandardCharsets.UTF_8);
        if (data.length > MAX_PACKET_SIZE) {
            throw new IOException("Message exceeds " + MAX_PACKET_SIZE + " bytes");
        }
        DatagramPacket packet =
                new DatagramPacket(data, data.length, serverAddress, serverPort);
        socket.send(packet);
    }

    public void disconnect() {
        long activeStreamToStop = -1;
        synchronized (streamLock) {
            if (owningStream && activeSessionId > 0) {
                activeStreamToStop = activeSessionId;
            }
            stopSnapshotTaskLocked();
            clearStreamStateLocked();
        }
        if (connected) {
            if (activeStreamToStop > 0) {
                try {
                    send(StreamProtocol.formatStop(activeStreamToStop));
                } catch (IOException ignored) {
                }
            }
            try {
                send("LEAVE");
            } catch (IOException ignored) {
            }
        }
        connected = false;
        snapshotScheduler.shutdownNow();
        socket.close();
    }

    public static void main(String[] args) throws IOException {
        if (args.length != 3) {
            System.out.println("Usage: UDPClient <host> <port> <username>");
            System.out.println("Example: UDPClient 127.0.0.1 5001 Alice");
            return;
        }
        String username = args[2];
        if (username.trim().isEmpty() || username.length() > 20) {
            System.out.println("Username must be 1-20 characters");
            return;
        }
        try {
            UDPClient client = new UDPClient(args[0],
                    Integer.parseInt(args[1]), username);
            client.start();
        } catch (NumberFormatException e) {
            System.out.println("Invalid port: " + args[1]);
        } catch (IOException e) {
            System.out.println("Cannot start UDP client: " + e.getMessage());
        }
    }
}
