package com.mycompany.bai4.util;

import com.mycompany.bai4.ui.MessageReactionBar;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.PopupMenuEvent;
import javax.swing.event.PopupMenuListener;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

public class ChatBubble extends JPanel {

    private static final int ARC = 12;
    private static final int MAX_WIDTH = 380;
    private final boolean isSelf;
    private final String rawText;
    private final String timeLabel;
    private final MessageReactionBar reactionBar;
    private final MessageHoverActions hoverActions;

    private boolean recalled;
    private String deliveryStatus;
    private boolean showDeliveryStatus = true;
    private boolean searchMatched = false;
    private boolean searchActive  = false;

    private JPanel bubbleBody;
    private JLayeredPane layered;
    private JPanel hoverRow;
    private JLabel triggerBtn;
    private JPanel statusRow;
    private JLabel statusLbl;
    private InlineMessagePanel messageContent;
    private JLabel timeLbl;
    private JLabel recalledLbl;
    private EmojiManager.SingleLineEmojiLabel quotePreviewLbl;

    private final Runnable onReplyAction;
    private final Runnable onForwardAction;
    private final Runnable onRecallAction;
    private final Runnable onDeleteForMeAction;
    private final Consumer<Long> onJumpToReply;

    public ChatBubble(String text, boolean isSelf) {
        this(text, isSelf, "", -1L, "", null, "");
    }

    public ChatBubble(String text, boolean isSelf, String timeLabel) {
        this(text, isSelf, timeLabel, -1L, "", null, "");
    }

    public ChatBubble(String text,
                      boolean isSelf,
                      String timeLabel,
                      long messageId,
                      String selfUsername,
                      BiConsumer<Long, String> onReactionToggle,
                      String initialReactions) {
        this(text, isSelf, timeLabel, messageId, selfUsername, onReactionToggle, initialReactions,
                false, -1L, null, null, "", null, null, null, null, null);
    }

    public ChatBubble(String text,
                      boolean isSelf,
                      String timeLabel,
                      long messageId,
                      String selfUsername,
                      BiConsumer<Long, String> onReactionToggle,
                      String initialReactions,
                      boolean recalled,
                      long replyToId,
                      String replySender,
                      String replyPreview,
                      String deliveryStatus,
                      Runnable onReplyAction,
                      Runnable onRecallAction,
                      Runnable onDeleteForMeAction,
                      Consumer<Long> onJumpToReply) {
        this(text, isSelf, timeLabel, messageId, selfUsername, onReactionToggle, initialReactions,
                recalled, replyToId, replySender, replyPreview, deliveryStatus,
                onReplyAction, onRecallAction, onDeleteForMeAction, onJumpToReply, null);
    }

