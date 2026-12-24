package com.mycompany.bai4.util;

import com.mycompany.bai4.ui.MessageReactionBar;

import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.border.LineBorder;
import javax.swing.event.PopupMenuEvent;
import javax.swing.event.PopupMenuListener;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.function.BiConsumer;

public class ChatFile extends JPanel {

    private static final int ARC = 12;
    private static final int MAX_IMG_WIDTH  = 340;
    private static final int MAX_IMG_HEIGHT = 300;
    private final boolean isSelf;
    private final String fileName;
    private final String timeLabel;
    private final MessageReactionBar reactionBar;
    private final MessageHoverActions hoverActions;
    private boolean recalled;
    private String deliveryStatus;
    private boolean showDeliveryStatus = true;
    private boolean searchMatched = false;
    private boolean searchActive  = false;
    private JPanel statusRow;
    private JLabel statusLbl;
    private JComponent highlightTarget;
    private JLabel nameLbl;
    private JLabel sizeLbl;
    private JLabel statusTextLbl;
    private JLabel timeLbl;
    private JLabel recalledLbl;
    private JLabel recalledTimeLbl;
    private JButton folderBtn;
    private JButton openBtn;
    private boolean fileExistsOnDisk = false;
    private final Runnable onReplyAction;
    private final Runnable onForwardAction;
    private final Runnable onRecallAction;
    private final Runnable onDeleteForMeAction;

