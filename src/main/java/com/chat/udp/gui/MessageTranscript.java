package com.chat.udp.gui;

import com.chat.udp.server.ChatMessage;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollBar;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.ScrollPaneConstants;
import javax.swing.Scrollable;
import javax.swing.SwingUtilities;
import javax.swing.text.View;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Rectangle;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Telegram-style dark conversation view with three clearly separated row types:
 * outgoing bubbles (right), incoming bubbles (left), and centered system pills.
 */
final class MessageTranscript extends JPanel implements Scrollable {
    private static final Pattern TIMESTAMP_LINE = Pattern.compile(
            "^\\[(\\d{2}:\\d{2}:\\d{2})]\\s+(.*)$");
    private static final Font MESSAGE_FONT = new Font("Dialog", Font.PLAIN, 13);
    private static final int BOTTOM_THRESHOLD_PX = 60;
    private static final int DEFAULT_MAX_BUBBLE_TEXT_WIDTH = 420;
    private static final int MIN_BUBBLE_TEXT_WIDTH = 140;

    private String localUsername;

    MessageTranscript(String localUsername) {
        this.localUsername = localUsername == null ? "" : localUsername.trim();
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setBackground(ChatStyle.BACKGROUND);
        setBorder(BorderFactory.createEmptyBorder(16, 20, 16, 20));
    }

    void setLocalUsername(String localUsername) {
        this.localUsername = localUsername == null ? "" : localUsername.trim();
    }

    void addChatMessage(ChatMessage message) {
        if (message == null) {
            return;
        }
        if (message.type() == ChatMessage.Type.SYSTEM) {
            addSystemMessage(message.text(), false);
            return;
        }
        if (message.type() == ChatMessage.Type.ERROR) {
            addSystemMessage(message.text(), true);
            return;
        }

        boolean shouldScroll = isNearBottom();
        boolean outgoing = isOutgoing(message.sender());
        JPanel row = createChatRow(message, outgoing);
        add(row);
        add(Box.createRigidArea(new Dimension(0, 6)));
        revalidate();
        repaint();
        if (shouldScroll) {
            scrollToBottomLater();
        }
    }

    /**
     * Compatibility helper for string-formatted messages. Prefer addChatMessage(ChatMessage).
     */
    void addMessage(String text, Set<String> participants) {
        if (text == null || text.isBlank()) {
            return;
        }
        Matcher match = TIMESTAMP_LINE.matcher(text);
        if (!match.matches()) {
            addSystemMessage(text, text.startsWith("[error]"));
            return;
        }
        String time = match.group(1);
        String payload = match.group(2);
        String author = authorOf(text, participants);
        if (author == null) {
            int colon = payload.indexOf(':');
            if (colon > 0 && colon <= 20) {
                author = payload.substring(0, colon);
            } else {
                addSystemMessage(text, false);
                return;
            }
        }
        String body = payload.substring(author.length() + 1).stripLeading();
        addChatMessage(ChatMessage.chat(author, time, body));
    }

    void addSystemMessage(String text) {
        addSystemMessage(text, text != null && text.startsWith("[error]"));
    }

    void addSystemMessage(String text, boolean isError) {
        if (text == null || text.isBlank()) {
            return;
        }
        boolean shouldScroll = isNearBottom();
        JPanel row = createSystemRow(text, isError);
        add(row);
        add(Box.createRigidArea(new Dimension(0, 8)));
        revalidate();
        repaint();
        if (shouldScroll) {
            scrollToBottomLater();
        }
    }

    boolean isOutgoing(String sender) {
        return sender != null && !localUsername.isEmpty()
                && sender.equalsIgnoreCase(localUsername);
    }

    private JPanel createChatRow(ChatMessage message, boolean outgoing) {
        RowPanel row = new RowPanel(new FlowLayout(
                outgoing ? FlowLayout.RIGHT : FlowLayout.LEFT, 0, 2));
        row.setName(outgoing ? "chat-outgoing" : "chat-incoming");
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);

        Color fill = outgoing ? ChatStyle.OUTGOING_BUBBLE : ChatStyle.INCOMING_BUBBLE;
        Color border = outgoing ? ChatStyle.OUTGOING_BORDER : ChatStyle.INCOMING_BORDER;
        JPanel bubble = ChatStyle.surface(new BorderLayout(0, 4), fill, border, 14);
        bubble.setBorder(BorderFactory.createEmptyBorder(9, 13, 8, 13));

        JPanel header = new JPanel(new FlowLayout(
                outgoing ? FlowLayout.RIGHT : FlowLayout.LEFT, 0, 0));
        header.setOpaque(false);
        JLabel authorLabel = ChatStyle.label(
                outgoing ? "You" : message.sender(),
                11,
                outgoing ? ChatStyle.ACCENT : ChatStyle.INCOMING_NAME,
                true);
        header.add(authorLabel);
        bubble.add(header, BorderLayout.NORTH);

        WrappingTextArea content = new WrappingTextArea(message.text(), this::maxBubbleTextWidth);
        bubble.add(content, BorderLayout.CENTER);

        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        footer.setOpaque(false);
        footer.add(ChatStyle.label(message.timestamp(), 10, ChatStyle.MUTED, false));
        bubble.add(footer, BorderLayout.SOUTH);

