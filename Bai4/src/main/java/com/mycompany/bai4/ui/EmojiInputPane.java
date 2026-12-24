package com.mycompany.bai4.ui;

import com.mycompany.bai4.util.AppSettings;
import com.mycompany.bai4.util.ChatColor;
import com.mycompany.bai4.util.ChatFonts;
import com.mycompany.bai4.util.EmojiManager;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.text.*;
import java.awt.*;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.awt.datatransfer.Transferable;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.util.List;
import java.util.function.Supplier;

/**
 * Ô nhập tin nhắn một dòng hỗ trợ hiển thị Twemoji PNG màu nội tuyến (inline)
 * trên nền StyledDocument nhưng vẫn trích xuất/gửi/sao chép đúng chuỗi Unicode gốc.
 */
public class EmojiInputPane extends JTextPane {

    public static final String EMOJI_UNICODE_ATTR = "emojiUnicode";
    private static final String EMOJI_UID_ATTR     = "emojiUid";
    private static final int    EMOJI_ICON_SIZE    = 18;
    private static final String PLACEHOLDER_OBJ    = "\uFFFC";

    private final Supplier<String> placeholderSupplier;
    private final SimpleAttributeSet plainAttrs = new SimpleAttributeSet();

    private long    nextEmojiUid = 1L;
    private boolean internalEdit = false;

    public EmojiInputPane(Supplier<String> placeholderSupplier) {
        this.placeholderSupplier = placeholderSupplier;

        setEditorKit(new SingleLineEmojiEditorKit());

        Font baseFont = ChatFonts.regular(AppSettings.getMessageFontSize());
        setFont(baseFont);
        setForeground(ChatColor.TEXT_MAIN);
        setCaretColor(ChatColor.ACCENT);
        setOpaque(false);
        setBackground(new Color(0, 0, 0, 0));
        setBorder(new EmptyBorder(6, 2, 4, 2));
        putClientProperty("FlatLaf.style", "background:null");

        StyleConstants.setFontFamily(plainAttrs, baseFont.getFamily());
        StyleConstants.setFontSize(plainAttrs, baseFont.getSize());
        StyleConstants.setForeground(plainAttrs, ChatColor.TEXT_MAIN);
        resetInputAttributes();

        addFocusListener(new FocusAdapter() {
            @Override public void focusGained(FocusEvent e) { repaint(); }
            @Override public void focusLost(FocusEvent e)   { repaint(); }
        });

        ((AbstractDocument) getDocument()).setDocumentFilter(new EmojiDocumentFilter());
    }

    public void refreshThemeAndFont() {
        Font baseFont = ChatFonts.regular(AppSettings.getMessageFontSize());
        setFont(baseFont);
        setForeground(ChatColor.TEXT_MAIN);
        setCaretColor(ChatColor.ACCENT);
        StyleConstants.setFontFamily(plainAttrs, baseFont.getFamily());
        StyleConstants.setFontSize(plainAttrs, baseFont.getSize());
        StyleConstants.setForeground(plainAttrs, ChatColor.TEXT_MAIN);
        resetInputAttributes();

        StyledDocument doc = getStyledDocument();
        internalEdit = true;
        try {
            int len = doc.getLength();
            int pos = 0;
            while (pos < len) {
                Element elem = doc.getCharacterElement(pos);
                int end = Math.min(len, elem.getEndOffset());
                if (end <= pos) break;
                if (elem.getAttributes().getAttribute(EMOJI_UNICODE_ATTR) == null) {
                    doc.setCharacterAttributes(pos, end - pos, plainAttrs, false);
                }
                pos = end;
            }
        } finally {
            internalEdit = false;
        }
        revalidate();
        repaint();
    }

    public String getRawTextWithEmojis() {
        return extractRawText(0, getDocument().getLength());
    }

    public String getSelectedTextWithEmojis() {
        int start = Math.min(getSelectionStart(), getSelectionEnd());
        int end   = Math.max(getSelectionStart(), getSelectionEnd());
        return extractRawText(start, end);
    }

