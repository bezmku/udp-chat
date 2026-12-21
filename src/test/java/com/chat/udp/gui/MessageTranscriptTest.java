package com.chat.udp.gui;

import com.chat.udp.server.ChatMessage;
import org.junit.jupiter.api.Test;

import javax.swing.JPanel;
import javax.swing.JScrollBar;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.FlowLayout;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MessageTranscriptTest {
    @Test
    void alignsMessagesBySenderAndSeparatesSystemNotifications() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            MessageTranscript transcript = new MessageTranscript("Alice");
            transcript.setSize(600, 500);

            transcript.addChatMessage(ChatMessage.system("Bob joined"));
            transcript.addChatMessage(ChatMessage.chat("Alice", "12:00:01", "Hello Bob"));
            transcript.addChatMessage(ChatMessage.chat("Bob", "12:00:02", "Hi Alice!"));
            transcript.addChatMessage(ChatMessage.error("Connection lost"));

            // Even when Carol is NOT in the participants set, structured chat stays incoming.
            transcript.addChatMessage(ChatMessage.chat("Carol", "12:00:03", "Late hello"));
            // String compatibility path also distinguishes chat from system when unknown sender.
            transcript.addMessage("[12:00:04] Dave: Hey there", Set.of("Alice"));

            List<JPanel> rows = messageRows(transcript);
            assertEquals(6, rows.size());

            assertEquals("chat-system", rows.get(0).getName());
            assertEquals(FlowLayout.CENTER, ((FlowLayout) rows.get(0).getLayout()).getAlignment());

            assertEquals("chat-outgoing", rows.get(1).getName());
            assertEquals(FlowLayout.RIGHT, ((FlowLayout) rows.get(1).getLayout()).getAlignment());

            assertEquals("chat-incoming", rows.get(2).getName());
            assertEquals(FlowLayout.LEFT, ((FlowLayout) rows.get(2).getLayout()).getAlignment());

            assertEquals("chat-error", rows.get(3).getName());
            assertEquals(FlowLayout.CENTER, ((FlowLayout) rows.get(3).getLayout()).getAlignment());

            assertEquals("chat-incoming", rows.get(4).getName());
            assertEquals(FlowLayout.LEFT, ((FlowLayout) rows.get(4).getLayout()).getAlignment());

            assertEquals("chat-incoming", rows.get(5).getName());
            assertEquals(FlowLayout.LEFT, ((FlowLayout) rows.get(5).getLayout()).getAlignment());
        });
    }

    @Test
    void wrapsLongMessagesWithoutExceedingViewportWidthAndRespectsScrollPosition() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            MessageTranscript transcript = new MessageTranscript("Alice");
            JScrollPane scroll = MessageTranscript.scrollPane(transcript);
            scroll.setSize(620, 220);
            scroll.getViewport().setSize(620, 220);
            scroll.doLayout();

            String longText = "This is a very long chat message ".repeat(15);
            for (int i = 0; i < 8; i++) {
                transcript.addChatMessage(ChatMessage.chat("Bob", "12:01:0" + i, longText));
            }
            scroll.getViewport().doLayout();
            transcript.doLayout();

            for (JPanel row : messageRows(transcript)) {
                Component bubble = row.getComponent(0);
                assertTrue(bubble.getPreferredSize().width <= 620,
                        "Bubble width must wrap within viewport");
            }

            // Simulate user scrolling up to read older messages.
            JScrollBar bar = scroll.getVerticalScrollBar();
            bar.setVisible(true);
            bar.setValues(0, 220, 0, Math.max(1000, transcript.getPreferredSize().height));
            assertFalse(transcript.isNearBottom(), "User scrolled to top should not be near bottom");

            // Adding a new message must not force scroll back down.
            transcript.addChatMessage(ChatMessage.chat("Alice", "12:02:00", "New message"));
            assertEquals(0, bar.getValue());
        });
    }

    private static List<JPanel> messageRows(MessageTranscript transcript) {
        List<JPanel> rows = new ArrayList<>();
        for (Component c : transcript.getComponents()) {
            if (c instanceof JPanel panel && panel.getName() != null
                    && panel.getName().startsWith("chat-")) {
                rows.add(panel);
            }
        }
        return rows;
    }
}
