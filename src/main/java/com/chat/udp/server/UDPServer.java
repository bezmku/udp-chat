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
    private static final int MAX_PACKET_SIZE = ChatProtocol.MAX_PACKET_SIZE;
    private static final long HEARTBEAT_INTERVAL_MS = 5000;
    private static final long CLIENT_TIMEOUT_MS = 15000;
    private static final DateTimeFormatter TIME =
            DateTimeFormatter.ofPattern("HH:mm:ss");

    private final UDPClientRegistry registry = new UDPClientRegistry();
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
        registry.remove(address, port);
        registry.register(username, address, port);
        broadcast("SYSTEM|" + username + " joined");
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
        if (ChatProtocol.utf8Bytes(message) > ChatProtocol.MAX_CHAT_BYTES) {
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
        UDPClientRegistry.Client client = registry.remove(address, port);
        if (client != null) {
            broadcast("SYSTEM|" + client.getUsername() + " left");
            System.out.println("[left] " + client.getUsername()
                    + " | clients: " + registry.size());
            eventListener.accept(client.getUsername() + " left");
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
                System.out.println("[timeout] " + client.getUsername()
                        + " | clients: " + registry.size());
                broadcast("SYSTEM|" + client.getUsername() + " timed out");
                eventListener.accept(client.getUsername() + " timed out");
            }
        }
    }

    public void shutdown() {
        running = false;
        socket.close();
    }

    public void setEventListener(Consumer<String> eventListener) {
        this.eventListener = eventListener == null ? message -> {} : eventListener;
    }

    public UDPClientRegistry getRegistry() {
        return registry;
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