    public boolean hasContent() {
        return !getRawTextWithEmojis().trim().isEmpty();
    }

    public void setRawTextWithEmojis(String raw) {
        StyledDocument doc = getStyledDocument();
        internalEdit = true;
        try {
            if (doc.getLength() > 0) {
                doc.remove(0, doc.getLength());
            }
            int inserted = insertTokenized(doc::insertString, 0, sanitizeSingleLine(raw));
            setCaretPosition(Math.min(inserted, doc.getLength()));
            resetInputAttributes();
        } catch (BadLocationException ignored) {
        } finally {
            internalEdit = false;
        }
        repaint();
    }

    /**
     * Chèn emoji (hoặc chuỗi chứa emoji) vào khoảng [start, end) và trả về vị trí caret mới.
     */
    public int insertEmojiAt(int start, int end, String emoji) {
        StyledDocument doc = getStyledDocument();
        int docLen    = doc.getLength();
        int safeStart = Math.max(0, Math.min(start, docLen));
        int safeEnd   = Math.max(safeStart, Math.min(end, docLen));

        internalEdit = true;
        try {
            if (safeEnd > safeStart) {
                doc.remove(safeStart, safeEnd - safeStart);
            }
            int inserted = insertTokenized(doc::insertString, safeStart, sanitizeSingleLine(emoji));
            int newCaret = Math.min(safeStart + inserted, doc.getLength());
            resetInputAttributes();
            return newCaret;
        } catch (BadLocationException ex) {
            return safeStart;
        } finally {
            internalEdit = false;
        }
    }

