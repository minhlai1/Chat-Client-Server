package com.mycompany.bai4.util;

import java.awt.Color;
import java.awt.Font;

public class ChatColor {

    private static boolean darkMode = false;

    // ── Zalo-style color palette (hỗ trợ chuyển đổi Sáng / Tối) ──────────────
    public static Color NAV_BG         = new Color(0x0068FF);
    public static Color NAV_ICON       = new Color(0xB3D4FF);
    public static final Color NAV_ICON_ACT = Color.WHITE;

    public static Color BG_SIDEBAR     = new Color(0xFFFFFF);
    public static Color SIDEBAR_HOVER  = new Color(0xF0F2F5);
    public static Color SIDEBAR_SEL    = new Color(0xE8F0FE);
    public static Color DIVIDER        = new Color(0xEBEBEB);

    public static Color BG_PAGE        = new Color(0xEBEDF0);
    public static Color BG_PANEL       = Color.WHITE;
    public static Color BG_INPUT       = new Color(0xF0F2F5);
    public static Color BG_SEARCH_BAR  = new Color(0xEAEDF0);
    public static Color BG_SURFACE_ALT = new Color(0xF8FAFC);
    public static Color BG_BUTTON_SOFT = new Color(0xEAEDF0);
    public static Color BG_BUTTON_SOFT_HOVER = new Color(0xDFE4EA);
    public static Color ROW_HOVER_BG   = new Color(0xF1F5F9);
    public static Color REPLY_BANNER_BG= new Color(0xF0F7FF);

    public static final Color ACCENT     = new Color(0x0068FF);
    public static final Color ACCENT2    = new Color(0x06C755);
    public static final Color DANGER     = new Color(0xFF3B30);
    public static final Color NAME_OTHER = new Color(0x0068FF);

    public static Color TEXT_MAIN      = new Color(0x081C36);
    public static Color TEXT_SUB       = new Color(0x7589A3);
    public static Color TEXT_DIM       = new Color(0xADB5BD);

    public static Color BUBBLE_SELF         = new Color(0xDCF0FF);
    public static Color BUBBLE_SELF_BORDER  = new Color(0xB8DCFF);
    public static Color BUBBLE_OTHER        = Color.WHITE;
    public static Color BUBBLE_OTHER_BORDER = new Color(0xE0E0E0);
    public static Color BUBBLE_SELF_TEXT    = new Color(0x081C36);
    public static Color BUBBLE_OTHER_TEXT   = new Color(0x081C36);
    public static Color QUOTE_SELF_BG       = new Color(0xC8E3FF);
    public static Color QUOTE_OTHER_BG      = new Color(0xF1F5F9);

    public static Color POPUP_BG            = Color.WHITE;
    public static Color POPUP_BORDER        = new Color(0xE2E8F0);
    public static Color HOVER_BTN_BG        = Color.WHITE;
    public static Color HOVER_BTN_HOVER_BG  = new Color(0xF0F7FF);
    public static Color HOVER_BTN_BORDER    = new Color(0xE2E8F0);

    public static final Color BADGE_BG   = new Color(0xFF3B30);
    public static final Color BADGE_TEXT = Color.WHITE;

    // ── Hệ thống màu sắc cho Icon chuẩn Fluent UI ──────────────────────────
    public static final Color ICON_MSG      = new Color(0x0866FF);
    public static final Color ICON_CONTACT  = new Color(0x13B8A6);
    public static final Color ICON_GROUP    = new Color(0x8B5CF6);
    public static final Color ICON_CALL     = new Color(0x22C55E);
    public static final Color ICON_VIDEO    = new Color(0x3B82F6);
    public static final Color ICON_EMOJI    = new Color(0xF59E0B);
    public static final Color ICON_IMAGE    = new Color(0x0EA5E9);
    public static final Color ICON_ATTACH   = new Color(0x14B8A6);
    public static final Color ICON_CARD     = new Color(0x8B5CF6);
    public static final Color ICON_CUT      = new Color(0xF97316);
    public static final Color ICON_DANGER_UI= new Color(0xEF4444);
    public static Color ICON_DEFAULT        = new Color(0x64748B);
    public static Color ICON_UI_DEFAULT     = new Color(0x3A4556);
    public static Color ICON_HOVER_BG       = new Color(0xF1F5F9);

    public static final Font FONT_MAIN  = ChatFonts.regular(14);
    public static final Font FONT_BOLD  = ChatFonts.semibold(14);
    public static final Font FONT_SMALL = ChatFonts.regular(12);

    static {
        applyTheme(AppSettings.isDarkTheme());
    }

    private ChatColor() {}

    public static boolean isDarkMode() {
        return darkMode;
    }

