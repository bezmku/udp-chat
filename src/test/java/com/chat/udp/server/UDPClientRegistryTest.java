package com.chat.udp.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.net.InetAddress;
import java.net.UnknownHostException;

import org.junit.jupiter.api.Test;

class UDPClientRegistryTest {
    @Test
    void registerHeartbeatAndRemoveInactiveClient() throws UnknownHostException {
        UDPClientRegistry registry = new UDPClientRegistry();
        InetAddress address = InetAddress.getByName("127.0.0.1");

        UDPClientRegistry.Client client = registry.register("Alice", address, 41000);

        assertEquals(1, registry.size());
        assertSame(client, registry.get(address, 41000));
        assertSame(client, registry.heartbeat(address, 41000));
        assertEquals(1, registry.removeInactive(-1).size());
        assertEquals(0, registry.size());
        assertNull(registry.get(address, 41000));
    }
}
