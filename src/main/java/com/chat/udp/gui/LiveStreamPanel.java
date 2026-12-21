package com.chat.udp.gui;

import com.chat.udp.server.StreamProtocol;
import com.chat.udp.server.StreamSnapshot;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.Timer;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.Font;
import java.util.function.Consumer;

/**
 * Independent Live Stream tab panel. Uses one reusable Swing Timer to coalesce
 * rapid typing updates instead of spawning a thread for every keystroke.
 */
final class LiveStreamPanel extends JPanel {
    private static final String CARD_EDITOR = "editor";
    private static final String CARD_VIEWER = "viewer";

    private final JLabel statusDot = ChatStyle.label("●", 12, ChatStyle.MUTED, true);
    private final JLabel statusBadge = ChatStyle.label("OFFLINE", 11, ChatStyle.MUTED, true);
    private final JLabel ownerLabel = ChatStyle.label("Current streamer: None", 13, ChatStyle.TEXT, true);
    private final JLabel noticeLabel = ChatStyle.label(
            "Connect to the server to start or watch a live stream.", 12, ChatStyle.MUTED, false);
    private final JLabel modeLabel = ChatStyle.label("No active stream", 11, ChatStyle.MUTED, true);
    private final JLabel counterLabel = ChatStyle.label(
            "0 / " + StreamProtocol.MAX_STREAM_TEXT_BYTES + " bytes", 11, ChatStyle.MUTED, false);

    private final JButton startButton = ChatStyle.button("Start Streaming", true);
    private final JButton stopButton = ChatStyle.button("Stop Streaming", false);

    private final CardLayout cardLayout = new CardLayout();
    private final JPanel textCardPanel = ChatStyle.panel(cardLayout, ChatStyle.BACKGROUND);
    private final JTextArea editorArea = new JTextArea();
    private final JTextArea viewerArea = new JTextArea();

    private final Timer debounceTimer;
    private boolean connected;
    private boolean owningStream;
    private boolean updatingText;

    LiveStreamPanel(Runnable onStart, Runnable onStop, Consumer<String> onTextChanged) {
        super(new BorderLayout(0, 14));
        setBackground(ChatStyle.BACKGROUND);
        setBorder(BorderFactory.createEmptyBorder(18, 22, 20, 22));

        debounceTimer = new Timer(40, event -> {
            if (connected && owningStream) {
                onTextChanged.accept(editorArea.getText());
            }
        });
        debounceTimer.setRepeats(false);

        add(buildHeaderCard(onStart, onStop), BorderLayout.NORTH);
        add(buildStreamSurface(), BorderLayout.CENTER);
        applyState(false, StreamSnapshot.idle("Connect to the server to start or watch a live stream."));
    }

