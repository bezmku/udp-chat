package com.chat.udp.server;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;

public class UDPClient {
    private static final int MAX_PACKET_SIZE = ChatProtocol.MAX_PACKET_SIZE;
    private final DatagramSocket socket;
    private final InetAddress serverAddress;
    private final int serverPort;
    private final String username;
    private volatile boolean connected;
    private Consumer<String> messageListener = message -> System.out.println(message);
    private Consumer<ChatMessage> chatListener = message -> {};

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
        connectForGui();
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

    public void connectForGui() throws IOException {
        send("JOIN|" + username);
        connected = true;
        startNetworkingThreads();
    }

    public boolean sendMessage(String message) {
        if (!connected || message == null || message.trim().isEmpty()) {
            return false;
        }
        if (ChatProtocol.utf8Bytes(message) > ChatProtocol.MAX_CHAT_BYTES) {
            emitError("Message exceeds " + ChatProtocol.MAX_CHAT_BYTES + " bytes");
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
                ChatMessage chat = ChatProtocol.parseChatPacket(payload);
                chatListener.accept(chat);
                int second = payload.indexOf('|');
                if (second >= 0) {
                    messageListener.accept(payload.substring(0, second) + ": "
                            + payload.substring(second + 1));
                } else {
                    messageListener.accept(payload);
                }
            }
            default -> messageListener.accept(text);
        }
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
        if (connected) {
            try {
                send("LEAVE");
            } catch (IOException ignored) {
            }
        }
        connected = false;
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