    public ChatBubble(String text,
                      boolean isSelf,
                      String timeLabel,
                      long messageId,
                      String selfUsername,
                      BiConsumer<Long, String> onReactionToggle,
                      String initialReactions,
                      boolean recalled,
                      long replyToId,
                      String replySender,
                      String replyPreview,
                      String deliveryStatus,
                      Runnable onReplyAction,
                      Runnable onRecallAction,
                      Runnable onDeleteForMeAction,
                      Consumer<Long> onJumpToReply,
                      Runnable onForwardAction) {
        this.isSelf = isSelf;
        this.rawText = text == null ? "" : text;
        this.timeLabel = timeLabel == null ? "" : timeLabel;
        this.recalled = recalled;
        this.deliveryStatus = deliveryStatus == null ? "" : deliveryStatus;
        this.onReplyAction = onReplyAction;
        this.onForwardAction = onForwardAction;
        this.onRecallAction = onRecallAction;
        this.onDeleteForMeAction = onDeleteForMeAction;
        this.onJumpToReply = onJumpToReply;

        setOpaque(false);
        setLayout(new BorderLayout(0, 0));
        setBorder(new EmptyBorder(0, 2, 0, 4));

        bubbleBody = new JPanel(new BorderLayout(0, 4)) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                Color fill;
                Color border;
                if (searchActive) {
                    fill = new Color(0xFEF3C7);
                    border = new Color(0xF59E0B);
                } else if (searchMatched) {
                    fill = new Color(0xFEF9C3);
                    border = new Color(0xFACC15);
                } else if (ChatBubble.this.recalled) {
                    fill = ChatColor.BG_SURFACE_ALT;
                    border = ChatColor.DIVIDER;
                } else {
                    fill = isSelf ? ChatColor.BUBBLE_SELF : ChatColor.BUBBLE_OTHER;
                    border = isSelf ? ChatColor.BUBBLE_SELF_BORDER : ChatColor.BUBBLE_OTHER_BORDER;
                }
                g2.setColor(fill);
                g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, ARC, ARC);
                g2.setColor(border);
                if (searchActive) {
                    g2.setStroke(new BasicStroke(1.8f));
                }
                g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, ARC, ARC);
                g2.dispose();
                super.paintComponent(g);
            }
        };
        bubbleBody.setOpaque(false);
        bubbleBody.setBorder(new EmptyBorder(8, 12, 7, 12));

        reactionBar = new MessageReactionBar(messageId, isSelf, selfUsername, onReactionToggle);
        triggerBtn = reactionBar.getTriggerButton();
        hoverActions = new MessageHoverActions(
                isSelf,
                reactionBar,
                onReplyAction,
                onForwardAction,
                invoker -> showMoreMenu(invoker, 0, invoker.getHeight())
        );

        layered = new JLayeredPane();

        hoverRow = new JPanel();
        hoverRow.setOpaque(false);
        hoverRow.setLayout(new BoxLayout(hoverRow, BoxLayout.X_AXIS));
        JPanel sidePanel = hoverActions.getSidePanel();
        sidePanel.setAlignmentY(Component.CENTER_ALIGNMENT);
        layered.setAlignmentY(Component.CENTER_ALIGNMENT);
        if (isSelf) {
            hoverRow.add(sidePanel);
            hoverRow.add(Box.createHorizontalStrut(6));
            hoverRow.add(layered);
        } else {
            hoverRow.add(layered);
            hoverRow.add(Box.createHorizontalStrut(6));
            hoverRow.add(sidePanel);
        }
        hoverActions.registerHoverTargets(hoverRow, layered, bubbleBody);

        JPanel bottomStack = new JPanel();
        bottomStack.setOpaque(false);
        bottomStack.setLayout(new BoxLayout(bottomStack, BoxLayout.Y_AXIS));
        bottomStack.add(reactionBar.getPillsWrapper());

        statusRow = new JPanel(new FlowLayout(FlowLayout.RIGHT, 2, 2));
        statusRow.setOpaque(false);
        statusLbl = new JLabel("", SwingConstants.CENTER) {
            @Override
            protected void paintComponent(Graphics g) {
                Color bg = "seen".equals(ChatBubble.this.deliveryStatus)
                        ? ChatColor.ACCENT : new Color(0x9AA2AC);
                ChatFonts.paintDeliveryStatusPill(g, this, bg);
            }
        };
        statusLbl.setFont(ChatFonts.regular(10));
        statusLbl.setForeground(Color.WHITE);
        statusLbl.setBorder(new EmptyBorder(2, 8, 2, 8));
        statusRow.add(statusLbl);
        statusRow.setVisible(false);
        bottomStack.add(statusRow);

        if (recalled || "[RECALLED]".equals(this.rawText)) {
            this.recalled = true;
            buildRecalledContent();
        } else {
            buildNormalContent(this.rawText, replyToId, replySender, replyPreview);
            if (initialReactions != null && !initialReactions.isEmpty()) {
                reactionBar.updateReactionsFromSummary(initialReactions);
            }
            refreshStatusPill();
        }

        JPanel bubbleAlignWrap = new JPanel(new FlowLayout(isSelf ? FlowLayout.RIGHT : FlowLayout.LEFT, 0, 0));
        bubbleAlignWrap.setOpaque(false);
        bubbleAlignWrap.add(hoverRow);

        add(bubbleAlignWrap, BorderLayout.CENTER);
        add(bottomStack,     BorderLayout.SOUTH);
    }

    private void buildNormalContent(String text, long replyToId, String replySender, String replyPreview) {
        bubbleBody.removeAll();
        layered.removeAll();

        JPanel quoteBox = null;
        if (replyToId > 0 && replySender != null && !replySender.isBlank()) {
            quoteBox = buildQuotePanel(replyToId, replySender, replyPreview);
            bubbleBody.add(quoteBox, BorderLayout.NORTH);
        }

        Font msgFont = pickEmojiCapableFont(AppSettings.getMessageFontSize());
        Color fgColor = isSelf ? ChatColor.BUBBLE_SELF_TEXT : ChatColor.BUBBLE_OTHER_TEXT;

        List<EmojiManager.TextSegment> segments = EmojiManager.tokenizeMessage(text);
        int emojiOnlyCount = EmojiManager.countEmojisIfEmojiOnly(segments);
        int emojiPixelSize;
        if (emojiOnlyCount >= 1 && emojiOnlyCount <= 3) {
            emojiPixelSize = 34;
        } else if (emojiOnlyCount > 3) {
            emojiPixelSize = 24;
        } else {
            emojiPixelSize = 20;
        }

        messageContent = new InlineMessagePanel(
                segments, msgFont, fgColor, MAX_WIDTH, emojiPixelSize);
        bubbleBody.add(messageContent, BorderLayout.CENTER);

        JPanel footer = buildFooterPanel();
        if (footer != null) {
            bubbleBody.add(footer, BorderLayout.SOUTH);
        }

        attachContextMenu(bubbleBody);
        attachContextMenu(messageContent);

        relayoutLayered(true);
        hoverActions.registerHoverTargets(messageContent, quoteBox);
    }

    private JPanel buildQuotePanel(long replyToId, String replySender, String replyPreview) {
        String safePreview = truncateUnicodeSafe(
                replyPreview == null || replyPreview.isBlank() ? "[Tin nhắn]" : replyPreview, 42);
        JPanel quote = new JPanel(new BorderLayout(0, 2)) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(isSelf ? ChatColor.QUOTE_SELF_BG : ChatColor.QUOTE_OTHER_BG);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 8, 8);
                g2.setColor(ChatColor.ACCENT);
                g2.fillRoundRect(0, 0, 3, getHeight(), 3, 3);
                g2.dispose();
            }
        };
        quote.setOpaque(false);
        quote.setBorder(new EmptyBorder(5, 10, 5, 8));
        quote.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        JLabel senderLbl = new JLabel(replySender);
        senderLbl.setFont(ChatFonts.semibold(11));
        senderLbl.setForeground(ChatColor.ACCENT);

        quotePreviewLbl = new EmojiManager.SingleLineEmojiLabel(
                safePreview, ChatFonts.regular(12), ChatColor.TEXT_SUB, 14);

        quote.add(senderLbl, BorderLayout.NORTH);
        quote.add(quotePreviewLbl, BorderLayout.SOUTH);

        quote.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (SwingUtilities.isLeftMouseButton(e) && onJumpToReply != null) {
                    onJumpToReply.accept(replyToId);
                } else if (SwingUtilities.isRightMouseButton(e)) {
                    showContextPopup(quote, e.getX(), e.getY());
                }
            }
        });
        return quote;
    }

    private JPanel buildFooterPanel() {
        if (timeLabel.isEmpty()) return null;

        JPanel footer = new JPanel(new BorderLayout());
        footer.setOpaque(false);
        timeLbl = new JLabel(timeLabel);
        timeLbl.setFont(ChatFonts.regular(11));
        timeLbl.setForeground(ChatColor.TEXT_SUB);
        footer.add(timeLbl, BorderLayout.WEST);
        return footer;
    }

    private void refreshStatusPill() {
        if (statusRow == null || statusLbl == null) return;
        boolean show = isSelf && !recalled && !deliveryStatus.isEmpty();
        if (show) {
            statusLbl.setText(formatStatusText(deliveryStatus));
            statusRow.setVisible(showDeliveryStatus && AppSettings.isShowDeliveryStatus() && !statusLbl.getText().isEmpty());
        } else {
            statusLbl.setText("");
            statusRow.setVisible(false);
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
        if (!recalled && messageContent != null) {
            bubbleBody.remove(messageContent);
            Font msgFont = pickEmojiCapableFont(AppSettings.getMessageFontSize());
            Color fgColor = isSelf ? ChatColor.BUBBLE_SELF_TEXT : ChatColor.BUBBLE_OTHER_TEXT;
            List<EmojiManager.TextSegment> segments = EmojiManager.tokenizeMessage(rawText);
            int emojiOnlyCount = EmojiManager.countEmojisIfEmojiOnly(segments);
            int emojiPixelSize = (emojiOnlyCount >= 1 && emojiOnlyCount <= 3) ? 34 : (emojiOnlyCount > 3 ? 24 : 20);
            messageContent = new InlineMessagePanel(segments, msgFont, fgColor, MAX_WIDTH, emojiPixelSize);
            bubbleBody.add(messageContent, BorderLayout.CENTER);
            attachContextMenu(messageContent);
            hoverActions.registerHoverTargets(messageContent);
            relayoutLayered(true);
        }
        if (timeLbl != null) timeLbl.setForeground(ChatColor.TEXT_SUB);
        if (recalledLbl != null) recalledLbl.setForeground(ChatColor.TEXT_SUB);
        if (quotePreviewLbl != null) quotePreviewLbl.setForeground(ChatColor.TEXT_SUB);
        refreshStatusPill();
        reactionBar.refreshTheme();
        bubbleBody.revalidate();
        revalidate();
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

    private void buildRecalledContent() {
        bubbleBody.removeAll();
        layered.removeAll();
        hoverActions.setRecalled(true);
        refreshStatusPill();

        recalledLbl = new JLabel("Tin nhắn đã được thu hồi");
        recalledLbl.setFont(ChatFonts.italic(13));
        recalledLbl.setForeground(ChatColor.TEXT_SUB);
        recalledLbl.setBorder(new EmptyBorder(0, 0, 0, 6));
        bubbleBody.add(recalledLbl, BorderLayout.CENTER);

        JPanel footer = buildFooterPanel();
        if (footer != null) {
            bubbleBody.add(footer, BorderLayout.SOUTH);
        }
        attachContextMenu(bubbleBody);
        attachContextMenu(recalledLbl);
        reactionBar.updateReactionsFromSummary("");
        relayoutLayered(false);
        hoverActions.registerHoverTargets(recalledLbl);
    }

    private void relayoutLayered(boolean showReactionTrigger) {
        layered.removeAll();
        Dimension bodySize = bubbleBody.getPreferredSize();
        int minW = 74;
        int w = Math.max(bodySize.width, minW);
        int h = bodySize.height;

        bubbleBody.setBounds(0, 0, w, h);
        layered.setPreferredSize(new Dimension(w + 6, h + 4));
        layered.add(bubbleBody, JLayeredPane.DEFAULT_LAYER);

        if (showReactionTrigger) {
            triggerBtn.setBounds(w - 20, h - 18, 22, 22);
            layered.add(triggerBtn, JLayeredPane.PALETTE_LAYER);
        }
    }

    private void attachContextMenu(Component comp) {
        comp.addMouseListener(new MouseAdapter() {
            @Override public void mousePressed(MouseEvent e) {
                if (e.isPopupTrigger() || SwingUtilities.isRightMouseButton(e)) {
                    showContextPopup(comp, e.getX(), e.getY());
                }
            }
            @Override public void mouseReleased(MouseEvent e) {
                if (e.isPopupTrigger()) {
                    showContextPopup(comp, e.getX(), e.getY());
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

    private void showContextPopup(Component invoker, int x, int y) {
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
        if (!recalled && !rawText.isEmpty()) {
            JMenuItem copyItem = new JMenuItem("Sao chép");
            copyItem.addActionListener(e -> Toolkit.getDefaultToolkit()
                    .getSystemClipboard().setContents(new StringSelection(rawText), null));
            menu.add(copyItem);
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

    public void setMessageId(long messageId) {
        reactionBar.setMessageId(messageId);
    }

    public long getMessageId() {
        return reactionBar.getMessageId();
    }

    public boolean isRecalled() {
        return recalled;
    }

    public String getRawText() {
        return rawText;
    }

    public void updateDeliveryStatus(String status) {
        if (status == null || status.isBlank() || recalled) return;
        this.deliveryStatus = status;
        refreshStatusPill();
        revalidate();
        repaint();
    }

    public void markRecalled() {
        if (recalled) return;
        recalled = true;
        buildRecalledContent();
        revalidate();
        repaint();
    }

    public void setSearchHighlight(boolean matched, boolean activeMatch) {
        this.searchMatched = matched;
        this.searchActive  = activeMatch;
        bubbleBody.repaint();
    }

    public void updateReactions(String reactionSummary) {
        if (recalled) return;
        reactionBar.updateReactionsFromSummary(reactionSummary);
        revalidate();
        repaint();
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Component Rich Text Inline (Vẽ văn bản + nhiều Emoji màu sắc trên cùng dòng)
    // ══════════════════════════════════════════════════════════════════════════

    private static class InlineMessagePanel extends JComponent {

        private enum TokenType { TEXT, EMOJI, NEWLINE }

        private record InlineToken(TokenType type, String text, ImageIcon icon, int width, int height) {}

        private static class LayoutLine {
            final List<InlineToken> tokens = new ArrayList<>();
            int width = 0;
            int height = 0;
            boolean hasEmoji = false;
        }

        private static final int LINE_SPACING = 3;
        private static final int EMOJI_H_PAD  = 2;

        private final Font textFont;
        private final Color textColor;
        private final int emojiSize;
        private final List<LayoutLine> lines = new ArrayList<>();
        private final FontMetrics measuredMetrics;
        private final Dimension computedPrefSize;

        InlineMessagePanel(List<EmojiManager.TextSegment> segments,
                           Font textFont,
                           Color textColor,
                           int maxWidth,
                           int emojiSize) {
            this.textFont = textFont;
            this.textColor = textColor;
            this.emojiSize = emojiSize;
            setOpaque(false);

            this.measuredMetrics = createReferenceFontMetrics(textFont);
            List<InlineToken> tokens = buildInlineTokens(segments, measuredMetrics);
            computeWrappedLines(tokens, maxWidth, measuredMetrics);

            int maxLineW = 0;
            int totalH = 0;
            for (int i = 0; i < lines.size(); i++) {
                LayoutLine line = lines.get(i);
                maxLineW = Math.max(maxLineW, line.width);
                totalH += line.height;
                if (i < lines.size() - 1) totalH += LINE_SPACING;
            }
            int finalW = Math.max(20, Math.min(maxWidth, maxLineW + 4));
            int finalH = Math.max(measuredMetrics.getHeight(), totalH + 2);
            this.computedPrefSize = new Dimension(finalW, finalH);
            setPreferredSize(computedPrefSize);
            setMinimumSize(computedPrefSize);
        }

        private static FontMetrics createReferenceFontMetrics(Font font) {
            BufferedImage tmp = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g2 = tmp.createGraphics();
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            FontMetrics fm = g2.getFontMetrics(font);
            g2.dispose();
            return fm;
        }

        private List<InlineToken> buildInlineTokens(List<EmojiManager.TextSegment> segments, FontMetrics fm) {
            List<InlineToken> tokens = new ArrayList<>();
            int textH = fm.getHeight();

            for (EmojiManager.TextSegment seg : segments) {
                if (seg.isEmoji()) {
                    ImageIcon icon = EmojiManager.getEmojiIcon(seg.content(), emojiSize);
                    int iw = (icon != null) ? icon.getIconWidth() : emojiSize;
                    int ih = (icon != null) ? icon.getIconHeight() : emojiSize;
                    tokens.add(new InlineToken(TokenType.EMOJI, seg.content(), icon, iw + EMOJI_H_PAD, ih));
                } else {
                    String normalized = seg.content().replace("\r\n", "\n").replace('\r', '\n');
                    String[] parts = normalized.split("\n", -1);
                    for (int p = 0; p < parts.length; p++) {
                        if (p > 0) {
                            tokens.add(new InlineToken(TokenType.NEWLINE, "\n", null, 0, textH));
                        }
                        appendWordAndSpaceTokens(parts[p], fm, textH, tokens);
                    }
                }
            }
            return tokens;
        }

        private void appendWordAndSpaceTokens(String s, FontMetrics fm, int textH, List<InlineToken> out) {
            if (s == null || s.isEmpty()) return;
            int i = 0;
            int len = s.length();
            while (i < len) {
                boolean isSpace = Character.isWhitespace(s.charAt(i));
                int start = i;
                while (i < len && Character.isWhitespace(s.charAt(i)) == isSpace) {
                    i++;
                }
                String chunk = s.substring(start, i);
                int w = fm.stringWidth(chunk);
                out.add(new InlineToken(TokenType.TEXT, chunk, null, w, textH));
            }
        }

        private void computeWrappedLines(List<InlineToken> tokens, int maxWidth, FontMetrics fm) {
            int defaultLineH = fm.getHeight();
            LayoutLine current = new LayoutLine();
            current.height = defaultLineH;

            for (InlineToken token : tokens) {
                if (token.type() == TokenType.NEWLINE) {
                    lines.add(current);
                    current = new LayoutLine();
                    current.height = defaultLineH;
                    continue;
                }

                // Tự ngắt từ quá dài (như link hoặc chuỗi liền không có dấu cách) theo từng code point
                if (token.type() == TokenType.TEXT && token.width() > maxWidth) {
                    if (!current.tokens.isEmpty()) {
                        lines.add(current);
                        current = new LayoutLine();
                        current.height = defaultLineH;
                    }
                    List<String> slices = splitLongWordUnicodeSafe(token.text(), maxWidth, fm);
                    for (int sIdx = 0; sIdx < slices.size(); sIdx++) {
                        String slice = slices.get(sIdx);
                        int sw = fm.stringWidth(slice);
                        if (!current.tokens.isEmpty() && current.width + sw > maxWidth) {
                            lines.add(current);
                            current = new LayoutLine();
                            current.height = defaultLineH;
                        }
                        current.tokens.add(new InlineToken(TokenType.TEXT, slice, null, sw, defaultLineH));
                        current.width += sw;
                    }
                    continue;
                }

                // Nếu thêm token vào vượt quá maxWidth -> xuống dòng tự nhiên
                if (!current.tokens.isEmpty() && current.width + token.width() > maxWidth) {
                    lines.add(current);
                    current = new LayoutLine();
                    current.height = defaultLineH;
                    // Bỏ khoảng trắng thừa ở đầu dòng mới sau khi tự động xuống dòng
                    if (token.type() == TokenType.TEXT && token.text().trim().isEmpty()) {
                        continue;
                    }
                }

                current.tokens.add(token);
                current.width += token.width();
                if (token.type() == TokenType.EMOJI) {
                    current.hasEmoji = true;
                    current.height = Math.max(current.height, token.height() + 2);
                } else {
                    current.height = Math.max(current.height, token.height());
                }
            }

            if (!current.tokens.isEmpty() || lines.isEmpty()) {
                lines.add(current);
            }
        }

        private List<String> splitLongWordUnicodeSafe(String word, int maxWidth, FontMetrics fm) {
            List<String> parts = new ArrayList<>();
            StringBuilder cur = new StringBuilder();
            int i = 0;
            while (i < word.length()) {
                int cp = word.codePointAt(i);
                int charLen = Character.charCount(cp);
                StringBuilder grapheme = new StringBuilder();
                grapheme.appendCodePoint(cp);
                i += charLen;
                // Giữ liền các dấu tổ hợp tiếng Việt với ký tự gốc
                while (i < word.length()) {
                    int ncp = word.codePointAt(i);
                    int t = Character.getType(ncp);
                    if (t == Character.NON_SPACING_MARK || t == Character.COMBINING_SPACING_MARK) {
                        grapheme.appendCodePoint(ncp);
                        i += Character.charCount(ncp);
                    } else {
                        break;
                    }
                }
                if (cur.length() > 0 && fm.stringWidth(cur.toString() + grapheme) > maxWidth) {
                    parts.add(cur.toString());
                    cur.setLength(0);
                }
                cur.append(grapheme);
            }
            if (cur.length() > 0) parts.add(cur.toString());
            return parts;
        }

        @Override
        public Dimension getPreferredSize() {
            return computedPrefSize;
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);

            g2.setFont(textFont);
            g2.setColor(textColor);
            FontMetrics fm = g2.getFontMetrics(textFont);

            int y = 1;
            for (LayoutLine line : lines) {
                int x = 0;
                int baselineY = y + (line.height - fm.getHeight()) / 2 + fm.getAscent();

                for (InlineToken tk : line.tokens) {
                    if (tk.type() == TokenType.EMOJI) {
                        if (tk.icon() != null) {
                            int iconW = tk.icon().getIconWidth();
                            int iconH = tk.icon().getIconHeight();
                            int drawX = x + (tk.width() - iconW) / 2;
                            int drawY = y + (line.height - iconH) / 2;
                            tk.icon().paintIcon(this, g2, drawX, drawY);
                        }
                        x += tk.width();
                    } else if (tk.type() == TokenType.TEXT) {
                        g2.drawString(tk.text(), x, baselineY);
                        x += fm.stringWidth(tk.text());
                    }
                }
                y += line.height + LINE_SPACING;
            }
            g2.dispose();
        }
    }

    public static Font pickEmojiCapableFont(int size) {
        return ChatFonts.regular(size);
    }

    public static Font pickEmojiCapableFont(int style, int size) {
        return ChatFonts.of(style, size);
    }

    public static String formatPreviewContent(String rawContent) {
        if (rawContent == null || rawContent.isEmpty()) return "";

        if (rawContent.startsWith("[FILE_DATA]:")) {
            String[] fp = rawContent.split(":", 3);
            String fileName = (fp.length >= 2) ? fp[1].trim() : "";
            return formatFilePreviewLabel(fileName);
        }
        return rawContent.replaceAll("[\\r\\n]+", " ").trim();
    }

    public static String formatFilePreviewLabel(String fileName) {
        if (fileName == null || fileName.isBlank()) return "[Tệp đính kèm]";
        String lower = fileName.toLowerCase();
        if (ChatFile.isImageFile(lower)) {
            return "[Hình ảnh]";
        }
        if (lower.endsWith(".mp4") || lower.endsWith(".avi") || lower.endsWith(".mov")
                || lower.endsWith(".mkv") || lower.endsWith(".webm")) {
            return "[Video]";
        }
        if (lower.endsWith(".mp3") || lower.endsWith(".wav") || lower.endsWith(".ogg")
                || lower.endsWith(".m4a")) {
            return "[Tin nhắn thoại]";
        }
        return "[Tệp] " + fileName;
    }

    public static String truncateUnicodeSafe(String text, int maxCodePoints) {
        if (text == null || text.isEmpty() || maxCodePoints <= 0) return "";
        int totalCp = text.codePointCount(0, text.length());
        if (totalCp <= maxCodePoints) {
            return text;
        }
        int endCharIndex = text.offsetByCodePoints(0, maxCodePoints);
        while (endCharIndex < text.length()) {
            int nextCp = text.codePointAt(endCharIndex);
            int type = Character.getType(nextCp);
            if (nextCp == 0xFE0F || nextCp == 0xFE0E || type == Character.NON_SPACING_MARK
                    || type == Character.COMBINING_SPACING_MARK) {
                endCharIndex += Character.charCount(nextCp);
            } else {
                break;
            }
        }
        return text.substring(0, endCharIndex) + "...";
    }

    public static JLabel createReactionBadge() {
        JLabel badge = new JLabel("♡", SwingConstants.CENTER) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(Color.WHITE);
                g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, getHeight(), getHeight());
                g2.setColor(new Color(0xD0D7DE));
                g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, getHeight(), getHeight());
                g2.dispose();
                super.paintComponent(g);
            }
        };
        badge.setFont(ChatFonts.regular(11));
        badge.setForeground(new Color(0x7589A3));
        badge.setBorder(new EmptyBorder(2, 6, 2, 6));
        badge.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return badge;
    }
}