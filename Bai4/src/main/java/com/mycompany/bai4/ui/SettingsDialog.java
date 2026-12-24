package com.mycompany.bai4.ui;

import com.mycompany.bai4.client.ChatClient;
import com.mycompany.bai4.server.ChatServer;
import com.mycompany.bai4.util.AppSettings;
import com.mycompany.bai4.util.ChatColor;
import com.mycompany.bai4.util.ChatFile;
import com.mycompany.bai4.util.ChatFonts;
import com.mycompany.bai4.util.EmojiManager;
import com.mycompany.bai4.util.FluentIcons;

import javax.swing.*;
import javax.swing.border.CompoundBorder;
import javax.swing.border.EmptyBorder;
import javax.swing.border.MatteBorder;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.geom.Ellipse2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Hộp thoại Cài đặt 2 cột chuẩn Zalo Desktop:
 * Tài khoản, Giao diện (Sáng/Tối & cỡ chữ), Thông báo & Tin nhắn, Tệp tin & Lưu trữ, Giới thiệu & Phím tắt.
 */
public class SettingsDialog extends JDialog {

    private static final String TAB_ACCOUNT       = "account";
    private static final String TAB_APPEARANCE    = "appearance";
    private static final String TAB_NOTIFICATIONS = "notifications";
    private static final String TAB_STORAGE       = "storage";
    private static final String TAB_ABOUT         = "about";

    private final ChatClient client;
    private final String selfUsername;
    private String selfDisplayName;
    private final String serverHost;
    private final Supplier<BufferedImage> avatarSupplier;
    private final Runnable onChangeAvatar;
    private final Runnable onLogout;
    private final Consumer<Boolean> onThemeChanged;
    private final Runnable onAppearanceSettingsChanged;

    private final CardLayout cardLayout = new CardLayout();
    private final JPanel cardHost = new ScrollableCardHost(cardLayout);
    private final Map<String, NavRow> navRows = new LinkedHashMap<>();
    private final List<Runnable> themeRefreshers = new ArrayList<>();

    private String activeTab = TAB_ACCOUNT;
    private JPanel leftSidebar;
    private JScrollPane rightScroll;

    private JPanel avatarPreview;
    private JLabel profileNameLbl;
    private JLabel profileUserLbl;
    private JTextField displayNameField;
    private JLabel profileStatusLbl;
    private JLabel passwordStatusLbl;
    private JLabel storageStatsLbl;
    private JLabel downloadPathLbl;
    private JLabel recentClearedLbl;

    public SettingsDialog(Frame owner,
                          ChatClient client,
                          String selfUsername,
                          String selfDisplayName,
                          String serverHost,
                          Supplier<BufferedImage> avatarSupplier,
                          Runnable onChangeAvatar,
                          Runnable onLogout,
                          Consumer<Boolean> onThemeChanged,
                          Runnable onAppearanceSettingsChanged) {
        super(owner, "Cài đặt", true);
        this.client = client;
        this.selfUsername = selfUsername != null ? selfUsername : "";
        this.selfDisplayName = selfDisplayName != null ? selfDisplayName : this.selfUsername;
        this.serverHost = serverHost != null ? serverHost : "localhost";
        this.avatarSupplier = avatarSupplier;
        this.onChangeAvatar = onChangeAvatar;
        this.onLogout = onLogout;
        this.onThemeChanged = onThemeChanged;
        this.onAppearanceSettingsChanged = onAppearanceSettingsChanged;

        setSize(700, 540);
        setMinimumSize(new Dimension(620, 480));
        setLocationRelativeTo(owner);
        setLayout(new BorderLayout());
        getContentPane().setBackground(ChatColor.BG_PANEL);

        leftSidebar = buildLeftSidebar();
        buildCards();

        rightScroll = new JScrollPane(cardHost);
        rightScroll.setBorder(null);
        rightScroll.getViewport().setBackground(ChatColor.BG_PANEL);
        rightScroll.getVerticalScrollBar().setUnitIncrement(16);
        rightScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);

        add(leftSidebar, BorderLayout.WEST);
        add(rightScroll, BorderLayout.CENTER);

        selectTab(TAB_ACCOUNT);

