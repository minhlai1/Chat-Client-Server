package com.mycompany.bai4.util;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.*;

/**
 * Hệ thống Icon Vector chuẩn Microsoft Fluent UI (viewBox 24x24, tọa độ thực float).
 * Tự động render theo đúng mật độ điểm ảnh vật lý của Windows (100%, 125%, 150%, 200% DPI),
 * thống nhất độ dày nét (1.85px trên hệ 24x24), hỗ trợ cả phong cách Regular/Duotone và Filled.
 */
public final class FluentIcons {

    public enum Type {
        // 1. Thanh điều hướng bên trái (22-24px)
        NAV_CHAT, NAV_CONTACTS, NAV_TASKS, NAV_CLOUD, NAV_SETTINGS,
        // 2. Thanh công cụ trên khung chat (20px)
        CALL, VIDEO, SEARCH, PANEL_INFO,
        // 3. Thanh công cụ nhập tin nhắn (20px)
        EMOJI, IMAGE, ATTACH, CARD, SCREENSHOT, FORMAT, MORE, SEND_LIKE,
        // 4. Bảng thông tin bên phải (18-20px)
        BELL, PIN, GROUP_ADD, REMINDER, MEDIA_GALLERY, FILE_FOLDER,
        // 5. Điều khiển phụ (File Card, Reaction, Search clear)
        FOLDER_OPEN, DOWNLOAD, REACTION_ADD, PLUS, CLOSE
    }

    public enum Style {
        REGULAR_DUOTONE,
        FILLED
    }

    private FluentIcons() {}

    public static Icon of(Type type, int size, Color color) {
        return new FluentVectorIcon(type, size, color, Style.REGULAR_DUOTONE, false);
    }

    public static Icon of(Type type, int size, Color color, boolean hovered) {
        return new FluentVectorIcon(type, size, color, Style.REGULAR_DUOTONE, hovered);
    }

    public static Icon filled(Type type, int size, Color color, boolean hovered) {
        return new FluentVectorIcon(type, size, color, Style.FILLED, hovered);
    }

    private static final class FluentVectorIcon implements Icon {
        private final Type type;
        private final int size;
        private final Color color;
        private final Style style;
        private final boolean hovered;

        FluentVectorIcon(Type type, int size, Color color, Style style, boolean hovered) {
            this.type = type;
            this.size = size;
            this.color = color;
            this.style = style;
            this.hovered = hovered;
        }

        @Override public int getIconWidth()  { return size; }
        @Override public int getIconHeight() { return size; }

        private static Color withAlpha(Color c, int alpha) {
            return new Color(c.getRed(), c.getGreen(), c.getBlue(), Math.max(0, Math.min(255, alpha)));
        }

        private static Color darken(Color c, float factor) {
            return new Color(
                    Math.max(0, (int) (c.getRed()   * (1f - factor))),
                    Math.max(0, (int) (c.getGreen() * (1f - factor))),
                    Math.max(0, (int) (c.getBlue()  * (1f - factor))),
                    c.getAlpha()
            );
        }

        @Override
        public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

            g2.translate(x, y);
            double scale = size / 24.0;
            g2.scale(scale, scale);

            Color primary = hovered ? darken(color, 0.14f) : color;
            Color softFill = (style == Style.FILLED)
                    ? withAlpha(primary, hovered ? 245 : 225)
                    : withAlpha(primary, hovered ? 62 : 34);

            // Độ dày nét chuẩn Fluent UI 24px (1.85f)
            g2.setStroke(new BasicStroke(1.85f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));

