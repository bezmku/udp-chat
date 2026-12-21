package com.chat.udp.server;

import java.io.IOException;

/**
 * Compatibility entry point for the original basic UDP server demo.
 * Use UDPServer for the complete registered-client implementation.
 */
public class BasicUDPServer {
    public static void main(String[] args) throws IOException {
        UDPServer.main(args);
    }
}
