package com.chat.udp.gui;

import com.chat.udp.server.ChatMessage;
import com.chat.udp.server.StreamSnapshot;
import com.chat.udp.server.UDPClient;

import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class UDPClientGUI extends JFrame {
    private static final Pattern SYSTEM_EVENT = Pattern.compile("^(.+) (joined|left|timed out)$");
    private static final int STREAM_TAB_INDEX = 1;

    private volatile UDPClient client;
    private final JTextField username = ChatStyle.field("Bob");
    private final JTextField host = ChatStyle.field("127.0.0.1");
    private final JTextField port = ChatStyle.field("5001");
    private final JTextField message = ChatStyle.field("");
    private final JLabel statusDot = ChatStyle.label("●", 11, ChatStyle.MUTED, true);
    private final JLabel status = ChatStyle.label("OFFLINE", 10, ChatStyle.MUTED, true);
    private final JLabel connectionText = ChatStyle.label("Not connected", 12, ChatStyle.MUTED, false);
    private final DefaultListModel<String> participantModel = new DefaultListModel<>();
    private final Set<String> participants = new LinkedHashSet<>();
    private final ExecutorService sendQueue = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "udp-client-send-queue");
        thread.setDaemon(true);
        return thread;
    });

    private JTabbedPane tabs;
    private MessageTranscript transcript;
    private LiveStreamPanel liveStreamPanel;
    private JButton connectButton;
    private JButton disconnectButton;
    private JButton sendButton;

    public UDPClientGUI() {
        super("UDP Chat | Client");
        ChatStyle.install(this);
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        setMinimumSize(new Dimension(920, 640));
        setSize(1120, 750);
        setLocationRelativeTo(null);
        buildUI();
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent event) {
                if (liveStreamPanel != null) {
                    liveStreamPanel.stopTimers();
                }
                UDPClient activeClient = client;
                client = null;
                if (activeClient != null) {
                    activeClient.disconnect();
                }
                sendQueue.shutdownNow();
            }
        });
    }

    private void buildUI() {
        JPanel root = ChatStyle.panel(new BorderLayout(), ChatStyle.BACKGROUND);
        root.add(buildHeader(), BorderLayout.NORTH);
        root.add(buildSidebar(), BorderLayout.WEST);
        root.add(buildMainTabs(), BorderLayout.CENTER);
        setContentPane(root);
    }

    private JPanel buildHeader() {
        JPanel header = ChatStyle.panel(new BorderLayout(), ChatStyle.PANEL);
        header.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, ChatStyle.BORDER),
                BorderFactory.createEmptyBorder(17, 24, 17, 24)));
        JPanel brand = ChatStyle.panel(new FlowLayout(FlowLayout.LEFT, 0, 0), ChatStyle.PANEL);
        JLabel mark = ChatStyle.label("UDP", 12, ChatStyle.ACCENT, true);
        mark.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ChatStyle.ACCENT, 1, true),
                BorderFactory.createEmptyBorder(5, 8, 5, 8)));
        brand.add(mark);
        brand.add(ChatStyle.label("  Chat", 20, ChatStyle.TEXT, true));
        header.add(brand, BorderLayout.WEST);
        JPanel live = ChatStyle.panel(new FlowLayout(FlowLayout.RIGHT, 8, 3), ChatStyle.PANEL);
        live.add(statusDot);
        live.add(status);
        header.add(live, BorderLayout.EAST);
        return header;
    }

    private JPanel buildSidebar() {
        JPanel sidebar = ChatStyle.panel(new BorderLayout(0, 18), ChatStyle.PANEL);
        sidebar.setPreferredSize(new Dimension(270, 0));
        sidebar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 0, 1, ChatStyle.BORDER),
                BorderFactory.createEmptyBorder(22, 18, 18, 18)));
        JPanel connection = ChatStyle.surface(new GridLayout(0, 1, 0, 8));
        connection.setBorder(BorderFactory.createEmptyBorder(16, 15, 15, 15));
        connection.add(ChatStyle.eyebrow("Connection"));
        connection.add(fieldGroup("Your name", username));
        connection.add(fieldGroup("Server address", host));
        connection.add(fieldGroup("Port", port));
        JPanel actions = ChatStyle.panel(new GridLayout(1, 2, 8, 0), ChatStyle.PANEL);
        connectButton = ChatStyle.button("Join", true);
        disconnectButton = ChatStyle.button("Leave", false);
        disconnectButton.setEnabled(false);
        actions.add(connectButton);
        actions.add(disconnectButton);
        connection.add(actions);

        JPanel people = ChatStyle.panel(new BorderLayout(0, 10), ChatStyle.PANEL);
        people.add(ChatStyle.eyebrow("People in this chat"), BorderLayout.NORTH);
        JList<String> participantList = new JList<>(participantModel);
        participantList.setBackground(ChatStyle.PANEL);
        participantList.setForeground(ChatStyle.TEXT);
        participantList.setFont(new Font("Dialog", Font.PLAIN, 12));
        participantList.setFixedCellHeight(34);
        participantList.setBorder(BorderFactory.createEmptyBorder(3, 5, 3, 5));
        JScrollPane peopleScroll = new JScrollPane(participantList);
        peopleScroll.setBorder(null);
        peopleScroll.getViewport().setBackground(ChatStyle.PANEL);
        people.add(peopleScroll, BorderLayout.CENTER);
        sidebar.add(connection, BorderLayout.NORTH);
        sidebar.add(people, BorderLayout.CENTER);
        return sidebar;
    }

    private JTabbedPane buildMainTabs() {
        tabs = new JTabbedPane(JTabbedPane.TOP);
        tabs.setBackground(ChatStyle.PANEL);
        tabs.setForeground(ChatStyle.TEXT);
        tabs.setFont(new Font("Dialog", Font.BOLD, 12));
        tabs.setOpaque(true);
        tabs.setFocusable(false);
        tabs.setBorder(BorderFactory.createEmptyBorder());
        tabs.setUI(new javax.swing.plaf.basic.BasicTabbedPaneUI() {
            @Override
            protected void installDefaults() {
                super.installDefaults();
                tabAreaInsets = new java.awt.Insets(6, 18, 0, 18);
                tabInsets = new java.awt.Insets(9, 18, 9, 18);
                selectedTabPadInsets = new java.awt.Insets(0, 0, 0, 0);
                contentBorderInsets = new java.awt.Insets(1, 0, 0, 0);
            }

            @Override
            protected void paintTabBackground(java.awt.Graphics g, int tabPlacement,
                                              int tabIndex, int x, int y, int w, int h,
                                              boolean isSelected) {
                g.setColor(isSelected ? ChatStyle.BACKGROUND : ChatStyle.PANEL);
                g.fillRect(x, y, w, h);
                if (isSelected) {
                    g.setColor(ChatStyle.ACCENT);
                    g.fillRect(x, y + h - 2, w, 2);
                }
            }

            @Override
            protected void paintTabBorder(java.awt.Graphics g, int tabPlacement,
                                          int tabIndex, int x, int y, int w, int h,
                                          boolean isSelected) {
                // Keep tabs flat and borderless to match the dark UI.
            }

            @Override
            protected void paintContentBorder(java.awt.Graphics g, int tabPlacement,
                                              int selectedIndex) {
                g.setColor(ChatStyle.BORDER);
                int top = calculateTabAreaHeight(tabPlacement, runCount, maxTabHeight);
                g.drawLine(0, top, tabPane.getWidth(), top);
            }

            @Override
            protected void paintFocusIndicator(java.awt.Graphics g, int tabPlacement,
                                               java.awt.Rectangle[] rects, int tabIndex,
                                               java.awt.Rectangle iconRect,
                                               java.awt.Rectangle textRect,
                                               boolean isSelected) {
                // No dotted focus box.
            }
        });

        tabs.addTab("Chat", buildConversation());
        liveStreamPanel = new LiveStreamPanel(
                this::requestStream,
                this::stopStream,
                this::sendStreamUpdate);
        tabs.addTab("Live Stream", liveStreamPanel);

        tabs.setBackgroundAt(0, ChatStyle.PANEL);
        tabs.setForegroundAt(0, ChatStyle.TEXT);
        tabs.setBackgroundAt(1, ChatStyle.PANEL);
        tabs.setForegroundAt(1, ChatStyle.TEXT);
        return tabs;
    }

    private JPanel buildConversation() {
        JPanel conversation = ChatStyle.panel(new BorderLayout(), ChatStyle.BACKGROUND);
        JPanel channel = ChatStyle.panel(new BorderLayout(0, 4), ChatStyle.BACKGROUND);
        channel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, ChatStyle.BORDER),
                BorderFactory.createEmptyBorder(16, 22, 13, 22)));
        channel.add(ChatStyle.label("#  lobby", 16, ChatStyle.TEXT, true), BorderLayout.NORTH);
        channel.add(connectionText, BorderLayout.SOUTH);
        conversation.add(channel, BorderLayout.NORTH);

        transcript = new MessageTranscript(username.getText().trim());
        transcript.addSystemMessage("Messages from your UDP session will appear here.", false);
        conversation.add(MessageTranscript.scrollPane(transcript), BorderLayout.CENTER);

        JPanel composer = ChatStyle.panel(new BorderLayout(10, 0), ChatStyle.BACKGROUND);
        composer.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, ChatStyle.BORDER),
                BorderFactory.createEmptyBorder(14, 20, 18, 20)));
        message.setEnabled(false);
        sendButton = ChatStyle.button("Send", true);
        sendButton.setEnabled(false);
        composer.add(message, BorderLayout.CENTER);
        composer.add(sendButton, BorderLayout.EAST);
        conversation.add(composer, BorderLayout.SOUTH);

        connectButton.addActionListener(event -> connect());
        disconnectButton.addActionListener(event -> disconnect());
        sendButton.addActionListener(event -> sendMessage());
        message.addActionListener(event -> sendMessage());
        return conversation;
    }

    private JPanel fieldGroup(String title, JTextField input) {
        JPanel group = ChatStyle.panel(new BorderLayout(0, 5), ChatStyle.PANEL);
        group.add(ChatStyle.label(title, 11, ChatStyle.MUTED, false), BorderLayout.NORTH);
        group.add(input, BorderLayout.CENTER);
        return group;
    }

    private void connect() {
        String name = username.getText().trim();
        String serverHost = host.getText().trim();
        String serverPort = port.getText().trim();
        if (name.isEmpty() || name.length() > 20 || name.indexOf('|') >= 0) {
            appendSystem("Username must be 1-20 characters without '|'", true);
            return;
        }
        connectButton.setEnabled(false);
        connectionText.setText("Sending join to " + serverHost + ":" + serverPort);
        Thread worker = new Thread(() -> {
            try {
                UDPClient newClient = new UDPClient(serverHost,
                        Integer.parseInt(serverPort), name);
                newClient.setMessageListener(null);
                newClient.setChatListener(this::handleChatMessage);
                newClient.setStreamListener(this::handleStreamSnapshot);
                newClient.connectForGui();
                client = newClient;
                SwingUtilities.invokeLater(() -> {
                    participants.clear();
                    participantModel.clear();
                    transcript.setLocalUsername(name);
                    addParticipant(name);
                    setConnected(true);
                    liveStreamPanel.applyState(true, StreamSnapshot.idle(""));
                    appendSystem("Join datagram sent to " + serverHost + ":" + serverPort
                            + "; waiting for server traffic", false);
                });
            } catch (NumberFormatException e) {
                SwingUtilities.invokeLater(() -> connectFailed("Invalid port"));
            } catch (IOException e) {
                SwingUtilities.invokeLater(() -> connectFailed(e.getMessage()));
            }
        }, "udp-client-connect");
        worker.setDaemon(true);
        worker.start();
    }

    private void connectFailed(String reason) {
        connectionText.setText("Join failed");
        status.setText("OFFLINE");
        status.setForeground(ChatStyle.ERROR);
        statusDot.setForeground(ChatStyle.ERROR);
        connectButton.setEnabled(true);
        appendSystem(reason, true);
    }

    private void disconnect() {
        UDPClient activeClient = client;
        client = null;
        setConnected(false);
        participants.clear();
        participantModel.clear();
        liveStreamPanel.applyState(false, StreamSnapshot.idle(""));
        updateStreamTabBadge(false, false);
        if (activeClient != null) {
            sendQueue.execute(activeClient::disconnect);
        }
        appendSystem("Disconnected", false);
    }

    private void setConnected(boolean connected) {
        status.setText(connected ? "CONNECTED" : "OFFLINE");
        status.setForeground(connected ? ChatStyle.ACCENT : ChatStyle.MUTED);
        statusDot.setForeground(connected ? ChatStyle.LIVE_GREEN : ChatStyle.MUTED);
        connectionText.setText(connected
                ? "Connected to " + host.getText().trim() + ":" + port.getText().trim()
                        + " as " + username.getText().trim()
                : "Not connected");
        connectButton.setEnabled(!connected);
        disconnectButton.setEnabled(connected);
        username.setEnabled(!connected);
        host.setEnabled(!connected);
        port.setEnabled(!connected);
        message.setEnabled(connected);
        sendButton.setEnabled(connected);
    }

    private void sendMessage() {
        String text = message.getText().trim();
        UDPClient activeClient = client;
        if (text.isEmpty() || activeClient == null) {
            return;
        }
        message.setText("");
        sendQueue.execute(() -> {
            if (!activeClient.sendMessage(text)) {
                SwingUtilities.invokeLater(() -> appendSystem("Message was not sent", true));
            }
        });
    }

    private void requestStream() {
        UDPClient activeClient = client;
        if (activeClient == null) {
            return;
        }
        liveStreamPanel.setRequesting();
        sendQueue.execute(activeClient::requestStream);
    }

    private void stopStream() {
        UDPClient activeClient = client;
        if (activeClient == null) {
            return;
        }
        sendQueue.execute(activeClient::stopStream);
    }

    private void sendStreamUpdate(String text) {
        UDPClient activeClient = client;
        if (activeClient == null) {
            return;
        }
        sendQueue.execute(() -> activeClient.sendStreamUpdate(text));
    }

    private void handleChatMessage(ChatMessage msg) {
        SwingUtilities.invokeLater(() -> {
            if (msg.type() == ChatMessage.Type.CHAT) {
                addParticipant(msg.sender());
                transcript.addChatMessage(msg);
                return;
            }
            if (msg.type() == ChatMessage.Type.SYSTEM) {
                Matcher system = SYSTEM_EVENT.matcher(msg.text());
                if (system.matches()) {
                    if ("joined".equals(system.group(2))) {
                        addParticipant(system.group(1));
                    } else {
                        removeParticipant(system.group(1));
                    }
                }
                transcript.addSystemMessage(msg.text(), false);
                return;
            }
            transcript.addSystemMessage(msg.text(), true);
            if (msg.text().startsWith("Connection lost")) {
                client = null;
                setConnected(false);
                participants.clear();
                participantModel.clear();
                liveStreamPanel.applyState(false, StreamSnapshot.idle("Connection lost."));
                updateStreamTabBadge(false, false);
            }
        });
    }

    private void handleStreamSnapshot(StreamSnapshot snapshot) {
        SwingUtilities.invokeLater(() -> {
            boolean connected = client != null;
            liveStreamPanel.applyState(connected, snapshot);
            updateStreamTabBadge(connected && snapshot.active(), snapshot.ownedByMe());
        });
    }

    private void updateStreamTabBadge(boolean active, boolean ownedByMe) {
        if (tabs == null) {
            return;
        }
        if (ownedByMe) {
            tabs.setTitleAt(STREAM_TAB_INDEX, "Live Stream ●");
            tabs.setForegroundAt(STREAM_TAB_INDEX, ChatStyle.LIVE_GREEN);
        } else if (active) {
            tabs.setTitleAt(STREAM_TAB_INDEX, "Live Stream ●");
            tabs.setForegroundAt(STREAM_TAB_INDEX, ChatStyle.ACCENT);
        } else {
            tabs.setTitleAt(STREAM_TAB_INDEX, "Live Stream");
            tabs.setForegroundAt(STREAM_TAB_INDEX, ChatStyle.TEXT);
        }
    }

    private void addParticipant(String name) {
        if (name != null && !name.isEmpty() && participants.add(name)) {
            participantModel.addElement(name);
        }
    }

    private void removeParticipant(String name) {
        if (participants.remove(name)) {
            participantModel.removeElement(name);
        }
    }

    private void appendSystem(String text, boolean error) {
        if (transcript != null) {
            transcript.addSystemMessage(text, error);
        }
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new UDPClientGUI().setVisible(true));
    }
}