        row.add(bubble);
        return row;
    }

    private JPanel createSystemRow(String text, boolean isError) {
        RowPanel row = new RowPanel(new FlowLayout(FlowLayout.CENTER, 0, 2));
        row.setName(isError ? "chat-error" : "chat-system");
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);

        JPanel pill = ChatStyle.surface(new BorderLayout(),
                isError ? ChatStyle.ERROR_PILL : ChatStyle.SYSTEM_PILL,
                isError ? new Color(110, 58, 60) : ChatStyle.BORDER,
                16);
        pill.setBorder(BorderFactory.createEmptyBorder(5, 12, 5, 12));

        JLabel label = ChatStyle.label(text, 11,
                isError ? ChatStyle.ERROR : ChatStyle.MUTED, false);
        pill.add(label, BorderLayout.CENTER);
        row.add(pill);
        return row;
    }

    private int maxBubbleTextWidth() {
        int available = getWidth();
        if (available <= 0) {
            return DEFAULT_MAX_BUBBLE_TEXT_WIDTH;
        }
        int computed = (int) (available * 0.64) - 48;
        return Math.max(MIN_BUBBLE_TEXT_WIDTH, Math.min(480, computed));
    }

    boolean isNearBottom() {
        JScrollPane scroll = enclosingScrollPane();
        if (scroll == null) {
            return true;
        }
        JScrollBar bar = scroll.getVerticalScrollBar();
        if (bar == null || !bar.isVisible()) {
            return true;
        }
        int distanceFromBottom = bar.getMaximum() - (bar.getValue() + bar.getVisibleAmount());
        return distanceFromBottom <= BOTTOM_THRESHOLD_PX;
    }

    private JScrollPane enclosingScrollPane() {
        Component parent = getParent();
        if (parent != null && parent.getParent() instanceof JScrollPane scroll) {
            return scroll;
        }
        return null;
    }

    private void scrollToBottomLater() {
        SwingUtilities.invokeLater(() -> {
            JScrollPane scroll = enclosingScrollPane();
            if (scroll != null) {
                JScrollBar bar = scroll.getVerticalScrollBar();
                bar.setValue(bar.getMaximum());
            } else {
                Rectangle bounds = getBounds();
                scrollRectToVisible(new Rectangle(0, bounds.height, 1, 1));
            }
        });
    }

    static String authorOf(String text, Set<String> participants) {
        Matcher match = TIMESTAMP_LINE.matcher(text);
        if (!match.matches()) {
            return null;
        }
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

    static JScrollPane scrollPane(MessageTranscript transcript) {
        JScrollPane scroll = new JScrollPane(transcript,
                ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(null);
        scroll.getViewport().setBackground(ChatStyle.BACKGROUND);
        scroll.getVerticalScrollBar().setUnitIncrement(18);
        scroll.getViewport().addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override
            public void componentResized(java.awt.event.ComponentEvent e) {
                transcript.revalidate();
                transcript.repaint();
            }
        });
        return scroll;
    }

    @Override
    public Dimension getPreferredScrollableViewportSize() {
        return getPreferredSize();
    }

    @Override
    public int getScrollableUnitIncrement(Rectangle visibleRect, int orientation, int direction) {
        return 18;
    }

    @Override
    public int getScrollableBlockIncrement(Rectangle visibleRect, int orientation, int direction) {
        return Math.max(40, visibleRect.height - 40);
    }

    @Override
    public boolean getScrollableTracksViewportWidth() {
        return true;
    }

    @Override
    public boolean getScrollableTracksViewportHeight() {
        return false;
    }

    /**
     * Prevents BoxLayout from stretching message rows vertically while still
     * letting them fill the full horizontal width of the conversation panel.
     */
    private static final class RowPanel extends JPanel {
        private RowPanel(FlowLayout layout) {
            super(layout);
        }

        @Override
        public Dimension getMaximumSize() {
            Dimension pref = getPreferredSize();
            return new Dimension(Integer.MAX_VALUE, pref.height);
        }
    }

    /**
     * Compact word-wrapping text area that shrink-wraps short messages and
     * wraps long messages cleanly within the current viewport bubble width.
     */
    private static final class WrappingTextArea extends JTextArea {
        private final java.util.function.IntSupplier maxWidthSupplier;

        private WrappingTextArea(String text, java.util.function.IntSupplier maxWidthSupplier) {
            super(text == null ? "" : text);
            this.maxWidthSupplier = maxWidthSupplier;
            setLineWrap(true);
            setWrapStyleWord(true);
            setEditable(false);
            setOpaque(false);
            setFocusable(true);
            setForeground(ChatStyle.TEXT);
            setFont(MESSAGE_FONT);
            setBorder(null);
        }

        @Override
        public Dimension getPreferredSize() {
            int maxWidth = maxWidthSupplier.getAsInt();
            FontMetrics fm = getFontMetrics(getFont());
            int longestLine = 0;
            for (String line : getText().split("\n", -1)) {
                longestLine = Math.max(longestLine, fm.stringWidth(line));
            }
            int width = Math.min(maxWidth, Math.max(36, longestLine + 6));
            View view = getUI().getRootView(this);
            view.setSize(width, Float.MAX_VALUE);
            int height = Math.max(fm.getHeight(), (int) Math.ceil(view.getPreferredSpan(View.Y_AXIS)));
            return new Dimension(width, height);
        }
    }
}