    public static void applyTheme(boolean dark) {
        darkMode = dark;
        if (dark) {
            NAV_BG         = new Color(0x0047B3);
            NAV_ICON       = new Color(0xB3D4FF);

            BG_SIDEBAR     = new Color(0x18191D);
            SIDEBAR_HOVER  = new Color(0x24262C);
            SIDEBAR_SEL    = new Color(0x1C2F4A);
            DIVIDER        = new Color(0x2C3038);

            BG_PAGE        = new Color(0x0F1115);
            BG_PANEL       = new Color(0x18191D);
            BG_INPUT       = new Color(0x23262C);
            BG_SEARCH_BAR  = new Color(0x252830);
            BG_SURFACE_ALT = new Color(0x202228);
            BG_BUTTON_SOFT = new Color(0x2A2D36);
            BG_BUTTON_SOFT_HOVER = new Color(0x353944);
            ROW_HOVER_BG   = new Color(0x262932);
            REPLY_BANNER_BG= new Color(0x1A2838);

            TEXT_MAIN      = new Color(0xE6EAF0);
            TEXT_SUB       = new Color(0x98A2B3);
            TEXT_DIM       = new Color(0x6B7280);

            BUBBLE_SELF         = new Color(0x1B3A5C);
            BUBBLE_SELF_BORDER  = new Color(0x2A527A);
            BUBBLE_OTHER        = new Color(0x24262C);
            BUBBLE_OTHER_BORDER = new Color(0x333741);
            BUBBLE_SELF_TEXT    = new Color(0xF1F5F9);
            BUBBLE_OTHER_TEXT   = new Color(0xE6EAF0);
            QUOTE_SELF_BG       = new Color(0x244B73);
            QUOTE_OTHER_BG      = new Color(0x2D313B);

            POPUP_BG            = new Color(0x22252B);
            POPUP_BORDER        = new Color(0x3A3F4B);
            HOVER_BTN_BG        = new Color(0x252830);
            HOVER_BTN_HOVER_BG  = new Color(0x1F354D);
            HOVER_BTN_BORDER    = new Color(0x3C414D);

            ICON_DEFAULT        = new Color(0x94A3B8);
            ICON_UI_DEFAULT     = new Color(0xCBD5E1);
            ICON_HOVER_BG       = new Color(0x2A2E38);
        } else {
            NAV_BG         = new Color(0x0068FF);
            NAV_ICON       = new Color(0xB3D4FF);

            BG_SIDEBAR     = new Color(0xFFFFFF);
            SIDEBAR_HOVER  = new Color(0xF0F2F5);
            SIDEBAR_SEL    = new Color(0xE8F0FE);
            DIVIDER        = new Color(0xEBEBEB);

            BG_PAGE        = new Color(0xEBEDF0);
            BG_PANEL       = Color.WHITE;
            BG_INPUT       = new Color(0xF0F2F5);
            BG_SEARCH_BAR  = new Color(0xEAEDF0);
            BG_SURFACE_ALT = new Color(0xF8FAFC);
            BG_BUTTON_SOFT = new Color(0xEAEDF0);
            BG_BUTTON_SOFT_HOVER = new Color(0xDFE4EA);
            ROW_HOVER_BG   = new Color(0xF1F5F9);
            REPLY_BANNER_BG= new Color(0xF0F7FF);

            TEXT_MAIN      = new Color(0x081C36);
            TEXT_SUB       = new Color(0x7589A3);
            TEXT_DIM       = new Color(0xADB5BD);

            BUBBLE_SELF         = new Color(0xDCF0FF);
            BUBBLE_SELF_BORDER  = new Color(0xB8DCFF);
            BUBBLE_OTHER        = Color.WHITE;
            BUBBLE_OTHER_BORDER = new Color(0xE0E0E0);
            BUBBLE_SELF_TEXT    = new Color(0x081C36);
            BUBBLE_OTHER_TEXT   = new Color(0x081C36);
            QUOTE_SELF_BG       = new Color(0xC8E3FF);
            QUOTE_OTHER_BG      = new Color(0xF1F5F9);

            POPUP_BG            = Color.WHITE;
            POPUP_BORDER        = new Color(0xE2E8F0);
            HOVER_BTN_BG        = Color.WHITE;
            HOVER_BTN_HOVER_BG  = new Color(0xF0F7FF);
            HOVER_BTN_BORDER    = new Color(0xE2E8F0);

            ICON_DEFAULT        = new Color(0x64748B);
            ICON_UI_DEFAULT     = new Color(0x3A4556);
            ICON_HOVER_BG       = new Color(0xF1F5F9);
        }
    }
}
