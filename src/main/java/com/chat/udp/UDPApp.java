package com.chat.udp;

import com.chat.udp.gui.UDPClientGUI;
import com.chat.udp.gui.UDPServerGUI;

import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.BorderFactory;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.GridLayout;

public class UDPApp {
    public static void main(String[] args) {
        SwingUtilities.invokeLater(UDPApp::showLauncher);
    }

    private static void showLauncher() {
        JFrame frame = new JFrame("UDP Chat");
        frame.getContentPane().setBackground(new java.awt.Color(15, 20, 27));
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.setMinimumSize(new Dimension(460, 360));
        frame.setSize(500, 390);
        frame.setLocationRelativeTo(null);

        JPanel panel = new JPanel(new BorderLayout(0, 22));
        panel.setBackground(new java.awt.Color(15, 20, 27));
        panel.setBorder(BorderFactory.createEmptyBorder(34, 36, 34, 36));
        JPanel brand = new JPanel(new GridLayout(0, 1, 0, 8));
        brand.setOpaque(false);
        JLabel eyebrow = new JLabel("NETWORKING / REAL-TIME MESSAGING");
        eyebrow.setForeground(new java.awt.Color(255, 190, 92));
        eyebrow.setFont(new java.awt.Font("Dialog", java.awt.Font.BOLD, 10));
        JLabel title = new JLabel("UDP Chat");
        title.setForeground(new java.awt.Color(232, 239, 245));
        title.setFont(new java.awt.Font("Dialog", java.awt.Font.BOLD, 28));
        JLabel subtitle = new JLabel("Choose where you want to connect.");
        subtitle.setForeground(new java.awt.Color(145, 161, 174));
        subtitle.setFont(new java.awt.Font("Dialog", java.awt.Font.PLAIN, 13));
        brand.add(eyebrow);
        brand.add(title);
        brand.add(subtitle);
        panel.add(brand, BorderLayout.NORTH);

        JButton server = launcherButton("Start a server", false);
        JButton client = launcherButton("Join a conversation", true);
        server.addActionListener(event -> new UDPServerGUI().setVisible(true));
        client.addActionListener(event -> new UDPClientGUI().setVisible(true));

        JPanel actions = new JPanel(new GridLayout(2, 1, 0, 10));
        actions.setOpaque(false);
        actions.add(client);
        actions.add(server);
        panel.add(actions, BorderLayout.CENTER);
        frame.add(panel);
        frame.setVisible(true);
    }

    private static JButton launcherButton(String text, boolean primary) {
        JButton button = new JButton(text);
        button.setFont(new java.awt.Font("Dialog", java.awt.Font.BOLD, 14));
        button.setForeground(primary ? new java.awt.Color(37, 27, 14)
                : new java.awt.Color(232, 239, 245));
        button.setBackground(primary ? new java.awt.Color(255, 190, 92)
                : new java.awt.Color(29, 39, 50));
        button.setFocusPainted(false);
        button.setBorder(BorderFactory.createEmptyBorder(16, 18, 16, 18));
        return button;
    }
}
