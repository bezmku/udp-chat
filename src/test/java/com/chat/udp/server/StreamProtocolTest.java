package com.chat.udp.server;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StreamProtocolTest {
    @Test
    void encodesAndDecodesSpecialCharactersAndUnicode() {
        String sample = "Hello|world\nLine 2: Café 🚀 ሰላም";
        String encoded = StreamProtocol.encodeText(sample);
        assertEquals(sample, StreamProtocol.decodeText(encoded));
    }

    @Test
    void handlesEmptyAndMalformedPayloadsSafely() {
        assertEquals("", StreamProtocol.decodeText(""));
        assertNull(StreamProtocol.decodeText("%%%not-base64%%%"));
        assertNull(StreamProtocol.decodeText(null));
        assertEquals(-1, StreamProtocol.parsePositiveLong("0"));
        assertEquals(-1, StreamProtocol.parsePositiveLong("-5"));
        assertEquals(-1, StreamProtocol.parsePositiveLong("abc"));
        assertEquals(0, StreamProtocol.parseNonNegativeLong("0"));
        assertEquals(42, StreamProtocol.parsePositiveLong("42"));
    }

    @Test
    void truncatesUtf8WithoutSplittingMultiByteCharacters() {
        String text = "ab🚀cd"; // a(1)+b(1)+rocket(4)+c(1)+d(1) = 8 bytes
        String truncated = StreamProtocol.truncateUtf8(text, 5);
        assertEquals("ab", truncated);
        assertTrue(truncated.getBytes(StandardCharsets.UTF_8).length <= 5);
        assertEquals("ab🚀", StreamProtocol.truncateUtf8(text, 6));
    }

    @Test
    void parsesChatPacketPreservingColonsAndPipesInBody() {
        ChatMessage message = StreamProtocol.parseChatPacket(
                "[14:22:05] Alice|ratio 1:2 | note: test");
        assertEquals(ChatMessage.Type.CHAT, message.type());
        assertEquals("Alice", message.sender());
        assertEquals("14:22:05", message.timestamp());
        assertEquals("ratio 1:2 | note: test", message.text());
    }
}
