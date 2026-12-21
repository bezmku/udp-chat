package com.chat.udp.gui;

import com.chat.udp.server.UDPClient;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.GridLayout;
import java.io.IOException;

public class UDPClientGUI extends JFrame {
    private UDPClient client;
    private final JTextField username = new JTextField("Bob");
    private final JTextField host = new JTextField("127.0.0.1");
    private final JTextField port = new JTextField("5001");
    private final JTextField message = new JTextField();
    private final JLabel status = new JLabel("Disconnected");
    private final JTextArea chat = new JTextArea();

    public UDPClientGUI() {
        super("UDP Chat Client");
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        setSize(650, 520);
        setLocationRelativeTo(null);
        buildUI();
    }

    private void buildUI() {
        JPanel settings = new JPanel(new GridLayout(2, 4, 6, 6));
        settings.setBorder(BorderFactory.createTitledBorder("Connection"));
        settings.add(new JLabel("Username"));
        settings.add(username);
        settings.add(new JLabel("Server IP"));
        settings.add(host);
        settings.add(new JLabel("Port"));
        settings.add(port);
        settings.add(new JLabel("Status"));
        settings.add(status);

        JButton connect = new JButton("Connect");
        JButton disconnect = new JButton("Disconnect");
        JButton send = new JButton("Send");
        disconnect.setEnabled(false);
        send.setEnabled(false);

        JPanel controls = new JPanel(new BorderLayout(6, 6));
        controls.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));
        JPanel buttons = new JPanel();
        buttons.add(connect);
        buttons.add(disconnect);
        JPanel input = new JPanel(new BorderLayout(6, 6));
        input.add(message, BorderLayout.CENTER);
        input.add(send, BorderLayout.EAST);
        controls.add(buttons, BorderLayout.NORTH);
        controls.add(input, BorderLayout.CENTER);

        chat.setEditable(false);
        JScrollPane chatScroll = new JScrollPane(chat);
        chatScroll.setBorder(BorderFactory.createTitledBorder("Chat"));

        add(settings, BorderLayout.NORTH);
        add(chatScroll, BorderLayout.CENTER);
        add(controls, BorderLayout.SOUTH);

        connect.addActionListener(event -> connect(connect, disconnect, send));
        disconnect.addActionListener(event -> disconnect(connect, disconnect, send));
        send.addActionListener(event -> sendMessage());
        message.addActionListener(event -> sendMessage());
    }

    private void connect(JButton connect, JButton disconnect, JButton send) {
        String name = username.getText().trim();
        if (name.isEmpty() || name.length() > 20) {
            appendChat("[error] Username must be 1-20 characters");
            return;
        }
        connect.setEnabled(false);
        new Thread(() -> {
            try {
                client = new UDPClient(host.getText().trim(),
                        Integer.parseInt(port.getText().trim()),
                        name);
                client.setMessageListener(this::appendChat);
                client.connectForGui();
                SwingUtilities.invokeLater(() -> {
                    status.setText("Registered");
                    disconnect.setEnabled(true);
                    send.setEnabled(true);
                    appendChat("[*] Registered with the UDP server");
                });
            } catch (NumberFormatException e) {
                appendChat("[error] Invalid port");
                SwingUtilities.invokeLater(() -> connect.setEnabled(true));
            } catch (IOException e) {
                appendChat("[error] " + e.getMessage());
                SwingUtilities.invokeLater(() -> connect.setEnabled(true));
            }
        }, "udp-client-connect").start();
    }

    private void disconnect(JButton connect, JButton disconnect, JButton send) {
        if (client != null) {
            client.disconnect();
        }
        status.setText("Disconnected");
        connect.setEnabled(true);
        disconnect.setEnabled(false);
        send.setEnabled(false);
        appendChat("[*] Disconnected");
    }

    private void sendMessage() {
        String text = message.getText().trim();
        if (text.isEmpty()) {
            return;
        }
        if (client != null && client.sendMessage(text)) {
            message.setText("");
        } else {
            appendChat("[error] Message was not sent");
        }
    }

    private void appendChat(String text) {
        SwingUtilities.invokeLater(() -> {
            chat.append(text + "\n");
            chat.setCaretPosition(chat.getDocument().getLength());
        });
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new UDPClientGUI().setVisible(true));
    }
}
