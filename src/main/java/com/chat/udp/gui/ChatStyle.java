package com.chat.udp.gui;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.LayoutManager;
import java.awt.RenderingHints;

final class ChatStyle {
    static final Color BACKGROUND = new Color(15, 20, 27);
    static final Color PANEL = new Color(22, 29, 38);
    static final Color PANEL_RAISED = new Color(29, 39, 50);
    static final Color BORDER = new Color(42, 54, 68);
    static final Color TEXT = new Color(232, 239, 245);
    static final Color MUTED = new Color(145, 161, 174);
    static final Color ACCENT = new Color(255, 190, 92);
    static final Color ACCENT_DARK = new Color(68, 49, 27);
    static final Color ERROR = new Color(255, 139, 128);
    static final Color OUTGOING_BUBBLE = new Color(68, 51, 29);
    static final Color OUTGOING_BORDER = new Color(104, 78, 43);
    static final Color INCOMING_BUBBLE = new Color(29, 39, 50);
    static final Color INCOMING_BORDER = new Color(46, 60, 76);
    static final Color INCOMING_NAME = new Color(138, 194, 232);
    static final Color SYSTEM_PILL = new Color(24, 32, 42);
    static final Color ERROR_PILL = new Color(56, 30, 32);
    static final Color LIVE_GREEN = new Color(92, 204, 138);
    private static final Font BODY = new Font("Dialog", Font.PLAIN, 13);

    private ChatStyle() {}

    static void install(JFrame frame) {
        frame.getContentPane().setBackground(BACKGROUND);
    }

    static JPanel panel(LayoutManager layout, Color color) {
        JPanel panel = new JPanel(layout);
        panel.setBackground(color);
        panel.setForeground(TEXT);
        return panel;
    }

    static JPanel surface(LayoutManager layout) {
        return new SurfacePanel(layout, PANEL, null, 14);
    }

    static JPanel surface(LayoutManager layout, Color color) {
        return new SurfacePanel(layout, color, null, 14);
    }

    static JPanel surface(LayoutManager layout, Color color, Color border, int radius) {
        return new SurfacePanel(layout, color, border, radius);
    }

    static JLabel label(String text, int size, Color color, boolean bold) {
        JLabel label = new JLabel(text);
        label.setForeground(color);
        label.setFont(new Font("Dialog", bold ? Font.BOLD : Font.PLAIN, size));
        return label;
    }

    static JLabel eyebrow(String text) {
        return label(text.toUpperCase(), 10, MUTED, true);
    }

    static JTextField field(String value) {
        JTextField field = new JTextField(value);
        field.setFont(BODY);
        field.setForeground(TEXT);
        field.setCaretColor(ACCENT);
        field.setBackground(PANEL_RAISED);
        field.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER),
                BorderFactory.createEmptyBorder(9, 11, 9, 11)));
        field.setPreferredSize(new java.awt.Dimension(100, 38));
        return field;
    }

    static JButton button(String text, boolean primary) {
        return new RoundedButton(text, primary);
    }

    private static final class SurfacePanel extends JPanel {
        private final Color fill;
        private final Color border;
        private final int radius;

        private SurfacePanel(LayoutManager layout, Color fill, Color border, int radius) {
            super(layout);
            this.fill = fill;
            this.border = border;
            this.radius = radius;
            setOpaque(false);
            setForeground(TEXT);
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                    RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(fill);
            g.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, radius, radius);
            if (border != null) {
                g.setColor(border);
                g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, radius, radius);
            }
            g.dispose();
            super.paintComponent(graphics);
        }
    }

    private static final class RoundedButton extends JButton {
        private final boolean primary;

        private RoundedButton(String text, boolean primary) {
            super(text);
            this.primary = primary;
            setFont(new Font("Dialog", Font.BOLD, 13));
            setForeground(primary ? new Color(37, 27, 14) : TEXT);
            setContentAreaFilled(false);
            setFocusPainted(false);
            setBorderPainted(false);
            setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
            setBorder(BorderFactory.createEmptyBorder(10, 16, 10, 16));
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                    RenderingHints.VALUE_ANTIALIAS_ON);
            Color fill = primary ? ACCENT : PANEL_RAISED;
            if (!isEnabled()) {
                fill = primary ? new Color(137, 103, 58) : new Color(37, 46, 57);
            } else if (getModel().isPressed()) {
                fill = primary ? new Color(224, 155, 57) : new Color(40, 53, 67);
            } else if (getModel().isRollover()) {
                fill = primary ? new Color(255, 204, 126) : new Color(37, 49, 63);
            }
            g.setColor(fill);
            g.fillRoundRect(0, 0, getWidth(), getHeight(), 11, 11);
            g.dispose();
            super.paintComponent(graphics);
        }
    }
}