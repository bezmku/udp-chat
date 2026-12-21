package com.chat.udp.server;

import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StreamStateTest {
    @Test
    void enforcesSingleOwnerEndpointValidationAndSequenceOrdering() throws UnknownHostException {
        StreamState state = new StreamState();
        InetAddress local = InetAddress.getByName("127.0.0.1");
        UDPClientRegistry.Client alice = new UDPClientRegistry.Client("Alice", local, 40001);
        UDPClientRegistry.Client bob = new UDPClientRegistry.Client("Bob", local, 40002);
        UDPClientRegistry.Client impostorAlice = new UDPClientRegistry.Client("Alice", local, 40003);

        long session1 = state.tryAcquire(alice);
        assertTrue(session1 > 0);
        assertEquals(-1, state.tryAcquire(bob));
        assertEquals(-1, state.tryAcquire(impostorAlice));

        // Only the real owner endpoint with matching session and increasing seq succeeds.
        assertTrue(state.applyUpdate(alice, session1, 2, "Hi"));
        assertFalse(state.applyUpdate(alice, session1, 2, "Duplicate"));
        assertFalse(state.applyUpdate(alice, session1, 1, "Out of order"));
        assertFalse(state.applyUpdate(bob, session1, 3, "Hijack"));
        assertFalse(state.applyUpdate(impostorAlice, session1, 3, "Same name hijack"));
        assertEquals("Hi", state.snapshot().text());

        // Non-owner cannot stop the stream.
        assertNull(state.releaseByOwner(bob, session1));
        assertNull(state.releaseByOwner(alice, session1 + 99));
        assertTrue(state.snapshot().active());

        // Owner stops cleanly, then Bob gets a newer session ID.
        StreamState.ReleaseResult released = state.releaseByOwner(alice, session1);
        assertNotNull(released);
        assertEquals(session1, released.sessionId());
        assertFalse(state.snapshot().active());

        long session2 = state.tryAcquire(bob);
        assertTrue(session2 > session1);
        assertFalse(state.applyUpdate(alice, session1, 99, "Delayed old session"));
        assertTrue(state.applyUpdate(bob, session2, 1, "Bob live"));
        assertEquals("Bob live", state.snapshot().text());
    }

    @Test
    void allowsExactlyOneWinnerUnderConcurrentAcquire() throws Exception {
        StreamState state = new StreamState();
        InetAddress local = InetAddress.getByName("127.0.0.1");
        int threads = 8;
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger winners = new AtomicInteger();
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            for (int i = 0; i < threads; i++) {
                final int idx = i;
                pool.execute(() -> {
                    UDPClientRegistry.Client client =
                            new UDPClientRegistry.Client("User" + idx, local, 41000 + idx);
                    ready.countDown();
                    try {
                        start.await();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return;
                    }
                    if (state.tryAcquire(client) > 0) {
                        winners.incrementAndGet();
                    }
                });
            }
            assertTrue(ready.await(2, TimeUnit.SECONDS));
            start.countDown();
            pool.shutdown();
            assertTrue(pool.awaitTermination(2, TimeUnit.SECONDS));
            assertEquals(1, winners.get());
        } finally {
            pool.shutdownNow();
        }
    }
}