        addWindowListener(new WindowAdapter() {
            @Override public void windowClosed(WindowEvent e) {
                client.setProfileUpdateListener(null);
                client.setPasswordChangeListener(null);
            }
            @Override public void windowClosing(WindowEvent e) {
                client.setProfileUpdateListener(null);
                client.setPasswordChangeListener(null);
            }
        });
    }

    public void selectTab(String tabKey) {
        this.activeTab = tabKey;
        cardLayout.show(cardHost, tabKey);
        for (Map.Entry<String, NavRow> e : navRows.entrySet()) {
            e.getValue().setSelected(e.getKey().equals(tabKey));
        }
        if (TAB_STORAGE.equals(tabKey)) {
            refreshStorageStats();
        }
        SwingUtilities.invokeLater(() -> {
            if (rightScroll != null) {
                rightScroll.getVerticalScrollBar().setValue(0);
            }
        });
    }

    private JPanel buildLeftSidebar() {
        JPanel side = new JPanel();
        side.setLayout(new BoxLayout(side, BoxLayout.Y_AXIS));
        side.setPreferredSize(new Dimension(205, 0));
        side.setBackground(ChatColor.BG_SURFACE_ALT);
        side.setBorder(new CompoundBorder(
                new MatteBorder(0, 0, 0, 1, ChatColor.DIVIDER),
                new EmptyBorder(16, 10, 16, 10)));

        JLabel title = new JLabel("Cài đặt");
        title.setFont(ChatFonts.semibold(17));
        title.setForeground(ChatColor.TEXT_MAIN);
        title.setBorder(new EmptyBorder(0, 8, 12, 8));
        title.setAlignmentX(Component.LEFT_ALIGNMENT);
        side.add(title);

        themeRefreshers.add(() -> {
            side.setBackground(ChatColor.BG_SURFACE_ALT);
            side.setBorder(new CompoundBorder(
                    new MatteBorder(0, 0, 0, 1, ChatColor.DIVIDER),
                    new EmptyBorder(16, 10, 16, 10)));
            title.setForeground(ChatColor.TEXT_MAIN);
        });

        addNavRow(side, TAB_ACCOUNT,       FluentIcons.Type.NAV_CONTACTS, "Tài khoản");
        addNavRow(side, TAB_APPEARANCE,    FluentIcons.Type.FORMAT,       "Giao diện");
        addNavRow(side, TAB_NOTIFICATIONS, FluentIcons.Type.BELL,         "Thông báo & Tin nhắn");
        addNavRow(side, TAB_STORAGE,       FluentIcons.Type.FILE_FOLDER,  "Tệp tin & Lưu trữ");
        addNavRow(side, TAB_ABOUT,         FluentIcons.Type.PANEL_INFO,   "Giới thiệu & Phím tắt");

        side.add(Box.createVerticalGlue());
        return side;
    }

    private void addNavRow(JPanel parent, String key, FluentIcons.Type iconType, String label) {
        NavRow row = new NavRow(iconType, label, () -> selectTab(key));
        navRows.put(key, row);
        parent.add(row);
        parent.add(Box.createVerticalStrut(4));
    }

    private void buildCards() {
        cardHost.setBackground(ChatColor.BG_PANEL);
        themeRefreshers.add(() -> cardHost.setBackground(ChatColor.BG_PANEL));

        cardHost.add(buildAccountCard(),       TAB_ACCOUNT);
        cardHost.add(buildAppearanceCard(),    TAB_APPEARANCE);
        cardHost.add(buildNotificationsCard(), TAB_NOTIFICATIONS);
        cardHost.add(buildStorageCard(),       TAB_STORAGE);
        cardHost.add(buildAboutCard(),         TAB_ABOUT);
    }

    private JPanel createCardContainer(String headingText, String subText) {
        JPanel card = new JPanel();
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        card.setBackground(ChatColor.BG_PANEL);
        card.setBorder(new EmptyBorder(20, 24, 24, 24));

        JLabel h = new JLabel(headingText);
        h.setFont(ChatFonts.semibold(17));
        h.setForeground(ChatColor.TEXT_MAIN);
        h.setBorder(new EmptyBorder(0, 0, 0, 8));
        h.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel s = new JLabel(subText);
        s.setFont(ChatFonts.regular(12));
        s.setForeground(ChatColor.TEXT_SUB);
        s.setBorder(new EmptyBorder(0, 0, 0, 8));
        s.setAlignmentX(Component.LEFT_ALIGNMENT);

        card.add(h);
        card.add(Box.createVerticalStrut(3));
        card.add(s);
        card.add(Box.createVerticalStrut(16));

        themeRefreshers.add(() -> {
            card.setBackground(ChatColor.BG_PANEL);
            h.setForeground(ChatColor.TEXT_MAIN);
            s.setForeground(ChatColor.TEXT_SUB);
        });
        return card;
    }

    private JPanel createSectionBox(String titleText) {
        JPanel box = new JPanel() {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(ChatColor.BG_SURFACE_ALT);
                g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 10, 10);
                g2.setColor(ChatColor.DIVIDER);
                g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 10, 10);
                g2.dispose();
            }
            @Override public Dimension getMaximumSize() {
                Dimension pref = getPreferredSize();
                return new Dimension(Integer.MAX_VALUE, pref != null ? pref.height : Integer.MAX_VALUE);
            }
        };
        box.setOpaque(false);
        box.setLayout(new BoxLayout(box, BoxLayout.Y_AXIS));
        box.setAlignmentX(Component.LEFT_ALIGNMENT);
        box.setBorder(new EmptyBorder(14, 16, 14, 16));

        if (titleText != null && !titleText.isBlank()) {
            JLabel t = new JLabel(titleText);
            t.setFont(ChatFonts.semibold(13));
            t.setForeground(ChatColor.TEXT_MAIN);
            t.setBorder(new EmptyBorder(0, 0, 0, 8));
            t.setAlignmentX(Component.LEFT_ALIGNMENT);
            box.add(t);
            box.add(Box.createVerticalStrut(10));
            themeRefreshers.add(() -> t.setForeground(ChatColor.TEXT_MAIN));
        }
        return box;
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Tab 1: Tài khoản
    // ══════════════════════════════════════════════════════════════════════════

    private JPanel buildAccountCard() {
        JPanel card = createCardContainer("Tài khoản", "Quản lý hồ sơ cá nhân, mật khẩu và phiên đăng nhập");

        // 1. Hồ sơ & Đổi ảnh đại diện
        JPanel profileBox = createSectionBox(null);
        JPanel profileRow = new JPanel(new BorderLayout(14, 0));
        profileRow.setOpaque(false);
        profileRow.setAlignmentX(Component.LEFT_ALIGNMENT);

        avatarPreview = new JPanel() {
            @Override protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                BufferedImage custom = avatarSupplier != null ? avatarSupplier.get() : null;
                if (custom != null) {
                    g2.setClip(new Ellipse2D.Double(0, 0, 56, 56));
                    g2.drawImage(custom, 0, 0, 56, 56, null);
                    g2.setClip(null);
                    g2.setColor(ChatColor.DIVIDER);
                    g2.drawOval(0, 0, 55, 55);
                } else {
                    g2.setColor(ChatColor.ACCENT);
                    g2.fillOval(0, 0, 55, 55);
                    g2.setColor(Color.WHITE);
                    g2.setFont(ChatFonts.bold(19));
                    String initials = initialsOf(selfDisplayName);
                    FontMetrics fm = g2.getFontMetrics();
                    g2.drawString(initials, (56 - fm.stringWidth(initials)) / 2,
                            (56 - fm.getHeight()) / 2 + fm.getAscent());
                }
                g2.dispose();
            }
        };
        avatarPreview.setOpaque(false);
        avatarPreview.setPreferredSize(new Dimension(56, 56));

        JPanel meta = new JPanel();
        meta.setOpaque(false);
        meta.setLayout(new BoxLayout(meta, BoxLayout.Y_AXIS));
        profileNameLbl = new JLabel(selfDisplayName);
        profileNameLbl.setFont(ChatFonts.semibold(15));
        profileNameLbl.setForeground(ChatColor.TEXT_MAIN);
        profileUserLbl = new JLabel("@" + selfUsername);
        profileUserLbl.setFont(ChatFonts.regular(12));
        profileUserLbl.setForeground(ChatColor.TEXT_SUB);
        meta.add(Box.createVerticalGlue());
        meta.add(profileNameLbl);
        meta.add(Box.createVerticalStrut(2));
        meta.add(profileUserLbl);
        meta.add(Box.createVerticalGlue());

        JButton avatarBtn = createSoftButton("Đổi ảnh đại diện");
        avatarBtn.addActionListener(e -> {
            if (onChangeAvatar != null) onChangeAvatar.run();
            avatarPreview.repaint();
        });

        profileRow.add(avatarPreview, BorderLayout.WEST);
        profileRow.add(meta,          BorderLayout.CENTER);
        profileRow.add(avatarBtn,     BorderLayout.EAST);
        profileBox.add(profileRow);

        themeRefreshers.add(() -> {
            profileNameLbl.setForeground(ChatColor.TEXT_MAIN);
            profileUserLbl.setForeground(ChatColor.TEXT_SUB);
            avatarPreview.repaint();
        });

        // 2. Chỉnh sửa tên hiển thị
        JPanel editBox = createSectionBox("Chỉnh sửa thông tin");
        JLabel dnLbl = new JLabel("Tên hiển thị");
        dnLbl.setFont(ChatFonts.regular(12));
        dnLbl.setForeground(ChatColor.TEXT_SUB);
        dnLbl.setAlignmentX(Component.LEFT_ALIGNMENT);

        JPanel dnRow = new JPanel(new BorderLayout(8, 0));
        dnRow.setOpaque(false);
        dnRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        displayNameField = new JTextField(selfDisplayName);
        displayNameField.setFont(ChatFonts.regular(13));
        displayNameField.putClientProperty("FlatLaf.style", "arc:8; margin:5,8,5,8");
        displayNameField.setPreferredSize(new Dimension(0, 34));

        JButton saveNameBtn = createAccentButton("Lưu tên");
        dnRow.add(displayNameField, BorderLayout.CENTER);
        dnRow.add(saveNameBtn,      BorderLayout.EAST);

        profileStatusLbl = new JLabel(" ");
        profileStatusLbl.setFont(ChatFonts.regular(12));
        profileStatusLbl.setAlignmentX(Component.LEFT_ALIGNMENT);

        saveNameBtn.addActionListener(e -> {
            String newDn = displayNameField.getText().trim();
            if (newDn.isEmpty() || newDn.length() > 60) {
                setStatusLabel(profileStatusLbl, false, "Tên hiển thị phải từ 1 đến 60 ký tự.");
                return;
            }
            if (!client.isConnected()) {
                setStatusLabel(profileStatusLbl, false, "Chưa kết nối tới máy chủ.");
                return;
            }
            saveNameBtn.setEnabled(false);
            client.setProfileUpdateListener((ok, msg) -> {
                saveNameBtn.setEnabled(true);
                if (ok) {
                    selfDisplayName = msg;
                    profileNameLbl.setText(msg);
                    avatarPreview.repaint();
                    setStatusLabel(profileStatusLbl, true, "Đã cập nhật tên hiển thị.");
                } else {
                    setStatusLabel(profileStatusLbl, false, msg.isEmpty() ? "Cập nhật thất bại." : msg);
                }
            });
            client.updateDisplayName(newDn);
        });

        editBox.add(dnLbl);
        editBox.add(Box.createVerticalStrut(4));
        editBox.add(dnRow);
        editBox.add(Box.createVerticalStrut(6));
        editBox.add(profileStatusLbl);

        themeRefreshers.add(() -> dnLbl.setForeground(ChatColor.TEXT_SUB));

        // 3. Đổi mật khẩu
        JPanel pwdBox = createSectionBox("Đổi mật khẩu");
        JPasswordField oldPwdField     = createStyledPasswordField();
        JPasswordField newPwdField     = createStyledPasswordField();
        JPasswordField confirmPwdField = createStyledPasswordField();

        pwdBox.add(labeledRow("Mật khẩu hiện tại", oldPwdField));
        pwdBox.add(Box.createVerticalStrut(8));
        pwdBox.add(labeledRow("Mật khẩu mới (tối thiểu 6 ký tự)", newPwdField));
        pwdBox.add(Box.createVerticalStrut(8));
        pwdBox.add(labeledRow("Xác nhận mật khẩu mới", confirmPwdField));
        pwdBox.add(Box.createVerticalStrut(10));

        JPanel pwdActionRow = new JPanel(new BorderLayout(8, 0));
        pwdActionRow.setOpaque(false);
        pwdActionRow.setAlignmentX(Component.LEFT_ALIGNMENT);

        passwordStatusLbl = new JLabel(" ");
        passwordStatusLbl.setFont(ChatFonts.regular(12));
        JButton changePwdBtn = createAccentButton("Cập nhật mật khẩu");

        changePwdBtn.addActionListener(e -> {
            String oldP = new String(oldPwdField.getPassword());
            String newP = new String(newPwdField.getPassword());
            String cfmP = new String(confirmPwdField.getPassword());
            if (oldP.isEmpty()) {
                setStatusLabel(passwordStatusLbl, false, "Vui lòng nhập mật khẩu hiện tại.");
                return;
            }
            if (newP.length() < 6) {
                setStatusLabel(passwordStatusLbl, false, "Mật khẩu mới phải có ít nhất 6 ký tự.");
                return;
            }
            if (!newP.equals(cfmP)) {
                setStatusLabel(passwordStatusLbl, false, "Xác nhận mật khẩu mới không khớp.");
                return;
            }
            if (!client.isConnected()) {
                setStatusLabel(passwordStatusLbl, false, "Chưa kết nối tới máy chủ.");
                return;
            }
            changePwdBtn.setEnabled(false);
            client.setPasswordChangeListener((ok, msg) -> {
                changePwdBtn.setEnabled(true);
                setStatusLabel(passwordStatusLbl, ok, msg.isEmpty() ? (ok ? "Đổi mật khẩu thành công." : "Thất bại.") : msg);
                if (ok) {
                    oldPwdField.setText("");
                    newPwdField.setText("");
                    confirmPwdField.setText("");
                }
            });
            client.changePassword(oldP, newP);
        });

        pwdActionRow.add(passwordStatusLbl, BorderLayout.CENTER);
        pwdActionRow.add(changePwdBtn,      BorderLayout.EAST);
        pwdBox.add(pwdActionRow);

        // 4. Đăng xuất
        JPanel logoutBox = createSectionBox("Phiên đăng nhập");
        JPanel logoutRow = new JPanel(new BorderLayout(12, 0));
        logoutRow.setOpaque(false);
        logoutRow.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel sessionLbl = new JLabel("Đang đăng nhập trên máy chủ " + serverHost + ":" + ChatServer.PORT);
        sessionLbl.setFont(ChatFonts.regular(12));
        sessionLbl.setForeground(ChatColor.TEXT_SUB);

        JButton logoutBtn = new JButton("Đăng xuất");
        logoutBtn.setFont(ChatFonts.semibold(13));
        logoutBtn.setFocusPainted(false);
        logoutBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        logoutBtn.putClientProperty("FlatLaf.style",
                "arc:8; margin:6,16,6,16; background:#EF4444; hoverBackground:#DC2626; pressedBackground:#B91C1C; foreground:#FFFFFF; borderWidth:0");
        logoutBtn.addActionListener(e -> {
            int ans = JOptionPane.showConfirmDialog(
                    this,
                    "Bạn có chắc chắn muốn đăng xuất khỏi tài khoản @" + selfUsername + "?",
                    "Xác nhận đăng xuất",
                    JOptionPane.YES_NO_OPTION,
                    JOptionPane.QUESTION_MESSAGE
            );
            if (ans == JOptionPane.YES_OPTION) {
                dispose();
                if (onLogout != null) onLogout.run();
            }
        });

        logoutRow.add(sessionLbl, BorderLayout.CENTER);
        logoutRow.add(logoutBtn,  BorderLayout.EAST);
        logoutBox.add(logoutRow);
        themeRefreshers.add(() -> sessionLbl.setForeground(ChatColor.TEXT_SUB));

        card.add(profileBox);
        card.add(Box.createVerticalStrut(12));
        card.add(editBox);
        card.add(Box.createVerticalStrut(12));
        card.add(pwdBox);
        card.add(Box.createVerticalStrut(12));
        card.add(logoutBox);
        card.add(Box.createVerticalGlue());
        return card;
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Tab 2: Giao diện (Sáng / Tối & Cỡ chữ)
    // ══════════════════════════════════════════════════════════════════════════

    private JPanel buildAppearanceCard() {
        JPanel card = createCardContainer("Giao diện", "Tùy chỉnh chế độ màu Sáng / Tối và kích thước chữ");

        JPanel themeBox = createSectionBox("Chế độ màu");
        JPanel themeCardsRow = new JPanel(new GridLayout(1, 2, 12, 0));
        themeCardsRow.setOpaque(false);
        themeCardsRow.setAlignmentX(Component.LEFT_ALIGNMENT);

        ThemePreviewCard lightCard = new ThemePreviewCard("Chế độ Sáng", "Nền sáng dịu mắt, mặc định Zalo", false);
        ThemePreviewCard darkCard  = new ThemePreviewCard("Chế độ Tối",  "Giảm chói mắt khi dùng ban đêm", true);

        Runnable syncThemeCards = () -> {
            boolean isDark = ChatColor.isDarkMode();
            lightCard.setSelected(!isDark);
            darkCard.setSelected(isDark);
        };
        syncThemeCards.run();
        themeRefreshers.add(syncThemeCards);

        lightCard.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                if (SwingUtilities.isLeftMouseButton(e)) applyThemeSelection(false);
            }
        });
        darkCard.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                if (SwingUtilities.isLeftMouseButton(e)) applyThemeSelection(true);
            }
        });

        themeCardsRow.add(lightCard);
        themeCardsRow.add(darkCard);
        themeBox.add(themeCardsRow);

        // Cỡ chữ tin nhắn
        JPanel fontBox = createSectionBox("Cỡ chữ tin nhắn");
        JPanel fontRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        fontRow.setOpaque(false);
        fontRow.setAlignmentX(Component.LEFT_ALIGNMENT);

        int[] sizes = {13, 14, 16};
        String[] labels = {"Nhỏ (13px)", "Vừa (14px)", "Lớn (16px)"};
        ButtonGroup bg = new ButtonGroup();
        List<JToggleButton> sizeBtns = new ArrayList<>();

        for (int i = 0; i < sizes.length; i++) {
            final int sz = sizes[i];
            JToggleButton btn = new JToggleButton(labels[i]);
            btn.setFont(ChatFonts.semibold(12));
            btn.setFocusPainted(false);
            btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            btn.setSelected(AppSettings.getMessageFontSize() == sz);
            styleFontToggle(btn);
            btn.addActionListener(e -> {
                AppSettings.setMessageFontSize(sz);
                for (JToggleButton tb : sizeBtns) styleFontToggle(tb);
                if (onAppearanceSettingsChanged != null) onAppearanceSettingsChanged.run();
            });
            bg.add(btn);
            sizeBtns.add(btn);
            fontRow.add(btn);
        }
        themeRefreshers.add(() -> {
            for (JToggleButton tb : sizeBtns) styleFontToggle(tb);
        });

        JLabel fontHint = new JLabel("Áp dụng ngay cho tin nhắn mới, bong bóng chat và khung nhập liệu.");
        fontHint.setFont(ChatFonts.regular(12));
        fontHint.setForeground(ChatColor.TEXT_SUB);
        fontHint.setBorder(new EmptyBorder(0, 0, 0, 8));
        fontHint.setAlignmentX(Component.LEFT_ALIGNMENT);
        themeRefreshers.add(() -> fontHint.setForeground(ChatColor.TEXT_SUB));

        fontBox.add(fontRow);
        fontBox.add(Box.createVerticalStrut(8));
        fontBox.add(fontHint);

        card.add(themeBox);
        card.add(Box.createVerticalStrut(12));
        card.add(fontBox);
        card.add(Box.createVerticalGlue());
        return card;
    }

    private void applyThemeSelection(boolean dark) {
        if (AppSettings.isDarkTheme() == dark && ChatColor.isDarkMode() == dark) return;
        AppSettings.setDarkTheme(dark);
        if (onThemeChanged != null) {
            onThemeChanged.accept(dark);
        } else {
            ChatClient.applyTheme(dark);
        }
        refreshDialogTheme();
    }

    public void refreshDialogTheme() {
        getContentPane().setBackground(ChatColor.BG_PANEL);
        if (rightScroll != null) {
            rightScroll.getViewport().setBackground(ChatColor.BG_PANEL);
        }
        for (Runnable r : themeRefreshers) {
            r.run();
        }
        for (NavRow row : navRows.values()) {
            row.refreshTheme();
        }
        SwingUtilities.updateComponentTreeUI(this);
        revalidate();
        repaint();
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Tab 3: Thông báo & Tin nhắn (đề xuất)
    // ══════════════════════════════════════════════════════════════════════════

    private JPanel buildNotificationsCard() {
        JPanel card = createCardContainer("Thông báo & Tin nhắn", "Tùy chỉnh âm thanh, trạng thái đọc và hiển thị khung chat");

        JPanel box = createSectionBox("Tùy chọn trải nghiệm");
        JCheckBox soundChk = createOptionCheckBox(
                "Phát âm thanh khi có tin nhắn mới",
                AppSettings.isSoundEnabled(),
                val -> AppSettings.setSoundEnabled(val));

        JCheckBox statusChk = createOptionCheckBox(
                "Hiển thị trạng thái Đã gửi / Đã nhận / Đã xem dưới tin nhắn",
                AppSettings.isShowDeliveryStatus(),
                val -> {
                    AppSettings.setShowDeliveryStatus(val);
                    if (onAppearanceSettingsChanged != null) onAppearanceSettingsChanged.run();
                });

        JCheckBox infoPanelChk = createOptionCheckBox(
                "Mở sẵn bảng Thông tin hội thoại ở bên phải khi khởi động",
                AppSettings.isShowRightInfoPanel(),
                val -> AppSettings.setShowRightInfoPanel(val));

        box.add(soundChk);
        box.add(Box.createVerticalStrut(10));
        box.add(statusChk);
        box.add(Box.createVerticalStrut(10));
        box.add(infoPanelChk);

        card.add(box);
        card.add(Box.createVerticalGlue());
        return card;
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Tab 4: Tệp tin & Lưu trữ (đề xuất)
    // ══════════════════════════════════════════════════════════════════════════

    private JPanel buildStorageCard() {
        JPanel card = createCardContainer("Tệp tin & Lưu trữ", "Quản lý thư mục tải tệp tin về máy và bộ nhớ đệm Emoji");

        JPanel dirBox = createSectionBox("Thư mục lưu tệp tải về");
        downloadPathLbl = new JLabel(client.getDownloadDir().getAbsolutePath());
        downloadPathLbl.setFont(ChatFonts.semibold(12));
        downloadPathLbl.setForeground(ChatColor.TEXT_MAIN);
        downloadPathLbl.setAlignmentX(Component.LEFT_ALIGNMENT);

        storageStatsLbl = new JLabel(" ");
        storageStatsLbl.setFont(ChatFonts.regular(12));
        storageStatsLbl.setForeground(ChatColor.TEXT_SUB);
        storageStatsLbl.setAlignmentX(Component.LEFT_ALIGNMENT);

        JPanel btnRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        btnRow.setOpaque(false);
        btnRow.setAlignmentX(Component.LEFT_ALIGNMENT);

        JButton openDirBtn = createSoftButton("Mở thư mục");
        openDirBtn.addActionListener(e -> ChatFile.openWithDesktop(client.getDownloadDir()));

        JButton changeDirBtn = createAccentButton("Thay đổi thư mục...");
        changeDirBtn.addActionListener(e -> {
            JFileChooser fc = new JFileChooser(client.getDownloadDir());
            fc.setDialogTitle("Chọn thư mục lưu tệp tải về");
            fc.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
            if (fc.showOpenDialog(this) == JFileChooser.APPROVE_OPTION && fc.getSelectedFile() != null) {
                client.setDownloadDir(fc.getSelectedFile());
                downloadPathLbl.setText(client.getDownloadDir().getAbsolutePath());
                refreshStorageStats();
            }
        });

        btnRow.add(openDirBtn);
        btnRow.add(changeDirBtn);

        dirBox.add(downloadPathLbl);
        dirBox.add(Box.createVerticalStrut(4));
        dirBox.add(storageStatsLbl);
        dirBox.add(Box.createVerticalStrut(10));
        dirBox.add(btnRow);

        themeRefreshers.add(() -> {
            downloadPathLbl.setForeground(ChatColor.TEXT_MAIN);
            storageStatsLbl.setForeground(ChatColor.TEXT_SUB);
        });

        JPanel emojiBox = createSectionBox("Lịch sử Emoji gần đây");
        JPanel emojiRow = new JPanel(new BorderLayout(10, 0));
        emojiRow.setOpaque(false);
        emojiRow.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel emojiDesc = new JLabel("Xóa danh sách biểu cảm dùng gần đây của tài khoản @" + selfUsername + ".");
        emojiDesc.setFont(ChatFonts.regular(12));
        emojiDesc.setForeground(ChatColor.TEXT_SUB);

        JButton clearEmojiBtn = createSoftButton("Xóa lịch sử Emoji");
        recentClearedLbl = new JLabel(" ");
        recentClearedLbl.setFont(ChatFonts.regular(12));
        recentClearedLbl.setAlignmentX(Component.LEFT_ALIGNMENT);

        clearEmojiBtn.addActionListener(e -> {
            EmojiManager.clearRecentEmojis(selfUsername);
            setStatusLabel(recentClearedLbl, true, "Đã xóa lịch sử Emoji gần đây.");
        });

        emojiRow.add(emojiDesc,     BorderLayout.CENTER);
        emojiRow.add(clearEmojiBtn, BorderLayout.EAST);
        emojiBox.add(emojiRow);
        emojiBox.add(Box.createVerticalStrut(6));
        emojiBox.add(recentClearedLbl);

        themeRefreshers.add(() -> emojiDesc.setForeground(ChatColor.TEXT_SUB));

        card.add(dirBox);
        card.add(Box.createVerticalStrut(12));
        card.add(emojiBox);
        card.add(Box.createVerticalGlue());
        refreshStorageStats();
        return card;
    }

    private void refreshStorageStats() {
        if (storageStatsLbl == null) return;
        File dir = client.getDownloadDir();
        long totalBytes = 0L;
        int fileCount = 0;
        File[] files = dir.listFiles();
        if (files != null) {
            for (File f : files) {
                if (f.isFile()) {
                    fileCount++;
                    totalBytes += f.length();
                }
            }
        }
        storageStatsLbl.setText("Hiện có " + fileCount + " tệp (" + ChatFile.formatSize(totalBytes) + ")");
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Tab 5: Giới thiệu & Phím tắt (đề xuất)
    // ══════════════════════════════════════════════════════════════════════════

    private JPanel buildAboutCard() {
        JPanel card = createCardContainer("Giới thiệu & Phím tắt", "Thông tin ứng dụng và thao tác nhanh bằng bàn phím");

        JPanel infoBox = createSectionBox("Thông tin ứng dụng");
        String[][] rows = {
                {"Ứng dụng", "Zalo Chat Desktop (Java Swing + FlatLaf)"},
                {"Tài khoản", selfDisplayName + " (@" + selfUsername + ")"},
                {"Máy chủ", serverHost + ":" + ChatServer.PORT},
                {"Phiên bản", "Bai4 1.0 • Twemoji & Fluent UI Icons"}
        };
        for (int i = 0; i < rows.length; i++) {
            infoBox.add(createKeyValueRow(rows[i][0], rows[i][1]));
            if (i < rows.length - 1) infoBox.add(Box.createVerticalStrut(6));
        }

        JPanel scBox = createSectionBox("Phím tắt & Thao tác nhanh");
        String[][] shortcuts = {
                {"Enter", "Gửi tin nhắn đang nhập"},
                {"Ctrl + F", "Tìm kiếm tin nhắn trong hội thoại hiện tại"},
                {"Esc", "Đóng thanh tìm kiếm trong hội thoại"},
                {"Chuột phải vào tin nhắn", "Trả lời, Chuyển tiếp, Sao chép, Thu hồi hoặc Xóa"}
        };
        for (int i = 0; i < shortcuts.length; i++) {
            scBox.add(createKeyValueRow(shortcuts[i][0], shortcuts[i][1]));
            if (i < shortcuts.length - 1) scBox.add(Box.createVerticalStrut(6));
        }

        card.add(infoBox);
        card.add(Box.createVerticalStrut(12));
        card.add(scBox);
        card.add(Box.createVerticalGlue());
        return card;
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Helpers UI
    // ══════════════════════════════════════════════════════════════════════════

    private JPanel createKeyValueRow(String key, String val) {
        JPanel row = new JPanel(new BorderLayout(12, 0));
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel kLbl = new JLabel(key);
        kLbl.setFont(ChatFonts.semibold(12));
        kLbl.setForeground(ChatColor.TEXT_MAIN);
        JLabel vLbl = new JLabel(val);
        vLbl.setFont(ChatFonts.regular(12));
        vLbl.setForeground(ChatColor.TEXT_SUB);
        row.add(kLbl, BorderLayout.WEST);
        row.add(vLbl, BorderLayout.EAST);
        themeRefreshers.add(() -> {
            kLbl.setForeground(ChatColor.TEXT_MAIN);
            vLbl.setForeground(ChatColor.TEXT_SUB);
        });
        return row;
    }

    private JPanel labeledRow(String label, JPasswordField field) {
        JPanel p = new JPanel(new BorderLayout(0, 4));
        p.setOpaque(false);
        p.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel l = new JLabel(label);
        l.setFont(ChatFonts.regular(12));
        l.setForeground(ChatColor.TEXT_SUB);
        p.add(l, BorderLayout.NORTH);
        p.add(field, BorderLayout.CENTER);
        themeRefreshers.add(() -> l.setForeground(ChatColor.TEXT_SUB));
        return p;
    }

    private JPasswordField createStyledPasswordField() {
        JPasswordField pf = new JPasswordField();
        pf.setFont(ChatFonts.regular(13));
        pf.putClientProperty("FlatLaf.style", "arc:8; margin:5,8,5,8");
        pf.setPreferredSize(new Dimension(0, 34));
        return pf;
    }

    private JCheckBox createOptionCheckBox(String text, boolean initial, Consumer<Boolean> onToggle) {
        JCheckBox cb = new JCheckBox(text, initial);
        cb.setOpaque(false);
        cb.setFont(ChatFonts.regular(13));
        cb.setForeground(ChatColor.TEXT_MAIN);
        cb.setAlignmentX(Component.LEFT_ALIGNMENT);
        cb.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        cb.addActionListener(e -> onToggle.accept(cb.isSelected()));
        themeRefreshers.add(() -> cb.setForeground(ChatColor.TEXT_MAIN));
        return cb;
    }

    private JButton createAccentButton(String text) {
        JButton btn = new JButton(text);
        btn.setFont(ChatFonts.semibold(13));
        btn.setFocusPainted(false);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btn.putClientProperty("FlatLaf.style",
                "arc:8; margin:6,14,6,14; background:#0068FF; hoverBackground:#0056D6; pressedBackground:#0046B0; foreground:#FFFFFF; borderWidth:0");
        return btn;
    }

    private JButton createSoftButton(String text) {
        JButton btn = new JButton(text);
        btn.setFont(ChatFonts.semibold(12));
        btn.setFocusPainted(false);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        Runnable restyle = () -> {
            btn.setForeground(ChatColor.TEXT_MAIN);
            btn.putClientProperty("FlatLaf.style", ChatColor.isDarkMode()
                    ? "arc:8; margin:6,12,6,12; background:#2A2D36; hoverBackground:#353944; foreground:#E6EAF0; borderWidth:0"
                    : "arc:8; margin:6,12,6,12; background:#EAEDF0; hoverBackground:#DFE4EA; foreground:#081C36; borderWidth:0");
        };
        restyle.run();
        themeRefreshers.add(restyle);
        return btn;
    }

    private void styleFontToggle(JToggleButton btn) {
        boolean sel = btn.isSelected();
        if (sel) {
            btn.putClientProperty("FlatLaf.style",
                    "arc:8; margin:6,14,6,14; background:#0068FF; hoverBackground:#0056D6; selectedBackground:#0068FF; foreground:#FFFFFF; borderWidth:0");
            btn.setForeground(Color.WHITE);
        } else {
            btn.putClientProperty("FlatLaf.style", ChatColor.isDarkMode()
                    ? "arc:8; margin:6,14,6,14; background:#2A2D36; hoverBackground:#353944; foreground:#E6EAF0; borderWidth:0"
                    : "arc:8; margin:6,14,6,14; background:#EAEDF0; hoverBackground:#DFE4EA; foreground:#081C36; borderWidth:0");
            btn.setForeground(ChatColor.TEXT_MAIN);
        }
    }

    private void setStatusLabel(JLabel lbl, boolean ok, String msg) {
        lbl.setForeground(ok
                ? (ChatColor.isDarkMode() ? new Color(0x4ADE80) : new Color(0x16A34A))
                : ChatColor.DANGER);
        lbl.setText(msg);
    }

    private static String initialsOf(String name) {
        if (name == null || name.isBlank()) return "?";
        String[] parts = name.trim().split("\\s+");
        if (parts.length == 1) {
            return parts[0].substring(0, Math.min(2, parts[0].length())).toUpperCase();
        }
        return (parts[0].substring(0, 1) + parts[parts.length - 1].substring(0, 1)).toUpperCase();
    }

    private static class ScrollableCardHost extends JPanel implements Scrollable {
        ScrollableCardHost(LayoutManager layout) { super(layout); }
        @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        @Override public int getScrollableUnitIncrement(Rectangle r, int o, int d) { return 16; }
        @Override public int getScrollableBlockIncrement(Rectangle r, int o, int d) { return 100; }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        @Override public boolean getScrollableTracksViewportHeight() { return false; }
    }

    private class NavRow extends JPanel {
        private final FluentIcons.Type iconType;
        private final JLabel iconLbl;
        private final JLabel textLbl;
        private boolean selected = false;
        private boolean hovered  = false;

        NavRow(FluentIcons.Type iconType, String title, Runnable onClick) {
            this.iconType = iconType;
            setLayout(new BorderLayout(10, 0));
            setOpaque(false);
            setBorder(new EmptyBorder(9, 10, 9, 10));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setAlignmentX(Component.LEFT_ALIGNMENT);
            setMaximumSize(new Dimension(Integer.MAX_VALUE, 38));

            this.iconLbl = new JLabel(FluentIcons.of(iconType, 18, FluentIcons.ICON_DEFAULT));
            this.textLbl = new JLabel(title);
            this.textLbl.setFont(ChatFonts.regular(13));
            this.textLbl.setForeground(ChatColor.TEXT_MAIN);

            add(iconLbl, BorderLayout.WEST);
            add(textLbl, BorderLayout.CENTER);

            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { hovered = true; repaint(); }
                @Override public void mouseExited(MouseEvent e)  { hovered = false; repaint(); }
                @Override public void mousePressed(MouseEvent e) {
                    if (SwingUtilities.isLeftMouseButton(e)) onClick.run();
                }
            });
        }

        void setSelected(boolean selected) {
            this.selected = selected;
            refreshTheme();
        }

        void refreshTheme() {
            textLbl.setFont(selected ? ChatFonts.semibold(13) : ChatFonts.regular(13));
            textLbl.setForeground(selected ? ChatColor.ACCENT : ChatColor.TEXT_MAIN);
            iconLbl.setIcon(selected
                    ? FluentIcons.filled(iconType, 18, FluentIcons.ICON_ACTIVE, false)
                    : FluentIcons.of(iconType, 18, FluentIcons.ICON_DEFAULT));
            repaint();
        }

        @Override protected void paintComponent(Graphics g) {
            if (selected || hovered) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(selected ? ChatColor.SIDEBAR_SEL : ChatColor.SIDEBAR_HOVER);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 8, 8);
                g2.dispose();
            }
            super.paintComponent(g);
        }
    }

    private static class ThemePreviewCard extends JPanel {
        private final boolean darkPreview;
        private final JLabel titleLbl;
        private final JLabel descLbl;
        private boolean selected = false;

        ThemePreviewCard(String title, String desc, boolean darkPreview) {
            this.darkPreview = darkPreview;
            setLayout(new BorderLayout(0, 6));
            setOpaque(false);
            setBorder(new EmptyBorder(10, 10, 10, 10));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

            JPanel mini = new JPanel() {
                @Override protected void paintComponent(Graphics g) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    Color bg = darkPreview ? new Color(0x0F1115) : new Color(0xEBEDF0);
                    Color sb = darkPreview ? new Color(0x18191D) : Color.WHITE;
                    Color b1 = darkPreview ? new Color(0x24262C) : Color.WHITE;
                    Color b2 = darkPreview ? new Color(0x1B3A5C) : new Color(0xDCF0FF);
                    g2.setColor(bg);
                    g2.fillRoundRect(0, 0, getWidth(), getHeight(), 8, 8);
                    g2.setColor(new Color(0x0068FF));
                    g2.fillRoundRect(0, 0, 16, getHeight(), 8, 8);
                    g2.fillRect(8, 0, 8, getHeight());
                    g2.setColor(sb);
                    g2.fillRect(16, 0, 42, getHeight());
                    g2.setColor(b1);
                    g2.fillRoundRect(66, 12, 68, 16, 6, 6);
                    g2.setColor(b2);
                    g2.fillRoundRect(getWidth() - 78, 36, 68, 16, 6, 6);
                    g2.dispose();
                }
            };
            mini.setOpaque(false);
            mini.setPreferredSize(new Dimension(0, 64));

            JPanel txtCol = new JPanel(new BorderLayout(0, 2));
            txtCol.setOpaque(false);
            titleLbl = new JLabel(title);
            titleLbl.setFont(ChatFonts.semibold(13));
            descLbl = new JLabel(desc);
            descLbl.setFont(ChatFonts.regular(11));
            titleLbl.setBorder(new EmptyBorder(0, 0, 0, 6));
            descLbl.setBorder(new EmptyBorder(0, 0, 0, 6));
            txtCol.add(titleLbl, BorderLayout.NORTH);
            txtCol.add(descLbl,  BorderLayout.SOUTH);

            add(mini,   BorderLayout.CENTER);
            add(txtCol, BorderLayout.SOUTH);
        }

        void setSelected(boolean selected) {
            this.selected = selected;
            titleLbl.setForeground(selected ? ChatColor.ACCENT : ChatColor.TEXT_MAIN);
            descLbl.setForeground(ChatColor.TEXT_SUB);
            repaint();
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(ChatColor.BG_PANEL);
            g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 10, 10);
            g2.setColor(selected ? ChatColor.ACCENT : ChatColor.DIVIDER);
            g2.setStroke(new BasicStroke(selected ? 2f : 1f));
            g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 10, 10);
            g2.dispose();
            super.paintComponent(g);
        }
    }
}