    @Override
    public void copy() {
        int start = Math.min(getSelectionStart(), getSelectionEnd());
        int end   = Math.max(getSelectionStart(), getSelectionEnd());
        if (end <= start) return;
        String raw = extractRawText(start, end);
        if (!raw.isEmpty()) {
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(raw), null);
        }
    }

    @Override
    public void cut() {
        int start = Math.min(getSelectionStart(), getSelectionEnd());
        int end   = Math.max(getSelectionStart(), getSelectionEnd());
        if (end <= start) return;
        copy();
        try {
            getStyledDocument().remove(start, end - start);
            setCaretPosition(Math.min(start, getDocument().getLength()));
        } catch (BadLocationException ignored) {
        }
    }

    @Override
    public void paste() {
        try {
            Transferable t = Toolkit.getDefaultToolkit().getSystemClipboard().getContents(null);
            if (t == null || !t.isDataFlavorSupported(DataFlavor.stringFlavor)) {
                super.paste();
                return;
            }
            String clip = (String) t.getTransferData(DataFlavor.stringFlavor);
            if (clip == null) return;
            String sanitized = sanitizeSingleLine(clip);

            StyledDocument doc = getStyledDocument();
            int start = Math.min(getSelectionStart(), getSelectionEnd());
            int end   = Math.max(getSelectionStart(), getSelectionEnd());
            if (doc instanceof AbstractDocument absDoc) {
                absDoc.replace(start, end - start, sanitized, plainAttrs);
            } else {
                if (end > start) {
                    doc.remove(start, end - start);
                }
                doc.insertString(start, sanitized, plainAttrs);
            }
            resetInputAttributes();
        } catch (Exception ex) {
            super.paste();
        }
    }

    @Override
    public boolean getScrollableTracksViewportWidth() {
        Container parent = getParent();
        if (parent == null) return true;
        return getUI().getPreferredSize(this).width <= parent.getSize().width;
    }

    @Override
    public boolean getScrollableTracksViewportHeight() {
        return true;
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        if (getDocument().getLength() == 0 && !isFocusOwner() && placeholderSupplier != null) {
            String placeholder = placeholderSupplier.get();
            if (placeholder != null && !placeholder.isEmpty()) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                g2.setColor(ChatColor.TEXT_DIM);
                g2.setFont(getFont());
                FontMetrics fm = g2.getFontMetrics(getFont());
                Insets ins = getInsets();
                int y = ins.top + Math.max(fm.getAscent(), (getHeight() - ins.top - ins.bottom - fm.getHeight()) / 2 + fm.getAscent());
                g2.drawString(placeholder, ins.left, y);
                g2.dispose();
            }
        }
    }

    private String extractRawText(int start, int end) {
        StyledDocument doc = getStyledDocument();
        int safeStart = Math.max(0, Math.min(start, doc.getLength()));
        int safeEnd   = Math.max(safeStart, Math.min(end, doc.getLength()));
        if (safeEnd <= safeStart) return "";

        StringBuilder sb = new StringBuilder();
        int pos = safeStart;
        try {
            while (pos < safeEnd) {
                Element elem = doc.getCharacterElement(pos);
                int elemEnd = Math.min(safeEnd, elem.getEndOffset());
                if (elemEnd <= pos) break;

                Object emojiAttr = elem.getAttributes().getAttribute(EMOJI_UNICODE_ATTR);
                if (emojiAttr instanceof String emojiUnicode && !emojiUnicode.isEmpty()) {
                    sb.append(emojiUnicode);
                } else {
                    String chunk = doc.getText(pos, elemEnd - pos);
                    if (chunk.indexOf('\uFFFC') >= 0) {
                        chunk = chunk.replace(PLACEHOLDER_OBJ, "");
                    }
                    sb.append(chunk);
                }
                pos = elemEnd;
            }
        } catch (BadLocationException ignored) {
        }
        return sb.toString();
    }

    @FunctionalInterface
    private interface DocInserter {
        void insert(int pos, String text, AttributeSet attrs) throws BadLocationException;
    }

    private int insertTokenized(DocInserter inserter, int offset, String text) throws BadLocationException {
        if (text == null || text.isEmpty()) return 0;
        List<EmojiManager.TextSegment> segments = EmojiManager.tokenizeMessage(text);
        int curPos = offset;
        for (EmojiManager.TextSegment seg : segments) {
            if (seg.isEmoji()) {
                SimpleAttributeSet attrs = createEmojiAttrs(seg.content());
                if (StyleConstants.getIcon(attrs) != null) {
                    inserter.insert(curPos, PLACEHOLDER_OBJ, attrs);
                    curPos += PLACEHOLDER_OBJ.length();
                } else {
                    inserter.insert(curPos, seg.content(), plainAttrs);
                    curPos += seg.content().length();
                }
            } else if (!seg.content().isEmpty()) {
                inserter.insert(curPos, seg.content(), plainAttrs);
                curPos += seg.content().length();
            }
        }
        return curPos - offset;
    }

    private SimpleAttributeSet createEmojiAttrs(String emojiUnicode) {
        SimpleAttributeSet attrs = new SimpleAttributeSet(plainAttrs);
        ImageIcon icon = EmojiManager.getEmojiIcon(emojiUnicode, EMOJI_ICON_SIZE);
        if (icon != null) {
            StyleConstants.setIcon(attrs, new PaddedEmojiIcon(icon));
        }
        attrs.addAttribute(EMOJI_UNICODE_ATTR, emojiUnicode);
        // UID duy nhất giúp DefaultStyledDocument không gộp 2 emoji giống nhau liền kề thành 1 icon
        attrs.addAttribute(EMOJI_UID_ATTR, Long.valueOf(nextEmojiUid++));
        return attrs;
    }

    private void resetInputAttributes() {
        MutableAttributeSet inputAttrs = getInputAttributes();
        inputAttrs.removeAttributes(inputAttrs);
        inputAttrs.addAttributes(plainAttrs);
    }

    private static String sanitizeSingleLine(String text) {
        if (text == null || text.isEmpty()) return "";
        String cleaned = text.replace("\r\n", "\n").replace('\r', '\n');
        if (cleaned.indexOf('\n') < 0) return cleaned;
        if (cleaned.replace("\n", "").isEmpty()) return "";
        return cleaned.replaceAll("\\n+", " ");
    }

    private final class EmojiDocumentFilter extends DocumentFilter {
        @Override
        public void insertString(FilterBypass fb, int offset, String string, AttributeSet attr)
                throws BadLocationException {
            if (internalEdit || (attr != null && attr.isDefined(StyleConstants.ComposedTextAttribute))) {
                super.insertString(fb, offset, string, attr);
                return;
            }
            String sanitized = sanitizeSingleLine(string);
            if (sanitized.isEmpty()) return;
            insertTokenized(fb::insertString, offset, sanitized);
            resetInputAttributes();
        }

        @Override
        public void replace(FilterBypass fb, int offset, int length, String text, AttributeSet attrs)
                throws BadLocationException {
            if (internalEdit || (attrs != null && attrs.isDefined(StyleConstants.ComposedTextAttribute))) {
                super.replace(fb, offset, length, text, attrs);
                return;
            }
            if (length > 0) {
                fb.remove(offset, length);
            }
            String sanitized = sanitizeSingleLine(text);
            if (!sanitized.isEmpty()) {
                insertTokenized(fb::insertString, offset, sanitized);
            }
            resetInputAttributes();
        }

        @Override
        public void remove(FilterBypass fb, int offset, int length) throws BadLocationException {
            super.remove(fb, offset, length);
            if (!internalEdit) {
                resetInputAttributes();
            }
        }
    }

    private static final class PaddedEmojiIcon implements Icon {
        private final ImageIcon inner;

        private PaddedEmojiIcon(ImageIcon inner) {
            this.inner = inner;
        }

        @Override
        public void paintIcon(Component c, Graphics g, int x, int y) {
            inner.paintIcon(c, g, x + 1, y);
        }

        @Override
        public int getIconWidth() {
            return inner.getIconWidth() + 2;
        }

        @Override
        public int getIconHeight() {
            return inner.getIconHeight();
        }
    }

    private static final class SingleLineEmojiEditorKit extends StyledEditorKit {
        private static final ViewFactory FACTORY = new ViewFactory() {
            @Override
            public View create(Element elem) {
                String kind = elem.getName();
                if (kind != null) {
                    if (kind.equals(AbstractDocument.ContentElementName)) {
                        return new LabelView(elem);
                    } else if (kind.equals(AbstractDocument.ParagraphElementName)) {
                        return new SingleLineParagraphView(elem);
                    } else if (kind.equals(AbstractDocument.SectionElementName)) {
                        return new BoxView(elem, View.Y_AXIS);
                    } else if (kind.equals(StyleConstants.ComponentElementName)) {
                        return new ComponentView(elem);
                    } else if (kind.equals(StyleConstants.IconElementName)) {
                        return new AlignedIconView(elem);
                    }
                }
                return new LabelView(elem);
            }
        };

        @Override
        public ViewFactory getViewFactory() {
            return FACTORY;
        }

        @Override
        protected void createInputAttributes(Element element, MutableAttributeSet set) {
            super.createInputAttributes(element, set);
            set.removeAttribute(StyleConstants.IconAttribute);
            set.removeAttribute(EMOJI_UNICODE_ATTR);
            set.removeAttribute(EMOJI_UID_ATTR);
            if (StyleConstants.IconElementName.equals(set.getAttribute(AbstractDocument.ElementNameAttribute))) {
                set.removeAttribute(AbstractDocument.ElementNameAttribute);
            }
        }
    }

    private static final class SingleLineParagraphView extends ParagraphView {
        private SingleLineParagraphView(Element elem) {
            super(elem);
        }

        @Override
        protected void layout(int width, int height) {
            super.layout(Short.MAX_VALUE, height);
        }

        @Override
        public float getMinimumSpan(int axis) {
            return super.getPreferredSpan(axis);
        }
    }

    private static final class AlignedIconView extends IconView {
        private AlignedIconView(Element elem) {
            super(elem);
        }

        @Override
        public float getAlignment(int axis) {
            if (axis == View.Y_AXIS) {
                return 0.80f;
            }
            return super.getAlignment(axis);
        }
    }
}
