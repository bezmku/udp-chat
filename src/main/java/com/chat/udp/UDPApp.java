package com.chat.udp;

import com.chat.udp.gui.UDPClientGUI;
import com.chat.udp.gui.UDPServerGUI;

import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import java.awt.GridLayout;

public class UDPApp {
    public static void main(String[] args) {
        SwingUtilities.invokeLater(UDPApp::showLauncher);
    }

    private static void showLauncher() {
        JFrame frame = new JFrame("UDP Chat");
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.setSize(360, 170);
        frame.setLocationRelativeTo(null);

        JPanel panel = new JPanel(new GridLayout(3, 1, 8, 8));
        panel.add(new JLabel("UDP Chat Application", JLabel.CENTER));

        JButton server = new JButton("Open UDP Server");
        JButton client = new JButton("Open UDP Client");
        server.addActionListener(event -> new UDPServerGUI().setVisible(true));
        client.addActionListener(event -> new UDPClientGUI().setVisible(true));

        panel.add(server);
        panel.add(client);
        frame.add(panel);
        frame.setVisible(true);
    }
}
