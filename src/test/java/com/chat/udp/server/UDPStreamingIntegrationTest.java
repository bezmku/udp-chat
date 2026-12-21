package com.chat.udp.server;

import org.junit.jupiter.api.Test;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UDPStreamingIntegrationTest {
    @Test
    void streamsLiveEditsEnforcesSingleOwnerKeepsChatWorkingAndIgnoresStalePackets() throws Exception {
        int port = findAvailablePort();
        UDPServer server = new UDPServer(port);
        CountDownLatch serverStarted = new CountDownLatch(1);
        server.setEventListener(event -> {
            if (event.startsWith("UDP server started")) {
                serverStarted.countDown();
            }
        });
        Thread serverThread = new Thread(server::start, "udp-stream-test-server");
        serverThread.setDaemon(true);
        serverThread.start();

        UDPClient alice = null;
        UDPClient bob = null;
        UDPClient carol = null;
        UDPClient lateJoiner = null;
        try {
            assertTrue(serverStarted.await(3, TimeUnit.SECONDS), "server did not start");

            alice = new UDPClient("127.0.0.1", port, "Alice");
            bob = new UDPClient("127.0.0.1", port, "Bob");
            carol = new UDPClient("127.0.0.1", port, "Carol");

            AtomicReference<StreamSnapshot> bobDeniedNotice = new AtomicReference<>();
            CopyOnWriteArrayList<ChatMessage> aliceChats = new CopyOnWriteArrayList<>();
            CopyOnWriteArrayList<ChatMessage> bobChats = new CopyOnWriteArrayList<>();
            CopyOnWriteArrayList<ChatMessage> carolChats = new CopyOnWriteArrayList<>();

            alice.setMessageListener(null);
            bob.setMessageListener(null);
            carol.setMessageListener(null);

            alice.setChatListener(aliceChats::add);
            bob.setChatListener(bobChats::add);
            carol.setChatListener(carolChats::add);
            bob.setStreamListener(snapshot -> {
                if (snapshot.notice().contains("already owned")) {
                    bobDeniedNotice.set(snapshot);
                }
            });

            alice.connectForGui();
            bob.connectForGui();
            carol.connectForGui();
            assertTrue(awaitCondition(() -> server.getRegistry().size() == 3, 3000));

            // 1. Alice starts streaming and gets ownership.
            assertTrue(alice.requestStream());
            final UDPClient aRef = alice;
            final UDPClient bRef = bob;
            final UDPClient cRef = carol;
            assertTrue(awaitCondition(aRef::isStreaming, 3000), "Alice should own stream");
            long session1 = alice.getStreamSnapshot().sessionId();
            assertTrue(session1 > 0);
            assertTrue(awaitCondition(() -> bRef.getStreamSnapshot().active()
                    && "Alice".equals(bRef.getStreamSnapshot().owner()), 3000));
            assertTrue(awaitCondition(() -> cRef.getStreamSnapshot().active()
                    && "Alice".equals(cRef.getStreamSnapshot().owner()), 3000));

            // 2. Bob tries to steal ownership -> denied, Alice still owns.
            assertTrue(bob.requestStream());
            assertTrue(awaitCondition(() -> bobDeniedNotice.get() != null, 3000),
                    "Bob should receive STREAM_DENIED");
            assertFalse(bob.isStreaming());
            assertTrue(alice.isStreaming());

            // 3. Alice types, then deletes/corrects text, including newlines & pipe & Unicode.
            assertTrue(alice.sendStreamUpdate("Helo"));
            assertTrue(awaitCondition(() -> "Helo".equals(bRef.getStreamSnapshot().text())
                    && "Helo".equals(cRef.getStreamSnapshot().text()), 3000));
            assertTrue(alice.sendStreamUpdate("Hello|world\nLive ✓"));
            assertTrue(awaitCondition(() ->
                    "Hello|world\nLive ✓".equals(bRef.getStreamSnapshot().text())
                            && "Hello|world\nLive ✓".equals(cRef.getStreamSnapshot().text()), 3000));

            // 4. Normal chat messages continue to work for both streamer and viewers.
            assertTrue(alice.sendMessage("Chat from streamer"));
            assertTrue(bob.sendMessage("Chat from viewer"));
            assertTrue(awaitCondition(() ->
                    hasChat(bobChats, "Alice", "Chat from streamer")
                            && hasChat(aliceChats, "Bob", "Chat from viewer")
                            && hasChat(carolChats, "Bob", "Chat from viewer"), 3000));

            // 5. Late-joining client receives current active stream status immediately on JOIN.
            lateJoiner = new UDPClient("127.0.0.1", port, "Dave");
            lateJoiner.setMessageListener(null);
            lateJoiner.connectForGui();
            final UDPClient dRef = lateJoiner;
            assertTrue(awaitCondition(() -> dRef.getStreamSnapshot().active()
                    && "Alice".equals(dRef.getStreamSnapshot().owner())
                    && "Hello|world\nLive ✓".equals(dRef.getStreamSnapshot().text()), 3000),
                    "Late joiner should sync active stream state on JOIN");

            // 6. Unexpected disconnect (leaving without explicit stopStream) releases ownership.
            alice.disconnect();
            alice = null;
            assertTrue(awaitCondition(() -> !bRef.getStreamSnapshot().active()
                    && !server.getStreamStatus().active(), 3000),
                    "Stream should be released when owner disconnects");

            // 7. Simultaneous requests from Bob and Carol -> exactly one wins!
            assertTrue(bob.requestStream());
            assertTrue(carol.requestStream());
            assertTrue(awaitCondition(() -> bRef.isStreaming() ^ cRef.isStreaming(), 3000),
                    "Exactly one client should win stream ownership");
            UDPClient winner = bob.isStreaming() ? bob : carol;
            UDPClient loser = winner == bob ? carol : bob;
            long session2 = winner.getStreamSnapshot().sessionId();
            assertTrue(session2 > session1);

            assertTrue(winner.sendStreamUpdate("New owner text"));
            assertTrue(awaitCondition(() ->
                    "New owner text".equals(loser.getStreamSnapshot().text()), 3000));

            // 8. Delayed packet from old session1 must NOT overwrite session2.
            sendRawDatagram(port, StreamProtocol.formatClientUpdate(session1, 999, "STALE OLD"));
            Thread.sleep(150);
            assertEquals("New owner text", loser.getStreamSnapshot().text());
            assertEquals("New owner text", server.getStreamStatus().text());

            // 9. Malformed packet must not crash server or alter state.
            sendRawDatagram(port, "STREAM_UPDATE|bad|seq|%%%");
            sendRawDatagram(port, "GARBAGE_PACKET");
            Thread.sleep(100);
            assertEquals("New owner text", server.getStreamStatus().text());
            assertTrue(winner.stopStream());
            assertTrue(awaitCondition(() -> !server.getStreamStatus().active(), 3000));
        } finally {
            if (alice != null) alice.disconnect();
            if (bob != null) bob.disconnect();
            if (carol != null) carol.disconnect();
            if (lateJoiner != null) lateJoiner.disconnect();
            server.shutdown();
            serverThread.join(1500);
        }
    }

    private static boolean hasChat(CopyOnWriteArrayList<ChatMessage> list,
                                   String sender, String text) {
        return list.stream().anyMatch(m -> m.type() == ChatMessage.Type.CHAT
                && sender.equals(m.sender())
                && text.equals(m.text()));
    }

    private static void sendRawDatagram(int port, String message) throws Exception {
        try (DatagramSocket socket = new DatagramSocket()) {
            byte[] data = message.getBytes(StandardCharsets.UTF_8);
            socket.send(new DatagramPacket(data, data.length,
                    InetAddress.getByName("127.0.0.1"), port));
        }
    }

    private static boolean awaitCondition(BooleanSupplier condition, long timeoutMs)
            throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs);
        while (System.nanoTime() < deadline) {
            if (condition.getAsBoolean()) {
                return true;
            }
            Thread.sleep(20);
        }
        return condition.getAsBoolean();
    }

    private static int findAvailablePort() throws Exception {
        try (DatagramSocket socket = new DatagramSocket(0)) {
            return socket.getLocalPort();
        }
    }
}
