package com.mycompany.bai4.util;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.GeneralPath;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Trung tâm quản lý hệ thống kiểu chữ chuẩn Zalo Desktop (ưu tiên Segoe UI + Segoe UI Semibold).
 */
public final class ChatFonts {

    private static final String FAMILY_REGULAR;
    private static final String FAMILY_SEMIBOLD;
    private static final boolean HAS_SEMIBOLD_FAMILY;
    private static final ConcurrentHashMap<String, Font> FONT_CACHE = new ConcurrentHashMap<>();

    static {
        Map<String, String> available = new HashMap<>();
        for (String name : GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames()) {
            available.put(name.toLowerCase(Locale.ROOT), name);
        }

        String reg = Font.SANS_SERIF;
        for (String candidate : new String[]{"Segoe UI", "Inter", "SF Pro Text", "Helvetica Neue"}) {
            String found = available.get(candidate.toLowerCase(Locale.ROOT));
            if (found != null) {
                reg = found;
                break;
            }
        }
        FAMILY_REGULAR = reg;

        String semi = available.get("segoe ui semibold");
        HAS_SEMIBOLD_FAMILY = (semi != null);
        FAMILY_SEMIBOLD = HAS_SEMIBOLD_FAMILY ? semi : FAMILY_REGULAR;
    }

    private ChatFonts() {}

    public static String regularFamily() {
        return FAMILY_REGULAR;
    }

    public static Font regular(int size) {
        return cached(FAMILY_REGULAR, Font.PLAIN, size);
    }

    public static Font semibold(int size) {
        return HAS_SEMIBOLD_FAMILY
                ? cached(FAMILY_SEMIBOLD, Font.PLAIN, size)
                : cached(FAMILY_REGULAR, Font.BOLD, size);
    }

    public static Font bold(int size) {
        return cached(FAMILY_REGULAR, Font.BOLD, size);
    }

    public static Font italic(int size) {
        return cached(FAMILY_REGULAR, Font.ITALIC, size);
    }

    public static Font of(int style, int size) {
        if ((style & Font.BOLD) != 0 && (style & Font.ITALIC) != 0) {
            return cached(FAMILY_REGULAR, Font.BOLD | Font.ITALIC, size);
        }
        if ((style & Font.BOLD) != 0) {
            return semibold(size);
        }
        if ((style & Font.ITALIC) != 0) {
            return italic(size);
        }
        return regular(size);
    }

    public static Font symbol(int size) {
        return cached(Font.SANS_SERIF, Font.PLAIN, size);
    }

    /**
     * Vẽ pill trạng thái gửi/nhận/xem chuẩn Zalo với dấu tích vector sắc nét và chữ Segoe UI.
     */
    public static void paintDeliveryStatusPill(Graphics g, JLabel lbl, Color bgColor) {
        String raw = lbl.getText();
        if (raw == null || raw.isEmpty()) return;

        int checkCount = 0;
        while (checkCount < raw.length() && raw.charAt(checkCount) == '✓') {
            checkCount++;
        }
        String labelText = raw.substring(checkCount).trim();

        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

        int w = lbl.getWidth();
        int h = lbl.getHeight();
        g2.setColor(bgColor);
        g2.fillRoundRect(0, 0, w, h, h, h);

        Font textFont = regular(10);
        g2.setFont(textFont);
        FontMetrics fm = g2.getFontMetrics(textFont);
        int textW = fm.stringWidth(labelText);
        int checkBlockW = (checkCount == 2) ? 12 : (checkCount == 1 ? 8 : 0);
        int gap = (checkCount > 0 && !labelText.isEmpty()) ? 4 : 0;
        int totalContentW = checkBlockW + gap + textW;

        int startX = Math.max(4, (w - totalContentW) / 2);
        int cy = h / 2;

        g2.setColor(Color.WHITE);
        if (checkCount > 0) {
            g2.setStroke(new BasicStroke(1.25f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            drawSingleCheck(g2, startX, cy);
            if (checkCount >= 2) {
                drawSingleCheck(g2, startX + 4, cy);
            }
        }
        if (!labelText.isEmpty()) {
            int baselineY = (h - fm.getHeight()) / 2 + fm.getAscent();
            g2.drawString(labelText, startX + checkBlockW + gap, baselineY);
        }
        g2.dispose();
    }

    private static void drawSingleCheck(Graphics2D g2, float x, float cy) {
        GeneralPath p = new GeneralPath();
        p.moveTo(x + 0.5f, cy + 0.2f);
        p.lineTo(x + 2.8f, cy + 2.5f);
        p.lineTo(x + 7.2f, cy - 2.4f);
        g2.draw(p);
    }

    private static Font cached(String family, int style, int size) {
        String key = family + "|" + style + "|" + size;
        return FONT_CACHE.computeIfAbsent(key, k -> new Font(family, style, size));
    }
}
