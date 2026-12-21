# UDP Chat

Standalone Java Swing UDP chat application. Clients register with the server,
send chat datagrams, and receive broadcasts. Clients send heartbeats every
5 seconds; the server removes registrations that have been inactive for
15 seconds.

## Requirements

- JDK 25
- Maven

## Build and launch

From this directory:

```bash
mvn package
java -jar target/udp-chat-1.0.0.jar
```

Choose **UDP Server** to start the server, or **UDP Client** to register. Start
the server first. Open the client app in separate processes to demonstrate
multiple clients. On another computer, enter the server computer's reachable
IP address instead of `127.0.0.1`.

The server uses UDP port `5001`. Ensure the host firewall allows UDP traffic on
that port when connecting across computers.
