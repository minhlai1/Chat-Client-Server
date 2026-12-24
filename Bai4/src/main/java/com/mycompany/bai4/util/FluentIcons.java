package com.mycompany.bai4.util;

import com.formdev.flatlaf.extras.FlatSVGIcon;

import javax.swing.*;
import java.awt.*;

/**
 * Hệ thống Icon Vector sử dụng Microsoft Fluent UI System Icons (SVG, giấy phép MIT)
 * kết hợp FlatSVGIcon và ColorFilter để hiển thị sắc nét trên mọi độ phân giải HiDPI.
 */
public final class FluentIcons {

    public static final Color ICON_DEFAULT = new Color(0x3A4556);
    public static final Color ICON_ACTIVE  = new Color(0x0068FF);
    public static final Color ICON_NAV     = Color.WHITE;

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
        return createSvgIcon(type, size, color, false, false);
    }

    public static Icon of(Type type, int size, Color color, boolean hovered) {
        return createSvgIcon(type, size, color, false, hovered);
    }

    public static Icon filled(Type type, int size, Color color) {
        return createSvgIcon(type, size, color, true, false);
    }

    public static Icon filled(Type type, int size, Color color, boolean hovered) {
        return createSvgIcon(type, size, color, true, hovered);
    }

    public static String getResourcePath(Type type, boolean filled) {
        String base = switch (type) {
            case NAV_CHAT -> "chat";
            case NAV_CONTACTS -> "book_contacts";
            case NAV_TASKS -> "checkbox_checked";
            case NAV_CLOUD -> "cloud";
            case NAV_SETTINGS -> "settings";
            case CALL -> "call";
            case VIDEO -> "video";
            case SEARCH -> "search";
            case PANEL_INFO -> "panel_right";
            case EMOJI -> "emoji";
            case IMAGE -> "image";
            case ATTACH -> "attach";
            case CARD -> "contact_card";
            case SCREENSHOT -> "screenshot";
            case FORMAT -> "text_font";
            case MORE -> "more_horizontal";
            case SEND_LIKE -> "thumb_like";
            case BELL -> "alert";
            case PIN -> "pin";
            case GROUP_ADD -> "people_add";
            case REMINDER -> "clock_alarm";
            case MEDIA_GALLERY -> "image_multiple";
            case FILE_FOLDER -> "folder";
            case FOLDER_OPEN -> "folder_open";
            case DOWNLOAD -> "arrow_download";
            case REACTION_ADD -> "emoji_add";
            case PLUS -> "add";
            case CLOSE -> "dismiss";
        };
        return "icons/" + base + "_24_" + (filled ? "filled" : "regular") + ".svg";
    }

    private static Icon createSvgIcon(Type type, int size, Color color, boolean filled, boolean hovered) {
        String path = getResourcePath(type, filled);
        FlatSVGIcon icon = new FlatSVGIcon(path, size, size);
        boolean isDefaultSentinel = (color == null || color == ICON_DEFAULT);
        icon.setColorFilter(new FlatSVGIcon.ColorFilter(c -> {
            Color target = isDefaultSentinel
                    ? (hovered ? ICON_ACTIVE : ChatColor.ICON_UI_DEFAULT)
                    : color;
            int alpha = (c.getAlpha() * target.getAlpha()) / 255;
            return new Color(target.getRed(), target.getGreen(), target.getBlue(), alpha);
        }));
        return icon;
    }
}
