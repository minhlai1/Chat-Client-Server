package com.mycompany.bai4.util;

import com.mycompany.bai4.ui.MessageReactionBar;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Arc2D;
import java.awt.geom.GeneralPath;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Thanh nút hành động nhanh cạnh bong bóng tin nhắn (Trả lời ❞, Chuyển tiếp ↪, Thêm ⋯)
 * và điều phối ẩn/hiện đồng bộ cùng nút thả cảm xúc khi di chuột vào tin nhắn.
 */
public class MessageHoverActions {

    private final MessageReactionBar reactionBar;
    private final Runnable onReplyAction;
    private final Runnable onForwardAction;
    private final Consumer<Component> onMoreClicked;

    private final JPanel sidePanel;
    private final JLabel replyButton;
    private final JLabel forwardButton;
    private final JLabel moreButton;

    private final Set<Component> hoveredComps = new HashSet<>();
    private final javax.swing.Timer hideTimer;
    private boolean contextMenuOpen = false;
    private boolean recalled = false;

    public MessageHoverActions(boolean isSelf,
                               MessageReactionBar reactionBar,
                               Runnable onReplyAction,
                               Runnable onForwardAction,
                               Consumer<Component> onMoreClicked) {
        this.reactionBar = reactionBar;
        this.onReplyAction = onReplyAction;
        this.onForwardAction = onForwardAction;
        this.onMoreClicked = onMoreClicked;

        this.sidePanel = new JPanel(new FlowLayout(isSelf ? FlowLayout.RIGHT : FlowLayout.LEFT, 4, 1));
        this.sidePanel.setOpaque(false);
        Dimension fixedSize = new Dimension(92, 26);
        this.sidePanel.setPreferredSize(fixedSize);
        this.sidePanel.setMinimumSize(fixedSize);
        this.sidePanel.setMaximumSize(fixedSize);

        this.replyButton = createSideButton("Trả lời", this::paintQuoteIcon, () -> {
            if (!recalled && this.onReplyAction != null) {
                this.onReplyAction.run();
            }
        });
        this.forwardButton = createSideButton("Chuyển tiếp", this::paintForwardIcon, () -> {
            if (!recalled && this.onForwardAction != null) {
                this.onForwardAction.run();
            }
        });
        this.moreButton = createMoreButton();

        this.sidePanel.add(this.replyButton);
        this.sidePanel.add(this.forwardButton);
        this.sidePanel.add(this.moreButton);

        // Ẩn mặc định tất cả nút (kể cả nút thả cảm xúc) khi chưa di chuột vào tin nhắn
        this.replyButton.setVisible(false);
        this.forwardButton.setVisible(false);
        this.moreButton.setVisible(false);
        this.reactionBar.getTriggerButton().setVisible(false);

        this.hideTimer = new javax.swing.Timer(180, e -> {
            if (!hoveredComps.isEmpty() || this.reactionBar.isPopupOpen() || contextMenuOpen) {
                return;
            }
            hideAllControls();
        });
        this.hideTimer.setRepeats(false);

        this.reactionBar.setOnPopupClosed(this::scheduleHide);
        registerHoverTargets(this.sidePanel, this.replyButton, this.forwardButton, this.moreButton,
                this.reactionBar.getTriggerButton());
    }

    public JPanel getSidePanel() {
        return sidePanel;
    }

    public JLabel getReplyButton() {
        return replyButton;
    }

    public JLabel getForwardButton() {
        return forwardButton;
    }

    public JLabel getMoreButton() {
        return moreButton;
    }

    public void setRecalled(boolean recalled) {
        this.recalled = recalled;
        if (recalled) {
            replyButton.setVisible(false);
            forwardButton.setVisible(false);
            reactionBar.getTriggerButton().setVisible(false);
        }
        sidePanel.repaint();
    }

    public void setContextMenuOpen(boolean open) {
        this.contextMenuOpen = open;
        if (!open) {
            scheduleHide();
        } else {
            hideTimer.stop();
        }
    }

    /**
     * Đăng ký các vùng theo dõi chuột. Chỉ bắt mouseEntered/mouseExited
     * để không cản trở sự kiện click hoặc tooltip trên các thành phần con.
     */
    public void registerHoverTargets(Component... comps) {
        if (comps == null) return;
        for (Component c : comps) {
            if (c == null) continue;
            c.addMouseListener(new MouseAdapter() {
                @Override
                public void mouseEntered(MouseEvent e) {
                    hoveredComps.add(c);
                    showControls();
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    hoveredComps.remove(c);
                    scheduleHide();
                }
            });
        }
    }

    private void showControls() {
        hideTimer.stop();
        moreButton.setVisible(true);
        if (!recalled) {
            if (onReplyAction != null) {
                replyButton.setVisible(true);
            }
            if (onForwardAction != null) {
                forwardButton.setVisible(true);
            }
            reactionBar.getTriggerButton().setVisible(true);
        }
        sidePanel.revalidate();
        sidePanel.repaint();
    }

    private void scheduleHide() {
        hideTimer.restart();
    }

