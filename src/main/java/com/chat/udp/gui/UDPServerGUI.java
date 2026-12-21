package com.chat.udp.gui;

import com.chat.udp.server.UDPServer;

import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;

public class UDPServerGUI extends JFrame {
    private UDPServer server;
    private final JLabel status = ChatStyle.label("STOPPED", 11, ChatStyle.MUTED, true);
    private final JLabel count = ChatStyle.label("0", 18, ChatStyle.TEXT, true);
    private final JLabel activeStream = ChatStyle.label("None", 13, ChatStyle.MUTED, true);
    private final JLabel address = ChatStyle.label("0.0.0.0:5001", 13, ChatStyle.TEXT, true);
    private final DefaultListModel<String> clients = new DefaultListModel<>();
    private final JTextArea log = new JTextArea();
    private final JButton start = ChatStyle.button("Start server", true);
    private final JButton stop = ChatStyle.button("Stop server", false);
    private final Timer refreshTimer;

    public UDPServerGUI() {
        super("UDP Chat | Server");
        ChatStyle.install(this);
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        setMinimumSize(new Dimension(830, 560));
        setSize(1000, 670);
        setLocationRelativeTo(null);
        buildUI();
        refreshTimer = new Timer(500, event -> refreshClientList());
        refreshTimer.start();
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent event) {
                refreshTimer.stop();
                if (server != null) server.shutdown();
            }
        });
    }

    private void buildUI() {
        JPanel root = ChatStyle.panel(new BorderLayout(), ChatStyle.BACKGROUND);
        root.add(buildHeader(), BorderLayout.NORTH);
        root.add(buildSidebar(), BorderLayout.WEST);
        root.add(buildLog(), BorderLayout.CENTER);
        setContentPane(root);
        start.addActionListener(event -> startServer());
        stop.addActionListener(event -> stopServer());
    }

    private JPanel buildHeader() {
        JPanel header = ChatStyle.panel(new BorderLayout(), ChatStyle.PANEL);
        header.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, ChatStyle.BORDER),
                BorderFactory.createEmptyBorder(17, 24, 17, 24)));
        JPanel title = ChatStyle.panel(new FlowLayout(FlowLayout.LEFT, 0, 0), ChatStyle.PANEL);
        title.add(ChatStyle.label("UDP", 12, ChatStyle.ACCENT, true));
        title.add(ChatStyle.label("  Chat server", 20, ChatStyle.TEXT, true));
        header.add(title, BorderLayout.WEST);
        JPanel actions = ChatStyle.panel(new FlowLayout(FlowLayout.RIGHT, 8, 0), ChatStyle.PANEL);
        actions.add(start);
        stop.setEnabled(false);
        actions.add(stop);
        header.add(actions, BorderLayout.EAST);
        return header;
    }

    private JPanel buildSidebar() {
        JPanel sidebar = ChatStyle.panel(new BorderLayout(0, 18), ChatStyle.PANEL);
        sidebar.setPreferredSize(new Dimension(300, 0));
        sidebar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 0, 1, ChatStyle.BORDER),
                BorderFactory.createEmptyBorder(22, 18, 18, 18)));
        JPanel information = ChatStyle.surface(new GridLayout(0, 1, 0, 10));
        information.setBorder(BorderFactory.createEmptyBorder(16, 15, 16, 15));
        information.add(ChatStyle.eyebrow("Server status"));
        information.add(status);
        information.add(ChatStyle.eyebrow("Listen address"));
        information.add(address);
        information.add(ChatStyle.eyebrow("Registered clients"));
        information.add(count);
        information.add(ChatStyle.eyebrow("Active live stream"));
        information.add(activeStream);

        JPanel roster = ChatStyle.panel(new BorderLayout(0, 10), ChatStyle.PANEL);
        roster.add(ChatStyle.eyebrow("Registered clients"), BorderLayout.NORTH);
        JList<String> clientList = new JList<>(clients);
        clientList.setBackground(ChatStyle.PANEL);
        clientList.setForeground(ChatStyle.TEXT);
        clientList.setFont(new java.awt.Font("Dialog", java.awt.Font.PLAIN, 12));
        clientList.setFixedCellHeight(36);
        clientList.setBorder(BorderFactory.createEmptyBorder(4, 5, 4, 5));
        JScrollPane clientScroll = new JScrollPane(clientList);
        clientScroll.setBorder(null);
        clientScroll.getViewport().setBackground(ChatStyle.PANEL);
        roster.add(clientScroll, BorderLayout.CENTER);
        sidebar.add(information, BorderLayout.NORTH);
        sidebar.add(roster, BorderLayout.CENTER);
        return sidebar;
    }

    private JPanel buildLog() {
        JPanel activity = ChatStyle.panel(new BorderLayout(0, 10), ChatStyle.BACKGROUND);
        JPanel heading = ChatStyle.panel(new BorderLayout(), ChatStyle.BACKGROUND);
        heading.setBorder(BorderFactory.createEmptyBorder(23, 24, 10, 24));
        heading.add(ChatStyle.label("Activity", 16, ChatStyle.TEXT, true), BorderLayout.WEST);
        activity.add(heading, BorderLayout.NORTH);
        log.setEditable(false);
        log.setFont(new java.awt.Font("Monospaced", java.awt.Font.PLAIN, 12));
        log.setForeground(new java.awt.Color(184, 199, 210));
        log.setBackground(ChatStyle.BACKGROUND);
        log.setCaretColor(ChatStyle.ACCENT);
        log.setBorder(BorderFactory.createEmptyBorder(10, 16, 10, 16));
        JScrollPane logScroll = new JScrollPane(log);
        logScroll.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, ChatStyle.BORDER));
        logScroll.getViewport().setBackground(ChatStyle.BACKGROUND);
        activity.add(logScroll, BorderLayout.CENTER);
        return activity;
    }

    private void startServer() {
        if (server != null && server.isRunning()) return;
        start.setEnabled(false);
        status.setText("STARTING");
        status.setForeground(ChatStyle.ACCENT);
        appendLog("Starting UDP listener on port 5001...");
        Thread startup = new Thread(() -> {
            try {
                UDPServer newServer = new UDPServer(UDPServer.PORT);
                newServer.setEventListener(this::appendLog);
                server = newServer;
                Thread serverThread = new Thread(newServer::start, "udp-server-thread");
                serverThread.setDaemon(true);
                serverThread.start();
                SwingUtilities.invokeLater(() -> {
                    status.setText("RUNNING");
                    start.setEnabled(false);
                    stop.setEnabled(true);
                    appendLog("UDP server listening on 0.0.0.0:5001");
                });
            } catch (Exception e) {
                SwingUtilities.invokeLater(() -> {
                    status.setText("ERROR");
                    status.setForeground(ChatStyle.ERROR);
                    start.setEnabled(true);
                    appendLog("Could not start server: " + e.getMessage());
                });
            }
        }, "udp-server-startup");
        startup.setDaemon(true);
        startup.start();
    }

    private void stopServer() {
        UDPServer activeServer = server;
        server = null;
        if (activeServer != null) activeServer.shutdown();
        status.setText("STOPPED");
        status.setForeground(ChatStyle.MUTED);
        count.setText("0");
        activeStream.setText("None");
        activeStream.setForeground(ChatStyle.MUTED);
        clients.clear();
        appendLog("UDP server stopped");
        start.setEnabled(true);
        stop.setEnabled(false);
    }

    private void refreshClientList() {
        UDPServer activeServer = server;
        if (activeServer == null) return;
        DefaultListModel<String> next = new DefaultListModel<>();
        for (var client : activeServer.getRegistry().snapshot()) {
            next.addElement(client.getUsername() + "  "
                    + client.getAddress().getHostAddress() + ":" + client.getPort());
        }
        clients.clear();
        for (int i = 0; i < next.size(); i++) clients.addElement(next.get(i));
        count.setText(String.valueOf(next.size()));
        var stream = activeServer.getStreamStatus();
        if (stream.active()) {
            activeStream.setText(stream.owner() + " (session " + stream.sessionId() + ")");
            activeStream.setForeground(ChatStyle.LIVE_GREEN);
        } else {
            activeStream.setText("None");
            activeStream.setForeground(ChatStyle.MUTED);
        }
    }

    private void appendLog(String message) {
        SwingUtilities.invokeLater(() -> {
            log.append(message + "\n");
            log.setCaretPosition(log.getDocument().getLength());
        });
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new UDPServerGUI().setVisible(true));
    }
}