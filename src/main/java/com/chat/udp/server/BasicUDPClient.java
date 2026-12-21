package com.chat.udp.server;

import java.io.IOException;

/**
 * Compatibility entry point for the original basic UDP client demo.
 * Use UDPClient for registration, heartbeat, and chat.
 */
public class BasicUDPClient {
    public static void main(String[] args) throws IOException {
        UDPClient.main(args);
    }
}
