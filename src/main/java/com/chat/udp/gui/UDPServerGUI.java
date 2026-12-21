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
import java.awt.GridLayout;

public class UDPServerGUI extends JFrame {
    private UDPServer server;
    private final JLabel status = new JLabel("Stopped");
    private final JLabel count = new JLabel("0");
    private final JLabel port = new JLabel("5001");
    private final DefaultListModel<String> clients = new DefaultListModel<>();
    private final JTextArea log = new JTextArea();

    public UDPServerGUI() {
        super("UDP Chat Server");
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        setSize(760, 500);
        setLocationRelativeTo(null);
        buildUI();
    }

    private void buildUI() {
        JButton start = new JButton("Start Server");
        JButton stop = new JButton("Stop Server");
        stop.setEnabled(false);

        JPanel controls = new JPanel();
        controls.add(start);
        controls.add(stop);

        JPanel statusPanel = new JPanel(new GridLayout(3, 2));
        statusPanel.setBorder(BorderFactory.createTitledBorder("Server Information"));
        statusPanel.add(new JLabel("Status:"));
        statusPanel.add(status);
        statusPanel.add(new JLabel("Listening port:"));
        statusPanel.add(port);
        statusPanel.add(new JLabel("Registered clients:"));
        statusPanel.add(count);

        JList<String> clientList = new JList<>(clients);
        JScrollPane clientScroll = new JScrollPane(clientList);
        clientScroll.setBorder(BorderFactory.createTitledBorder("Registered UDP Clients"));

        log.setEditable(false);
        JScrollPane logScroll = new JScrollPane(log);
        logScroll.setBorder(BorderFactory.createTitledBorder("Activity Log"));

        JPanel left = new JPanel(new BorderLayout());
        left.add(statusPanel, BorderLayout.NORTH);
        left.add(clientScroll, BorderLayout.CENTER);

        add(controls, BorderLayout.NORTH);
        add(left, BorderLayout.WEST);
        add(logScroll, BorderLayout.CENTER);

        start.addActionListener(event -> startServer(start, stop));
        stop.addActionListener(event -> stopServer(start, stop));

        Timer refreshTimer = new Timer(500, event -> refreshClientList());
        refreshTimer.start();
    }

    private void startServer(JButton start, JButton stop) {
        if (server != null && server.isRunning()) {
            return;
        }
        try {
            server = new UDPServer(UDPServer.PORT);
            server.setEventListener(this::appendLog);
            Thread serverThread = new Thread(server::start, "udp-server-thread");
            serverThread.setDaemon(true);
            serverThread.start();
            status.setText("Running");
            start.setEnabled(false);
            stop.setEnabled(true);
        } catch (Exception e) {
            appendLog("Could not start server: " + e.getMessage());
            status.setText("Error");
        }
    }

    private void stopServer(JButton start, JButton stop) {
        if (server != null) {
            server.shutdown();
        }
        status.setText("Stopped");
        count.setText("0");
        clients.clear();
        appendLog("UDP server stopped");
        start.setEnabled(true);
        stop.setEnabled(false);
    }

    private void refreshClientList() {
        if (server == null) {
            return;
        }
        DefaultListModel<String> next = new DefaultListModel<>();
        for (var client : server.getRegistry().snapshot()) {
            next.addElement(client.getUsername() + " "
                    + client.getAddress().getHostAddress()
                    + ":" + client.getPort());
        }
        SwingUtilities.invokeLater(() -> {
            clients.clear();
            for (int i = 0; i < next.size(); i++) {
                clients.addElement(next.get(i));
            }
            count.setText(String.valueOf(next.size()));
        });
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