    private JPanel buildHeaderCard(Runnable onStart, Runnable onStop) {
        JPanel card = ChatStyle.surface(new BorderLayout(16, 10),
                ChatStyle.PANEL, ChatStyle.BORDER, 14);
        card.setBorder(BorderFactory.createEmptyBorder(16, 18, 16, 18));

        JPanel left = new JPanel(new BorderLayout(0, 6));
        left.setOpaque(false);

        JPanel badgeRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 7, 0));
        badgeRow.setOpaque(false);
        badgeRow.add(statusDot);
        badgeRow.add(statusBadge);
        left.add(badgeRow, BorderLayout.NORTH);

        JPanel info = new JPanel(new BorderLayout(0, 3));
        info.setOpaque(false);
        info.add(ownerLabel, BorderLayout.NORTH);
        info.add(noticeLabel, BorderLayout.SOUTH);
        left.add(info, BorderLayout.CENTER);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 4));
        actions.setOpaque(false);
        startButton.addActionListener(event -> onStart.run());
        stopButton.addActionListener(event -> onStop.run());
        actions.add(startButton);
        actions.add(stopButton);

        card.add(left, BorderLayout.CENTER);
        card.add(actions, BorderLayout.EAST);
        return card;
    }

    private JPanel buildStreamSurface() {
        JPanel container = new JPanel(new BorderLayout(0, 8));
        container.setOpaque(false);

        JPanel metaBar = new JPanel(new BorderLayout());
        metaBar.setOpaque(false);
        metaBar.setBorder(BorderFactory.createEmptyBorder(0, 4, 0, 4));
        metaBar.add(modeLabel, BorderLayout.WEST);
        metaBar.add(counterLabel, BorderLayout.EAST);
        container.add(metaBar, BorderLayout.NORTH);

        configureTextArea(editorArea, true);
        configureTextArea(viewerArea, false);

        editorArea.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                onEditorChanged();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                onEditorChanged();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                onEditorChanged();
            }
        });

        textCardPanel.add(wrapInCard(editorArea, ChatStyle.PANEL_RAISED, ChatStyle.LIVE_GREEN), CARD_EDITOR);
        textCardPanel.add(wrapInCard(viewerArea, ChatStyle.PANEL, ChatStyle.BORDER), CARD_VIEWER);
        container.add(textCardPanel, BorderLayout.CENTER);
        return container;
    }

    private void configureTextArea(JTextArea area, boolean editable) {
        area.setEditable(editable);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setFont(new Font("Monospaced", Font.PLAIN, 15));
        area.setForeground(editable ? ChatStyle.TEXT : new Color(210, 222, 232));
        area.setBackground(editable ? ChatStyle.PANEL_RAISED : ChatStyle.PANEL);
        area.setCaretColor(ChatStyle.ACCENT);
        area.setBorder(BorderFactory.createEmptyBorder(16, 18, 16, 18));
    }

    private JPanel wrapInCard(JTextArea area, Color bg, Color borderColor) {
        JPanel card = ChatStyle.surface(new BorderLayout(), bg, borderColor, 14);
        card.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));
        JScrollPane scroll = new JScrollPane(area);
        scroll.setBorder(null);
        scroll.getViewport().setBackground(bg);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        card.add(scroll, BorderLayout.CENTER);
        return card;
    }

    private void onEditorChanged() {
        updateCounter(editorArea.getText());
        if (updatingText || !connected || !owningStream) {
            return;
        }
        debounceTimer.restart();
    }

    private void updateCounter(String text) {
        int bytes = StreamProtocol.utf8Bytes(text);
        if (bytes > StreamProtocol.MAX_STREAM_TEXT_BYTES) {
            counterLabel.setText(bytes + " / " + StreamProtocol.MAX_STREAM_TEXT_BYTES
                    + " bytes (truncated over UDP limit)");
            counterLabel.setForeground(ChatStyle.ACCENT);
        } else {
            counterLabel.setText(bytes + " / " + StreamProtocol.MAX_STREAM_TEXT_BYTES + " bytes");
            counterLabel.setForeground(ChatStyle.MUTED);
        }
    }

    void setRequesting() {
        startButton.setEnabled(false);
        statusDot.setForeground(ChatStyle.ACCENT);
        statusBadge.setText("REQUESTING");
        statusBadge.setForeground(ChatStyle.ACCENT);
        noticeLabel.setText("Waiting for server to grant live stream ownership...");
    }

    void applyState(boolean isConnected, StreamSnapshot snapshot) {
        boolean wasOwning = this.owningStream;
        this.connected = isConnected;
        StreamSnapshot state = snapshot == null ? StreamSnapshot.idle("") : snapshot;
        this.owningStream = isConnected && state.ownedByMe();

        if (!isConnected) {
            debounceTimer.stop();
            setStatus(ChatStyle.MUTED, "OFFLINE");
            ownerLabel.setText("Current streamer: None");
            noticeLabel.setText("Connect to the server to start or watch a live stream.");
            modeLabel.setText("OFFLINE");
            modeLabel.setForeground(ChatStyle.MUTED);
            startButton.setEnabled(false);
            stopButton.setEnabled(false);
            setViewerText("");
            updateCounter("");
            cardLayout.show(textCardPanel, CARD_VIEWER);
            return;
        }

        if (state.ownedByMe()) {
            setStatus(ChatStyle.LIVE_GREEN, "LIVE — YOU ARE STREAMING");
            ownerLabel.setText("Current streamer: " + state.owner() + " (You)");
            noticeLabel.setText(state.notice().isEmpty()
                    ? "Type below. Every change syncs live to all connected clients."
                    : state.notice());
            modeLabel.setText("EDITABLE — Broadcasting live (no Send button needed)");
            modeLabel.setForeground(ChatStyle.LIVE_GREEN);
            startButton.setEnabled(false);
            stopButton.setEnabled(true);
            cardLayout.show(textCardPanel, CARD_EDITOR);
            if (!wasOwning) {
                updatingText = true;
                try {
                    editorArea.setText("");
                } finally {
                    updatingText = false;
                }
                editorArea.requestFocusInWindow();
            }
            updateCounter(editorArea.getText());
        } else if (state.active()) {
            debounceTimer.stop();
            setStatus(ChatStyle.ACCENT, "WATCHING LIVE STREAM");
            ownerLabel.setText("Current streamer: " + state.owner());
            noticeLabel.setText(state.notice().isEmpty()
                    ? state.owner() + " owns the stream. You have read-only access."
                    : state.notice());
            modeLabel.setText("READ-ONLY — Watching " + state.owner());
            modeLabel.setForeground(ChatStyle.ACCENT);
            startButton.setEnabled(false);
            stopButton.setEnabled(false);
            setViewerText(state.text());
            updateCounter(state.text());
            cardLayout.show(textCardPanel, CARD_VIEWER);
        } else {
            debounceTimer.stop();
            setStatus(ChatStyle.MUTED, "IDLE");
            ownerLabel.setText("Current streamer: None");
            noticeLabel.setText(state.notice().isEmpty()
                    ? "No one is streaming. Click Start Streaming to take ownership."
                    : state.notice());
            modeLabel.setText("READY — Click Start Streaming to begin");
            modeLabel.setForeground(ChatStyle.MUTED);
            startButton.setEnabled(true);
            stopButton.setEnabled(false);
            setViewerText("");
            if (wasOwning) {
                updatingText = true;
                try {
                    editorArea.setText("");
                } finally {
                    updatingText = false;
                }
            }
            updateCounter("");
            cardLayout.show(textCardPanel, CARD_VIEWER);
        }
    }

    void stopTimers() {
        debounceTimer.stop();
    }

    private void setStatus(Color color, String text) {
        statusDot.setForeground(color);
        statusBadge.setText(text);
        statusBadge.setForeground(color);
    }

    private void setViewerText(String text) {
        String safe = text == null ? "" : text;
        if (!viewerArea.getText().equals(safe)) {
            viewerArea.setText(safe);
            viewerArea.setCaretPosition(safe.length());
        }
    }
}
