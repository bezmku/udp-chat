package com.chat.udp.gui;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.ScrollPaneConstants;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.Rectangle;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class MessageTranscript extends JPanel {
        private static final Pattern TIMESTAMP_LINE = Pattern.compile(
            "^\\[(\\d{2}:\\d{2}:\\d{2})]\\s+(.*)$");
    private String localUsername;

    MessageTranscript(String localUsername) {
        this.localUsername = localUsername;
        setLayout(new javax.swing.BoxLayout(this, javax.swing.BoxLayout.Y_AXIS));
        setBackground(ChatStyle.BACKGROUND);
        setBorder(BorderFactory.createEmptyBorder(18, 20, 18, 20));
    }

    void setLocalUsername(String localUsername) {
        this.localUsername = localUsername;
    }

    void addMessage(String text, Set<String> participants) {
        Matcher match = TIMESTAMP_LINE.matcher(text);
        if (!match.matches()) {
            addSystemMessage(text);
            return;
        }
        String time = match.group(1);
        String payload = match.group(2);
        String author = authorOf(text, participants);
        if (author == null) {
            addSystemMessage(text);
            return;
        }
        String body = payload.substring(author.length() + 1).stripLeading();
        boolean outgoing = author.equalsIgnoreCase(localUsername);

        JPanel row = new JPanel(new FlowLayout(outgoing ? FlowLayout.RIGHT : FlowLayout.LEFT, 0, 4));
        row.setOpaque(false);
        row.setAlignmentX(LEFT_ALIGNMENT);
        JPanel bubble = ChatStyle.surface(new BorderLayout(0, 5),
                outgoing ? ChatStyle.ACCENT_DARK : ChatStyle.PANEL_RAISED);
        bubble.setBorder(BorderFactory.createEmptyBorder(10, 13, 9, 13));
        bubble.add(ChatStyle.label(author, 11,
                outgoing ? ChatStyle.ACCENT : new Color(157, 196, 224), true), BorderLayout.NORTH);
        JTextArea content = new JTextArea(body, Math.max(1, (body.length() / 46) + 1), 46);
        content.setLineWrap(true);
        content.setWrapStyleWord(true);
        content.setEditable(false);
        content.setOpaque(false);
        content.setForeground(ChatStyle.TEXT);
        content.setFont(new java.awt.Font("Dialog", java.awt.Font.PLAIN, 13));
        content.setBorder(null);
        bubble.add(content, BorderLayout.CENTER);
        bubble.add(ChatStyle.label(time, 10, ChatStyle.MUTED, false), BorderLayout.SOUTH);
        row.add(bubble);
        add(row);
        revalidate();
        scrollToBottom();
    }

    static String authorOf(String text, Set<String> participants) {
        Matcher match = TIMESTAMP_LINE.matcher(text);
        if (!match.matches()) return null;
        String payload = match.group(2);
        String author = null;
        for (String participant : participants) {
            if (payload.startsWith(participant + ":")
                    && (author == null || participant.length() > author.length())) {
                author = participant;
            }
        }
        return author;
    }

    void addSystemMessage(String text) {
        JLabel label = ChatStyle.label(text, 11,
                text.startsWith("[error]") ? ChatStyle.ERROR : ChatStyle.MUTED, false);
        JPanel row = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 8));
        row.setOpaque(false);
        row.setAlignmentX(LEFT_ALIGNMENT);
        row.add(label);
        add(row);
        revalidate();
        scrollToBottom();
    }

    static JScrollPane scrollPane(MessageTranscript transcript) {
        JScrollPane scroll = new JScrollPane(transcript,
                ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(null);
        scroll.getViewport().setBackground(ChatStyle.BACKGROUND);
        scroll.getVerticalScrollBar().setUnitIncrement(18);
        return scroll;
    }

    private void scrollToBottom() {
        javax.swing.SwingUtilities.invokeLater(() -> {
            Rectangle bounds = getBounds();
            scrollRectToVisible(new Rectangle(0, bounds.height, 1, 1));
        });
    }
}