            switch (type) {
                case NAV_CHAT -> drawNavChat(g2, primary, softFill, style == Style.FILLED);
                case NAV_CONTACTS -> drawNavContacts(g2, primary, softFill);
                case NAV_TASKS -> drawNavTasks(g2, primary, softFill);
                case NAV_CLOUD -> drawNavCloud(g2, primary, softFill);
                case NAV_SETTINGS -> drawNavSettings(g2, primary, softFill);

                case CALL -> drawCall(g2, primary, softFill);
                case VIDEO -> drawVideo(g2, primary, softFill);
                case SEARCH -> drawSearch(g2, primary, softFill);
                case PANEL_INFO -> drawPanelInfo(g2, primary, softFill, style == Style.FILLED);

                case EMOJI -> drawEmoji(g2, primary, softFill);
                case IMAGE, MEDIA_GALLERY -> drawImage(g2, primary, softFill);
                case ATTACH -> drawAttach(g2, primary, softFill);
                case CARD -> drawCard(g2, primary, softFill);
                case SCREENSHOT -> drawScissors(g2, primary, softFill);
                case FORMAT -> drawFormat(g2, primary, softFill);
                case MORE -> drawMore(g2, primary, softFill);
                case SEND_LIKE -> drawThumbUp(g2, primary, style == Style.FILLED);

                case BELL -> drawBell(g2, primary, softFill);
                case PIN -> drawPin(g2, primary, softFill);
                case GROUP_ADD -> drawGroupAdd(g2, primary, softFill);
                case REMINDER -> drawReminder(g2, primary, softFill);
                case FILE_FOLDER, FOLDER_OPEN -> drawFolder(g2, primary, softFill);

                case DOWNLOAD -> drawDownload(g2, primary);
                case REACTION_ADD -> drawReactionAdd(g2, primary, softFill);
                case PLUS -> drawPlus(g2, primary);
                case CLOSE -> drawClose(g2, primary);
            }
            g2.dispose();
        }

        // ── 1. Left NavBar (Fluent 24x24) ────────────────────────────────────

        private void drawNavChat(Graphics2D g2, Color p, Color fill, boolean filled) {
            Path2D.Float bubble = new Path2D.Float();
            bubble.moveTo(12f, 3f);
            bubble.curveTo(6.8f, 3f, 2.75f, 6.7f, 2.75f, 11.4f);
            bubble.curveTo(2.75f, 13.7f, 3.7f, 15.8f, 5.25f, 17.3f);
            bubble.lineTo(4.0f, 21.0f);
            bubble.lineTo(8.3f, 19.3f);
            bubble.curveTo(9.45f, 19.65f, 10.7f, 19.85f, 12f, 19.85f);
            bubble.curveTo(17.2f, 19.85f, 21.25f, 16.1f, 21.25f, 11.4f);
            bubble.curveTo(21.25f, 6.7f, 17.2f, 3f, 12f, 3f);
            bubble.closePath();

            g2.setColor(fill);
            g2.fill(bubble);
            g2.setColor(p);
            g2.draw(bubble);

            g2.setColor(filled ? ChatColor.NAV_BG : p);
            g2.draw(new Line2D.Float(8.2f, 10.2f, 15.8f, 10.2f));
            g2.draw(new Line2D.Float(8.2f, 13.6f, 13.4f, 13.6f));
        }

        private void drawNavContacts(Graphics2D g2, Color p, Color fill) {
            RoundRectangle2D.Float book = new RoundRectangle2D.Float(5.2f, 3f, 14.8f, 18f, 4f, 4f);
            g2.setColor(fill);
            g2.fill(book);
            g2.setColor(p);
            g2.draw(book);
            g2.draw(new Line2D.Float(3.2f, 7.5f, 5.2f, 7.5f));
            g2.draw(new Line2D.Float(3.2f, 12.0f, 5.2f, 12.0f));
            g2.draw(new Line2D.Float(3.2f, 16.5f, 5.2f, 16.5f));
            g2.fill(new Ellipse2D.Float(10.5f, 7.2f, 4.2f, 4.2f));
            g2.draw(new Arc2D.Float(8.6f, 13.2f, 8.0f, 5.4f, 0f, 180f, Arc2D.OPEN));
        }

