package com.mycompany.bai4.util;

import com.mycompany.bai4.ui.MessageReactionBar;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

public class ChatBubble extends JPanel {

    private static final int ARC = 12;
    private static final int MAX_WIDTH = 420;
    private final boolean isSelf;
    private final MessageReactionBar reactionBar;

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
        this.isSelf = isSelf;
        setOpaque(false);
        setLayout(new BorderLayout(0, 0));
        setBorder(new EmptyBorder(1, 2, 4, 6));

        JPanel bubbleBody = new JPanel(new BorderLayout(0, 4)) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(isSelf ? ChatColor.BUBBLE_SELF : ChatColor.BUBBLE_OTHER);
                g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, ARC, ARC);
                g2.setColor(isSelf ? new Color(0xB8DCFF) : ChatColor.BUBBLE_OTHER_BORDER);
                g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, ARC, ARC);
                g2.dispose();
                super.paintComponent(g);
            }
        };
        bubbleBody.setOpaque(false);
        bubbleBody.setBorder(new EmptyBorder(10, 14, 8, 14));

        Font msgFont = pickEmojiCapableFont(14);
        Color fgColor = isSelf ? ChatColor.BUBBLE_SELF_TEXT : ChatColor.BUBBLE_OTHER_TEXT;

        List<EmojiManager.TextSegment> segments = EmojiManager.tokenizeMessage(text);
        int emojiOnlyCount = EmojiManager.countEmojisIfEmojiOnly(segments);
        int emojiPixelSize;
        if (emojiOnlyCount >= 1 && emojiOnlyCount <= 3) {
            emojiPixelSize = 34; // 1-3 Emoji riêng lẻ -> hiển thị cỡ lớn (Jumbo)
        } else if (emojiOnlyCount > 3) {
            emojiPixelSize = 24; // Từ 4 Emoji riêng lẻ trở lên -> hiển thị cân đối thành hàng
        } else {
            emojiPixelSize = 20; // Kết hợp văn bản + Emoji -> khớp chiều cao chữ 14pt
        }

        InlineMessagePanel messageContent = new InlineMessagePanel(
                segments, msgFont, fgColor, MAX_WIDTH, emojiPixelSize);

        bubbleBody.add(messageContent, BorderLayout.CENTER);

        if (timeLabel != null && !timeLabel.isEmpty()) {
            JLabel timeLbl = new JLabel(timeLabel);
            timeLbl.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11));
            timeLbl.setForeground(ChatColor.TEXT_SUB);
            bubbleBody.add(timeLbl, BorderLayout.SOUTH);
        }

        reactionBar = new MessageReactionBar(messageId, isSelf, selfUsername, onReactionToggle);
        JLabel triggerBtn = reactionBar.getTriggerButton();

        JLayeredPane layered = new JLayeredPane();
        Dimension bodySize = bubbleBody.getPreferredSize();
        int w = Math.max(bodySize.width, 74);
        int h = bodySize.height;

        bubbleBody.setBounds(0, 0, w, h);
        triggerBtn.setBounds(w - 26, h - 13, 24, 22);

        layered.setPreferredSize(new Dimension(w + 4, h + 10));
        layered.add(bubbleBody, JLayeredPane.DEFAULT_LAYER);
        layered.add(triggerBtn, JLayeredPane.PALETTE_LAYER);

        reactionBar.attachHoverTargets(this, layered, bubbleBody, messageContent);
        if (initialReactions != null && !initialReactions.isEmpty()) {
            reactionBar.updateReactionsFromSummary(initialReactions);
        }

        JPanel bubbleAlignWrap = new JPanel(new FlowLayout(isSelf ? FlowLayout.RIGHT : FlowLayout.LEFT, 0, 0));
        bubbleAlignWrap.setOpaque(false);
        bubbleAlignWrap.add(layered);

        add(bubbleAlignWrap, BorderLayout.CENTER);
        add(reactionBar.getPillsWrapper(), BorderLayout.SOUTH);
    }

    public void setMessageId(long messageId) {
        reactionBar.setMessageId(messageId);
    }

    public long getMessageId() {
        return reactionBar.getMessageId();
    }

    public void updateReactions(String reactionSummary) {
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
        return new Font(Font.SANS_SERIF, Font.PLAIN, size);
    }

    public static Font pickEmojiCapableFont(int style, int size) {
        return new Font(Font.SANS_SERIF, style, size);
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
        badge.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11));
        badge.setForeground(new Color(0x7589A3));
        badge.setBorder(new EmptyBorder(2, 6, 2, 6));
        badge.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return badge;
    }
}