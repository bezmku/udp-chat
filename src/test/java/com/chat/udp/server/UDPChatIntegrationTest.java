package com.chat.udp.server;

import org.junit.jupiter.api.Test;

import java.net.DatagramSocket;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UDPChatIntegrationTest {
    @Test
    void registersClientsBroadcastsDatagramsAndRemovesLeavers() throws Exception {
        int port = findAvailablePort();
        UDPServer server = new UDPServer(port);
        CountDownLatch serverStarted = new CountDownLatch(1);
        CountDownLatch broadcastReceived = new CountDownLatch(2);
        server.setEventListener(event -> {
            if (event.startsWith("UDP server started")) serverStarted.countDown();
        });
        Thread serverThread = new Thread(server::start, "udp-integration-server");
        serverThread.setDaemon(true);
        serverThread.start();

        UDPClient alice = null;
        UDPClient bob = null;
        try {
            assertTrue(serverStarted.await(3, TimeUnit.SECONDS), "server did not start");
            alice = new UDPClient("127.0.0.1", port, "Alice");
            bob = new UDPClient("127.0.0.1", port, "Bob");
            AtomicInteger deliveryCount = new AtomicInteger();
            alice.setMessageListener(message -> countBroadcast(message, deliveryCount, broadcastReceived));
            bob.setMessageListener(message -> countBroadcast(message, deliveryCount, broadcastReceived));
            alice.connectForGui();
            bob.connectForGui();

            assertTrue(awaitRegistrySize(server, 2), "both clients should register");
            assertTrue(alice.sendMessage("integration broadcast"), "send should succeed");
            assertTrue(broadcastReceived.await(3, TimeUnit.SECONDS),
                    "both clients should receive the broadcast");
            assertEquals(2, deliveryCount.get());

            alice.disconnect();
            bob.disconnect();
            assertTrue(awaitRegistrySize(server, 0), "disconnected clients should be removed");
        } finally {
            if (alice != null) alice.disconnect();
            if (bob != null) bob.disconnect();
            server.shutdown();
            serverThread.join(1500);
        }
    }

    private static void countBroadcast(String message, AtomicInteger deliveryCount,
                                       CountDownLatch received) {
        if (message.contains("Alice: integration broadcast")) {
            deliveryCount.incrementAndGet();
            received.countDown();
        }
    }

    private static boolean awaitRegistrySize(UDPServer server, int expectedSize)
            throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        while (System.nanoTime() < deadline) {
            if (server.getRegistry().size() == expectedSize) return true;
            Thread.sleep(20);
        }
        return server.getRegistry().size() == expectedSize;
    }

    private static int findAvailablePort() throws Exception {
        try (DatagramSocket socket = new DatagramSocket(0)) {
            return socket.getLocalPort();
        }
    }
}