        private void drawNavTasks(Graphics2D g2, Color p, Color fill) {
            RoundRectangle2D.Float box = new RoundRectangle2D.Float(3.5f, 3.5f, 17f, 17f, 5f, 5f);
            g2.setColor(fill);
            g2.fill(box);
            g2.setColor(p);
            g2.draw(box);
            Path2D.Float check = new Path2D.Float();
            check.moveTo(8.0f, 12.3f);
            check.lineTo(10.9f, 15.2f);
            check.lineTo(16.4f, 9.2f);
            g2.setStroke(new BasicStroke(2.1f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.draw(check);
        }

        private void drawNavCloud(Graphics2D g2, Color p, Color fill) {
            Path2D.Float cloud = new Path2D.Float();
            cloud.moveTo(6.8f, 18.5f);
            cloud.lineTo(17.5f, 18.5f);
            cloud.curveTo(20.1f, 18.5f, 21.5f, 16.7f, 21.5f, 14.6f);
            cloud.curveTo(21.5f, 12.6f, 20.0f, 11.1f, 18.0f, 10.9f);
            cloud.curveTo(17.4f, 7.4f, 14.5f, 5.2f, 11.2f, 5.5f);
            cloud.curveTo(8.5f, 5.8f, 6.6f, 7.8f, 6.2f, 10.4f);
            cloud.curveTo(3.9f, 10.8f, 2.5f, 12.6f, 2.5f, 14.7f);
            cloud.curveTo(2.5f, 16.9f, 4.3f, 18.5f, 6.8f, 18.5f);
            cloud.closePath();
            g2.setColor(fill);
            g2.fill(cloud);
            g2.setColor(p);
            g2.draw(cloud);
        }

        private void drawNavSettings(Graphics2D g2, Color p, Color fill) {
            Ellipse2D.Float ring = new Ellipse2D.Float(6.2f, 6.2f, 11.6f, 11.6f);
            g2.setColor(fill);
            g2.fill(ring);
            g2.setColor(p);
            g2.draw(ring);
            g2.draw(new Ellipse2D.Float(9.6f, 9.6f, 4.8f, 4.8f));
            for (int i = 0; i < 8; i++) {
                double a = Math.toRadians(i * 45.0);
                float x1 = (float) (12.0 + Math.cos(a) * 6.0);
                float y1 = (float) (12.0 + Math.sin(a) * 6.0);
                float x2 = (float) (12.0 + Math.cos(a) * 8.8);
                float y2 = (float) (12.0 + Math.sin(a) * 8.8);
                g2.draw(new Line2D.Float(x1, y1, x2, y2));
            }
        }

        // ── 2. Header Toolbar (Fluent 24x24) ─────────────────────────────────

        private void drawCall(Graphics2D g2, Color p, Color fill) {
            Path2D.Float phone = new Path2D.Float();
            phone.moveTo(6.6f, 3.8f);
            phone.lineTo(9.4f, 3.8f);
            phone.curveTo(10.0f, 3.8f, 10.4f, 4.3f, 10.6f, 4.9f);
            phone.lineTo(11.3f, 7.9f);
            phone.curveTo(11.4f, 8.4f, 11.2f, 9.0f, 10.8f, 9.3f);
            phone.lineTo(9.2f, 10.5f);
            phone.curveTo(10.1f, 12.5f, 11.5f, 13.9f, 13.5f, 14.8f);
            phone.lineTo(14.7f, 13.2f);
            phone.curveTo(15.0f, 12.8f, 15.6f, 12.6f, 16.1f, 12.7f);
            phone.lineTo(19.1f, 13.4f);
            phone.curveTo(19.7f, 13.6f, 20.2f, 14.0f, 20.2f, 14.6f);
            phone.lineTo(20.2f, 17.4f);
            phone.curveTo(20.2f, 19.1f, 18.8f, 20.4f, 17.1f, 20.2f);
            phone.curveTo(9.8f, 19.5f, 4.5f, 14.2f, 3.8f, 6.9f);
            phone.curveTo(3.6f, 5.2f, 4.9f, 3.8f, 6.6f, 3.8f);
            phone.closePath();

            g2.setColor(fill);
            g2.fill(phone);
            g2.setColor(p);
            g2.draw(phone);
        }

        private void drawVideo(Graphics2D g2, Color p, Color fill) {
            RoundRectangle2D.Float cam = new RoundRectangle2D.Float(2.5f, 5.8f, 13.5f, 12.4f, 3.5f, 3.5f);
            Path2D.Float lens = new Path2D.Float();
            lens.moveTo(16.2f, 10.2f);
            lens.lineTo(20.6f, 7.2f);
            lens.curveTo(21.1f, 6.9f, 21.6f, 7.2f, 21.6f, 7.8f);
            lens.lineTo(21.6f, 16.2f);
            lens.curveTo(21.6f, 16.8f, 21.1f, 17.1f, 20.6f, 16.8f);
            lens.lineTo(16.2f, 13.8f);
            lens.closePath();

            g2.setColor(fill);
            g2.fill(cam);
            g2.fill(lens);
            g2.setColor(p);
            g2.draw(cam);
            g2.draw(lens);
        }

        private void drawSearch(Graphics2D g2, Color p, Color fill) {
            Ellipse2D.Float circle = new Ellipse2D.Float(3.5f, 3.5f, 13.2f, 13.2f);
            g2.setColor(fill);
            g2.fill(circle);
            g2.setColor(p);
            g2.draw(circle);
            g2.setStroke(new BasicStroke(2.15f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.draw(new Line2D.Float(15.2f, 15.2f, 20.5f, 20.5f));
        }

        private void drawPanelInfo(Graphics2D g2, Color p, Color fill, boolean active) {
            RoundRectangle2D.Float frame = new RoundRectangle2D.Float(2.8f, 4.0f, 18.4f, 16.0f, 3.5f, 3.5f);
            g2.setColor(withAlpha(p, active ? 36 : 22));
            g2.fill(frame);
            g2.setColor(p);
            g2.draw(frame);
            RoundRectangle2D.Float side = new RoundRectangle2D.Float(14.8f, 4.8f, 5.6f, 14.4f, 2f, 2f);
            g2.setColor(withAlpha(p, active ? 215 : 110));
            g2.fill(side);
        }

        // ── 3. Input Toolbar (Fluent 24x24) ──────────────────────────────────

        private void drawEmoji(Graphics2D g2, Color p, Color fill) {
            Ellipse2D.Float face = new Ellipse2D.Float(2.8f, 2.8f, 18.4f, 18.4f);
            g2.setColor(fill);
            g2.fill(face);
            g2.setColor(p);
            g2.draw(face);
            g2.fill(new Ellipse2D.Float(7.8f, 8.5f, 2.3f, 2.3f));
            g2.fill(new Ellipse2D.Float(13.9f, 8.5f, 2.3f, 2.3f));
            g2.draw(new Arc2D.Float(7.6f, 9.2f, 8.8f, 7.2f, 200f, 140f, Arc2D.OPEN));
        }

        private void drawImage(Graphics2D g2, Color p, Color fill) {
            RoundRectangle2D.Float frame = new RoundRectangle2D.Float(2.8f, 3.8f, 18.4f, 16.4f, 3.8f, 3.8f);
            g2.setColor(fill);
            g2.fill(frame);
            g2.setColor(p);
            g2.draw(frame);

            g2.setColor(ChatColor.ICON_EMOJI);
            g2.fill(new Ellipse2D.Float(6.4f, 7.0f, 3.0f, 3.0f));

            Path2D.Float mount = new Path2D.Float();
            mount.moveTo(3.8f, 18.2f);
            mount.lineTo(9.4f, 12.6f);
            mount.lineTo(13.4f, 16.4f);
            mount.lineTo(16.6f, 13.4f);
            mount.lineTo(20.4f, 17.6f);
            g2.setColor(p);
            g2.draw(mount);
        }

        private void drawAttach(Graphics2D g2, Color p, Color fill) {
            RoundRectangle2D.Float bg = new RoundRectangle2D.Float(5.2f, 2.5f, 13.6f, 19.0f, 6.8f, 6.8f);
            g2.setColor(fill);
            g2.fill(bg);
            g2.setColor(p);
            Path2D.Float clip = new Path2D.Float();
            clip.moveTo(15.5f, 8.0f);
            clip.lineTo(15.5f, 15.8f);
            clip.curveTo(15.5f, 18.2f, 13.6f, 20.0f, 11.2f, 20.0f);
            clip.curveTo(8.8f, 20.0f, 7.0f, 18.2f, 7.0f, 15.8f);
            clip.lineTo(7.0f, 7.2f);
            clip.curveTo(7.0f, 5.2f, 8.6f, 3.6f, 10.6f, 3.6f);
            clip.curveTo(12.6f, 3.6f, 14.2f, 5.2f, 14.2f, 7.2f);
            clip.lineTo(14.2f, 15.0f);
            clip.curveTo(14.2f, 16.2f, 13.2f, 17.2f, 12.0f, 17.2f);
            clip.curveTo(10.8f, 17.2f, 9.8f, 16.2f, 9.8f, 15.0f);
            clip.lineTo(9.8f, 8.2f);
            g2.draw(clip);
        }

        private void drawCard(Graphics2D g2, Color p, Color fill) {
            RoundRectangle2D.Float card = new RoundRectangle2D.Float(2.5f, 4.5f, 19.0f, 15.0f, 3.6f, 3.6f);
            g2.setColor(fill);
            g2.fill(card);
            g2.setColor(p);
            g2.draw(card);
            g2.fill(new Ellipse2D.Float(6.2f, 8.0f, 3.8f, 3.8f));
            g2.draw(new Arc2D.Float(5.2f, 13.2f, 5.8f, 3.8f, 0f, 180f, Arc2D.OPEN));
            g2.draw(new Line2D.Float(13.2f, 9.5f, 18.6f, 9.5f));
            g2.draw(new Line2D.Float(13.2f, 13.8f, 17.2f, 13.8f));
        }

        private void drawScissors(Graphics2D g2, Color p, Color fill) {
            Ellipse2D.Float c1 = new Ellipse2D.Float(3.4f, 14.4f, 5.6f, 5.6f);
            Ellipse2D.Float c2 = new Ellipse2D.Float(15.0f, 14.4f, 5.6f, 5.6f);
            g2.setColor(fill);
            g2.fill(c1);
            g2.fill(c2);
            g2.setColor(p);
            g2.draw(c1);
            g2.draw(c2);
            g2.draw(new Line2D.Float(8.2f, 15.4f, 18.2f, 4.4f));
            g2.draw(new Line2D.Float(15.8f, 15.4f, 5.8f, 4.4f));
        }

        private void drawFormat(Graphics2D g2, Color p, Color fill) {
            RoundRectangle2D.Float bg = new RoundRectangle2D.Float(2.8f, 3.6f, 18.4f, 16.8f, 3.8f, 3.8f);
            g2.setColor(fill);
            g2.fill(bg);
            g2.setColor(p);
            g2.draw(bg);
            // Chữ A sắc nét bằng vector path (không phụ thuộc font)
            Path2D.Float aPath = new Path2D.Float();
            aPath.moveTo(6.2f, 16.6f);
            aPath.lineTo(9.4f, 7.6f);
            aPath.lineTo(12.6f, 16.6f);
            g2.draw(aPath);
            g2.draw(new Line2D.Float(7.3f, 13.8f, 11.5f, 13.8f));
            // Thanh nhấn màu cam
            g2.setColor(ChatColor.ICON_CUT);
            g2.draw(new Line2D.Float(14.8f, 16.6f, 18.2f, 7.6f));
        }

        private void drawMore(Graphics2D g2, Color p, Color fill) {
            RoundRectangle2D.Float bg = new RoundRectangle2D.Float(2.5f, 5.5f, 19.0f, 13.0f, 6.5f, 6.5f);
            g2.setColor(fill);
            g2.fill(bg);
            g2.setColor(p);
            g2.fill(new Ellipse2D.Float(5.8f, 10.6f, 2.8f, 2.8f));
            g2.fill(new Ellipse2D.Float(10.6f, 10.6f, 2.8f, 2.8f));
            g2.fill(new Ellipse2D.Float(15.4f, 10.6f, 2.8f, 2.8f));
        }

        private void drawThumbUp(Graphics2D g2, Color p, boolean filled) {
            RoundRectangle2D.Float cuff = new RoundRectangle2D.Float(2.8f, 10.2f, 4.2f, 10.2f, 1.8f, 1.8f);
            Path2D.Float hand = new Path2D.Float();
            hand.moveTo(7.4f, 10.6f);
            hand.lineTo(11.0f, 4.2f);
            hand.curveTo(11.6f, 3.1f, 13.2f, 3.2f, 13.8f, 4.3f);
            hand.curveTo(14.2f, 5.1f, 14.0f, 6.6f, 13.4f, 8.6f);
            hand.lineTo(18.5f, 8.6f);
            hand.curveTo(20.2f, 8.6f, 21.3f, 10.1f, 20.9f, 11.8f);
            hand.lineTo(19.6f, 17.8f);
            hand.curveTo(19.2f, 19.3f, 17.9f, 20.4f, 16.3f, 20.4f);
            hand.lineTo(7.4f, 20.4f);
            hand.closePath();

            g2.setColor(withAlpha(p, filled ? 235 : 55));
            g2.fill(hand);
            g2.setColor(p);
            g2.fill(cuff);
            g2.draw(hand);
        }

        // ── 4. Right Info Panel & Controls (Fluent 24x24) ────────────────────

        private void drawBell(Graphics2D g2, Color p, Color fill) {
            Path2D.Float bell = new Path2D.Float();
            bell.moveTo(5.6f, 16.5f);
            bell.curveTo(5.6f, 14.5f, 6.4f, 13.6f, 6.4f, 10.4f);
            bell.curveTo(6.4f, 6.8f, 8.8f, 4.2f, 12.0f, 4.2f);
            bell.curveTo(15.2f, 4.2f, 17.6f, 6.8f, 17.6f, 10.4f);
            bell.curveTo(17.6f, 13.6f, 18.4f, 14.5f, 18.4f, 16.5f);
            bell.closePath();

            g2.setColor(fill);
            g2.fill(bell);
            g2.setColor(p);
            g2.draw(bell);
            g2.draw(new Line2D.Float(3.8f, 16.5f, 20.2f, 16.5f));
            g2.draw(new Arc2D.Float(9.8f, 16.5f, 4.4f, 3.8f, 180f, 180f, Arc2D.OPEN));
        }

        private void drawPin(Graphics2D g2, Color p, Color fill) {
            Path2D.Float head = new Path2D.Float();
            head.moveTo(8.2f, 4.0f);
            head.lineTo(15.8f, 4.0f);
            head.lineTo(14.8f, 10.5f);
            head.lineTo(17.8f, 13.5f);
            head.lineTo(6.2f, 13.5f);
            head.lineTo(9.2f, 10.5f);
            head.closePath();

            g2.setColor(fill);
            g2.fill(head);
            g2.setColor(p);
            g2.draw(head);
            g2.setStroke(new BasicStroke(2.1f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.draw(new Line2D.Float(12.0f, 13.5f, 12.0f, 20.6f));
        }

        private void drawGroupAdd(Graphics2D g2, Color p, Color fill) {
            Ellipse2D.Float head = new Ellipse2D.Float(5.4f, 4.4f, 6.8f, 6.8f);
            Path2D.Float body = new Path2D.Float();
            body.moveTo(2.8f, 19.2f);
            body.curveTo(2.8f, 15.2f, 5.4f, 13.4f, 8.8f, 13.4f);
            body.curveTo(12.2f, 13.4f, 14.8f, 15.2f, 14.8f, 19.2f);
            body.closePath();

            g2.setColor(fill);
            g2.fill(head);
            g2.fill(body);
            g2.setColor(p);
            g2.draw(head);
            g2.draw(body);

            g2.setColor(ChatColor.ICON_CALL);
            g2.setStroke(new BasicStroke(2.0f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.draw(new Line2D.Float(16.2f, 10.0f, 21.4f, 10.0f));
            g2.draw(new Line2D.Float(18.8f, 7.4f, 18.8f, 12.6f));
        }

        private void drawReminder(Graphics2D g2, Color p, Color fill) {
            Ellipse2D.Float clock = new Ellipse2D.Float(3.0f, 3.0f, 18.0f, 18.0f);
            g2.setColor(fill);
            g2.fill(clock);
            g2.setColor(p);
            g2.draw(clock);
            g2.draw(new Line2D.Float(12.0f, 7.2f, 12.0f, 12.2f));
            g2.draw(new Line2D.Float(12.0f, 12.2f, 15.8f, 14.2f));
        }

        private void drawFolder(Graphics2D g2, Color p, Color fill) {
            Path2D.Float folder = new Path2D.Float();
            folder.moveTo(2.8f, 6.2f);
            folder.curveTo(2.8f, 5.0f, 3.7f, 4.2f, 4.9f, 4.2f);
            folder.lineTo(9.2f, 4.2f);
            folder.lineTo(11.4f, 6.8f);
            folder.lineTo(19.1f, 6.8f);
            folder.curveTo(20.3f, 6.8f, 21.2f, 7.7f, 21.2f, 8.9f);
            folder.lineTo(21.2f, 17.6f);
            folder.curveTo(21.2f, 18.8f, 20.3f, 19.7f, 19.1f, 19.7f);
            folder.lineTo(4.9f, 19.7f);
            folder.curveTo(3.7f, 19.7f, 2.8f, 18.8f, 2.8f, 17.6f);
            folder.closePath();

            g2.setColor(fill);
            g2.fill(folder);
            g2.setColor(p);
            g2.draw(folder);
        }

        private void drawDownload(Graphics2D g2, Color p) {
            g2.setColor(p);
            g2.draw(new Line2D.Float(12.0f, 4.2f, 12.0f, 15.2f));
            g2.draw(new Line2D.Float(7.8f, 11.2f, 12.0f, 15.4f));
            g2.draw(new Line2D.Float(16.2f, 11.2f, 12.0f, 15.4f));
            g2.draw(new Line2D.Float(5.0f, 19.2f, 19.0f, 19.2f));
        }

        private void drawReactionAdd(Graphics2D g2, Color p, Color fill) {
            Ellipse2D.Float face = new Ellipse2D.Float(3.0f, 3.0f, 18.0f, 18.0f);
            g2.setColor(fill);
            g2.fill(face);
            g2.setColor(p);
            g2.draw(face);
            g2.fill(new Ellipse2D.Float(8.0f, 8.8f, 2.2f, 2.2f));
            g2.fill(new Ellipse2D.Float(13.8f, 8.8f, 2.2f, 2.2f));
            g2.draw(new Arc2D.Float(7.8f, 9.6f, 8.4f, 6.8f, 200f, 140f, Arc2D.OPEN));
        }

        private void drawPlus(Graphics2D g2, Color p) {
            g2.setColor(p);
            g2.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.draw(new Line2D.Float(6.0f, 12.0f, 18.0f, 12.0f));
            g2.draw(new Line2D.Float(12.0f, 6.0f, 12.0f, 18.0f));
        }

        private void drawClose(Graphics2D g2, Color p) {
            g2.setColor(p);
            g2.setStroke(new BasicStroke(2.1f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.draw(new Line2D.Float(6.5f, 6.5f, 17.5f, 17.5f));
            g2.draw(new Line2D.Float(17.5f, 6.5f, 6.5f, 17.5f));
        }
    }
}