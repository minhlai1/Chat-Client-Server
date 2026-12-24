package com.mycompany.bai4.ui;

import com.mycompany.bai4.client.ChatClient;
import com.mycompany.bai4.model.MessageStore;
import com.mycompany.bai4.model.UserStore;
import com.mycompany.bai4.server.ChatServer;
import com.mycompany.bai4.util.AppSettings;
import com.mycompany.bai4.util.ChatColor;
import com.mycompany.bai4.util.ChatFonts;
import com.mycompany.bai4.util.FluentIcons;

import javax.swing.*;
import javax.swing.border.CompoundBorder;
import javax.swing.border.EmptyBorder;
import javax.swing.border.MatteBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableRowSorter;
import javax.swing.text.SimpleAttributeSet;
import javax.swing.text.StyleConstants;
import javax.swing.text.StyledDocument;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.File;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Bảng điều khiển quản trị máy chủ Zalo Server Admin (FlatLaf + Light/Dark).
 * Cung cấp các chức năng đặc quyền phía Server: điều khiển vòng đời server,
 * CRUD/khóa tài khoản, giám sát phiên & cuộc gọi, quản trị nhóm, kiểm duyệt
 * tin nhắn/tệp và nhật ký hệ thống thời gian thực.
 */
public class ServerAdminUI extends JFrame implements ChatServer.ServerEventListener {

    public static final String TAB_DASHBOARD  = "DASHBOARD";
    public static final String TAB_USERS      = "USERS";
    public static final String TAB_SESSIONS   = "SESSIONS";
    public static final String TAB_ROOMS      = "ROOMS";
    public static final String TAB_MODERATION = "MODERATION";
    public static final String TAB_LOGS       = "LOGS";

    private final ChatServer server;
    private final List<Runnable> themeRefreshers = new ArrayList<>();

    private String activeTab = TAB_DASHBOARD;
    private CardLayout contentCardLayout;
    private JPanel contentCards;
    private final Map<String, NavItemRefs> navItems = new LinkedHashMap<>();

    // Top Bar
    private JLabel serverStatusBadge;
    private JButton lanIpBtn;
    private JLabel uptimeLbl;
    private JTextField portField;
    private JButton startStopBtn;
    private JButton themeToggleBtn;
    private JLabel dbStatusLbl;

    // Dashboard
    private JLabel kpiUsersVal, kpiUsersSub;
    private JLabel kpiOnlineVal, kpiOnlineSub;
    private JLabel kpiMsgsVal, kpiMsgsSub;
    private JLabel kpiRoomsVal, kpiRoomsSub;
    private JComboBox<String> noticeScopeCombo;
    private JComboBox<TargetOption> noticeTargetCombo;
    private JTextArea noticeTextArea;
    private JLabel noticeResultLbl;
    private JTextArea dashboardLogArea;

    // Users
    private JTextField userSearchField;
    private JComboBox<String> userFilterCombo;
    private DefaultTableModel usersModel;
    private JTable usersTable;
    private TableRowSorter<DefaultTableModel> usersSorter;
    private List<UserStore.UserRecord> cachedUsers = new ArrayList<>();

    // Sessions & Calls
    private DefaultTableModel sessionsModel;
    private JTable sessionsTable;
    private DefaultTableModel callsModel;
    private JTable callsTable;

    // Rooms
    private DefaultTableModel roomsModel;
    private JTable roomsTable;
    private List<MessageStore.RoomSummary> cachedRooms = new ArrayList<>();
    private JLabel selectedRoomHeaderLbl;
    private DefaultListModel<String> roomMembersModel;
    private JList<String> roomMembersList;

    // Moderation
    private JTextField modKeywordField;
    private JComboBox<String> modTypeCombo;
    private JTextField modSenderField;
    private DefaultTableModel modModel;
    private JTable modTable;
    private List<MessageStore.Message> cachedModMessages = new ArrayList<>();

    // Logs
    private JComboBox<String> logCategoryCombo;
    private JTextField logFilterField;
    private JCheckBox autoScrollLogsChk;
    private JTextPane logPane;
    private final List<ChatServer.LogEntry> visibleLogs = new ArrayList<>();

    // Timers
    private final javax.swing.Timer uptimeTimer;
    private final javax.swing.Timer refreshDebounceTimer;
    private javax.swing.Timer lanCopyResetTimer;
    private volatile boolean refreshInFlight = false;
    private volatile boolean refreshPending = false;

    private record TargetOption(String id, String label) {
        @Override public String toString() { return label; }
    }

    private record NavItemRefs(JPanel row, JLabel iconLbl, JLabel textLbl, FluentIcons.Type iconType) {}

    public ServerAdminUI(ChatServer server) {
        super("Zalo Server — Quản trị hệ thống");
        this.server = server;
        this.server.addListener(this);

        setSize(1240, 760);
        setMinimumSize(new Dimension(980, 640));
        setLocationRelativeTo(null);
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);

        addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent e) {
                confirmAndExit();
            }
        });

        buildLayout();

        uptimeTimer = new javax.swing.Timer(1000, e -> updateUptimeDisplay());
        uptimeTimer.start();

        refreshDebounceTimer = new javax.swing.Timer(280, e -> refreshAllDataAsync());
        refreshDebounceTimer.setRepeats(false);

        syncInitialLogs();
        updateServerStateBanner(server.isRunning(), server.getPort());
        refreshAllDataAsync();
    }

    @Override
    public void dispose() {
        uptimeTimer.stop();
        refreshDebounceTimer.stop();
        if (lanCopyResetTimer != null) lanCopyResetTimer.stop();
        server.removeListener(this);
        super.dispose();
    }

    public void startServerOnPort(int listenPort) {
        portField.setText(String.valueOf(listenPort));
        try {
            server.startAsync(listenPort);
        } catch (IOException ex) {
            updateServerStateBanner(false, listenPort);
            JOptionPane.showMessageDialog(this,
                    "Không thể khởi động Server trên cổng " + listenPort + ":\n" + ex.getMessage(),
                    "Lỗi khởi động Server", JOptionPane.ERROR_MESSAGE);
        }
    }

    public void switchTab(String tabKey) {
        if (tabKey == null || contentCardLayout == null) return;
        activeTab = tabKey;
        contentCardLayout.show(contentCards, tabKey);
        updateNavSelectionStyles();
        if (TAB_MODERATION.equals(tabKey) && cachedModMessages.isEmpty()) {
            loadModerationAsync();
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Layout Construction
    // ══════════════════════════════════════════════════════════════════════════

    private void buildLayout() {
        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(ChatColor.BG_PAGE);

        root.add(buildTopBar(), BorderLayout.NORTH);
        root.add(buildSidebar(), BorderLayout.WEST);

        contentCardLayout = new CardLayout();
        contentCards = new JPanel(contentCardLayout);
        contentCards.setBackground(ChatColor.BG_PAGE);
        contentCards.setBorder(new EmptyBorder(16, 16, 16, 16));

        contentCards.add(buildDashboardPanel(), TAB_DASHBOARD);
        contentCards.add(buildUsersPanel(), TAB_USERS);
        contentCards.add(buildSessionsPanel(), TAB_SESSIONS);
        contentCards.add(buildRoomsPanel(), TAB_ROOMS);
        contentCards.add(buildModerationPanel(), TAB_MODERATION);
        contentCards.add(buildLogsPanel(), TAB_LOGS);

        root.add(contentCards, BorderLayout.CENTER);
        setContentPane(root);

        themeRefreshers.add(() -> {
            root.setBackground(ChatColor.BG_PAGE);
            contentCards.setBackground(ChatColor.BG_PAGE);
            updateNavSelectionStyles();
            updateServerStateBanner(server.isRunning(), server.getPort());
            renderLogs();
        });

        switchTab(TAB_DASHBOARD);
    }

    private JPanel buildTopBar() {
        JPanel bar = new JPanel(new BorderLayout(12, 0));
        bar.setPreferredSize(new Dimension(0, 62));
        bar.setBackground(ChatColor.BG_PANEL);
        bar.setBorder(new CompoundBorder(
                new MatteBorder(0, 0, 1, 0, ChatColor.DIVIDER),
                new EmptyBorder(0, 18, 0, 18)));

        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 15));
        left.setOpaque(false);

        JLabel brandIcon = new JLabel(FluentIcons.filled(FluentIcons.Type.NAV_CLOUD, 24, ChatColor.ACCENT));
        JLabel brandTitle = new JLabel("Zalo Server Admin");
        brandTitle.setFont(ChatFonts.semibold(16));
        brandTitle.setForeground(ChatColor.TEXT_MAIN);

        serverStatusBadge = new JLabel("● Đã dừng") {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                boolean running = server.isRunning();
                Color bg = running
                        ? (ChatColor.isDarkMode() ? new Color(0x143322) : new Color(0xE8FAEF))
                        : (ChatColor.isDarkMode() ? new Color(0x3B1D1D) : new Color(0xFEECEC));
                g2.setColor(bg);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 999, 999);
                g2.dispose();
                super.paintComponent(g);
            }
        };
        serverStatusBadge.setFont(ChatFonts.semibold(12));
        serverStatusBadge.setBorder(new EmptyBorder(4, 11, 4, 11));

        String lanIp = ChatServer.detectLocalLanIp();
        lanIpBtn = new JButton("LAN: " + lanIp);
        lanIpBtn.setFont(ChatFonts.regular(12));
        lanIpBtn.setFocusPainted(false);
        lanIpBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        lanIpBtn.setToolTipText("Nhấn để sao chép địa chỉ IP LAN của máy chủ");
        lanIpBtn.putClientProperty("FlatLaf.style", "arc:999; margin:4,11,4,11");
        lanIpBtn.addActionListener(e -> {
            String ip = ChatServer.detectLocalLanIp();
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(ip), null);
            lanIpBtn.setText("Đã chép: " + ip);
            if (lanCopyResetTimer != null) lanCopyResetTimer.stop();
            lanCopyResetTimer = new javax.swing.Timer(1800, ev -> lanIpBtn.setText("LAN: " + ChatServer.detectLocalLanIp()));
            lanCopyResetTimer.setRepeats(false);
            lanCopyResetTimer.start();
        });

        uptimeLbl = new JLabel("Uptime: 00:00:00");
        uptimeLbl.setFont(ChatFonts.regular(12));
        uptimeLbl.setForeground(ChatColor.TEXT_SUB);

        left.add(brandIcon);
        left.add(brandTitle);
        left.add(serverStatusBadge);
        left.add(lanIpBtn);
        left.add(uptimeLbl);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 13));
        right.setOpaque(false);

        JLabel portLbl = new JLabel("Cổng:");
        portLbl.setFont(ChatFonts.regular(12));
        portLbl.setForeground(ChatColor.TEXT_SUB);

        portField = new JTextField(String.valueOf(ChatServer.PORT), 5);
        portField.setHorizontalAlignment(SwingConstants.CENTER);
        portField.setFont(ChatFonts.semibold(13));
        portField.putClientProperty("FlatLaf.style", "arc:8; margin:4,6,4,6");

        startStopBtn = new JButton("Khởi động");
        startStopBtn.setFont(ChatFonts.semibold(13));
        startStopBtn.setFocusPainted(false);
        startStopBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        startStopBtn.addActionListener(e -> toggleServerStartStop());

        JButton refreshBtn = new JButton("Làm mới");
        refreshBtn.setFont(ChatFonts.regular(12));
        refreshBtn.setFocusPainted(false);
        refreshBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        refreshBtn.putClientProperty("FlatLaf.style", "arc:8; margin:6,12,6,12");
        refreshBtn.addActionListener(e -> refreshAllDataAsync());

        themeToggleBtn = new JButton(AppSettings.isDarkTheme() ? "Giao diện: Tối" : "Giao diện: Sáng");
        themeToggleBtn.setFont(ChatFonts.regular(12));
        themeToggleBtn.setFocusPainted(false);
        themeToggleBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        themeToggleBtn.putClientProperty("FlatLaf.style", "arc:8; margin:6,12,6,12");
        themeToggleBtn.addActionListener(e -> toggleTheme());

        right.add(portLbl);
        right.add(portField);
        right.add(startStopBtn);
        right.add(refreshBtn);
        right.add(themeToggleBtn);

        bar.add(left, BorderLayout.WEST);
        bar.add(right, BorderLayout.EAST);

        themeRefreshers.add(() -> {
            bar.setBackground(ChatColor.BG_PANEL);
            bar.setBorder(new CompoundBorder(
                    new MatteBorder(0, 0, 1, 0, ChatColor.DIVIDER),
                    new EmptyBorder(0, 18, 0, 18)));
            brandIcon.setIcon(FluentIcons.filled(FluentIcons.Type.NAV_CLOUD, 24, ChatColor.ACCENT));
            brandTitle.setForeground(ChatColor.TEXT_MAIN);
            portLbl.setForeground(ChatColor.TEXT_SUB);
            uptimeLbl.setForeground(ChatColor.TEXT_SUB);
            themeToggleBtn.setText(ChatColor.isDarkMode() ? "Giao diện: Tối" : "Giao diện: Sáng");
        });
        return bar;
    }

    private JPanel buildSidebar() {
        JPanel sidebar = new JPanel(new BorderLayout());
        sidebar.setPreferredSize(new Dimension(215, 0));
        sidebar.setBackground(ChatColor.BG_SIDEBAR);
        sidebar.setBorder(new CompoundBorder(
                new MatteBorder(0, 0, 0, 1, ChatColor.DIVIDER),
                new EmptyBorder(14, 10, 12, 10)));

        JPanel navList = new JPanel();
        navList.setLayout(new BoxLayout(navList, BoxLayout.Y_AXIS));
        navList.setOpaque(false);

        navList.add(buildNavItem(TAB_DASHBOARD, "Tổng quan", FluentIcons.Type.NAV_CLOUD));
        navList.add(Box.createVerticalStrut(4));
        navList.add(buildNavItem(TAB_USERS, "Tài khoản", FluentIcons.Type.NAV_CONTACTS));
        navList.add(Box.createVerticalStrut(4));
        navList.add(buildNavItem(TAB_SESSIONS, "Phiên & Cuộc gọi", FluentIcons.Type.CALL));
        navList.add(Box.createVerticalStrut(4));
        navList.add(buildNavItem(TAB_ROOMS, "Nhóm chat", FluentIcons.Type.GROUP_ADD));
        navList.add(Box.createVerticalStrut(4));
        navList.add(buildNavItem(TAB_MODERATION, "Kiểm duyệt", FluentIcons.Type.NAV_CHAT));
        navList.add(Box.createVerticalStrut(4));
        navList.add(buildNavItem(TAB_LOGS, "Nhật ký hệ thống", FluentIcons.Type.NAV_TASKS));

        JPanel bottom = new JPanel(new BorderLayout(0, 4));
        bottom.setOpaque(false);
        bottom.setBorder(new CompoundBorder(
                new MatteBorder(1, 0, 0, 0, ChatColor.DIVIDER),
                new EmptyBorder(10, 6, 2, 6)));

        dbStatusLbl = new JLabel("● MySQL: Đang kiểm tra...");
        dbStatusLbl.setFont(ChatFonts.semibold(12));
        dbStatusLbl.setForeground(ChatColor.TEXT_SUB);

        JLabel hintLbl = new JLabel("Quản trị tập trung TCP/MySQL");
        hintLbl.setFont(ChatFonts.regular(11));
        hintLbl.setForeground(ChatColor.TEXT_DIM);

        bottom.add(dbStatusLbl, BorderLayout.NORTH);
        bottom.add(hintLbl, BorderLayout.SOUTH);

        sidebar.add(navList, BorderLayout.NORTH);
        sidebar.add(bottom, BorderLayout.SOUTH);

        themeRefreshers.add(() -> {
            sidebar.setBackground(ChatColor.BG_SIDEBAR);
            sidebar.setBorder(new CompoundBorder(
                    new MatteBorder(0, 0, 0, 1, ChatColor.DIVIDER),
                    new EmptyBorder(14, 10, 12, 10)));
            bottom.setBorder(new CompoundBorder(
                    new MatteBorder(1, 0, 0, 0, ChatColor.DIVIDER),
                    new EmptyBorder(10, 6, 2, 6)));
            hintLbl.setForeground(ChatColor.TEXT_DIM);
        });
        return sidebar;
    }

    private JPanel buildNavItem(String tabKey, String title, FluentIcons.Type iconType) {
        final boolean[] hovered = {false};
        JPanel row = new JPanel(new BorderLayout(10, 0)) {
            @Override protected void paintComponent(Graphics g) {
                boolean selected = tabKey.equals(activeTab);
                if (selected || hovered[0]) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.setColor(selected ? ChatColor.SIDEBAR_SEL : ChatColor.SIDEBAR_HOVER);
                    g2.fillRoundRect(0, 0, getWidth(), getHeight(), 8, 8);
                    g2.dispose();
                }
                super.paintComponent(g);
            }
            @Override public Dimension getMaximumSize() {
                return new Dimension(Integer.MAX_VALUE, 40);
            }
        };
        row.setOpaque(false);
        row.setPreferredSize(new Dimension(190, 40));
        row.setBorder(new EmptyBorder(0, 12, 0, 10));
        row.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        JLabel iconLbl = new JLabel(FluentIcons.of(iconType, 18, FluentIcons.ICON_DEFAULT));
        JLabel textLbl = new JLabel(title);
        textLbl.setFont(ChatFonts.semibold(13));
        textLbl.setForeground(ChatColor.TEXT_MAIN);

        row.add(iconLbl, BorderLayout.WEST);
        row.add(textLbl, BorderLayout.CENTER);

        MouseAdapter adapter = new MouseAdapter() {
            @Override public void mouseEntered(MouseEvent e) { hovered[0] = true; row.repaint(); }
            @Override public void mouseExited(MouseEvent e)  { hovered[0] = false; row.repaint(); }
            @Override public void mousePressed(MouseEvent e) {
                if (SwingUtilities.isLeftMouseButton(e)) switchTab(tabKey);
            }
        };
        row.addMouseListener(adapter);
        iconLbl.addMouseListener(adapter);
        textLbl.addMouseListener(adapter);

        navItems.put(tabKey, new NavItemRefs(row, iconLbl, textLbl, iconType));
        return row;
    }

    private void updateNavSelectionStyles() {
        for (Map.Entry<String, NavItemRefs> e : navItems.entrySet()) {
            boolean selected = e.getKey().equals(activeTab);
            NavItemRefs refs = e.getValue();
            refs.textLbl().setForeground(selected ? ChatColor.ACCENT : ChatColor.TEXT_MAIN);
            refs.iconLbl().setIcon(selected
                    ? FluentIcons.filled(refs.iconType(), 18, ChatColor.ACCENT)
                    : FluentIcons.of(refs.iconType(), 18, FluentIcons.ICON_DEFAULT));
            refs.row().repaint();
        }
    }

    private JPanel createCardPanel(LayoutManager layout, int pad) {
        JPanel card = new JPanel(layout) {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(ChatColor.BG_PANEL);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 12, 12);
                g2.setColor(ChatColor.DIVIDER);
                g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 12, 12);
                g2.dispose();
            }
        };
        card.setOpaque(false);
        card.setBorder(new EmptyBorder(pad, pad, pad, pad));
        return card;
    }

    private JPanel buildDashboardPanel() {
        JPanel dash = new JPanel(new BorderLayout(0, 14));
        dash.setOpaque(false);

        JPanel kpiGrid = new JPanel(new GridLayout(1, 4, 14, 0));
        kpiGrid.setOpaque(false);

        kpiUsersVal = new JLabel("0");
        kpiUsersSub = new JLabel("0 bị khóa");
        kpiOnlineVal = new JLabel("0");
        kpiOnlineSub = new JLabel("0 cuộc gọi");
        kpiMsgsVal = new JLabel("0");
        kpiMsgsSub = new JLabel("0 tệp đính kèm");
        kpiRoomsVal = new JLabel("0");
        kpiRoomsSub = new JLabel("Cổng :" + server.getPort());

        kpiGrid.add(buildKpiCard("Tổng tài khoản", kpiUsersVal, kpiUsersSub, FluentIcons.Type.NAV_CONTACTS, ChatColor.ACCENT));
        kpiGrid.add(buildKpiCard("Đang trực tuyến", kpiOnlineVal, kpiOnlineSub, FluentIcons.Type.CALL, ChatColor.ACCENT2));
        kpiGrid.add(buildKpiCard("Tổng tin nhắn", kpiMsgsVal, kpiMsgsSub, FluentIcons.Type.NAV_CHAT, ChatColor.ICON_GROUP));
        kpiGrid.add(buildKpiCard("Nhóm trò chuyện", kpiRoomsVal, kpiRoomsSub, FluentIcons.Type.GROUP_ADD, ChatColor.ICON_EMOJI));

        JPanel bottomGrid = new JPanel(new GridLayout(1, 2, 14, 0));
        bottomGrid.setOpaque(false);

        // Broadcast Notice Card
        JPanel noticeCard = createCardPanel(new BorderLayout(0, 10), 16);
        JLabel noticeTitle = new JLabel("Phát thông báo hệ thống");
        noticeTitle.setFont(ChatFonts.semibold(15));
        noticeTitle.setForeground(ChatColor.TEXT_MAIN);

        JPanel noticeControls = new JPanel();
        noticeControls.setLayout(new BoxLayout(noticeControls, BoxLayout.Y_AXIS));
        noticeControls.setOpaque(false);

        noticeScopeCombo = new JComboBox<>(new String[]{
                "Tất cả người dùng online",
                "Một người dùng cụ thể",
                "Một nhóm cụ thể"
        });
        noticeScopeCombo.setFont(ChatFonts.regular(13));
        noticeScopeCombo.setAlignmentX(Component.LEFT_ALIGNMENT);
        noticeScopeCombo.setMaximumSize(new Dimension(Integer.MAX_VALUE, 34));

        noticeTargetCombo = new JComboBox<>();
        noticeTargetCombo.setFont(ChatFonts.regular(13));
        noticeTargetCombo.setAlignmentX(Component.LEFT_ALIGNMENT);
        noticeTargetCombo.setMaximumSize(new Dimension(Integer.MAX_VALUE, 34));
        noticeTargetCombo.setEnabled(false);

        noticeScopeCombo.addActionListener(e -> rebuildNoticeTargets());

        noticeTextArea = new JTextArea(4, 20);
        noticeTextArea.setLineWrap(true);
        noticeTextArea.setWrapStyleWord(true);
        noticeTextArea.setFont(ChatFonts.regular(13));
        noticeTextArea.setBackground(ChatColor.BG_SURFACE_ALT);
        noticeTextArea.setForeground(ChatColor.TEXT_MAIN);
        noticeTextArea.setCaretColor(ChatColor.TEXT_MAIN);
        noticeTextArea.setBorder(new EmptyBorder(6, 8, 6, 8));
        JScrollPane msgScroll = new JScrollPane(noticeTextArea);
        msgScroll.setAlignmentX(Component.LEFT_ALIGNMENT);
        msgScroll.setBorder(new MatteBorder(1, 1, 1, 1, ChatColor.DIVIDER));

        JLabel scopeLbl = new JLabel("Đối tượng nhận:");
        scopeLbl.setFont(ChatFonts.semibold(12));
        scopeLbl.setForeground(ChatColor.TEXT_SUB);
        scopeLbl.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel targetLbl = new JLabel("Chi tiết người / nhóm nhận:");
        targetLbl.setFont(ChatFonts.semibold(12));
        targetLbl.setForeground(ChatColor.TEXT_SUB);
        targetLbl.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel contentLbl = new JLabel("Nội dung thông báo:");
        contentLbl.setFont(ChatFonts.semibold(12));
        contentLbl.setForeground(ChatColor.TEXT_SUB);
        contentLbl.setAlignmentX(Component.LEFT_ALIGNMENT);

        noticeControls.add(scopeLbl);
        noticeControls.add(Box.createVerticalStrut(4));
        noticeControls.add(noticeScopeCombo);
        noticeControls.add(Box.createVerticalStrut(8));
        noticeControls.add(targetLbl);
        noticeControls.add(Box.createVerticalStrut(4));
        noticeControls.add(noticeTargetCombo);
        noticeControls.add(Box.createVerticalStrut(10));
        noticeControls.add(contentLbl);
        noticeControls.add(Box.createVerticalStrut(4));
        noticeControls.add(msgScroll);

        JPanel noticeFooter = new JPanel(new BorderLayout(8, 0));
        noticeFooter.setOpaque(false);
        noticeResultLbl = new JLabel("Gửi trực tiếp tới các client đang kết nối");
        noticeResultLbl.setFont(ChatFonts.regular(12));
        noticeResultLbl.setForeground(ChatColor.TEXT_SUB);

        JButton sendNoticeBtn = new JButton("Gửi thông báo");
        sendNoticeBtn.setFont(ChatFonts.semibold(13));
        sendNoticeBtn.setFocusPainted(false);
        sendNoticeBtn.putClientProperty("FlatLaf.style",
                "arc:8; margin:6,16,6,16; background:#0068FF; hoverBackground:#0056D6; pressedBackground:#0046B0; foreground:#FFFFFF; borderWidth:0");
        sendNoticeBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        sendNoticeBtn.addActionListener(e -> handleSendBroadcastNotice());

        noticeFooter.add(noticeResultLbl, BorderLayout.CENTER);
        noticeFooter.add(sendNoticeBtn, BorderLayout.EAST);

        noticeCard.add(noticeTitle, BorderLayout.NORTH);
        noticeCard.add(noticeControls, BorderLayout.CENTER);
        noticeCard.add(noticeFooter, BorderLayout.SOUTH);

        // Recent Activity Card
        JPanel logCard = createCardPanel(new BorderLayout(0, 10), 16);
        JPanel logHeader = new JPanel(new BorderLayout());
        logHeader.setOpaque(false);
        JLabel logTitle = new JLabel("Hoạt động gần đây");
        logTitle.setFont(ChatFonts.semibold(15));
        logTitle.setForeground(ChatColor.TEXT_MAIN);

        JButton openLogsBtn = new JButton("Xem toàn bộ nhật ký");
        openLogsBtn.setFont(ChatFonts.regular(12));
        openLogsBtn.setFocusPainted(false);
        openLogsBtn.putClientProperty("FlatLaf.style", "arc:8; margin:4,10,4,10");
        openLogsBtn.addActionListener(e -> switchTab(TAB_LOGS));

        logHeader.add(logTitle, BorderLayout.WEST);
        logHeader.add(openLogsBtn, BorderLayout.EAST);

        dashboardLogArea = new JTextArea();
        dashboardLogArea.setEditable(false);
        dashboardLogArea.setLineWrap(true);
        dashboardLogArea.setWrapStyleWord(true);
        dashboardLogArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        dashboardLogArea.setBackground(ChatColor.BG_SURFACE_ALT);
        dashboardLogArea.setForeground(ChatColor.TEXT_MAIN);
        dashboardLogArea.setBorder(new EmptyBorder(8, 10, 8, 10));
        JScrollPane recentScroll = new JScrollPane(dashboardLogArea);
        recentScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        recentScroll.setBorder(new MatteBorder(1, 1, 1, 1, ChatColor.DIVIDER));

        logCard.add(logHeader, BorderLayout.NORTH);
        logCard.add(recentScroll, BorderLayout.CENTER);

        bottomGrid.add(noticeCard);
        bottomGrid.add(logCard);

        dash.add(kpiGrid, BorderLayout.NORTH);
        dash.add(bottomGrid, BorderLayout.CENTER);

        themeRefreshers.add(() -> {
            noticeTitle.setForeground(ChatColor.TEXT_MAIN);
            scopeLbl.setForeground(ChatColor.TEXT_SUB);
            targetLbl.setForeground(ChatColor.TEXT_SUB);
            contentLbl.setForeground(ChatColor.TEXT_SUB);
            noticeResultLbl.setForeground(ChatColor.TEXT_SUB);
            noticeTextArea.setBackground(ChatColor.BG_SURFACE_ALT);
            noticeTextArea.setForeground(ChatColor.TEXT_MAIN);
            noticeTextArea.setCaretColor(ChatColor.TEXT_MAIN);
            msgScroll.setBorder(new MatteBorder(1, 1, 1, 1, ChatColor.DIVIDER));
            logTitle.setForeground(ChatColor.TEXT_MAIN);
            dashboardLogArea.setBackground(ChatColor.BG_SURFACE_ALT);
            dashboardLogArea.setForeground(ChatColor.TEXT_MAIN);
            recentScroll.setBorder(new MatteBorder(1, 1, 1, 1, ChatColor.DIVIDER));
        });
        return dash;
    }

    private JPanel buildKpiCard(String label, JLabel valueLbl, JLabel subLbl, FluentIcons.Type iconType, Color accent) {
        JPanel card = createCardPanel(new BorderLayout(0, 8), 16);

        JPanel top = new JPanel(new BorderLayout());
        top.setOpaque(false);
        JLabel title = new JLabel(label);
        title.setFont(ChatFonts.semibold(13));
        title.setForeground(ChatColor.TEXT_SUB);
        JLabel icon = new JLabel(FluentIcons.filled(iconType, 20, accent));
        top.add(title, BorderLayout.WEST);
        top.add(icon, BorderLayout.EAST);

        valueLbl.setFont(ChatFonts.semibold(26));
        valueLbl.setForeground(ChatColor.TEXT_MAIN);

        subLbl.setFont(ChatFonts.regular(12));
        subLbl.setForeground(ChatColor.TEXT_SUB);

        card.add(top, BorderLayout.NORTH);
        card.add(valueLbl, BorderLayout.CENTER);
        card.add(subLbl, BorderLayout.SOUTH);

        themeRefreshers.add(() -> {
            title.setForeground(ChatColor.TEXT_SUB);
            valueLbl.setForeground(ChatColor.TEXT_MAIN);
            subLbl.setForeground(ChatColor.TEXT_SUB);
        });
        return card;
    }

    private JPanel buildUsersPanel() {
        JPanel panel = new JPanel(new BorderLayout(0, 12));
        panel.setOpaque(false);

        JPanel toolbar = createCardPanel(new BorderLayout(10, 0), 12);
        JPanel filters = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        filters.setOpaque(false);

        userSearchField = new JTextField(20);
        userSearchField.setFont(ChatFonts.regular(13));
        userSearchField.putClientProperty("JTextField.placeholderText", "Tìm username hoặc tên hiển thị...");
        userSearchField.putClientProperty("FlatLaf.style", "arc:8; margin:4,8,4,8");
        userSearchField.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { applyUserFilter(); }
            public void removeUpdate(DocumentEvent e) { applyUserFilter(); }
            public void changedUpdate(DocumentEvent e) { applyUserFilter(); }
        });

        userFilterCombo = new JComboBox<>(new String[]{"Tất cả", "Đang online", "Ngoại tuyến", "Đang bị khóa"});
        userFilterCombo.setFont(ChatFonts.regular(12));
        userFilterCombo.addActionListener(e -> applyUserFilter());

        filters.add(userSearchField);
        filters.add(userFilterCombo);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        actions.setOpaque(false);

        JButton addBtn = createPrimaryButton("+ Thêm", e -> handleAddUser());
        JButton editBtn = createSoftButton("Sửa", e -> handleEditSelectedUser());
        JButton resetPwdBtn = createSoftButton("Đặt lại MK", e -> handleResetSelectedUserPassword());
        JButton lockBtn = createSoftButton("Khóa / Mở", e -> handleToggleLockSelectedUser());
        JButton deleteBtn = createDangerButton("Xóa", e -> handleDeleteSelectedUser());
        JButton exportBtn = createSoftButton("Xuất CSV", e -> handleExportUsersCsv());

        actions.add(addBtn);
        actions.add(editBtn);
        actions.add(resetPwdBtn);
        actions.add(lockBtn);
        actions.add(deleteBtn);
        actions.add(exportBtn);

        toolbar.add(filters, BorderLayout.WEST);
        toolbar.add(actions, BorderLayout.EAST);

        usersModel = new DefaultTableModel(
                new Object[]{"Username", "Tên hiển thị", "Trạng thái", "Địa chỉ IP", "Avatar", "Tin nhắn", "Đăng nhập gần nhất", "Ngày tạo"}, 0) {
            @Override public boolean isCellEditable(int row, int col) { return false; }
            @Override public Class<?> getColumnClass(int columnIndex) {
                return columnIndex == 5 ? Integer.class : String.class;
            }
        };
        usersTable = new JTable(usersModel);
        styleTable(usersTable);
        setColumnWidths(usersTable, 105, 145, 85, 110, 80, 70, 140, 130);
        usersSorter = new TableRowSorter<>(usersModel);
        usersTable.setRowSorter(usersSorter);

        usersTable.getColumnModel().getColumn(2).setCellRenderer(new DefaultTableCellRenderer() {
            @Override public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                                                                     boolean hasFocus, int row, int column) {
                JLabel lbl = (JLabel) super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
                lbl.setHorizontalAlignment(SwingConstants.CENTER);
                lbl.setFont(ChatFonts.semibold(12));
                String val = value == null ? "" : value.toString();
                if (!isSelected) {
                    if ("Online".equals(val)) lbl.setForeground(ChatColor.ACCENT2);
                    else if ("Bị khóa".equals(val)) lbl.setForeground(ChatColor.DANGER);
                    else lbl.setForeground(ChatColor.TEXT_SUB);
                }
                return lbl;
            }
        });

        JPopupMenu userPopup = new JPopupMenu();
        JMenuItem pmEdit = new JMenuItem("Chỉnh sửa thông tin");
        pmEdit.addActionListener(e -> handleEditSelectedUser());
        JMenuItem pmResetPwd = new JMenuItem("Đặt lại mật khẩu");
        pmResetPwd.addActionListener(e -> handleResetSelectedUserPassword());
        JMenuItem pmClearAvt = new JMenuItem("Xóa ảnh đại diện");
        pmClearAvt.addActionListener(e -> handleClearSelectedUserAvatar());
        JMenuItem pmLock = new JMenuItem("Khóa / Mở khóa tài khoản");
        pmLock.addActionListener(e -> handleToggleLockSelectedUser());
        JMenuItem pmKick = new JMenuItem("Ngắt kết nối (Kick)");
        pmKick.addActionListener(e -> {
            UserStore.UserRecord rec = getSelectedUserRecord();
            if (rec != null) server.adminKickUser(rec.username(), "Ngắt kết nối từ quản trị viên.");
        });
        JMenuItem pmDelete = new JMenuItem("Xóa tài khoản");
        pmDelete.addActionListener(e -> handleDeleteSelectedUser());
        userPopup.add(pmEdit);
        userPopup.add(pmResetPwd);
        userPopup.add(pmClearAvt);
        userPopup.addSeparator();
        userPopup.add(pmLock);
        userPopup.add(pmKick);
        userPopup.add(pmDelete);

        usersTable.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(e)) {
                    handleEditSelectedUser();
                }
            }
            @Override public void mousePressed(MouseEvent e)  { maybeShowPopup(e); }
            @Override public void mouseReleased(MouseEvent e) { maybeShowPopup(e); }
            private void maybeShowPopup(MouseEvent e) {
                if (e.isPopupTrigger()) {
                    int row = usersTable.rowAtPoint(e.getPoint());
                    if (row >= 0) usersTable.setRowSelectionInterval(row, row);
                    userPopup.show(e.getComponent(), e.getX(), e.getY());
                }
            }
        });

        JPanel tableCard = createCardPanel(new BorderLayout(), 8);
        JScrollPane scroll = new JScrollPane(usersTable);
        scroll.setBorder(null);
        tableCard.add(scroll, BorderLayout.CENTER);

        panel.add(toolbar, BorderLayout.NORTH);
        panel.add(tableCard, BorderLayout.CENTER);

        themeRefreshers.add(() -> styleTable(usersTable));
        return panel;
    }

    private JPanel buildSessionsPanel() {
        JPanel topCard = createCardPanel(new BorderLayout(0, 10), 14);
        JPanel topHead = new JPanel(new BorderLayout());
        topHead.setOpaque(false);
        JLabel sTitle = new JLabel("Phiên kết nối trực tuyến");
        sTitle.setFont(ChatFonts.semibold(15));
        sTitle.setForeground(ChatColor.TEXT_MAIN);

        JPanel sBtns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        sBtns.setOpaque(false);
        JButton kickBtn = createDangerButton("Ngắt kết nối (Kick)", e -> handleKickSelectedSession());
        JButton warnBtn = createSoftButton("Gửi cảnh báo riêng", e -> handleWarnSelectedSession());
        JButton lockBtn = createSoftButton("Khóa tài khoản", e -> handleLockSelectedSession());
        sBtns.add(warnBtn);
        sBtns.add(lockBtn);
        sBtns.add(kickBtn);

        topHead.add(sTitle, BorderLayout.WEST);
        topHead.add(sBtns, BorderLayout.EAST);

        sessionsModel = new DefaultTableModel(
                new Object[]{"Username", "Tên hiển thị", "Địa chỉ IP", "Kết nối lúc", "Trạng thái cuộc gọi"}, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        sessionsTable = new JTable(sessionsModel);
        styleTable(sessionsTable);
        JScrollPane sScroll = new JScrollPane(sessionsTable);
        sScroll.setBorder(null);
        topCard.add(topHead, BorderLayout.NORTH);
        topCard.add(sScroll, BorderLayout.CENTER);

        JPanel bottomCard = createCardPanel(new BorderLayout(0, 10), 14);
        JPanel botHead = new JPanel(new BorderLayout());
        botHead.setOpaque(false);
        JLabel cTitle = new JLabel("Cuộc gọi đang hoạt động");
        cTitle.setFont(ChatFonts.semibold(15));
        cTitle.setForeground(ChatColor.TEXT_MAIN);

        JButton endCallBtn = createDangerButton("Ngắt cuộc gọi", e -> handleEndSelectedCall());
        botHead.add(cTitle, BorderLayout.WEST);
        botHead.add(endCallBtn, BorderLayout.EAST);

        callsModel = new DefaultTableModel(
                new Object[]{"Call ID", "Người gọi", "Người nhận", "Loại", "Trạng thái"}, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        callsTable = new JTable(callsModel);
        styleTable(callsTable);
        JScrollPane cScroll = new JScrollPane(callsTable);
        cScroll.setBorder(null);
        bottomCard.add(botHead, BorderLayout.NORTH);
        bottomCard.add(cScroll, BorderLayout.CENTER);

        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, topCard, bottomCard);
        split.setResizeWeight(0.56);
        split.setDividerSize(10);
        split.setBorder(null);
        split.setOpaque(false);

        JPanel wrap = new JPanel(new BorderLayout());
        wrap.setOpaque(false);
        wrap.add(split, BorderLayout.CENTER);

        themeRefreshers.add(() -> {
            sTitle.setForeground(ChatColor.TEXT_MAIN);
            cTitle.setForeground(ChatColor.TEXT_MAIN);
            styleTable(sessionsTable);
            styleTable(callsTable);
        });
        return wrap;
    }

    private JPanel buildRoomsPanel() {
        JPanel leftCard = createCardPanel(new BorderLayout(0, 10), 14);
        JPanel leftHead = new JPanel(new BorderLayout());
        leftHead.setOpaque(false);
        JLabel rTitle = new JLabel("Danh sách nhóm chat");
        rTitle.setFont(ChatFonts.semibold(15));
        rTitle.setForeground(ChatColor.TEXT_MAIN);

        JPanel leftBtns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        leftBtns.setOpaque(false);
        JButton createRoomBtn = createPrimaryButton("+ Tạo nhóm", e -> handleAdminCreateRoom());
        JButton reloadBtn = createSoftButton("Làm mới", e -> refreshAllDataAsync());
        leftBtns.add(createRoomBtn);
        leftBtns.add(reloadBtn);

        leftHead.add(rTitle, BorderLayout.WEST);
        leftHead.add(leftBtns, BorderLayout.EAST);

        roomsModel = new DefaultTableModel(
                new Object[]{"Room Key", "Tên nhóm", "Người tạo", "Thành viên", "Tin nhắn", "Ngày tạo"}, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        roomsTable = new JTable(roomsModel);
        styleTable(roomsTable);
        setColumnWidths(roomsTable, 85, 165, 90, 90, 75, 145);
        roomsTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) updateSelectedRoomDetails();
        });
        JScrollPane rScroll = new JScrollPane(roomsTable);
        rScroll.setBorder(null);
        leftCard.add(leftHead, BorderLayout.NORTH);
        leftCard.add(rScroll, BorderLayout.CENTER);

        JPanel rightCard = createCardPanel(new BorderLayout(0, 10), 14);
        JPanel detailTop = new JPanel();
        detailTop.setLayout(new BoxLayout(detailTop, BoxLayout.Y_AXIS));
        detailTop.setOpaque(false);

        selectedRoomHeaderLbl = new JLabel("Chọn một nhóm để xem chi tiết");
        selectedRoomHeaderLbl.setFont(ChatFonts.semibold(14));
        selectedRoomHeaderLbl.setForeground(ChatColor.TEXT_MAIN);
        selectedRoomHeaderLbl.setAlignmentX(Component.LEFT_ALIGNMENT);

        JPanel roomActionBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 6));
        roomActionBar.setOpaque(false);
        roomActionBar.setAlignmentX(Component.LEFT_ALIGNMENT);
        JButton renameBtn = createSoftButton("Đổi tên", e -> handleRenameSelectedRoom());
        JButton addMemBtn = createPrimaryButton("+ Thêm thành viên", e -> handleAddMembersToSelectedRoom());
        JButton dissolveBtn = createDangerButton("Giải tán nhóm", e -> handleDissolveSelectedRoom());
        roomActionBar.add(renameBtn);
        roomActionBar.add(addMemBtn);
        roomActionBar.add(dissolveBtn);

        detailTop.add(selectedRoomHeaderLbl);
        detailTop.add(roomActionBar);

        roomMembersModel = new DefaultListModel<>();
        roomMembersList = new JList<>(roomMembersModel);
        roomMembersList.setFont(ChatFonts.regular(13));
        roomMembersList.setBackground(ChatColor.BG_SURFACE_ALT);
        roomMembersList.setForeground(ChatColor.TEXT_MAIN);
        roomMembersList.setFixedCellHeight(30);
        JScrollPane memScroll = new JScrollPane(roomMembersList);
        memScroll.setBorder(new MatteBorder(1, 1, 1, 1, ChatColor.DIVIDER));

        JPanel detailFooter = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        detailFooter.setOpaque(false);
        JButton removeMemBtn = createDangerButton("Xóa thành viên khỏi nhóm", e -> handleRemoveSelectedRoomMember());
        detailFooter.add(removeMemBtn);

        rightCard.add(detailTop, BorderLayout.NORTH);
        rightCard.add(memScroll, BorderLayout.CENTER);
        rightCard.add(detailFooter, BorderLayout.SOUTH);

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, leftCard, rightCard);
        split.setResizeWeight(0.65);
        split.setDividerSize(10);
        split.setBorder(null);
        split.setOpaque(false);

        JPanel wrap = new JPanel(new BorderLayout());
        wrap.setOpaque(false);
        wrap.add(split, BorderLayout.CENTER);

        themeRefreshers.add(() -> {
            rTitle.setForeground(ChatColor.TEXT_MAIN);
            selectedRoomHeaderLbl.setForeground(ChatColor.TEXT_MAIN);
            roomMembersList.setBackground(ChatColor.BG_SURFACE_ALT);
            roomMembersList.setForeground(ChatColor.TEXT_MAIN);
            memScroll.setBorder(new MatteBorder(1, 1, 1, 1, ChatColor.DIVIDER));
            styleTable(roomsTable);
        });
        return wrap;
    }

    private JPanel buildModerationPanel() {
        JPanel panel = new JPanel(new BorderLayout(0, 12));
        panel.setOpaque(false);

        JPanel toolbar = createCardPanel(new BorderLayout(8, 0), 12);
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        left.setOpaque(false);

        modKeywordField = new JTextField(16);
        modKeywordField.setFont(ChatFonts.regular(13));
        modKeywordField.putClientProperty("JTextField.placeholderText", "Từ khóa nội dung / tên tệp...");
        modKeywordField.putClientProperty("FlatLaf.style", "arc:8; margin:4,8,4,8");
        modKeywordField.addActionListener(e -> loadModerationAsync());

        modTypeCombo = new JComboBox<>(new String[]{"Tất cả loại", "Nhóm chung (group)", "Nhóm riêng (room)", "1-1 (private)"});
        modTypeCombo.setFont(ChatFonts.regular(12));

        modSenderField = new JTextField(11);
        modSenderField.setFont(ChatFonts.regular(13));
        modSenderField.putClientProperty("JTextField.placeholderText", "Người gửi...");
        modSenderField.putClientProperty("FlatLaf.style", "arc:8; margin:4,8,4,8");
        modSenderField.addActionListener(e -> loadModerationAsync());

        JButton searchBtn = createPrimaryButton("Tìm kiếm", e -> loadModerationAsync());

        left.add(modKeywordField);
        left.add(modTypeCombo);
        left.add(modSenderField);
        left.add(searchBtn);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        right.setOpaque(false);
        JButton recallBtn = createSoftButton("Thu hồi tin nhắn", e -> handleRecallSelectedMessage());
        JButton deleteBtn = createDangerButton("Xóa vĩnh viễn", e -> handleDeleteSelectedMessage());
        right.add(recallBtn);
        right.add(deleteBtn);

        toolbar.add(left, BorderLayout.WEST);
        toolbar.add(right, BorderLayout.EAST);

        modModel = new DefaultTableModel(
                new Object[]{"ID", "Loại", "Người gửi", "Đích / Nhóm", "Nội dung / Tệp", "Thời gian", "Trạng thái"}, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        modTable = new JTable(modModel);
        styleTable(modTable);
        setColumnWidths(modTable, 55, 70, 175, 120, 320, 130, 85);
        modTable.getColumnModel().getColumn(0).setMaxWidth(75);
        modTable.getColumnModel().getColumn(1).setMaxWidth(85);

        JPanel tableCard = createCardPanel(new BorderLayout(), 8);
        JScrollPane scroll = new JScrollPane(modTable);
        scroll.setBorder(null);
        tableCard.add(scroll, BorderLayout.CENTER);

        panel.add(toolbar, BorderLayout.NORTH);
        panel.add(tableCard, BorderLayout.CENTER);

        themeRefreshers.add(() -> styleTable(modTable));
        return panel;
    }

    private JPanel buildLogsPanel() {
        JPanel panel = new JPanel(new BorderLayout(0, 12));
        panel.setOpaque(false);

        JPanel toolbar = createCardPanel(new BorderLayout(8, 0), 12);
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        left.setOpaque(false);

        logCategoryCombo = new JComboBox<>(new String[]{"Tất cả", "SYSTEM", "AUTH", "CHAT", "CALL", "ADMIN", "ERROR"});
        logCategoryCombo.setFont(ChatFonts.regular(12));
        logCategoryCombo.addActionListener(e -> renderLogs());

        logFilterField = new JTextField(18);
        logFilterField.setFont(ChatFonts.regular(13));
        logFilterField.putClientProperty("JTextField.placeholderText", "Lọc nội dung nhật ký...");
        logFilterField.putClientProperty("FlatLaf.style", "arc:8; margin:4,8,4,8");
        logFilterField.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { renderLogs(); }
            public void removeUpdate(DocumentEvent e) { renderLogs(); }
            public void changedUpdate(DocumentEvent e) { renderLogs(); }
        });

        autoScrollLogsChk = new JCheckBox("Tự động cuộn", true);
        autoScrollLogsChk.setOpaque(false);
        autoScrollLogsChk.setFont(ChatFonts.regular(12));
        autoScrollLogsChk.setForeground(ChatColor.TEXT_MAIN);

        left.add(logCategoryCombo);
        left.add(logFilterField);
        left.add(autoScrollLogsChk);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        right.setOpaque(false);
        JButton exportBtn = createSoftButton("Xuất .txt", e -> handleExportLogs());
        JButton clearBtn = createSoftButton("Xóa hiển thị", e -> {
            visibleLogs.clear();
            renderLogs();
        });
        right.add(exportBtn);
        right.add(clearBtn);

        toolbar.add(left, BorderLayout.WEST);
        toolbar.add(right, BorderLayout.EAST);

        logPane = new JTextPane();
        logPane.setEditable(false);
        logPane.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        logPane.setBackground(ChatColor.BG_SURFACE_ALT);
        logPane.setForeground(ChatColor.TEXT_MAIN);
        logPane.setBorder(new EmptyBorder(10, 12, 10, 12));

        JPanel logCard = createCardPanel(new BorderLayout(), 8);
        JScrollPane scroll = new JScrollPane(logPane);
        scroll.setBorder(null);
        logCard.add(scroll, BorderLayout.CENTER);

        panel.add(toolbar, BorderLayout.NORTH);
        panel.add(logCard, BorderLayout.CENTER);

        themeRefreshers.add(() -> {
            autoScrollLogsChk.setForeground(ChatColor.TEXT_MAIN);
            logPane.setBackground(ChatColor.BG_SURFACE_ALT);
            logPane.setForeground(ChatColor.TEXT_MAIN);
        });
        return panel;
    }

    private JButton createPrimaryButton(String text, java.awt.event.ActionListener listener) {
        JButton btn = new JButton(text);
        btn.setFont(ChatFonts.semibold(12));
        btn.setFocusPainted(false);
        btn.putClientProperty("FlatLaf.style",
                "arc:8; margin:6,12,6,12; background:#0068FF; hoverBackground:#0056D6; pressedBackground:#0046B0; foreground:#FFFFFF; borderWidth:0");
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btn.addActionListener(listener);
        return btn;
    }

    private JButton createSoftButton(String text, java.awt.event.ActionListener listener) {
        JButton btn = new JButton(text);
        btn.setFont(ChatFonts.regular(12));
        btn.setFocusPainted(false);
        btn.putClientProperty("FlatLaf.style", "arc:8; margin:6,12,6,12");
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btn.addActionListener(listener);
        return btn;
    }

    private JButton createDangerButton(String text, java.awt.event.ActionListener listener) {
        JButton btn = new JButton(text);
        btn.setFont(ChatFonts.semibold(12));
        btn.setFocusPainted(false);
        btn.putClientProperty("FlatLaf.style",
                "arc:8; margin:6,12,6,12; background:#EF4444; hoverBackground:#DC2626; pressedBackground:#B91C1C; foreground:#FFFFFF; borderWidth:0");
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btn.addActionListener(listener);
        return btn;
    }

    private void styleTable(JTable table) {
        table.setRowHeight(34);
        table.setFont(ChatFonts.regular(13));
        table.setForeground(ChatColor.TEXT_MAIN);
        table.setBackground(ChatColor.BG_PANEL);
        table.setGridColor(ChatColor.DIVIDER);
        table.setShowHorizontalLines(true);
        table.setShowVerticalLines(false);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.getTableHeader().setFont(ChatFonts.semibold(12));
        table.getTableHeader().setBackground(ChatColor.BG_SURFACE_ALT);
        table.getTableHeader().setForeground(ChatColor.TEXT_MAIN);
        table.getTableHeader().setReorderingAllowed(false);
        table.setFillsViewportHeight(true);
    }

    private static void setColumnWidths(JTable table, int... widths) {
        for (int i = 0; i < widths.length && i < table.getColumnModel().getColumnCount(); i++) {
            table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Server Lifecycle & Theme Controls
    // ══════════════════════════════════════════════════════════════════════════

    private void toggleServerStartStop() {
        if (server.isRunning()) {
            int online = server.getOnlineSessions().size();
            if (online > 0) {
                int ans = JOptionPane.showConfirmDialog(this,
                        "Hiện có " + online + " người dùng đang kết nối.\nBạn có chắc chắn muốn dừng máy chủ?",
                        "Xác nhận dừng Server", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
                if (ans != JOptionPane.YES_OPTION) return;
            }
            server.stopServer();
        } else {
            int listenPort;
            try {
                listenPort = Integer.parseInt(portField.getText().trim());
                if (listenPort < 1 || listenPort > 65535) throw new NumberFormatException();
            } catch (NumberFormatException ex) {
                JOptionPane.showMessageDialog(this,
                        "Cổng phải là số nguyên từ 1 đến 65535.",
                        "Cổng không hợp lệ", JOptionPane.WARNING_MESSAGE);
                portField.requestFocusInWindow();
                return;
            }
            startServerOnPort(listenPort);
        }
    }

    private void toggleTheme() {
        boolean dark = !ChatColor.isDarkMode();
        AppSettings.setDarkTheme(dark);
        ChatClient.applyTheme(dark);
        for (Runnable r : themeRefreshers) {
            r.run();
        }
        SwingUtilities.updateComponentTreeUI(this);
        revalidate();
        repaint();
    }

    private void confirmAndExit() {
        int online = server.isRunning() ? server.getOnlineSessions().size() : 0;
        if (online > 0) {
            int ans = JOptionPane.showConfirmDialog(this,
                    "Máy chủ đang có " + online + " người dùng kết nối.\nDừng máy chủ và thoát chương trình?",
                    "Thoát Zalo Server Admin", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
            if (ans != JOptionPane.YES_OPTION) return;
        }
        server.stopServer();
        dispose();
    }

    private void updateServerStateBanner(boolean running, int port) {
        if (serverStatusBadge == null || startStopBtn == null) return;
        if (running) {
            serverStatusBadge.setText("● Đang chạy :" + port);
            serverStatusBadge.setForeground(ChatColor.ACCENT2);
            startStopBtn.setText("Dừng Server");
            startStopBtn.putClientProperty("FlatLaf.style",
                    "arc:8; margin:6,14,6,14; background:#EF4444; hoverBackground:#DC2626; pressedBackground:#B91C1C; foreground:#FFFFFF; borderWidth:0");
            portField.setEnabled(false);
            if (kpiRoomsSub != null) kpiRoomsSub.setText("Cổng :" + port);
        } else {
            serverStatusBadge.setText("● Đã dừng");
            serverStatusBadge.setForeground(ChatColor.DANGER);
            startStopBtn.setText("Khởi động");
            startStopBtn.putClientProperty("FlatLaf.style",
                    "arc:8; margin:6,14,6,14; background:#06C755; hoverBackground:#05A847; pressedBackground:#048A3B; foreground:#FFFFFF; borderWidth:0");
            portField.setEnabled(true);
            if (kpiRoomsSub != null) kpiRoomsSub.setText("Chưa lắng nghe");
        }
        serverStatusBadge.repaint();
        updateUptimeDisplay();
    }

    private void updateUptimeDisplay() {
        if (uptimeLbl == null) return;
        if (!server.isRunning() || server.getStartedAtMillis() <= 0) {
            uptimeLbl.setText("Uptime: 00:00:00");
            return;
        }
        long sec = Math.max(0L, (System.currentTimeMillis() - server.getStartedAtMillis()) / 1000L);
        long h = sec / 3600L;
        long m = (sec % 3600L) / 60L;
        long s = sec % 60L;
        uptimeLbl.setText(String.format("Uptime: %02d:%02d:%02d", h, m, s));
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Async Data Refresh & Live Event Listeners
    // ══════════════════════════════════════════════════════════════════════════

    private void scheduleRefresh() {
        if (SwingUtilities.isEventDispatchThread()) {
            refreshDebounceTimer.restart();
        } else {
            SwingUtilities.invokeLater(refreshDebounceTimer::restart);
        }
    }

    private void refreshAllDataAsync() {
        if (refreshInFlight) {
            refreshPending = true;
            return;
        }
        refreshInFlight = true;

        new SwingWorker<DashboardSnapshot, Void>() {
            @Override protected DashboardSnapshot doInBackground() {
                boolean dbOk = server.getUserStore().isDatabaseReachable();
                MessageStore.ServerStats stats = dbOk
                        ? MessageStore.getServerStats()
                        : new MessageStore.ServerStats(0, 0, 0, 0, 0);
                List<UserStore.UserRecord> users = dbOk ? server.getUserStore().getAllUserDetails() : List.of();
                List<MessageStore.RoomSummary> rooms = dbOk ? MessageStore.loadAllRoomsWithStats() : List.of();
                List<ChatServer.SessionInfo> sessions = server.getOnlineSessions();
                List<ChatServer.ActiveCallInfo> calls = server.getActiveCalls();
                return new DashboardSnapshot(dbOk, stats, users, rooms, sessions, calls);
            }

            @Override protected void done() {
                refreshInFlight = false;
                try {
                    applySnapshot(get());
                } catch (Exception ignored) {
                } finally {
                    if (refreshPending) {
                        refreshPending = false;
                        refreshDebounceTimer.restart();
                    }
                }
            }
        }.execute();

        if (TAB_MODERATION.equals(activeTab)) {
            loadModerationAsync();
        }
    }

    private record DashboardSnapshot(
            boolean dbOk,
            MessageStore.ServerStats stats,
            List<UserStore.UserRecord> users,
            List<MessageStore.RoomSummary> rooms,
            List<ChatServer.SessionInfo> sessions,
            List<ChatServer.ActiveCallInfo> calls
    ) {}

    private void applySnapshot(DashboardSnapshot snap) {
        if (dbStatusLbl != null) {
            dbStatusLbl.setText(snap.dbOk() ? "● MySQL: Sẵn sàng" : "● MySQL: Chưa kết nối");
            dbStatusLbl.setForeground(snap.dbOk() ? ChatColor.ACCENT2 : ChatColor.DANGER);
        }

        kpiUsersVal.setText(String.valueOf(snap.stats().totalUsers()));
        kpiUsersSub.setText(snap.stats().lockedUsers() + " tài khoản bị khóa");
        kpiOnlineVal.setText(String.valueOf(snap.sessions().size()));
        kpiOnlineSub.setText(snap.calls().size() + " cuộc gọi đang chạy");
        kpiMsgsVal.setText(String.valueOf(snap.stats().totalMessages()));
        kpiMsgsSub.setText(snap.stats().totalFiles() + " tệp đính kèm");
        kpiRoomsVal.setText(String.valueOf(snap.stats().totalRooms()));

        cachedUsers = new ArrayList<>(snap.users());
        String prevUser = getSelectedUsernameFromUsersTable();
        usersModel.setRowCount(0);
        for (UserStore.UserRecord u : snap.users()) {
            boolean online = server.isUserOnline(u.username());
            String status = u.locked() ? "Bị khóa" : (online ? "Online" : "Offline");
            String ip = online ? server.getUserRemoteIp(u.username()) : "—";
            usersModel.addRow(new Object[]{
                    u.username(),
                    u.displayName(),
                    status,
                    ip,
                    u.hasAvatar() ? "Có" : "Mặc định",
                    u.messageCount(),
                    u.lastLogin(),
                    u.createdAt()
            });
        }
        applyUserFilter();
        restoreTableSelectionByCol0(usersTable, prevUser);

        sessionsModel.setRowCount(0);
        for (ChatServer.SessionInfo s : snap.sessions()) {
            sessionsModel.addRow(new Object[]{s.username(), s.displayName(), s.remoteIp(), s.connectedAt(), s.callStatus()});
        }

        callsModel.setRowCount(0);
        for (ChatServer.ActiveCallInfo c : snap.calls()) {
            callsModel.addRow(new Object[]{String.valueOf(c.callId()), c.caller(), c.callee(), c.callType(), c.state()});
        }

        String prevRoom = getSelectedRoomKey();
        cachedRooms = new ArrayList<>(snap.rooms());
        roomsModel.setRowCount(0);
        for (MessageStore.RoomSummary r : snap.rooms()) {
            roomsModel.addRow(new Object[]{
                    r.roomKey(), r.name(), r.createdBy(),
                    r.members().size(), r.messageCount(), r.createdAt()
            });
        }
        restoreTableSelectionByCol0(roomsTable, prevRoom);
        updateSelectedRoomDetails();
        rebuildNoticeTargets();
    }

    private void restoreTableSelectionByCol0(JTable table, String key) {
        if (key == null) return;
        for (int viewRow = 0; viewRow < table.getRowCount(); viewRow++) {
            Object v = table.getValueAt(viewRow, 0);
            if (key.equals(v)) {
                table.setRowSelectionInterval(viewRow, viewRow);
                return;
            }
        }
    }

    private void loadModerationAsync() {
        String kw = modKeywordField != null ? modKeywordField.getText().trim() : "";
        String sender = modSenderField != null ? modSenderField.getText().trim() : "";
        int idx = modTypeCombo != null ? modTypeCombo.getSelectedIndex() : 0;
        String type = switch (idx) {
            case 1 -> "group";
            case 2 -> "room";
            case 3 -> "private";
            default -> null;
        };

        new SwingWorker<List<MessageStore.Message>, Void>() {
            @Override protected List<MessageStore.Message> doInBackground() {
                return MessageStore.searchMessagesAdmin(kw, type, sender, 200);
            }
            @Override protected void done() {
                try {
                    cachedModMessages = get();
                    modModel.setRowCount(0);
                    for (MessageStore.Message m : cachedModMessages) {
                        String target = "group".equalsIgnoreCase(m.type()) ? "Nhóm chat chung" : m.toUser();
                        String status = m.recalled() ? "Đã thu hồi" : m.deliveryStatus();
                        String body = m.recalled() ? "[Tin nhắn đã thu hồi]" : m.content();
                        modModel.addRow(new Object[]{
                                String.valueOf(m.id()),
                                m.type(),
                                m.fromDisplay() + " (" + m.fromUser() + ")",
                                target,
                                body,
                                m.sentAt(),
                                status
                        });
                    }
                } catch (Exception ignored) {}
            }
        }.execute();
    }

    @Override
    public void onServerStateChanged(boolean running, int port) {
        if (SwingUtilities.isEventDispatchThread()) {
            updateServerStateBanner(running, port);
        } else {
            SwingUtilities.invokeLater(() -> updateServerStateBanner(running, port));
        }
    }

    @Override
    public void onLog(ChatServer.LogEntry entry) {
        Runnable apply = () -> {
            visibleLogs.add(entry);
            if (visibleLogs.size() > 2000) visibleLogs.remove(0);
            appendLogLineIfMatches(entry);
            updateDashboardRecentLogs();
        };
        if (SwingUtilities.isEventDispatchThread()) apply.run();
        else SwingUtilities.invokeLater(apply);
    }

    @Override
    public void onSessionsChanged() {
        scheduleRefresh();
    }

    @Override
    public void onCallsChanged() {
        scheduleRefresh();
    }

    @Override
    public void onDataChanged() {
        scheduleRefresh();
    }

    // ══════════════════════════════════════════════════════════════════════════
    // User Management Actions
    // ══════════════════════════════════════════════════════════════════════════

    private void applyUserFilter() {
        if (usersSorter == null) return;
        String q = userSearchField != null && userSearchField.getText() != null
                ? userSearchField.getText().trim().toLowerCase() : "";
        int filterIdx = userFilterCombo != null ? userFilterCombo.getSelectedIndex() : 0;

        usersSorter.setRowFilter(new RowFilter<>() {
            @Override public boolean include(Entry<? extends DefaultTableModel, ? extends Integer> entry) {
                String un = String.valueOf(entry.getValue(0)).toLowerCase();
                String dn = String.valueOf(entry.getValue(1)).toLowerCase();
                String st = String.valueOf(entry.getValue(2));
                if (!q.isEmpty() && !un.contains(q) && !dn.contains(q)) return false;
                return switch (filterIdx) {
                    case 1 -> "Online".equals(st);
                    case 2 -> "Offline".equals(st);
                    case 3 -> "Bị khóa".equals(st);
                    default -> true;
                };
            }
        });
    }

    private String getSelectedUsernameFromUsersTable() {
        if (usersTable == null) return null;
        int viewRow = usersTable.getSelectedRow();
        if (viewRow < 0) return null;
        int modelRow = usersTable.convertRowIndexToModel(viewRow);
        return String.valueOf(usersModel.getValueAt(modelRow, 0));
    }

    private UserStore.UserRecord getSelectedUserRecord() {
        String un = getSelectedUsernameFromUsersTable();
        if (un == null) return null;
        for (UserStore.UserRecord u : cachedUsers) {
            if (u.username().equals(un)) return u;
        }
        return null;
    }

    private void handleAddUser() {
        ServerUserDialog.Result res = ServerUserDialog.showCreate(this);
        if (res == null) return;
        String err = server.adminCreateUser(res.username(), res.newPassword(), res.displayName());
        if (err != null) {
            JOptionPane.showMessageDialog(this, err, "Không thể tạo tài khoản", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void handleEditSelectedUser() {
        UserStore.UserRecord rec = getSelectedUserRecord();
        if (rec == null) {
            JOptionPane.showMessageDialog(this, "Vui lòng chọn một tài khoản trong bảng.", "Chưa chọn tài khoản", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        ServerUserDialog.Result res = ServerUserDialog.showEdit(this, rec);
        if (res == null) return;

        if (!res.displayName().equals(rec.displayName())) {
            server.adminUpdateDisplayName(rec.username(), res.displayName());
        }
        if (res.newPassword() != null && !res.newPassword().isBlank()) {
            server.adminResetPassword(rec.username(), res.newPassword());
        }
        if (res.clearAvatar()) {
            server.adminClearAvatar(rec.username());
        }
        if (res.locked() != rec.locked()) {
            server.adminSetUserLocked(rec.username(), res.locked());
        }
        refreshAllDataAsync();
    }

    private void handleResetSelectedUserPassword() {
        UserStore.UserRecord rec = getSelectedUserRecord();
        if (rec == null) {
            JOptionPane.showMessageDialog(this, "Vui lòng chọn một tài khoản.", "Chưa chọn tài khoản", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        JPasswordField pf = new JPasswordField();
        pf.putClientProperty("FlatLaf.style", "arc:8; margin:4,8,4,8; showRevealButton:true");
        int ans = JOptionPane.showConfirmDialog(this, new Object[]{
                "Nhập mật khẩu mới cho \"" + rec.username() + "\" (tối thiểu 6 ký tự):", pf
        }, "Đặt lại mật khẩu", JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (ans != JOptionPane.OK_OPTION) return;

        String newPwd = new String(pf.getPassword());
        if (newPwd.length() < 6) {
            JOptionPane.showMessageDialog(this, "Mật khẩu phải có ít nhất 6 ký tự.", "Không hợp lệ", JOptionPane.WARNING_MESSAGE);
            return;
        }
        if (server.adminResetPassword(rec.username(), newPwd)) {
            JOptionPane.showMessageDialog(this, "Đã đặt lại mật khẩu cho " + rec.username() + ".", "Thành công", JOptionPane.INFORMATION_MESSAGE);
        }
    }

    private void handleClearSelectedUserAvatar() {
        UserStore.UserRecord rec = getSelectedUserRecord();
        if (rec == null) return;
        server.adminClearAvatar(rec.username());
    }

    private void handleToggleLockSelectedUser() {
        UserStore.UserRecord rec = getSelectedUserRecord();
        if (rec == null) {
            JOptionPane.showMessageDialog(this, "Vui lòng chọn một tài khoản.", "Chưa chọn tài khoản", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        boolean targetLock = !rec.locked();
        int ans = JOptionPane.showConfirmDialog(this,
                targetLock
                        ? "Khóa tài khoản \"" + rec.username() + "\"? Người dùng sẽ bị ngắt kết nối ngay và không thể đăng nhập."
                        : "Mở khóa cho tài khoản \"" + rec.username() + "\"?",
                "Xác nhận", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (ans == JOptionPane.YES_OPTION) {
            server.adminSetUserLocked(rec.username(), targetLock);
        }
    }

    private void handleDeleteSelectedUser() {
        UserStore.UserRecord rec = getSelectedUserRecord();
        if (rec == null) {
            JOptionPane.showMessageDialog(this, "Vui lòng chọn một tài khoản để xóa.", "Chưa chọn tài khoản", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        JCheckBox delMsgsChk = new JCheckBox("Xóa luôn toàn bộ tin nhắn đã gửi/nhận của tài khoản này", false);
        int ans = JOptionPane.showConfirmDialog(this,
                new Object[]{
                        "Bạn có chắc chắn muốn XÓA VĨNH VIỄN tài khoản \"" + rec.username() + "\"?",
                        delMsgsChk
                },
                "Xác nhận xóa tài khoản", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (ans == JOptionPane.YES_OPTION) {
            server.adminDeleteUser(rec.username(), delMsgsChk.isSelected());
        }
    }

    private void handleExportUsersCsv() {
        JFileChooser fc = new JFileChooser();
        fc.setDialogTitle("Xuất danh sách tài khoản ra CSV");
        fc.setSelectedFile(new File("chatapp_users.csv"));
        if (fc.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        File outFile = fc.getSelectedFile();
        try (PrintWriter pw = new PrintWriter(outFile, StandardCharsets.UTF_8)) {
            pw.write('\uFEFF');
            pw.println("Username,DisplayName,Status,HasAvatar,Messages,LastLogin,CreatedAt");
            for (UserStore.UserRecord u : cachedUsers) {
                String status = u.locked() ? "Locked" : (server.isUserOnline(u.username()) ? "Online" : "Offline");
                pw.printf("%s,%s,%s,%s,%d,%s,%s%n",
                        csvEscape(u.username()), csvEscape(u.displayName()), status,
                        u.hasAvatar() ? "Yes" : "No", u.messageCount(),
                        csvEscape(u.lastLogin()), csvEscape(u.createdAt()));
            }
            JOptionPane.showMessageDialog(this, "Đã xuất " + cachedUsers.size() + " tài khoản ra:\n" + outFile.getAbsolutePath(),
                    "Xuất CSV thành công", JOptionPane.INFORMATION_MESSAGE);
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(this, "Lỗi xuất file: " + ex.getMessage(), "Lỗi", JOptionPane.ERROR_MESSAGE);
        }
    }

    private static String csvEscape(String s) {
        if (s == null) return "";
        String clean = s.replace("\"", "\"\"");
        return "\"" + clean + "\"";
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Live Sessions, Broadcast & Room Actions
    // ══════════════════════════════════════════════════════════════════════════

    private void handleKickSelectedSession() {
        int row = sessionsTable.getSelectedRow();
        if (row < 0) {
            JOptionPane.showMessageDialog(this, "Vui lòng chọn một phiên kết nối.", "Thông báo", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        String un = String.valueOf(sessionsModel.getValueAt(row, 0));
        String reason = JOptionPane.showInputDialog(this,
                "Nhập lý do ngắt kết nối tài khoản \"" + un + "\":",
                "Bạn đã bị ngắt kết nối bởi quản trị viên.");
        if (reason != null) {
            server.adminKickUser(un, reason);
        }
    }

    private void handleWarnSelectedSession() {
        int row = sessionsTable.getSelectedRow();
        if (row < 0) {
            JOptionPane.showMessageDialog(this, "Vui lòng chọn một người dùng đang online.", "Thông báo", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        String un = String.valueOf(sessionsModel.getValueAt(row, 0));
        String msg = JOptionPane.showInputDialog(this, "Nhập nội dung cảnh báo/nhắc nhở gửi riêng tới \"" + un + "\":");
        if (msg != null && !msg.isBlank()) {
            server.adminBroadcastNotice("USER", un, msg);
        }
    }

    private void handleLockSelectedSession() {
        int row = sessionsTable.getSelectedRow();
        if (row < 0) return;
        String un = String.valueOf(sessionsModel.getValueAt(row, 0));
        int ans = JOptionPane.showConfirmDialog(this,
                "Khóa và ngắt kết nối ngay tài khoản \"" + un + "\"?",
                "Xác nhận khóa", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (ans == JOptionPane.YES_OPTION) {
            server.adminSetUserLocked(un, true);
        }
    }

    private void handleEndSelectedCall() {
        int row = callsTable.getSelectedRow();
        if (row < 0) {
            JOptionPane.showMessageDialog(this, "Vui lòng chọn một cuộc gọi đang hoạt động.", "Thông báo", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        try {
            long callId = Long.parseLong(String.valueOf(callsModel.getValueAt(row, 0)));
            server.adminEndCall(callId);
        } catch (NumberFormatException ignored) {}
    }

    private void rebuildNoticeTargets() {
        if (noticeScopeCombo == null || noticeTargetCombo == null) return;
        int idx = noticeScopeCombo.getSelectedIndex();
        TargetOption prev = (TargetOption) noticeTargetCombo.getSelectedItem();
        noticeTargetCombo.removeAllItems();
        if (idx == 0) {
            noticeTargetCombo.setEnabled(false);
            return;
        }
        noticeTargetCombo.setEnabled(true);
        if (idx == 1) {
            for (ChatServer.SessionInfo s : server.getOnlineSessions()) {
                noticeTargetCombo.addItem(new TargetOption(s.username(), s.displayName() + " (" + s.username() + ")"));
            }
        } else {
            for (MessageStore.RoomSummary r : cachedRooms) {
                noticeTargetCombo.addItem(new TargetOption(r.roomKey(), r.name() + " (" + r.roomKey() + ")"));
            }
        }
        if (prev != null) {
            for (int i = 0; i < noticeTargetCombo.getItemCount(); i++) {
                if (prev.id().equals(noticeTargetCombo.getItemAt(i).id())) {
                    noticeTargetCombo.setSelectedIndex(i);
                    break;
                }
            }
        }
    }

    private void handleSendBroadcastNotice() {
        String text = noticeTextArea.getText() == null ? "" : noticeTextArea.getText().trim();
        if (text.isEmpty()) {
            noticeTextArea.requestFocusInWindow();
            return;
        }
        int idx = noticeScopeCombo.getSelectedIndex();
        String scope = switch (idx) {
            case 1 -> "USER";
            case 2 -> "ROOM";
            default -> "ALL";
        };
        TargetOption opt = (TargetOption) noticeTargetCombo.getSelectedItem();
        if (!"ALL".equals(scope) && opt == null) {
            JOptionPane.showMessageDialog(this, "Không có người dùng/nhóm khả dụng để gửi.", "Thông báo", JOptionPane.WARNING_MESSAGE);
            return;
        }
        int count = server.adminBroadcastNotice(scope, opt != null ? opt.id() : null, text);
        noticeResultLbl.setText("Đã gửi thông báo tới " + count + " client đang online.");
        noticeTextArea.setText("");
    }

    private String getSelectedRoomKey() {
        if (roomsTable == null) return null;
        int row = roomsTable.getSelectedRow();
        if (row < 0) return null;
        return String.valueOf(roomsModel.getValueAt(row, 0));
    }

    private MessageStore.RoomSummary getSelectedRoomSummary() {
        String rk = getSelectedRoomKey();
        if (rk == null) return null;
        for (MessageStore.RoomSummary r : cachedRooms) {
            if (r.roomKey().equals(rk)) return r;
        }
        return null;
    }

    private void updateSelectedRoomDetails() {
        if (selectedRoomHeaderLbl == null || roomMembersModel == null) return;
        MessageStore.RoomSummary r = getSelectedRoomSummary();
        roomMembersModel.clear();
        if (r == null) {
            selectedRoomHeaderLbl.setText("Chọn một nhóm để xem chi tiết");
            return;
        }
        selectedRoomHeaderLbl.setText(r.name() + " (" + r.roomKey() + ") — " + r.members().size() + " thành viên");
        Map<String, String> dnMap = new LinkedHashMap<>();
        for (UserStore.UserRecord u : cachedUsers) {
            dnMap.put(u.username(), u.displayName());
        }
        for (String m : r.members()) {
            String dn = dnMap.getOrDefault(m, m);
            roomMembersModel.addElement(dn + " (" + m + ")");
        }
    }

    private void handleAdminCreateRoom() {
        List<String[]> candidates = new ArrayList<>();
        for (UserStore.UserRecord u : cachedUsers) {
            if (!u.locked()) candidates.add(new String[]{u.displayName(), u.username()});
        }
        if (candidates.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Chưa có tài khoản hoạt động để tạo nhóm.", "Thông báo", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        CreateGroupDialog.Result res = CreateGroupDialog.showAndGet(this, candidates, null);
        if (res == null || res.selectedUsernames().isEmpty()) return;

        MessageStore.ChatRoom created = MessageStore.createRoom(
                res.groupName(), res.selectedUsernames().get(0), res.selectedUsernames());
        if (created != null) {
            server.adminBroadcastNotice("ROOM", created.roomKey(),
                    "Quản trị viên đã khởi tạo nhóm \"" + created.name() + "\".");
            refreshAllDataAsync();
        }
    }

    private void handleRenameSelectedRoom() {
        MessageStore.RoomSummary r = getSelectedRoomSummary();
        if (r == null) return;
        String newName = JOptionPane.showInputDialog(this, "Nhập tên mới cho nhóm \"" + r.name() + "\":", r.name());
        if (newName != null && !newName.isBlank()) {
            server.adminRenameRoom(r.roomKey(), newName.trim());
        }
    }

    private void handleAddMembersToSelectedRoom() {
        MessageStore.RoomSummary r = getSelectedRoomSummary();
        if (r == null) return;
        java.util.Set<String> existing = new java.util.HashSet<>(r.members());
        List<String[]> candidates = new ArrayList<>();
        for (UserStore.UserRecord u : cachedUsers) {
            if (!existing.contains(u.username()) && !u.locked()) {
                candidates.add(new String[]{u.displayName(), u.username()});
            }
        }
        if (candidates.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Tất cả người dùng khả dụng đã ở trong nhóm này.", "Thông báo", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        List<String> selected = AddGroupMembersDialog.showAndGet(this, r.name(), candidates);
        if (selected != null && !selected.isEmpty()) {
            server.adminAddRoomMembers(r.roomKey(), selected);
        }
    }

    private void handleRemoveSelectedRoomMember() {
        MessageStore.RoomSummary r = getSelectedRoomSummary();
        if (r == null) return;
        int idx = roomMembersList.getSelectedIndex();
        if (idx < 0 || idx >= r.members().size()) {
            JOptionPane.showMessageDialog(this, "Vui lòng chọn thành viên trong danh sách bên phải.", "Thông báo", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        String memberUsername = r.members().get(idx);
        int ans = JOptionPane.showConfirmDialog(this,
                "Xóa thành viên \"" + memberUsername + "\" khỏi nhóm \"" + r.name() + "\"?",
                "Xác nhận xóa thành viên", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (ans == JOptionPane.YES_OPTION) {
            server.adminRemoveRoomMember(r.roomKey(), memberUsername);
        }
    }

    private void handleDissolveSelectedRoom() {
        MessageStore.RoomSummary r = getSelectedRoomSummary();
        if (r == null) return;
        int ans = JOptionPane.showConfirmDialog(this,
                "Giải tán nhóm \"" + r.name() + "\"? Toàn bộ tin nhắn và thành viên của nhóm này sẽ bị xóa.",
                "Xác nhận giải tán nhóm", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (ans == JOptionPane.YES_OPTION) {
            server.adminDissolveRoom(r.roomKey());
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Moderation Actions
    // ══════════════════════════════════════════════════════════════════════════

    private Long getSelectedModerationMessageId() {
        int row = modTable.getSelectedRow();
        if (row < 0) return null;
        try {
            return Long.parseLong(String.valueOf(modModel.getValueAt(row, 0)));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private void handleRecallSelectedMessage() {
        Long id = getSelectedModerationMessageId();
        if (id == null) {
            JOptionPane.showMessageDialog(this, "Vui lòng chọn một tin nhắn.", "Thông báo", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        if (server.adminRecallMessage(id)) {
            loadModerationAsync();
        }
    }

    private void handleDeleteSelectedMessage() {
        Long id = getSelectedModerationMessageId();
        if (id == null) {
            JOptionPane.showMessageDialog(this, "Vui lòng chọn một tin nhắn.", "Thông báo", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        int ans = JOptionPane.showConfirmDialog(this,
                "Xóa vĩnh viễn tin nhắn #" + id + " khỏi cơ sở dữ liệu và màn hình người dùng?",
                "Xác nhận xóa vĩnh viễn", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (ans == JOptionPane.YES_OPTION && server.adminHardDeleteMessage(id)) {
            loadModerationAsync();
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Logs Rendering & Export
    // ══════════════════════════════════════════════════════════════════════════

    private void syncInitialLogs() {
        visibleLogs.clear();
        visibleLogs.addAll(server.getLogHistory());
        renderLogs();
        updateDashboardRecentLogs();
    }

    private boolean matchesLogFilter(ChatServer.LogEntry e) {
        if (logCategoryCombo != null && logCategoryCombo.getSelectedIndex() > 0) {
            String cat = String.valueOf(logCategoryCombo.getSelectedItem());
            if (!cat.equalsIgnoreCase(e.category())) return false;
        }
        if (logFilterField != null && logFilterField.getText() != null) {
            String q = logFilterField.getText().trim().toLowerCase();
            if (!q.isEmpty() && !e.message().toLowerCase().contains(q) && !e.category().toLowerCase().contains(q)) {
                return false;
            }
        }
        return true;
    }

    private void renderLogs() {
        if (logPane == null) return;
        StyledDocument doc = logPane.getStyledDocument();
        try {
            doc.remove(0, doc.getLength());
            for (ChatServer.LogEntry entry : visibleLogs) {
                if (matchesLogFilter(entry)) {
                    appendStyledLog(doc, entry);
                }
            }
        } catch (Exception ignored) {}
    }

    private void appendLogLineIfMatches(ChatServer.LogEntry entry) {
        if (logPane == null || !matchesLogFilter(entry)) return;
        StyledDocument doc = logPane.getStyledDocument();
        try {
            appendStyledLog(doc, entry);
            if (autoScrollLogsChk != null && autoScrollLogsChk.isSelected()) {
                logPane.setCaretPosition(doc.getLength());
            }
        } catch (Exception ignored) {}
    }

    private void appendStyledLog(StyledDocument doc, ChatServer.LogEntry entry) throws Exception {
        SimpleAttributeSet timeAttr = new SimpleAttributeSet();
        StyleConstants.setForeground(timeAttr, ChatColor.TEXT_SUB);

        SimpleAttributeSet catAttr = new SimpleAttributeSet();
        StyleConstants.setBold(catAttr, true);
        StyleConstants.setForeground(catAttr, colorForCategory(entry.category()));

        SimpleAttributeSet msgAttr = new SimpleAttributeSet();
        StyleConstants.setForeground(msgAttr, ChatColor.TEXT_MAIN);

        doc.insertString(doc.getLength(), "[" + entry.time() + "] ", timeAttr);
        doc.insertString(doc.getLength(), String.format("[%-6s] ", entry.category()), catAttr);
        doc.insertString(doc.getLength(), entry.message() + "\n", msgAttr);
    }

    private static Color colorForCategory(String cat) {
        if (cat == null) return ChatColor.TEXT_SUB;
        return switch (cat.toUpperCase()) {
            case "SYSTEM" -> ChatColor.ACCENT;
            case "AUTH"   -> ChatColor.ACCENT2;
            case "CALL"   -> ChatColor.ICON_GROUP;
            case "ADMIN"  -> ChatColor.ICON_EMOJI;
            case "ERROR"  -> ChatColor.DANGER;
            default       -> ChatColor.TEXT_SUB;
        };
    }

    private void updateDashboardRecentLogs() {
        if (dashboardLogArea == null) return;
        StringBuilder sb = new StringBuilder();
        int start = Math.max(0, visibleLogs.size() - 25);
        for (int i = start; i < visibleLogs.size(); i++) {
            ChatServer.LogEntry e = visibleLogs.get(i);
            sb.append("[").append(e.time()).append("] [").append(e.category()).append("] ")
              .append(e.message()).append('\n');
        }
        dashboardLogArea.setText(sb.toString());
        dashboardLogArea.setCaretPosition(dashboardLogArea.getDocument().getLength());
    }

    private void handleExportLogs() {
        JFileChooser fc = new JFileChooser();
        fc.setDialogTitle("Xuất nhật ký Server ra TXT");
        fc.setSelectedFile(new File("chatapp_server_logs.txt"));
        if (fc.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        try (PrintWriter pw = new PrintWriter(fc.getSelectedFile(), StandardCharsets.UTF_8)) {
            for (ChatServer.LogEntry e : visibleLogs) {
                if (matchesLogFilter(e)) {
                    pw.printf("[%s] [%-6s] %s%n", e.time(), e.category(), e.message());
                }
            }
            JOptionPane.showMessageDialog(this, "Đã xuất nhật ký thành công.", "Hoàn tất", JOptionPane.INFORMATION_MESSAGE);
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(this, "Lỗi xuất nhật ký: " + ex.getMessage(), "Lỗi", JOptionPane.ERROR_MESSAGE);
        }
    }
}
