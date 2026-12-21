package com.chat.udp.server;

import java.net.InetAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class UDPClientRegistry {
    public static final class Client {
        private final String username;
        private final InetAddress address;
        private final int port;
        private volatile long lastHeartbeat;

        Client(String username, InetAddress address, int port) {
            this.username = username;
            this.address = address;
            this.port = port;
            this.lastHeartbeat = System.currentTimeMillis();
        }

        public String getUsername() {
            return username;
        }

        public InetAddress getAddress() {
            return address;
        }

        public int getPort() {
            return port;
        }

        public long getLastHeartbeat() {
            return lastHeartbeat;
        }

        void heartbeat() {
            lastHeartbeat = System.currentTimeMillis();
        }
    }

    private final Map<String, Client> clients = new ConcurrentHashMap<>();

    private String key(InetAddress address, int port) {
        return address.getHostAddress() + ":" + port;
    }

    public Client register(String username, InetAddress address, int port) {
        Client client = new Client(username, address, port);
        clients.put(key(address, port), client);
        return client;
    }

    public Client get(InetAddress address, int port) {
        return clients.get(key(address, port));
    }

    public Client heartbeat(InetAddress address, int port) {
        Client client = get(address, port);
        if (client != null) {
            client.heartbeat();
        }
        return client;
    }

    public Client remove(InetAddress address, int port) {
        return clients.remove(key(address, port));
    }

    public List<Client> snapshot() {
        return new ArrayList<>(clients.values());
    }

    public int size() {
        return clients.size();
    }

    public List<Client> removeInactive(long timeoutMillis) {
        long now = System.currentTimeMillis();
        List<Client> removed = new ArrayList<>();
        for (Map.Entry<String, Client> entry : clients.entrySet()) {
            if (now - entry.getValue().getLastHeartbeat() > timeoutMillis
                    && clients.remove(entry.getKey(), entry.getValue())) {
                removed.add(entry.getValue());
            }
        }
        return removed;
    }
}