    public ChatFile(String name, long size, File file, boolean isSelf) {
        this(name, size, file, isSelf, java.time.LocalTime.now()
                .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm")), -1L, "", null, "");
    }

    public ChatFile(String name, long size, File file, boolean isSelf, String timeLabel) {
        this(name, size, file, isSelf, timeLabel, -1L, "", null, "");
    }

    public ChatFile(String name,
                    long size,
                    File file,
                    boolean isSelf,
                    String timeLabel,
                    long messageId,
                    String selfUsername,
                    BiConsumer<Long, String> onReactionToggle,
                    String initialReactions) {
        this(name, size, file, isSelf, timeLabel, messageId, selfUsername, onReactionToggle,
                initialReactions, "", false, null, null, null, null);
    }

    public ChatFile(String name,
                    long size,
                    File file,
                    boolean isSelf,
                    String timeLabel,
                    long messageId,
                    String selfUsername,
                    BiConsumer<Long, String> onReactionToggle,
                    String initialReactions,
                    String deliveryStatus,
                    boolean recalled,
                    Runnable onReplyAction,
                    Runnable onRecallAction,
                    Runnable onDeleteForMeAction) {
        this(name, size, file, isSelf, timeLabel, messageId, selfUsername, onReactionToggle,
                initialReactions, deliveryStatus, recalled,
                onReplyAction, onRecallAction, onDeleteForMeAction, null);
    }

    public ChatFile(String name,
                    long size,
                    File file,
                    boolean isSelf,
                    String timeLabel,
                    long messageId,
                    String selfUsername,
                    BiConsumer<Long, String> onReactionToggle,
                    String initialReactions,
                    String deliveryStatus,
                    boolean recalled,
                    Runnable onReplyAction,
                    Runnable onRecallAction,
                    Runnable onDeleteForMeAction,
                    Runnable onForwardAction) {
        this.isSelf = isSelf;
        this.fileName = name == null ? "" : name;
        this.timeLabel = timeLabel == null ? "" : timeLabel;
        this.recalled = recalled;
        this.deliveryStatus = deliveryStatus == null ? "" : deliveryStatus;
        this.onReplyAction = onReplyAction;
        this.onForwardAction = onForwardAction;
        this.onRecallAction = onRecallAction;
        this.onDeleteForMeAction = onDeleteForMeAction;

        setOpaque(false);
        setLayout(new BorderLayout(0, 0));

        this.reactionBar = new MessageReactionBar(messageId, isSelf, selfUsername, onReactionToggle);
        this.hoverActions = new MessageHoverActions(
                isSelf,
                this.reactionBar,
                onReplyAction,
                onForwardAction,
                invoker -> showMoreMenu(invoker, 0, invoker.getHeight())
        );

        if (recalled) {
            buildRecalledCard();
            return;
        }

        if (isImageFile(name) && file != null && file.exists()) {
            buildImagePreview(name, file, isSelf, timeLabel);
        } else {
            buildStandardFileCard(name, size, file, isSelf, timeLabel);
        }

        if (initialReactions != null && !initialReactions.isEmpty()) {
            reactionBar.updateReactionsFromSummary(initialReactions);
        }
    }

    public void setMessageId(long messageId) {
        reactionBar.setMessageId(messageId);
    }

    public long getMessageId() {
        return reactionBar.getMessageId();
    }

    public boolean isRecalled() {
        return recalled;
    }

    public String getFileName() {
        return fileName;
    }

    public void updateDeliveryStatus(String status) {
        if (status == null || status.isBlank() || recalled) return;
        this.deliveryStatus = status;
        refreshStatusPill();
        revalidate();
        repaint();
    }

    private JLabel buildStatusPillLabel() {
        JLabel pill = new JLabel("", SwingConstants.CENTER) {
            @Override
            protected void paintComponent(Graphics g) {
                Color bg = "seen".equals(ChatFile.this.deliveryStatus)
                        ? ChatColor.ACCENT : new Color(0x9AA2AC);
                ChatFonts.paintDeliveryStatusPill(g, this, bg);
            }
        };
        pill.setFont(ChatFonts.regular(10));
        pill.setForeground(Color.WHITE);
        pill.setBorder(new EmptyBorder(2, 8, 2, 8));
        return pill;
    }

    private void refreshStatusPill() {
        if (statusLbl == null) return;
        boolean show = isSelf && !recalled && !deliveryStatus.isEmpty();
        if (show) {
            String txt = formatStatusText(deliveryStatus);
            statusLbl.setText(txt);
            boolean visible = showDeliveryStatus && AppSettings.isShowDeliveryStatus() && !txt.isEmpty();
            statusLbl.setVisible(visible);
            if (statusRow != null) statusRow.setVisible(visible);
        } else {
            statusLbl.setText("");
            statusLbl.setVisible(false);
            if (statusRow != null) statusRow.setVisible(false);
        }
    }

    public void setShowDeliveryStatus(boolean show) {
        if (this.showDeliveryStatus == show) return;
        this.showDeliveryStatus = show;
        refreshStatusPill();
        revalidate();
        repaint();
    }

    public void refreshThemeAndSettings() {
        if (nameLbl != null) nameLbl.setForeground(ChatColor.TEXT_MAIN);
        if (sizeLbl != null) sizeLbl.setForeground(ChatColor.TEXT_SUB);
        if (statusTextLbl != null) {
            statusTextLbl.setForeground(fileExistsOnDisk
                    ? (ChatColor.isDarkMode() ? new Color(0x4ADE80) : new Color(0x2EA043))
                    : ChatColor.TEXT_SUB);
        }
        if (timeLbl != null) timeLbl.setForeground(ChatColor.TEXT_SUB);
        if (recalledLbl != null) recalledLbl.setForeground(ChatColor.TEXT_SUB);
        if (recalledTimeLbl != null) recalledTimeLbl.setForeground(ChatColor.TEXT_SUB);
        applyActionBtnStyle(folderBtn);
        applyActionBtnStyle(openBtn);
        refreshStatusPill();
        reactionBar.refreshTheme();
        revalidate();
        repaint();
    }

    public void markRecalled() {
        if (recalled) return;
        recalled = true;
        hoverActions.setRecalled(true);
        reactionBar.updateReactionsFromSummary("");
        buildRecalledCard();
        revalidate();
        repaint();
    }

    public void setSearchHighlight(boolean matched, boolean activeMatch) {
        this.searchMatched = matched;
        this.searchActive = activeMatch;
        if (highlightTarget != null) highlightTarget.repaint();
        repaint();
    }

    private static String formatStatusText(String status) {
        return switch (status) {
            case "seen" -> "✓✓ Đã xem";
            case "delivered" -> "✓✓ Đã nhận";
            case "sent" -> "✓ Đã gửi";
            default -> "";
        };
    }

    private JPanel wrapWithSideActions(JComponent bubbleComp) {
        JPanel row = new JPanel();
        row.setOpaque(false);
        row.setLayout(new BoxLayout(row, BoxLayout.X_AXIS));
        JPanel sidePanel = hoverActions.getSidePanel();
        sidePanel.setAlignmentY(Component.CENTER_ALIGNMENT);
        bubbleComp.setAlignmentY(Component.CENTER_ALIGNMENT);
        if (isSelf) {
            row.add(sidePanel);
            row.add(Box.createHorizontalStrut(6));
            row.add(bubbleComp);
        } else {
            row.add(bubbleComp);
            row.add(Box.createHorizontalStrut(6));
            row.add(sidePanel);
        }
        JPanel alignWrap = new JPanel(new FlowLayout(isSelf ? FlowLayout.RIGHT : FlowLayout.LEFT, 0, 0));
        alignWrap.setOpaque(false);
        alignWrap.add(row);
        hoverActions.registerHoverTargets(row);
        return alignWrap;
    }

    private void buildRecalledCard() {
        removeAll();
        statusRow = null;
        statusLbl = null;
        highlightTarget = null;
        hoverActions.setRecalled(true);
        setBorder(new EmptyBorder(0, 2, 0, 4));

        JPanel recalledBody = new JPanel(new BorderLayout(0, 4)) {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(ChatColor.BG_SURFACE_ALT);
                g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, ARC, ARC);
                g2.setColor(ChatColor.DIVIDER);
                g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, ARC, ARC);
                g2.dispose();
                super.paintComponent(g);
            }
        };
        recalledBody.setOpaque(false);
        recalledBody.setBorder(new EmptyBorder(8, 12, 7, 16));
        recalledLbl = new JLabel("Tin nhắn đã được thu hồi");
        recalledLbl.setFont(ChatFonts.italic(13));
        recalledLbl.setForeground(ChatColor.TEXT_SUB);
        recalledLbl.setBorder(new EmptyBorder(0, 0, 0, 6));
        recalledBody.add(recalledLbl, BorderLayout.CENTER);
        if (!timeLabel.isEmpty()) {
            recalledTimeLbl = new JLabel(timeLabel);
            recalledTimeLbl.setFont(ChatFonts.regular(11));
            recalledTimeLbl.setForeground(ChatColor.TEXT_SUB);
            recalledBody.add(recalledTimeLbl, BorderLayout.SOUTH);
        }
        attachRightClickMenu(recalledBody);
        attachRightClickMenu(recalledLbl);
        hoverActions.registerHoverTargets(recalledBody, recalledLbl);
        add(wrapWithSideActions(recalledBody), BorderLayout.CENTER);
    }

    private void attachRightClickMenu(Component comp) {
        comp.addMouseListener(new MouseAdapter() {
            @Override public void mousePressed(MouseEvent e) {
                if (e.isPopupTrigger() || SwingUtilities.isRightMouseButton(e)) {
                    showContextMenu(comp, e.getX(), e.getY());
                }
            }
            @Override public void mouseReleased(MouseEvent e) {
                if (e.isPopupTrigger()) {
                    showContextMenu(comp, e.getX(), e.getY());
                }
            }
        });
    }

    private void showMoreMenu(Component invoker, int x, int y) {
        JPopupMenu menu = buildPopupMenu(false);
        if (menu.getComponentCount() > 0) {
            menu.show(invoker, x, y);
        }
    }

    private void showContextMenu(Component invoker, int x, int y) {
        JPopupMenu menu = buildPopupMenu(true);
        if (menu.getComponentCount() > 0) {
            menu.show(invoker, x, y);
        }
    }

    private JPopupMenu buildPopupMenu(boolean includeQuickActions) {
        JPopupMenu menu = new JPopupMenu();
        menu.addPopupMenuListener(new PopupMenuListener() {
            @Override public void popupMenuWillBecomeVisible(PopupMenuEvent e) {
                hoverActions.setContextMenuOpen(true);
            }
            @Override public void popupMenuWillBecomeInvisible(PopupMenuEvent e) {
                hoverActions.setContextMenuOpen(false);
            }
            @Override public void popupMenuCanceled(PopupMenuEvent e) {
                hoverActions.setContextMenuOpen(false);
            }
        });

        boolean hasId = getMessageId() > 0;
        if (includeQuickActions && hasId && !recalled && onReplyAction != null) {
            JMenuItem replyItem = new JMenuItem("Trả lời");
            replyItem.addActionListener(e -> onReplyAction.run());
            menu.add(replyItem);
        }
        if (includeQuickActions && !recalled && onForwardAction != null) {
            JMenuItem forwardItem = new JMenuItem("Chuyển tiếp");
            forwardItem.addActionListener(e -> onForwardAction.run());
            menu.add(forwardItem);
        }
        if (hasId && isSelf && !recalled && onRecallAction != null) {
            JMenuItem recallItem = new JMenuItem("Thu hồi");
            recallItem.addActionListener(e -> onRecallAction.run());
            menu.add(recallItem);
        }
        if (hasId && onDeleteForMeAction != null) {
            JMenuItem delItem = new JMenuItem("Xoá ở phía tôi");
            delItem.addActionListener(e -> onDeleteForMeAction.run());
            menu.add(delItem);
        }
        return menu;
    }

    public void updateReactions(String reactionSummary) {
        if (recalled) return;
        reactionBar.updateReactionsFromSummary(reactionSummary);
        revalidate();
        repaint();
    }

    public static boolean isImageFile(String filename) {
        if (filename == null) return false;
        String lower = filename.toLowerCase();
        return lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg")
                || lower.endsWith(".gif") || lower.endsWith(".webp") || lower.endsWith(".bmp");
    }

    // ── Chế độ 1: Hiển thị Hình ảnh trực tiếp kèm Message Reactions ───────────
    private void buildImagePreview(String name, File file, boolean isSelf, String timeLabel) {
        setBorder(new EmptyBorder(0, 2, 0, 4));
        try {
            BufferedImage orig = ImageIO.read(file);
            if (orig == null) {
                buildStandardFileCard(name, file.length(), file, isSelf, timeLabel);
                return;
            }

            int ow = orig.getWidth();
            int oh = orig.getHeight();
            double scale = Math.min(1.0, Math.min((double) MAX_IMG_WIDTH / ow, (double) MAX_IMG_HEIGHT / oh));
            int dw = Math.max(120, (int) Math.round(ow * scale));
            int dh = Math.max(90,  (int) Math.round(oh * scale));

            Image scaledImg = orig.getScaledInstance(dw, dh, Image.SCALE_SMOOTH);

            JPanel imgCanvas = new JPanel(null) {
                @Override
                protected void paintComponent(Graphics g) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    Shape clip = new RoundRectangle2D.Double(0, 0, dw, dh, 12, 12);
                    g2.setClip(clip);
                    g2.drawImage(scaledImg, 0, 0, dw, dh, this);

                    g2.setClip(null);
                    g2.setColor(new Color(0, 0, 0, 28));
                    g2.drawRoundRect(0, 0, dw - 1, dh - 1, 12, 12);

                    g2.setColor(new Color(0, 0, 0, 130));
                    g2.fillRoundRect(8, 8, 28, 18, 6, 6);
                    g2.setColor(Color.WHITE);
                    g2.setFont(ChatFonts.semibold(10));
                    g2.drawString("HD", 14, 21);
                    g2.dispose();
                }
            };
            imgCanvas.setOpaque(false);
            imgCanvas.setPreferredSize(new Dimension(dw, dh));
            imgCanvas.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            imgCanvas.setToolTipText("Nhấn để xem ảnh kích thước lớn (" + name + ")");
            imgCanvas.addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent e) {
                    if (SwingUtilities.isLeftMouseButton(e)) {
                        openImageViewer(name, file, orig);
                    }
                }
            });
            attachRightClickMenu(imgCanvas);
            highlightTarget = imgCanvas;

            JLabel triggerBtn = reactionBar.getTriggerButton();

            JLayeredPane layered = new JLayeredPane();
            imgCanvas.setBounds(0, 0, dw, dh);
            triggerBtn.setBounds(dw - 22, dh - 18, 22, 22);
            layered.setPreferredSize(new Dimension(dw + 4, dh + 4));
            layered.add(imgCanvas, JLayeredPane.DEFAULT_LAYER);
            layered.add(triggerBtn, JLayeredPane.PALETTE_LAYER);

            hoverActions.registerHoverTargets(layered, imgCanvas);

            add(wrapWithSideActions(layered), BorderLayout.CENTER);

            JPanel bottomStack = new JPanel();
            bottomStack.setOpaque(false);
            bottomStack.setLayout(new BoxLayout(bottomStack, BoxLayout.Y_AXIS));
            bottomStack.add(reactionBar.getPillsWrapper());

            if ((timeLabel != null && !timeLabel.isEmpty()) || isSelf) {
                JPanel timeRow = new JPanel(new FlowLayout(isSelf ? FlowLayout.RIGHT : FlowLayout.LEFT, 4, 2));
                timeRow.setOpaque(false);
                if (timeLabel != null && !timeLabel.isEmpty()) {
                    JLabel timePill = new JLabel(timeLabel, SwingConstants.CENTER) {
                        @Override
                        protected void paintComponent(Graphics g) {
                            Graphics2D g2 = (Graphics2D) g.create();
                            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                            g2.setColor(new Color(0x9AA2AC));
                            g2.fillRoundRect(0, 0, getWidth(), getHeight(), getHeight(), getHeight());
                            g2.dispose();
                            super.paintComponent(g);
                        }
                    };
                    timePill.setFont(ChatFonts.regular(10));
                    timePill.setForeground(Color.WHITE);
                    timePill.setBorder(new EmptyBorder(2, 8, 2, 8));
                    timeRow.add(timePill);
                }
                if (isSelf) {
                    statusRow = null;
                    statusLbl = buildStatusPillLabel();
                    timeRow.add(statusLbl);
                    refreshStatusPill();
                }
                bottomStack.add(timeRow);
            }
            add(bottomStack, BorderLayout.SOUTH);

        } catch (IOException ex) {
            buildStandardFileCard(name, file.length(), file, isSelf, timeLabel);
        }
    }

    public static void openImageViewer(String title, File file, BufferedImage image) {
        JDialog viewer = new JDialog((Frame) null, "Xem ảnh - " + title, true);
        viewer.setSize(900, 680);
        viewer.setLocationRelativeTo(null);
        viewer.setLayout(new BorderLayout());
        viewer.getContentPane().setBackground(new Color(0x18191A));

        JPanel topBar = new JPanel(new BorderLayout());
        topBar.setBackground(new Color(0x242526));
        topBar.setBorder(new EmptyBorder(10, 16, 10, 16));

        JLabel titleLbl = new JLabel(title + " (" + image.getWidth() + "x" + image.getHeight() + " px)");
        titleLbl.setFont(ChatFonts.semibold(14));
        titleLbl.setForeground(Color.WHITE);

        JPanel btnGroup = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        btnGroup.setOpaque(false);

        JButton openFolderBtn = new JButton("Mở thư mục");
        openFolderBtn.setFocusPainted(false);
        openFolderBtn.addActionListener(e -> {
            try { Desktop.getDesktop().open(file.getParentFile()); }
            catch (IOException ignored) {}
        });

        JButton closeBtn = new JButton("Đóng (ESC)");
        closeBtn.setFocusPainted(false);
        closeBtn.addActionListener(e -> viewer.dispose());

        btnGroup.add(openFolderBtn);
        btnGroup.add(closeBtn);

        topBar.add(titleLbl, BorderLayout.WEST);
        topBar.add(btnGroup, BorderLayout.EAST);

        JPanel canvas = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                int pw = getWidth() - 40;
                int ph = getHeight() - 40;
                double scale = Math.min(1.0, Math.min((double) pw / image.getWidth(), (double) ph / image.getHeight()));
                int w = (int) (image.getWidth() * scale);
                int h = (int) (image.getHeight() * scale);
                int x = (getWidth() - w) / 2;
                int y = (getHeight() - h) / 2;
                g2.drawImage(image, x, y, w, h, this);
                g2.dispose();
            }
        };
        canvas.setBackground(new Color(0x18191A));

        viewer.getRootPane().registerKeyboardAction(
                e -> viewer.dispose(),
                KeyStroke.getKeyStroke("ESCAPE"),
                JComponent.WHEN_IN_FOCUSED_WINDOW
        );

        viewer.add(topBar, BorderLayout.NORTH);
        viewer.add(canvas, BorderLayout.CENTER);
        viewer.setVisible(true);
    }

    /**
     * Mở tệp đính kèm bằng ứng dụng mặc định của hệ điều hành.
     */
    public static void openWithDesktop(File file) {
        if (file == null || !file.exists()) {
            JOptionPane.showMessageDialog(null,
                    "Tệp không tồn tại trên máy.",
                    "Không thể mở tệp", JOptionPane.WARNING_MESSAGE);
            return;
        }
        if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
            JOptionPane.showMessageDialog(null,
                    "Hệ thống không hỗ trợ mở tệp trực tiếp.",
                    "Không thể mở tệp", JOptionPane.WARNING_MESSAGE);
            return;
        }
        try {
            Desktop.getDesktop().open(file);
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(null,
                    "Không mở được tệp:\n" + ex.getMessage(),
                    "Lỗi mở tệp", JOptionPane.ERROR_MESSAGE);
        }
    }

    // ── Chế độ 2: Thẻ File đính kèm (DOCX, PDF, ZIP, XLSX...) ─────────────────
    private void buildStandardFileCard(String name, long size, File file, boolean isSelf, String timeLabel) {
        setBorder(new EmptyBorder(0, 2, 0, 4));

        JPanel cardBody = new JPanel(new BorderLayout(10, 6)) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                Color fill = searchActive ? new Color(0xFEF3C7)
                        : (searchMatched ? new Color(0xFEF9C3)
                        : (isSelf ? ChatColor.BUBBLE_SELF : ChatColor.BUBBLE_OTHER));
                Color border = searchActive ? new Color(0xF59E0B)
                        : (searchMatched ? new Color(0xFACC15)
                        : (isSelf ? ChatColor.BUBBLE_SELF_BORDER : ChatColor.BUBBLE_OTHER_BORDER));
                g2.setColor(fill);
                g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, ARC, ARC);
                g2.setColor(border);
                if (searchActive) g2.setStroke(new BasicStroke(1.8f));
                g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, ARC, ARC);
                g2.dispose();
                super.paintComponent(g);
            }
        };
        highlightTarget = cardBody;
        cardBody.setOpaque(false);
        cardBody.setBorder(new EmptyBorder(12, 12, 10, 12));
        cardBody.setPreferredSize(new Dimension(330, 84));

        JComponent fileBadge = buildFileTypeBadge(name);

        JPanel infoPanel = new JPanel();
        infoPanel.setLayout(new BoxLayout(infoPanel, BoxLayout.Y_AXIS));
        infoPanel.setOpaque(false);

        nameLbl = new JLabel(name);
        nameLbl.setFont(ChatFonts.semibold(13));
        nameLbl.setForeground(ChatColor.TEXT_MAIN);

        JPanel subRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        subRow.setOpaque(false);

        sizeLbl = new JLabel(formatSize(size) + "   ");
        sizeLbl.setFont(ChatFonts.regular(12));
        sizeLbl.setForeground(ChatColor.TEXT_SUB);

        boolean existsOnDisk = file != null && file.exists();
        fileExistsOnDisk = existsOnDisk;
        statusTextLbl = new JLabel(existsOnDisk ? "Đã có trên máy" : "Đang tải...");
        statusTextLbl.setFont(ChatFonts.regular(12));
        statusTextLbl.setForeground(existsOnDisk
                ? (ChatColor.isDarkMode() ? new Color(0x4ADE80) : new Color(0x2EA043))
                : ChatColor.TEXT_SUB);

        subRow.add(sizeLbl);
        subRow.add(statusTextLbl);

        infoPanel.add(nameLbl);
        infoPanel.add(Box.createVerticalStrut(4));
        infoPanel.add(subRow);

        if (timeLabel != null && !timeLabel.isEmpty()) {
            infoPanel.add(Box.createVerticalStrut(4));
            JPanel footerRow = new JPanel(new BorderLayout(8, 0));
            footerRow.setOpaque(false);
            timeLbl = new JLabel(timeLabel);
            timeLbl.setFont(ChatFonts.regular(11));
            timeLbl.setForeground(ChatColor.TEXT_SUB);
            footerRow.add(timeLbl, BorderLayout.WEST);
            infoPanel.add(footerRow);
        }

        JPanel actionBtns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 8));
        actionBtns.setOpaque(false);

        folderBtn = createVectorActionButton(true, "Mở thư mục chứa tệp");
        openBtn   = createVectorActionButton(false, "Mở tệp");

        folderBtn.setEnabled(existsOnDisk);
        openBtn.setEnabled(existsOnDisk);

        if (existsOnDisk) {
            folderBtn.addActionListener(e -> {
                try { Desktop.getDesktop().open(file.getParentFile()); }
                catch (IOException ex) { JOptionPane.showMessageDialog(null, "Không mở được thư mục:\n" + ex.getMessage()); }
            });
            openBtn.addActionListener(e -> openWithDesktop(file));

            MouseAdapter openCardListener = new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent e) {
                    if (SwingUtilities.isLeftMouseButton(e)) {
                        openWithDesktop(file);
                    }
                }
            };
            Cursor handCursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR);
            cardBody.setCursor(handCursor);
            fileBadge.setCursor(handCursor);
            infoPanel.setCursor(handCursor);
            cardBody.addMouseListener(openCardListener);
            fileBadge.addMouseListener(openCardListener);
            infoPanel.addMouseListener(openCardListener);
        }
        attachRightClickMenu(cardBody);
        attachRightClickMenu(fileBadge);
        attachRightClickMenu(infoPanel);

        actionBtns.add(folderBtn);
        actionBtns.add(openBtn);

        cardBody.add(fileBadge,  BorderLayout.WEST);
        cardBody.add(infoPanel,  BorderLayout.CENTER);
        cardBody.add(actionBtns, BorderLayout.EAST);

        JLabel triggerBtn = reactionBar.getTriggerButton();

        JLayeredPane layered = new JLayeredPane();
        int w = 330, h = 84;
        cardBody.setBounds(0, 0, w, h);
        triggerBtn.setBounds(w - 22, h - 18, 22, 22);

        layered.setPreferredSize(new Dimension(w + 4, h + 4));
        layered.add(cardBody, JLayeredPane.DEFAULT_LAYER);
        layered.add(triggerBtn, JLayeredPane.PALETTE_LAYER);

        hoverActions.registerHoverTargets(layered, cardBody, fileBadge, infoPanel, folderBtn, openBtn);

        add(wrapWithSideActions(layered), BorderLayout.CENTER);

        JPanel bottomStack = new JPanel();
        bottomStack.setOpaque(false);
        bottomStack.setLayout(new BoxLayout(bottomStack, BoxLayout.Y_AXIS));
        bottomStack.add(reactionBar.getPillsWrapper());

        if (isSelf) {
            statusRow = new JPanel(new FlowLayout(FlowLayout.RIGHT, 2, 2));
            statusRow.setOpaque(false);
            statusLbl = buildStatusPillLabel();
            statusRow.add(statusLbl);
            refreshStatusPill();
            bottomStack.add(statusRow);
        }
        add(bottomStack, BorderLayout.SOUTH);
    }

    private JButton createVectorActionButton(boolean isFolder, String tooltip) {
        FluentIcons.Type iconType = isFolder ? FluentIcons.Type.FOLDER_OPEN : FluentIcons.Type.DOWNLOAD;
        JButton btn = new JButton(FluentIcons.of(iconType, 15, FluentIcons.ICON_DEFAULT));
        btn.setRolloverIcon(FluentIcons.of(iconType, 15, FluentIcons.ICON_ACTIVE, true));
        btn.setToolTipText(tooltip);
        btn.setOpaque(false);
        btn.setFocusPainted(false);
        applyActionBtnStyle(btn);
        btn.setPreferredSize(new Dimension(28, 26));
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return btn;
    }

    private static void applyActionBtnStyle(JButton btn) {
        if (btn == null) return;
        btn.putClientProperty("FlatLaf.style", ChatColor.isDarkMode()
                ? "arc:6; background:#252830; hoverBackground:#323744; borderColor:#3C414D; borderWidth:1; focusWidth:0"
                : "arc:6; background:#FFFFFF; hoverBackground:#F1F5F9; borderColor:#D0D7DE; borderWidth:1; focusWidth:0");
    }

    public static JComponent buildFileTypeBadge(String filename) {
        String n = filename.toLowerCase();
        Color badgeColor;
        String label;

        if (n.endsWith(".doc") || n.endsWith(".docx")) {
            badgeColor = new Color(0x2B7CD3); label = "W";
        } else if (n.endsWith(".xls") || n.endsWith(".xlsx") || n.endsWith(".csv")) {
            badgeColor = new Color(0x217346); label = "X";
        } else if (n.endsWith(".ppt") || n.endsWith(".pptx")) {
            badgeColor = new Color(0xD24726); label = "P";
        } else if (n.endsWith(".pdf")) {
            badgeColor = new Color(0xE53935); label = "PDF";
        } else if (n.matches(".*\\.(zip|rar|7z|tar|gz)")) {
            badgeColor = new Color(0xF59E0B); label = "ZIP";
        } else if (isImageFile(n)) {
            badgeColor = new Color(0x00897B); label = "IMG";
        } else {
            badgeColor = new Color(0x546E7A); label = "FILE";
        }

        JPanel badge = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(badgeColor);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 8, 8);
                g2.setColor(Color.WHITE);
                g2.setFont(ChatFonts.bold(label.length() > 1 ? 11 : 16));
                FontMetrics fm = g2.getFontMetrics();
                int x = (getWidth() - fm.stringWidth(label)) / 2;
                int y = (getHeight() - fm.getHeight()) / 2 + fm.getAscent();
                g2.drawString(label, x, y);
                g2.dispose();
            }
        };
        badge.setOpaque(false);
        badge.setPreferredSize(new Dimension(40, 44));
        badge.setMinimumSize(new Dimension(40, 44));
        return badge;
    }

    public static String formatSize(long bytes) {
        if (bytes < 1024)               return bytes + " B";
        if (bytes < 1024 * 1024)        return String.format("%.2f KB", bytes / 1024.0);
        if (bytes < 1024 * 1024 * 1024) return String.format("%.2f MB", bytes / (1024.0 * 1024));
        return String.format("%.2f GB", bytes / (1024.0 * 1024 * 1024));
    }

    public static String getFileIcon(String name) {
        return "[Tệp]";
    }
}