    private void hideAllControls() {
        replyButton.setVisible(false);
        forwardButton.setVisible(false);
        moreButton.setVisible(false);
        reactionBar.getTriggerButton().setVisible(false);
        sidePanel.revalidate();
        sidePanel.repaint();
    }

    @FunctionalInterface
    private interface VectorGlyphPainter {
        void paint(Graphics2D g2, int w, int h, Color fg);
    }

    private JLabel createSideButton(String tooltip, VectorGlyphPainter painter, Runnable onClick) {
        final boolean[] hovered = {false};
        JLabel btn = new JLabel() {
            @Override
            protected void paintComponent(Graphics g) {
                int w = getWidth(), h = getHeight();
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(hovered[0] ? ChatColor.HOVER_BTN_HOVER_BG : ChatColor.HOVER_BTN_BG);
                g2.fillOval(0, 0, w - 1, h - 1);
                g2.setColor(hovered[0] ? ChatColor.ACCENT : ChatColor.HOVER_BTN_BORDER);
                g2.drawOval(0, 0, w - 1, h - 1);

                Color fg = hovered[0] ? FluentIcons.ICON_ACTIVE : FluentIcons.ICON_DEFAULT;
                painter.paint(g2, w, h, fg);
                g2.dispose();
            }
        };
        btn.setPreferredSize(new Dimension(24, 24));
        btn.setToolTipText(tooltip);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btn.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseEntered(MouseEvent e) {
                hovered[0] = true;
                btn.repaint();
            }

            @Override
            public void mouseExited(MouseEvent e) {
                hovered[0] = false;
                btn.repaint();
            }

            @Override
            public void mousePressed(MouseEvent e) {
                if (SwingUtilities.isLeftMouseButton(e) && onClick != null) {
                    onClick.run();
                }
            }
        });
        return btn;
    }

    private JLabel createMoreButton() {
        final boolean[] hovered = {false};
        Icon normalIcon = FluentIcons.of(FluentIcons.Type.MORE, 14, FluentIcons.ICON_DEFAULT, false);
        Icon hoverIcon  = FluentIcons.of(FluentIcons.Type.MORE, 14, FluentIcons.ICON_ACTIVE, true);

        JLabel btn = new JLabel(normalIcon, SwingConstants.CENTER) {
            @Override
            protected void paintComponent(Graphics g) {
                int w = getWidth(), h = getHeight();
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(hovered[0] ? ChatColor.HOVER_BTN_HOVER_BG : ChatColor.HOVER_BTN_BG);
                g2.fillOval(0, 0, w - 1, h - 1);
                g2.setColor(hovered[0] ? ChatColor.ACCENT : ChatColor.HOVER_BTN_BORDER);
                g2.drawOval(0, 0, w - 1, h - 1);
                g2.dispose();
                super.paintComponent(g);
            }
        };
        btn.setPreferredSize(new Dimension(24, 24));
        btn.setToolTipText("Thêm");
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btn.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseEntered(MouseEvent e) {
                hovered[0] = true;
                btn.setIcon(hoverIcon);
                btn.repaint();
            }

            @Override
            public void mouseExited(MouseEvent e) {
                hovered[0] = false;
                btn.setIcon(normalIcon);
                btn.repaint();
            }

            @Override
            public void mousePressed(MouseEvent e) {
                if (SwingUtilities.isLeftMouseButton(e) && onMoreClicked != null) {
                    onMoreClicked.accept(btn);
                }
            }
        });
        return btn;
    }

    /** Vẽ dấu ngoặc kép đóng ❞ kiểu Zalo cho nút Trả lời. */
    private void paintQuoteIcon(Graphics2D g2, int w, int h, Color fg) {
        g2.setColor(fg);
        int cx = w / 2;
        int cy = h / 2;
        int[] xs = {cx - 5, cx + 1};
        for (int qx : xs) {
            g2.fillOval(qx, cy - 4, 4, 4);
            g2.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.draw(new Arc2D.Float(qx - 1f, cy - 3.5f, 4.5f, 6.5f, 15, -105, Arc2D.OPEN));
        }
    }

    /** Vẽ mũi tên cong hướng sang phải ↪ cho nút Chuyển tiếp. */
    private void paintForwardIcon(Graphics2D g2, int w, int h, Color fg) {
        g2.setColor(fg);
        g2.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        float cx = w / 2f;
        float cy = h / 2f;

        GeneralPath shaft = new GeneralPath();
        shaft.moveTo(cx - 4.5f, cy + 3.5f);
        shaft.quadTo(cx - 4.5f, cy - 1.5f, cx + 0.5f, cy - 1.5f);
        shaft.lineTo(cx + 4.5f, cy - 1.5f);
        g2.draw(shaft);

        GeneralPath head = new GeneralPath();
        head.moveTo(cx + 1.8f, cy - 4.3f);
        head.lineTo(cx + 5.0f, cy - 1.5f);
        head.lineTo(cx + 1.8f, cy + 1.3f);
        g2.draw(head);
    }
}
