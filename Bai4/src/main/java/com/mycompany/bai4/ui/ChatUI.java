package com.mycompany.bai4.ui;

import com.mycompany.bai4.util.AppSettings;
import com.mycompany.bai4.util.ChatColor;
import com.mycompany.bai4.util.ChatFile;
import com.mycompany.bai4.util.ChatFonts;
import com.mycompany.bai4.util.ChatBubble;
import com.mycompany.bai4.util.EmojiManager;
import com.mycompany.bai4.util.FluentIcons;
import com.mycompany.bai4.client.ChatClient;

import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.border.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.filechooser.FileSystemView;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.Ellipse2D;
import java.awt.geom.GeneralPath;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public class ChatUI extends JFrame {

    public static final String GROUP_ID     = "GROUP";
    private static final String GROUP_LABEL = "Nhóm chat";
    private static final int PREVIEW_MAX_CODEPOINTS = 28;

    private final ChatClient client;
    private final String selfUsername;
    private String selfDisplayName;
    private final String serverHost;
    private final List<Runnable> themeRefreshers = new ArrayList<>();

    private final Map<String, MessageFeedPanel> conversationFeeds   = new LinkedHashMap<>();
    private final Map<String, String>           lastSenderPerConv   = new HashMap<>();
    private final Map<String, JComponent>       lastMessageCompPerConv = new HashMap<>();
    private final Map<String, Integer>          unreadCounts        = new HashMap<>();
    private final Map<String, String>           lastDatePerConv     = new HashMap<>();
    private final Map<String, String>           lastMsgPreview      = new HashMap<>();
    private final Map<String, String>           lastMsgTime         = new HashMap<>();
    private final Map<String, List<FileEntry>>  sharedFilesMap      = new HashMap<>();

    // Quản lý tham chiếu Message ID để đồng bộ Reaction, Thu hồi, Xoá, Trạng thái & Tìm kiếm
    private final Map<Long, JComponent>         messageComponentMap  = new HashMap<>();
    private final Map<Long, JPanel>             messageRowMap        = new HashMap<>();
    private final Map<String, Deque<JComponent>> pendingSelfMessages = new HashMap<>();
    private final Map<String, List<Long>>       selfMessageIdsByConv = new HashMap<>();
    private final Map<Long, String>             pendingStatusMap     = new HashMap<>();
    private final Map<String, List<SearchableEntry>> searchableMessages = new HashMap<>();

    // Ảnh đại diện tuỳ chỉnh (username -> BufferedImage)
    private static final Map<String, BufferedImage> CUSTOM_AVATARS = new ConcurrentHashMap<>();
    private final Map<String, String> displayToUsername = new HashMap<>();

    // Nhóm chat tuỳ chọn thành viên
    private final Map<String, RoomInfo> customRooms = new LinkedHashMap<>();
    private List<String[]> allRegisteredUsers = new ArrayList<>();

    // Ghim & Tắt thông báo hội thoại
    private final Set<String> pinnedConvs = new LinkedHashSet<>();
    private final Set<String> mutedConvs  = new HashSet<>();

    private String activeConversation = GROUP_ID;
    private String activeLabel        = GROUP_LABEL;
    private boolean filterUnreadOnly  = false;
    private boolean refreshingConvList  = false;
    private String searchQuery        = "";
    private List<String[]> cachedUsers = new ArrayList<>();

    // Trạng thái trả lời (Reply)
    private long   replyingToId      = -1L;
    private String replyingToSender  = null;
    private String replyingToPreview = null;

    // UI refs
    private JScrollPane      chatScroll;
    private EmojiInputPane   inputField;
    private JButton          sendOrLikeBtn;
    private JLabel           chatTitleLbl;
    private JLabel           chatStatusLbl;
    private AvatarLabel      selfAvatarLabel;
    private AvatarLabel      headerAvatar;
    private JPanel           rightInfoPanel;
    private CardLayout       rightInfoCardLayout;
    private JPanel           rightInfoBody;
    private AvatarLabel      infoAvatar;
    private JLabel           infoNameLbl;
    private JLabel           commonGroupRow;
    private JPanel           muteActionItem;
    private JLabel           muteActionTxt;
    private JPanel           pinActionItem;
    private JLabel           pinActionTxt;
    private JPanel           groupOrAddActionItem;
    private JLabel           groupOrAddActionTxt;
    private JPanel           infoFileListPanel;
    private JPanel           infoMediaGridPanel;
    private JButton          viewAllMediaBtn;
    private JButton          viewAllFilesBtn;
    private JPanel           dangerSec;
    private String           activeArchiveTab = "MEDIA";
    private JLabel           archiveTabMediaLbl;
    private JLabel           archiveTabFilesLbl;
    private JPanel           archiveSearchWrap;
    private JTextField       archiveSearchField;
    private JPanel           archiveContentPanel;
    private JScrollPane      archiveScroll;
    private boolean          archiveViewOpen = false;
    private JPanel           replyBannerPanel;
    private JLabel           replyBannerTitleLbl;
    private EmojiManager.SingleLineEmojiLabel replyBannerPreviewLbl;
    private JPanel           chatSearchBar;
    private JTextField       chatSearchField;
    private JLabel           chatSearchCountLbl;
    private JButton          chatSearchBtn;
    private List<SearchableEntry> currentSearchHits = new ArrayList<>();
    private int                   currentSearchHitIdx = -1;
    private DefaultListModel<ConvItem> convListModel;
    private JList<ConvItem>            convList;
    private EmojiPickerPopup           emojiPickerPopup;
    private int lastInputCaretStart = 0;
    private int lastInputCaretEnd   = 0;

    private record FileEntry(String name, long size, File file, String time) {}
    private record RoomInfo(String roomKey, String name, List<String> members) {}
    private record SearchableEntry(long msgId, JPanel row, JComponent comp, String text) {}

    public static boolean isRoomId(String convId) {
        return convId != null && convId.startsWith("ROOM_");
    }

    public ChatUI(ChatClient client, String selfUsername, String selfDisplayName, String serverHost) {
        super("Zalo - " + selfDisplayName);
        this.client          = client;
        this.selfUsername    = selfUsername;
        this.selfDisplayName = selfDisplayName;
        this.serverHost      = serverHost;
        buildUI();
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Inner classes
    // ══════════════════════════════════════════════════════════════════════════

    private static class MessageFeedPanel extends JPanel implements Scrollable {
        MessageFeedPanel() {
            setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
            setBackground(ChatColor.BG_PAGE);
            setBorder(new EmptyBorder(14, 16, 14, 16));
        }
        @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        @Override public int getScrollableUnitIncrement(Rectangle visibleRect, int orientation, int direction) { return 24; }
        @Override public int getScrollableBlockIncrement(Rectangle visibleRect, int orientation, int direction) { return 120; }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        @Override public boolean getScrollableTracksViewportHeight() { return false; }
    }

    private static class RightInfoBodyPanel extends JPanel implements Scrollable {
        RightInfoBodyPanel() {
            setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
            setBackground(ChatColor.BG_PANEL);
        }
        @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        @Override public int getScrollableUnitIncrement(Rectangle visibleRect, int orientation, int direction) { return 16; }
        @Override public int getScrollableBlockIncrement(Rectangle visibleRect, int orientation, int direction) { return 100; }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        @Override public boolean getScrollableTracksViewportHeight() { return false; }
    }

    private static class ConvItem {
        final String id, label;
        final boolean group;
        ConvItem(String id, String label, boolean group) {
            this.id = id; this.label = label; this.group = group;
        }
        @Override public boolean equals(Object o) {
            return o instanceof ConvItem c && c.id.equals(id);
        }
        @Override public int hashCode() { return id.hashCode(); }
    }

    private static class AvatarLabel extends JLabel {
        private Color bg;
        private String initials;
        private String avatarKey;
        private final int size;

        private static final Color[] PALETTE = {
                new Color(0x0068FF), new Color(0x06C755), new Color(0xFF6B35),
                new Color(0xA855F7), new Color(0xEC4899), new Color(0x14B8A6)
        };

        AvatarLabel(String name, boolean isGroup, int size) {
            this(name, isGroup, size, null);
        }

        AvatarLabel(String name, boolean isGroup, int size, String avatarKey) {
            this.size = size;
            setPreferredSize(new Dimension(size, size));
            setMinimumSize(new Dimension(size, size));
            setMaximumSize(new Dimension(size, size));
            setOpaque(false);
            updateIdentity(name, isGroup, avatarKey);
        }

        void updateIdentity(String name, boolean isGroup) {
            updateIdentity(name, isGroup, null);
        }

        void updateIdentity(String name, boolean isGroup, String avatarKey) {
            this.avatarKey = avatarKey;
            if (isGroup) {
                initials = "G";
                bg = new Color(0x0068FF);
            } else {
                String clean = (name == null || name.isBlank()) ? "?" : name.trim();
                String[] parts = clean.split("\\s+");
                if (parts.length >= 2) {
                    initials = ("" + parts[0].charAt(0) + parts[parts.length - 1].charAt(0)).toUpperCase();
                } else {
                    initials = clean.substring(0, Math.min(2, clean.length())).toUpperCase();
                }
                int idx = Math.abs(clean.hashCode()) % PALETTE.length;
                bg = PALETTE[idx];
            }
            repaint();
        }

        /** Lấy hệ số DPI scaling */
        private double getDeviceScale() {
            var gc = getGraphicsConfiguration();
            if (gc != null) return gc.getDefaultTransform().getScaleX();
            return Toolkit.getDefaultToolkit().getScreenResolution() / 96.0;
        }

        @Override protected void paintComponent(Graphics g) {
            double scale = getDeviceScale();
            int hiSize = (int) Math.ceil(size * scale);

            BufferedImage buffer = new BufferedImage(hiSize, hiSize, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g2 = buffer.createGraphics();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_LCD_HRGB);
            g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g2.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
            g2.scale(scale, scale);

            BufferedImage customImg = (avatarKey != null) ? CUSTOM_AVATARS.get(avatarKey) : null;
            if (customImg != null) {
                g2.setClip(new Ellipse2D.Double(0, 0, size - 1, size - 1));
                g2.drawImage(customImg, 0, 0, size, size, null);
                g2.setClip(null);
                g2.setColor(new Color(0, 0, 0, 24));
                g2.drawOval(0, 0, size - 1, size - 1);
            } else {
                g2.setColor(bg);
                g2.fillOval(0, 0, size - 1, size - 1);
                g2.setColor(Color.WHITE);
                g2.setFont(ChatFonts.bold(Math.max(11, size / 3)));
                FontMetrics fm = g2.getFontMetrics();
                int x = (size - fm.stringWidth(initials)) / 2;
                int y = (size - fm.getHeight()) / 2 + fm.getAscent();
                g2.drawString(initials, x, y);
            }
            g2.dispose();

            Graphics2D gOut = (Graphics2D) g.create();
            gOut.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            gOut.drawImage(buffer, 0, 0, size, size, null);
            gOut.dispose();
        }
    }

    private static class UnreadBadge extends JLabel {
        private final boolean muted;
        UnreadBadge(int count) {
            this(count, false);
        }
        UnreadBadge(int count, boolean muted) {
            super(count > 99 ? "5+" : String.valueOf(count), SwingConstants.CENTER);
            this.muted = muted;
            setFont(ChatFonts.semibold(10));
            setForeground(Color.WHITE);
            setOpaque(false);
            int w = count > 9 ? 22 : 18;
            setPreferredSize(new Dimension(w, 18));
        }
        private double getDeviceScale() {
            var gc = getGraphicsConfiguration();
            if (gc != null) return gc.getDefaultTransform().getScaleX();
            return Toolkit.getDefaultToolkit().getScreenResolution() / 96.0;
        }
        @Override protected void paintComponent(Graphics g) {
            double scale = getDeviceScale();
            int w = getWidth(), h = getHeight();
            int hiW = (int) Math.ceil(w * scale);
            int hiH = (int) Math.ceil(h * scale);
            BufferedImage buffer = new BufferedImage(hiW, hiH, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g2 = buffer.createGraphics();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_LCD_HRGB);
            g2.scale(scale, scale);
            g2.setColor(muted ? new Color(0x94A3B8) : ChatColor.BADGE_BG);
            g2.fillRoundRect(0, 0, w, h, h, h);
            g2.dispose();
            Graphics2D gOut = (Graphics2D) g.create();
            gOut.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            gOut.drawImage(buffer, 0, 0, w, h, null);
            gOut.dispose();
            super.paintComponent(g);
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Build UI (4 cột chuẩn Zalo PC)
    // ══════════════════════════════════════════════════════════════════════════

    private void buildUI() {
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setSize(1260, 740);
        setMinimumSize(new Dimension(920, 560));
        setLocationRelativeTo(null);
        getContentPane().setBackground(ChatColor.BG_PAGE);
        setLayout(new BorderLayout(0, 0));

        conversationFeeds.put(GROUP_ID, new MessageFeedPanel());
        lastMsgPreview.put(GROUP_ID, "Nhóm chat chung");
        lastMsgTime.put(GROUP_ID, "Vừa xong");

        convListModel = new DefaultListModel<>();
        convListModel.addElement(new ConvItem(GROUP_ID, GROUP_LABEL, true));

        JPanel leftCol = new JPanel(new BorderLayout());
        leftCol.setPreferredSize(new Dimension(350, 0));
        leftCol.add(buildNavBar(),  BorderLayout.WEST);
        leftCol.add(buildSidebar(), BorderLayout.CENTER);

        JPanel centerAndRight = new JPanel(new BorderLayout());
        centerAndRight.add(buildChatPanel(), BorderLayout.CENTER);
        rightInfoPanel = buildRightInfoPanel();
        boolean initialRightOpen = AppSettings.isShowRightInfoPanel();
        rightInfoPanel.setVisible(initialRightOpen);
        centerAndRight.add(rightInfoPanel,   BorderLayout.EAST);

        themeRefreshers.add(() -> getContentPane().setBackground(ChatColor.BG_PAGE));

        add(leftCol,        BorderLayout.WEST);
        add(centerAndRight, BorderLayout.CENTER);

        addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent e) { client.closeConnection(); }
        });

        convList.setSelectedIndex(0);
    }

    private JPanel buildNavBar() {
        JPanel nav = new JPanel() {
            @Override protected void paintComponent(Graphics g) {
                g.setColor(ChatColor.NAV_BG);
                g.fillRect(0, 0, getWidth(), getHeight());
            }
        };
        nav.setOpaque(false);
        nav.setLayout(new BoxLayout(nav, BoxLayout.Y_AXIS));
        nav.setPreferredSize(new Dimension(64, 0));
        nav.setBorder(new EmptyBorder(14, 0, 14, 0));

        JPanel avatarWrap = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
        avatarWrap.setOpaque(false);
        avatarWrap.setMaximumSize(new Dimension(64, 60));
        selfAvatarLabel = new AvatarLabel(selfDisplayName, false, 44, selfUsername);
        selfAvatarLabel.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        selfAvatarLabel.setToolTipText("Nhấn để đổi ảnh đại diện");
        selfAvatarLabel.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                if (SwingUtilities.isLeftMouseButton(e)) chooseAndUploadAvatar();
            }
        });
        avatarWrap.add(selfAvatarLabel);

        nav.add(avatarWrap);
        nav.add(Box.createVerticalStrut(10));
        nav.add(navIcon(FluentIcons.Type.NAV_CHAT,     "Tin nhắn", true));
        nav.add(navIcon(FluentIcons.Type.NAV_CONTACTS, "Danh bạ", false));
        nav.add(navIcon(FluentIcons.Type.NAV_TASKS,    "Công việc", false));
        nav.add(Box.createVerticalGlue());
        nav.add(navIcon(FluentIcons.Type.NAV_CLOUD,    "Cloud của tôi", false, null));
        nav.add(navIcon(FluentIcons.Type.NAV_SETTINGS, "Cài đặt (" + serverHost + ")", false, this::openSettingsDialog));

        return nav;
    }

    private JPanel navIcon(FluentIcons.Type iconType, String tooltip, boolean active) {
        return navIcon(iconType, tooltip, active, null);
    }

    private JPanel navIcon(FluentIcons.Type iconType, String tooltip, boolean active, Runnable onClick) {
        final boolean[] hovered = {false};
        Icon normalIcon = active
                ? FluentIcons.filled(iconType, 22, FluentIcons.ICON_NAV, false)
                : FluentIcons.of(iconType, 22, new Color(255, 255, 255, 220), false);
        Icon hoverIcon = FluentIcons.filled(iconType, 22, FluentIcons.ICON_NAV, true);
        JLabel lbl = new JLabel(normalIcon, SwingConstants.CENTER);

        JPanel wrap = new JPanel(new BorderLayout()) {
            @Override protected void paintComponent(Graphics g) {
                if (active || hovered[0]) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.setColor(active ? new Color(0x0052CC) : new Color(255, 255, 255, 38));
                    g2.fillRoundRect(10, 4, getWidth() - 20, getHeight() - 8, 12, 12);
                    g2.dispose();
                }
                super.paintComponent(g);
            }
        };
        wrap.setOpaque(false);
        wrap.setToolTipText(tooltip);
        wrap.setMaximumSize(new Dimension(64, 52));
        wrap.setPreferredSize(new Dimension(64, 52));
        wrap.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        wrap.add(lbl, BorderLayout.CENTER);

        wrap.addMouseListener(new MouseAdapter() {
            @Override public void mouseEntered(MouseEvent e) {
                hovered[0] = true;
                lbl.setIcon(hoverIcon);
                wrap.repaint();
            }
            @Override public void mouseExited(MouseEvent e) {
                hovered[0] = false;
                lbl.setIcon(normalIcon);
                wrap.repaint();
            }
            @Override public void mousePressed(MouseEvent e) {
                if (SwingUtilities.isLeftMouseButton(e) && onClick != null) {
                    onClick.run();
                }
            }
        });
        return wrap;
    }

    private JPanel buildSidebar() {
        JPanel sidebar = new JPanel(new BorderLayout());
        sidebar.setBackground(ChatColor.BG_SIDEBAR);
        sidebar.setBorder(new MatteBorder(0, 0, 0, 1, ChatColor.DIVIDER));

        JPanel topContainer = new JPanel();
        topContainer.setLayout(new BoxLayout(topContainer, BoxLayout.Y_AXIS));
        topContainer.setBackground(ChatColor.BG_SIDEBAR);
        topContainer.setBorder(new MatteBorder(0, 0, 1, 0, ChatColor.DIVIDER));

        JPanel searchRow = new JPanel(new BorderLayout(6, 0));
        searchRow.setBackground(ChatColor.BG_SIDEBAR);
        searchRow.setBorder(new EmptyBorder(12, 12, 8, 12));

        JPanel searchWrap = new JPanel(new BorderLayout(6, 0)) {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(ChatColor.BG_SEARCH_BAR);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 6, 6);
                g2.dispose();
            }
        };
        searchWrap.setOpaque(false);
        searchWrap.setBorder(new EmptyBorder(6, 10, 6, 10));

        JLabel searchIcon = new JLabel(FluentIcons.of(FluentIcons.Type.SEARCH, 16, FluentIcons.ICON_DEFAULT));

        JTextField searchField = new JTextField() {
            @Override protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                if (getText().isEmpty() && !isFocusOwner()) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                    g2.setColor(ChatColor.TEXT_SUB);
                    g2.setFont(getFont());
                    g2.drawString("Tìm kiếm", 2, getHeight() - 4);
                    g2.dispose();
                }
            }
        };
        searchField.setBorder(BorderFactory.createEmptyBorder());
        searchField.setOpaque(false);
        searchField.setBackground(new Color(0, 0, 0, 0));
        searchField.putClientProperty("FlatLaf.style", "background:null");
        searchField.setFont(ChatFonts.regular(13));
        searchField.setForeground(ChatColor.TEXT_MAIN);
        searchField.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e)  { updateFilter(); }
            public void removeUpdate(DocumentEvent e)  { updateFilter(); }
            public void changedUpdate(DocumentEvent e) { updateFilter(); }
            private void updateFilter() {
                searchQuery = searchField.getText().trim().toLowerCase();
                refreshConversationListModel();
            }
        });

        searchWrap.add(searchIcon,  BorderLayout.WEST);
        searchWrap.add(searchField, BorderLayout.CENTER);

        JButton createGroupSideBtn = createHeaderVectorButton(
                FluentIcons.Type.GROUP_ADD, "Tạo nhóm trò chuyện", false);
        createGroupSideBtn.setPreferredSize(new Dimension(32, 30));
        createGroupSideBtn.addActionListener(e -> openCreateGroupDialog());

        searchRow.add(searchWrap,         BorderLayout.CENTER);
        searchRow.add(createGroupSideBtn, BorderLayout.EAST);

        JPanel filterRow = new JPanel(new BorderLayout(8, 0));
        filterRow.setBackground(ChatColor.BG_SIDEBAR);
        filterRow.setBorder(new EmptyBorder(2, 14, 0, 12));

        JPanel leftTabs = new JPanel();
        leftTabs.setLayout(new BoxLayout(leftTabs, BoxLayout.X_AXIS));
        leftTabs.setOpaque(false);

        JLabel tabAll    = new JLabel("Tất cả");
        JLabel tabUnread = new JLabel("Chưa đọc");
        styleFilterTab(tabAll, true);
        styleFilterTab(tabUnread, false);

        tabAll.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                filterUnreadOnly = false;
                styleFilterTab(tabAll, true);
                styleFilterTab(tabUnread, false);
                leftTabs.revalidate();
                leftTabs.repaint();
                refreshConversationListModel();
            }
        });
        tabUnread.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                filterUnreadOnly = true;
                styleFilterTab(tabAll, false);
                styleFilterTab(tabUnread, true);
                leftTabs.revalidate();
                leftTabs.repaint();
                refreshConversationListModel();
            }
        });

        leftTabs.add(tabAll);
        leftTabs.add(Box.createHorizontalStrut(14));
        leftTabs.add(tabUnread);

        JLabel categoryLbl = new JLabel("Phân loại");
        categoryLbl.setFont(ChatFonts.regular(12));
        categoryLbl.setForeground(ChatColor.TEXT_SUB);
        categoryLbl.setBorder(new EmptyBorder(0, 0, 6, 0));

        filterRow.add(leftTabs,    BorderLayout.WEST);
        filterRow.add(categoryLbl, BorderLayout.EAST);

        topContainer.add(searchRow);
        topContainer.add(filterRow);

        convList = new JList<>(convListModel) {
            @Override
            public String getToolTipText(MouseEvent event) {
                int idx = locationToIndex(event.getPoint());
                if (idx >= 0) {
                    ConvItem item = getModel().getElementAt(idx);
                    String fullPreview = lastMsgPreview.get(item.id);
                    if (fullPreview != null && !fullPreview.isEmpty()) {
                        return fullPreview;
                    }
                }
                return null;
            }
        };
        ToolTipManager.sharedInstance().registerComponent(convList);
        convList.setBackground(ChatColor.BG_SIDEBAR);
        convList.setFixedCellHeight(68);
        convList.setBorder(null);
        convList.setCellRenderer(new ConvCellRenderer());
        convList.addListSelectionListener(e -> {
            if (e.getValueIsAdjusting() || refreshingConvList) return;
            ConvItem sel = convList.getSelectedValue();
            if (sel != null) {
                unreadCounts.remove(sel.id);
                switchConversation(sel.id, sel.label);
                convList.repaint();
            }
        });

        convList.addMouseListener(new MouseAdapter() {
            @Override public void mousePressed(MouseEvent e)  { maybeShowConvMenu(e); }
            @Override public void mouseReleased(MouseEvent e) { maybeShowConvMenu(e); }
            private void maybeShowConvMenu(MouseEvent e) {
                if (!e.isPopupTrigger() && !SwingUtilities.isRightMouseButton(e)) return;
                int idx = convList.locationToIndex(e.getPoint());
                if (idx < 0) return;
                convList.setSelectedIndex(idx);
                ConvItem item = convListModel.getElementAt(idx);
                if (item == null) return;
                JPopupMenu menu = new JPopupMenu();
                boolean isPinned = pinnedConvs.contains(item.id);
                boolean isMuted  = mutedConvs.contains(item.id);
                JMenuItem pinIt = new JMenuItem(isPinned ? "Bỏ ghim hội thoại" : "Ghim hội thoại");
                pinIt.addActionListener(ev -> togglePinConversation(item.id));
                JMenuItem muteIt = new JMenuItem(isMuted ? "Bật thông báo" : "Tắt thông báo");
                muteIt.addActionListener(ev -> toggleMuteConversation(item.id));
                menu.add(pinIt);
                menu.add(muteIt);
                menu.show(convList, e.getX(), e.getY());
            }
        });

        JScrollPane scroll = new JScrollPane(convList);
        scroll.setBorder(null);
        scroll.getViewport().setBackground(ChatColor.BG_SIDEBAR);
        scroll.getVerticalScrollBar().setUnitIncrement(16);

        themeRefreshers.add(() -> {
            sidebar.setBackground(ChatColor.BG_SIDEBAR);
            sidebar.setBorder(new MatteBorder(0, 0, 0, 1, ChatColor.DIVIDER));
            topContainer.setBackground(ChatColor.BG_SIDEBAR);
            topContainer.setBorder(new MatteBorder(0, 0, 1, 0, ChatColor.DIVIDER));
            searchRow.setBackground(ChatColor.BG_SIDEBAR);
            searchField.setForeground(ChatColor.TEXT_MAIN);
            searchField.setCaretColor(ChatColor.ACCENT);
            filterRow.setBackground(ChatColor.BG_SIDEBAR);
            categoryLbl.setForeground(ChatColor.TEXT_SUB);
            styleFilterTab(tabAll, !filterUnreadOnly);
            styleFilterTab(tabUnread, filterUnreadOnly);
            convList.setBackground(ChatColor.BG_SIDEBAR);
            scroll.getViewport().setBackground(ChatColor.BG_SIDEBAR);
        });

        sidebar.add(topContainer, BorderLayout.NORTH);
        sidebar.add(scroll,       BorderLayout.CENTER);
        return sidebar;
    }

    private void styleFilterTab(JLabel lbl, boolean selected) {
        lbl.setFont(selected ? ChatFonts.semibold(13) : ChatFonts.regular(13));
        lbl.setForeground(selected ? ChatColor.ACCENT : ChatColor.TEXT_SUB);
        lbl.setBorder(selected
                ? new CompoundBorder(new MatteBorder(0, 0, 2, 0, ChatColor.ACCENT), new EmptyBorder(4, 0, 6, 4))
                : new EmptyBorder(4, 0, 8, 4));
        lbl.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    }

    private class ConvCellRenderer implements ListCellRenderer<ConvItem> {
        @Override
        public Component getListCellRendererComponent(JList<? extends ConvItem> list, ConvItem value,
                                                      int index, boolean isSelected, boolean cellHasFocus) {
            JPanel row = new JPanel(new BorderLayout(10, 0));
            row.setBorder(new EmptyBorder(10, 12, 10, 12));
            row.setBackground(isSelected ? ChatColor.SIDEBAR_SEL : ChatColor.BG_SIDEBAR);

            AvatarLabel avatar = new AvatarLabel(value.label, value.group, 46, value.group ? null : value.id);
            JPanel avatarWrap = new JPanel(new BorderLayout());
            avatarWrap.setOpaque(false);
            avatarWrap.setPreferredSize(new Dimension(48, 48));

            if (!value.group) {
                JPanel dotLayer = new JPanel(null) {
                    @Override protected void paintComponent(Graphics g) {
                        super.paintComponent(g);
                        Graphics2D g2 = (Graphics2D) g.create();
                        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                        g2.setColor(ChatColor.ACCENT2);
                        g2.fillOval(34, 34, 11, 11);
                        g2.setColor(Color.WHITE);
                        g2.setStroke(new BasicStroke(2));
                        g2.drawOval(34, 34, 11, 11);
                        g2.dispose();
                    }
                };
                dotLayer.setOpaque(false);
                dotLayer.setPreferredSize(new Dimension(48, 48));
                dotLayer.setLayout(new BorderLayout());
                dotLayer.add(avatar, BorderLayout.CENTER);
                avatarWrap.add(dotLayer, BorderLayout.CENTER);
            } else {
                avatarWrap.add(avatar, BorderLayout.CENTER);
            }

            JPanel centerCol = new JPanel(new BorderLayout(0, 4));
            centerCol.setOpaque(false);

            JPanel topRow = new JPanel(new BorderLayout(4, 0));
            topRow.setOpaque(false);

            int unread = unreadCounts.getOrDefault(value.id, 0);
            boolean isPinned = pinnedConvs.contains(value.id);
            boolean isMuted  = mutedConvs.contains(value.id);

            JLabel nameLbl = new JLabel(value.label);
            nameLbl.setFont(unread > 0 ? ChatFonts.semibold(14) : ChatFonts.regular(14));
            nameLbl.setForeground(ChatColor.TEXT_MAIN);
            if (isPinned) {
                nameLbl.setIcon(FluentIcons.of(FluentIcons.Type.PIN, 13, FluentIcons.ICON_ACTIVE));
                nameLbl.setIconTextGap(4);
            }

            String timeStr = lastMsgTime.getOrDefault(value.id, "");
            JLabel timeLbl = new JLabel(timeStr);
            timeLbl.setFont(ChatFonts.regular(11));
            timeLbl.setForeground(ChatColor.TEXT_SUB);
            if (isMuted) {
                timeLbl.setIcon(FluentIcons.of(FluentIcons.Type.BELL, 12, ChatColor.TEXT_SUB));
                timeLbl.setIconTextGap(3);
            }

            topRow.add(nameLbl, BorderLayout.WEST);
            topRow.add(timeLbl, BorderLayout.EAST);

            JPanel botRow = new JPanel(new BorderLayout(4, 0));
            botRow.setOpaque(false);

            String defaultPreview = GROUP_ID.equals(value.id) ? "Nhóm chat chung"
                    : (value.group ? "Nhóm trò chuyện" : "Bắt đầu cuộc trò chuyện");
            String rawPreview = lastMsgPreview.getOrDefault(value.id, defaultPreview);

            EmojiManager.SingleLineEmojiLabel previewLbl = new EmojiManager.SingleLineEmojiLabel(
                    rawPreview,
                    unread > 0 ? ChatFonts.semibold(13) : ChatFonts.regular(13),
                    unread > 0 ? ChatColor.TEXT_MAIN : ChatColor.TEXT_SUB,
                    15
            );

            botRow.add(previewLbl, BorderLayout.CENTER);
            if (unread > 0) {
                botRow.add(new UnreadBadge(unread, isMuted), BorderLayout.EAST);
            }

            centerCol.add(topRow, BorderLayout.NORTH);
            centerCol.add(botRow, BorderLayout.SOUTH);

            row.add(avatarWrap, BorderLayout.WEST);
            row.add(centerCol,  BorderLayout.CENTER);
            return row;
        }
    }

    private JPanel buildChatPanel() {
        JPanel chatPanel = new JPanel(new BorderLayout());
        chatPanel.setBackground(ChatColor.BG_PAGE);

        JPanel titleBar = new JPanel(new BorderLayout(12, 0));
        titleBar.setBackground(ChatColor.BG_PANEL);
        titleBar.setBorder(new CompoundBorder(
                new MatteBorder(0, 0, 1, 0, ChatColor.DIVIDER),
                new EmptyBorder(10, 16, 10, 16)));

        JPanel leftHeader = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        leftHeader.setOpaque(false);

        headerAvatar = new AvatarLabel(GROUP_LABEL, true, 42);

        JPanel nameCol = new JPanel();
        nameCol.setOpaque(false);
        nameCol.setLayout(new BoxLayout(nameCol, BoxLayout.Y_AXIS));

        chatTitleLbl = new JLabel(GROUP_LABEL);
        chatTitleLbl.setFont(ChatFonts.semibold(16));
        chatTitleLbl.setForeground(ChatColor.TEXT_MAIN);

        chatStatusLbl = new JLabel("Vừa truy cập");
        chatStatusLbl.setFont(ChatFonts.regular(12));
        chatStatusLbl.setForeground(ChatColor.TEXT_SUB);

        nameCol.add(chatTitleLbl);
        nameCol.add(Box.createVerticalStrut(2));
        nameCol.add(chatStatusLbl);

        leftHeader.add(headerAvatar);
        leftHeader.add(nameCol);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 4));
        actions.setOpaque(false);

        JButton callBtn       = createHeaderVectorButton(FluentIcons.Type.CALL,       "Cuộc gọi thoại", false);
        JButton videoBtn      = createHeaderVectorButton(FluentIcons.Type.VIDEO,      "Cuộc gọi video", false);
        chatSearchBtn         = createHeaderVectorButton(FluentIcons.Type.SEARCH,     "Tìm kiếm tin nhắn (Ctrl+F)", false);
        JButton toggleInfoBtn = createHeaderVectorButton(FluentIcons.Type.PANEL_INFO, "Thông tin hội thoại",
                AppSettings.isShowRightInfoPanel());

        callBtn.addActionListener(e -> initiateCallFromHeader(false));
        videoBtn.addActionListener(e -> initiateCallFromHeader(true));
        chatSearchBtn.addActionListener(e -> toggleChatSearchBar());

        toggleInfoBtn.addActionListener(e -> {
            boolean vis = !rightInfoPanel.isVisible();
            rightInfoPanel.setVisible(vis);
            setHeaderButtonActive(toggleInfoBtn, vis);
        });

        actions.add(callBtn);
        actions.add(videoBtn);
        actions.add(chatSearchBtn);
        actions.add(toggleInfoBtn);

        titleBar.add(leftHeader, BorderLayout.WEST);
        titleBar.add(actions,    BorderLayout.EAST);

        chatSearchBar = buildChatSearchBar();
        chatSearchBar.setVisible(false);

        JPanel northStack = new JPanel();
        northStack.setLayout(new BoxLayout(northStack, BoxLayout.Y_AXIS));
        northStack.add(titleBar);
        northStack.add(chatSearchBar);

        getRootPane().registerKeyboardAction(
                e -> openChatSearchBar(),
                KeyStroke.getKeyStroke(KeyEvent.VK_F, InputEvent.CTRL_DOWN_MASK),
                JComponent.WHEN_IN_FOCUSED_WINDOW
        );

        chatPanel.add(northStack, BorderLayout.NORTH);

        chatScroll = new JScrollPane(conversationFeeds.get(GROUP_ID));
        chatScroll.setBorder(null);
        chatScroll.getViewport().setBackground(ChatColor.BG_PAGE);
        chatScroll.getVerticalScrollBar().setUnitIncrement(20);
        chatScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        chatPanel.add(chatScroll, BorderLayout.CENTER);

        JPanel inputBar = new JPanel(new BorderLayout(0, 0));
        inputBar.setBackground(ChatColor.BG_PANEL);
        inputBar.setBorder(new MatteBorder(1, 0, 0, 0, ChatColor.DIVIDER));

        replyBannerPanel = buildReplyBannerPanel();
        replyBannerPanel.setVisible(false);

        JPanel toolRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 5));
        toolRow.setBackground(ChatColor.BG_PANEL);
        toolRow.setBorder(new CompoundBorder(
                new MatteBorder(0, 0, 1, 0, ChatColor.DIVIDER),
                new EmptyBorder(0, 8, 0, 8)));

        JLabel stickerTool = createToolbarVectorIcon(FluentIcons.Type.EMOJI,      "Biểu tượng cảm xúc");
        JLabel imageTool   = createToolbarVectorIcon(FluentIcons.Type.IMAGE,      "Gửi hình ảnh (PNG, JPG, GIF...)");
        JLabel attachTool  = createToolbarVectorIcon(FluentIcons.Type.ATTACH,     "Đính kèm Tệp");
        JLabel cardTool    = createToolbarVectorIcon(FluentIcons.Type.CARD,       "Gửi danh thiếp");
        JLabel captureTool = createToolbarVectorIcon(FluentIcons.Type.SCREENSHOT, "Chụp màn hình");
        JLabel formatTool  = createToolbarVectorIcon(FluentIcons.Type.FORMAT,     "Định dạng tin nhắn");
        JLabel moreTool    = createToolbarVectorIcon(FluentIcons.Type.MORE,       "Tùy chọn khác");

        stickerTool.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) { showEmojiPopup(stickerTool); }
        });
        imageTool.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) { sendImageOnly(); }
        });
        attachTool.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) { sendFile(); }
        });

        toolRow.add(stickerTool);
        toolRow.add(imageTool);
        toolRow.add(attachTool);
        toolRow.add(cardTool);
        toolRow.add(captureTool);
        toolRow.add(formatTool);
        toolRow.add(moreTool);

        JPanel inputRow = new JPanel(new BorderLayout(8, 0));
        inputRow.setBackground(ChatColor.BG_PANEL);
        inputRow.setBorder(new EmptyBorder(10, 16, 12, 16));

        inputField = new EmojiInputPane(() -> "Nhập @, tin nhắn tới " + activeLabel);
        inputField.addCaretListener(e -> {
            lastInputCaretStart = Math.min(e.getDot(), e.getMark());
            lastInputCaretEnd   = Math.max(e.getDot(), e.getMark());
        });

        JScrollPane inputScroll = new JScrollPane(inputField);
        inputScroll.setBorder(BorderFactory.createEmptyBorder());
        inputScroll.setOpaque(false);
        inputScroll.getViewport().setOpaque(false);
        inputScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        inputScroll.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_NEVER);
        inputScroll.setPreferredSize(new Dimension(0, 32));
        inputScroll.putClientProperty("FlatLaf.style", "background:null");

        JPanel rightInputActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        rightInputActions.setOpaque(false);

        JLabel inlineEmojiBtn = createToolbarVectorIcon(FluentIcons.Type.EMOJI, "Chọn Emoji");
        inlineEmojiBtn.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) { showEmojiPopup(inlineEmojiBtn); }
        });

        Icon thumbIcon      = FluentIcons.of(FluentIcons.Type.SEND_LIKE, 20, FluentIcons.ICON_DEFAULT, false);
        Icon thumbHoverIcon = FluentIcons.filled(FluentIcons.Type.SEND_LIKE, 20, FluentIcons.ICON_ACTIVE, true);
        sendOrLikeBtn = new JButton(thumbIcon);
        sendOrLikeBtn.setRolloverIcon(thumbHoverIcon);
        sendOrLikeBtn.setOpaque(false);
        sendOrLikeBtn.setContentAreaFilled(false);
        sendOrLikeBtn.setBorderPainted(false);
        sendOrLikeBtn.setFocusPainted(false);
        sendOrLikeBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        inputField.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e)  { toggleBtn(); }
            public void removeUpdate(DocumentEvent e)  { toggleBtn(); }
            public void changedUpdate(DocumentEvent e) { toggleBtn(); }
            private void toggleBtn() {
                boolean hasText = inputField.hasContent();
                if (hasText) {
                    sendOrLikeBtn.setIcon(null);
                    sendOrLikeBtn.setRolloverIcon(null);
                    sendOrLikeBtn.setText("GỬI");
                    sendOrLikeBtn.setFont(ChatFonts.semibold(13));
                    sendOrLikeBtn.setForeground(ChatColor.ACCENT);
                } else {
                    sendOrLikeBtn.setText("");
                    sendOrLikeBtn.setIcon(thumbIcon);
                    sendOrLikeBtn.setRolloverIcon(thumbHoverIcon);
                }
            }
        });

        sendOrLikeBtn.addActionListener(e -> {
            if (!inputField.hasContent()) {
                inputField.setRawTextWithEmojis("👍");
            }
            sendMessage();
        });
        inputField.getInputMap(JComponent.WHEN_FOCUSED)
                .put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "send-message");
        inputField.getActionMap().put("send-message", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) { sendMessage(); }
        });

        rightInputActions.add(inlineEmojiBtn);
        rightInputActions.add(sendOrLikeBtn);

        inputRow.add(inputScroll,       BorderLayout.CENTER);
        inputRow.add(rightInputActions, BorderLayout.EAST);

        JPanel topInputStack = new JPanel();
        topInputStack.setLayout(new BoxLayout(topInputStack, BoxLayout.Y_AXIS));
        topInputStack.setOpaque(false);
        topInputStack.add(replyBannerPanel);
        topInputStack.add(toolRow);

        inputBar.add(topInputStack, BorderLayout.NORTH);
        inputBar.add(inputRow,      BorderLayout.CENTER);
        chatPanel.add(inputBar,     BorderLayout.SOUTH);

        themeRefreshers.add(() -> {
            chatPanel.setBackground(ChatColor.BG_PAGE);
            titleBar.setBackground(ChatColor.BG_PANEL);
            titleBar.setBorder(new CompoundBorder(
                    new MatteBorder(0, 0, 1, 0, ChatColor.DIVIDER),
                    new EmptyBorder(10, 16, 10, 16)));
            chatTitleLbl.setForeground(ChatColor.TEXT_MAIN);
            chatStatusLbl.setForeground(ChatColor.TEXT_SUB);
            chatScroll.getViewport().setBackground(ChatColor.BG_PAGE);
            inputBar.setBackground(ChatColor.BG_PANEL);
            inputBar.setBorder(new MatteBorder(1, 0, 0, 0, ChatColor.DIVIDER));
            toolRow.setBackground(ChatColor.BG_PANEL);
            toolRow.setBorder(new CompoundBorder(
                    new MatteBorder(0, 0, 1, 0, ChatColor.DIVIDER),
                    new EmptyBorder(0, 8, 0, 8)));
            inputRow.setBackground(ChatColor.BG_PANEL);
            inputField.refreshThemeAndFont();
        });

        return chatPanel;
    }

    private JPanel buildChatSearchBar() {
        JPanel bar = new JPanel(new BorderLayout(8, 0));
        bar.setBackground(ChatColor.BG_SURFACE_ALT);
        bar.setBorder(new CompoundBorder(
                new MatteBorder(0, 0, 1, 0, ChatColor.DIVIDER),
                new EmptyBorder(6, 16, 6, 16)));

        JLabel icon = new JLabel(FluentIcons.of(FluentIcons.Type.SEARCH, 16, FluentIcons.ICON_DEFAULT));
        chatSearchField = new JTextField();
        chatSearchField.setFont(ChatFonts.regular(13));
        chatSearchField.putClientProperty("JTextField.placeholderText", "Tìm tin nhắn trong hội thoại...");
        chatSearchField.putClientProperty("FlatLaf.style", "arc:8; margin:3,8,3,8");
        chatSearchField.setToolTipText("Nhập từ khóa tìm tin nhắn trong hội thoại hiện tại");
        chatSearchField.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e)  { runInChatSearch(); }
            public void removeUpdate(DocumentEvent e)  { runInChatSearch(); }
            public void changedUpdate(DocumentEvent e) { runInChatSearch(); }
        });
        chatSearchField.addActionListener(e -> stepSearchMatch(1));
        chatSearchField.registerKeyboardAction(
                e -> closeChatSearchBar(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_FOCUSED
        );

        JPanel rightControls = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        rightControls.setOpaque(false);

        chatSearchCountLbl = new JLabel("0/0");
        chatSearchCountLbl.setFont(ChatFonts.regular(12));
        chatSearchCountLbl.setForeground(ChatColor.TEXT_SUB);
        chatSearchCountLbl.setBorder(new EmptyBorder(0, 4, 0, 6));

        JButton prevBtn = new JButton("▲");
        JButton nextBtn = new JButton("▼");
        JButton closeBtn = new JButton(FluentIcons.of(FluentIcons.Type.CLOSE, 12, FluentIcons.ICON_DEFAULT));
        closeBtn.setRolloverIcon(FluentIcons.of(FluentIcons.Type.CLOSE, 12, FluentIcons.ICON_ACTIVE, true));
        JButton[] navBtns = {prevBtn, nextBtn, closeBtn};
        for (JButton b : navBtns) {
            b.setFont(ChatFonts.symbol(11));
            b.setFocusPainted(false);
            b.setMargin(new Insets(3, 8, 3, 8));
            b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        }
        Runnable restyleSearchNav = () -> {
            bar.setBackground(ChatColor.BG_SURFACE_ALT);
            bar.setBorder(new CompoundBorder(
                    new MatteBorder(0, 0, 1, 0, ChatColor.DIVIDER),
                    new EmptyBorder(6, 16, 6, 16)));
            chatSearchCountLbl.setForeground(ChatColor.TEXT_SUB);
            String st = ChatColor.isDarkMode()
                    ? "arc:6; borderWidth:0; background:#2A2D36; hoverBackground:#353944; foreground:#E6EAF0"
                    : "arc:6; borderWidth:0; background:#EAEDF0; hoverBackground:#DFE4EA; foreground:#081C36";
            for (JButton b : navBtns) {
                b.setForeground(ChatColor.TEXT_MAIN);
                b.putClientProperty("FlatLaf.style", st);
            }
        };
        restyleSearchNav.run();
        themeRefreshers.add(restyleSearchNav);
        prevBtn.setToolTipText("Kết quả trước");
        nextBtn.setToolTipText("Kết quả tiếp theo");
        closeBtn.setToolTipText("Đóng tìm kiếm");
        prevBtn.addActionListener(e -> stepSearchMatch(-1));
        nextBtn.addActionListener(e -> stepSearchMatch(1));
        closeBtn.addActionListener(e -> closeChatSearchBar());

        rightControls.add(chatSearchCountLbl);
        rightControls.add(prevBtn);
        rightControls.add(nextBtn);
        rightControls.add(closeBtn);

        bar.add(icon,          BorderLayout.WEST);
        bar.add(chatSearchField, BorderLayout.CENTER);
        bar.add(rightControls, BorderLayout.EAST);
        return bar;
    }

    private JPanel buildReplyBannerPanel() {
        JPanel banner = new JPanel(new BorderLayout(8, 0)) {
            @Override protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setColor(ChatColor.ACCENT);
                g2.fillRect(14, 6, 3, getHeight() - 12);
                g2.dispose();
            }
        };
        banner.setBackground(ChatColor.REPLY_BANNER_BG);
        banner.setBorder(new CompoundBorder(
                new MatteBorder(0, 0, 1, 0, ChatColor.DIVIDER),
                new EmptyBorder(6, 24, 6, 12)));

        JPanel textCol = new JPanel(new BorderLayout(0, 2));
        textCol.setOpaque(false);
        replyBannerTitleLbl = new JLabel("Trả lời");
        replyBannerTitleLbl.setFont(ChatFonts.semibold(12));
        replyBannerTitleLbl.setForeground(ChatColor.ACCENT);

        replyBannerPreviewLbl = new EmojiManager.SingleLineEmojiLabel(
                "", ChatFonts.regular(12), ChatColor.TEXT_SUB, 15);

        themeRefreshers.add(() -> {
            banner.setBackground(ChatColor.REPLY_BANNER_BG);
            banner.setBorder(new CompoundBorder(
                    new MatteBorder(0, 0, 1, 0, ChatColor.DIVIDER),
                    new EmptyBorder(6, 24, 6, 12)));
            replyBannerPreviewLbl.setForeground(ChatColor.TEXT_SUB);
        });

        textCol.add(replyBannerTitleLbl,   BorderLayout.NORTH);
        textCol.add(replyBannerPreviewLbl, BorderLayout.SOUTH);

        JButton cancelBtn = new JButton(FluentIcons.of(FluentIcons.Type.CLOSE, 13, FluentIcons.ICON_DEFAULT));
        cancelBtn.setRolloverIcon(FluentIcons.of(FluentIcons.Type.CLOSE, 13, FluentIcons.ICON_ACTIVE, true));
        cancelBtn.setOpaque(false);
        cancelBtn.setContentAreaFilled(false);
        cancelBtn.setBorderPainted(false);
        cancelBtn.setFocusPainted(false);
        cancelBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        cancelBtn.setToolTipText("Hủy trả lời");
        cancelBtn.addActionListener(e -> clearReply());

        banner.add(textCol,   BorderLayout.CENTER);
        banner.add(cancelBtn, BorderLayout.EAST);
        return banner;
    }

    private void initiateCallFromHeader(boolean isVideo) {
        if (GROUP_ID.equals(activeConversation) || isRoomId(activeConversation)) {
            JOptionPane.showMessageDialog(this,
                    "Vui lòng chọn một tài khoản cụ thể ở danh sách bên trái để thực hiện cuộc gọi 1-1.",
                    "Thông báo", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        client.startCall(activeConversation, activeLabel, isVideo);
    }

    private static void setHeaderButtonActive(JButton btn, boolean active) {
        if (btn == null) return;
        btn.putClientProperty("activeState", active);
        Icon activeIcon = (Icon) btn.getClientProperty("activeIcon");
        Icon normalIcon = (Icon) btn.getClientProperty("normalIcon");
        if (activeIcon != null && normalIcon != null) {
            btn.setIcon(active ? activeIcon : normalIcon);
        }
        btn.repaint();
    }

    private JButton createHeaderVectorButton(FluentIcons.Type type, String tooltip, boolean initialActive) {
        Icon normalIcon = FluentIcons.of(type, 19, FluentIcons.ICON_DEFAULT, false);
        Icon hoverIcon  = FluentIcons.of(type, 19, FluentIcons.ICON_ACTIVE, true);
        Icon activeIcon = FluentIcons.filled(type, 19, FluentIcons.ICON_ACTIVE, false);

        JButton btn = new JButton(initialActive ? activeIcon : normalIcon) {
            @Override protected void paintComponent(Graphics g) {
                Boolean actProp = (Boolean) getClientProperty("activeState");
                boolean isAct = (actProp != null) ? actProp : false;
                boolean isHov = getModel().isRollover();
                if (isAct || isHov) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.setColor(isAct ? ChatColor.SIDEBAR_SEL
                            : (ChatColor.isDarkMode() ? ChatColor.ICON_HOVER_BG : new Color(0xEEF4FF)));
                    g2.fillRoundRect(0, 0, getWidth(), getHeight(), 8, 8);
                    g2.dispose();
                }
                super.paintComponent(g);
            }
        };
        btn.putClientProperty("activeState", initialActive);
        btn.putClientProperty("normalIcon", normalIcon);
        btn.putClientProperty("activeIcon", activeIcon);
        btn.setRolloverIcon(hoverIcon);
        btn.setToolTipText(tooltip);
        btn.setContentAreaFilled(false);
        btn.setFocusPainted(false);
        btn.setBorderPainted(false);
        btn.setOpaque(false);
        btn.setPreferredSize(new Dimension(34, 32));
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return btn;
    }

    private JLabel createToolbarVectorIcon(FluentIcons.Type type, String tooltip) {
        final boolean[] hovered = {false};
        Icon normalIcon = FluentIcons.of(type, 20, FluentIcons.ICON_DEFAULT, false);
        Icon hoverIcon  = FluentIcons.of(type, 20, FluentIcons.ICON_ACTIVE, true);

        JLabel lbl = new JLabel(normalIcon, SwingConstants.CENTER) {
            @Override protected void paintComponent(Graphics g) {
                if (hovered[0]) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.setColor(ChatColor.isDarkMode() ? ChatColor.ICON_HOVER_BG : new Color(0xEEF4FF));
                    g2.fillRoundRect(0, 0, getWidth(), getHeight(), 8, 8);
                    g2.dispose();
                }
                super.paintComponent(g);
            }
        };
        lbl.setPreferredSize(new Dimension(32, 32));
        lbl.setToolTipText(tooltip);
        lbl.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        lbl.addMouseListener(new MouseAdapter() {
            @Override public void mouseEntered(MouseEvent e) {
                hovered[0] = true;
                lbl.setIcon(hoverIcon);
                lbl.repaint();
            }
            @Override public void mouseExited(MouseEvent e) {
                hovered[0] = false;
                lbl.setIcon(normalIcon);
                lbl.repaint();
            }
        });
        return lbl;
    }

    private void showEmojiPopup(Component invoker) {
        if (emojiPickerPopup == null) {
            emojiPickerPopup = new EmojiPickerPopup(selfUsername, this::insertEmojiAtCaret);
        }
        Dimension pref = emojiPickerPopup.getPreferredSize();
        int x = 0;
        if (invoker.isShowing()) {
            int screenX = invoker.getLocationOnScreen().x;
            int screenW = Toolkit.getDefaultToolkit().getScreenSize().width;
            if (screenX + pref.width > screenW - 20) {
                x = invoker.getWidth() - pref.width;
            }
        }
        int y = -pref.height - 6;
        emojiPickerPopup.show(invoker, x, y);
    }

    /**
     * Chèn chuỗi Unicode Emoji trực tiếp vào Document tại đúng vị trí con trỏ (caret),
     * không ghi đè văn bản cũ và hỗ trợ chọn liên tiếp nhiều Emoji.
     */
    private void insertEmojiAtCaret(String emoji) {
        if (emoji == null || emoji.isEmpty() || inputField == null) return;
        try {
            javax.swing.text.Document doc = inputField.getDocument();
            int docLen = doc.getLength();
            int start = inputField.isFocusOwner()
                    ? Math.min(inputField.getSelectionStart(), inputField.getSelectionEnd())
                    : lastInputCaretStart;
            int end = inputField.isFocusOwner()
                    ? Math.max(inputField.getSelectionStart(), inputField.getSelectionEnd())
                    : lastInputCaretEnd;

            int safeStart = Math.max(0, Math.min(start, docLen));
            int safeEnd   = Math.max(safeStart, Math.min(end, docLen));

            int newCaretPos = inputField.insertEmojiAt(safeStart, safeEnd, emoji);
            lastInputCaretStart = newCaretPos;
            lastInputCaretEnd   = newCaretPos;
            inputField.setCaretPosition(newCaretPos);
            inputField.repaint();
        } catch (Exception ex) {
            inputField.setRawTextWithEmojis(inputField.getRawTextWithEmojis() + emoji);
        }
    }

    private static final int INFO_PANEL_WIDTH = 300;
    private static final int INFO_PAD_X       = 16;

    private static JPanel createRightInfoSection(LayoutManager layout, Border border) {
        JPanel sec = new JPanel(layout) {
            @Override public Dimension getMaximumSize() {
                Dimension pref = getPreferredSize();
                return new Dimension(Integer.MAX_VALUE, pref != null ? pref.height : Integer.MAX_VALUE);
            }
        };
        sec.setBackground(ChatColor.BG_PANEL);
        sec.setBorder(border);
        sec.setAlignmentX(Component.CENTER_ALIGNMENT);
        return sec;
    }

    private static JPanel createRightInfoBoxSection(Border border) {
        JPanel sec = new JPanel() {
            @Override public Dimension getMaximumSize() {
                Dimension pref = getPreferredSize();
                return new Dimension(Integer.MAX_VALUE, pref != null ? pref.height : Integer.MAX_VALUE);
            }
        };
        sec.setLayout(new BoxLayout(sec, BoxLayout.Y_AXIS));
        sec.setBackground(ChatColor.BG_PANEL);
        sec.setBorder(border);
        sec.setAlignmentX(Component.CENTER_ALIGNMENT);
        return sec;
    }

    private static JComponent verticalStrut(int height) {
        JComponent strut = (JComponent) Box.createVerticalStrut(height);
        strut.setAlignmentX(Component.CENTER_ALIGNMENT);
        return strut;
    }

    private static JButton createRightInfoViewAllButton() {
        JButton btn = new JButton("Xem tất cả");
        btn.setFont(ChatFonts.semibold(13));
        btn.setFocusPainted(false);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btn.setPreferredSize(new Dimension(0, 32));
        restyleRightInfoSoftButton(btn);
        return btn;
    }

    private static void restyleRightInfoSoftButton(JButton btn) {
        if (btn == null) return;
        btn.setForeground(ChatColor.TEXT_MAIN);
        btn.putClientProperty("FlatLaf.style", ChatColor.isDarkMode()
                ? "arc:8; background:#2A2D36; hoverBackground:#353944; pressedBackground:#3F4452; borderWidth:0; focusWidth:0"
                : "arc:8; background:#EAEDF0; hoverBackground:#DFE4EA; pressedBackground:#D2D9E1; borderWidth:0; focusWidth:0");
    }

    private JPanel buildRightInfoPanel() {
        rightInfoCardLayout = new CardLayout();
        JPanel panel = new JPanel(rightInfoCardLayout);
        panel.setBackground(ChatColor.BG_PANEL);
        panel.setPreferredSize(new Dimension(INFO_PANEL_WIDTH, 0));
        panel.setMinimumSize(new Dimension(INFO_PANEL_WIDTH, 0));
        panel.setBorder(new MatteBorder(0, 1, 0, 0, ChatColor.DIVIDER));

        JPanel mainCard = new JPanel(new BorderLayout());
        mainCard.setBackground(ChatColor.BG_PANEL);

        JPanel header = new JPanel(new BorderLayout());
        header.setBackground(ChatColor.BG_PANEL);
        header.setPreferredSize(new Dimension(INFO_PANEL_WIDTH, 63));
        header.setBorder(new MatteBorder(0, 0, 1, 0, ChatColor.DIVIDER));
        JLabel title = new JLabel("Thông tin hội thoại", SwingConstants.CENTER);
        title.setFont(ChatFonts.semibold(16));
        title.setForeground(ChatColor.TEXT_MAIN);
        header.add(title, BorderLayout.CENTER);

        rightInfoBody = new RightInfoBodyPanel();

        JPanel profileSec = createRightInfoBoxSection(new CompoundBorder(
                new MatteBorder(0, 0, 6, 0, ChatColor.BG_PAGE),
                new EmptyBorder(20, INFO_PAD_X, 16, INFO_PAD_X)));

        infoAvatar = new AvatarLabel(GROUP_LABEL, true, 60);
        infoAvatar.setAlignmentX(Component.CENTER_ALIGNMENT);

        infoNameLbl = new JLabel(GROUP_LABEL, SwingConstants.CENTER);
        infoNameLbl.setFont(ChatFonts.semibold(16));
        infoNameLbl.setForeground(ChatColor.TEXT_MAIN);
        infoNameLbl.setAlignmentX(Component.CENTER_ALIGNMENT);
        infoNameLbl.setMinimumSize(new Dimension(0, infoNameLbl.getPreferredSize().height));
        infoNameLbl.setMaximumSize(new Dimension(Integer.MAX_VALUE, infoNameLbl.getPreferredSize().height));

        JPanel quickActions = new JPanel(new GridLayout(1, 3, 8, 0)) {
            @Override public Dimension getMaximumSize() {
                Dimension pref = getPreferredSize();
                return new Dimension(Integer.MAX_VALUE, pref != null ? pref.height : Integer.MAX_VALUE);
            }
        };
        quickActions.setOpaque(false);
        quickActions.setAlignmentX(Component.CENTER_ALIGNMENT);
        muteActionItem       = buildCircleActionItem(FluentIcons.Type.BELL,      "<html><center>Tắt thông<br>báo</center></html>",
                () -> toggleMuteConversation(activeConversation));
        pinActionItem        = buildCircleActionItem(FluentIcons.Type.PIN,       "<html><center>Ghim hội<br>thoại</center></html>",
                () -> togglePinConversation(activeConversation));
        groupOrAddActionItem = buildCircleActionItem(FluentIcons.Type.GROUP_ADD, "<html><center>Thêm<br>thành viên</center></html>",
                this::handleGroupOrAddMemberAction);
        muteActionTxt        = (JLabel) muteActionItem.getClientProperty("labelRef");
        pinActionTxt         = (JLabel) pinActionItem.getClientProperty("labelRef");
        groupOrAddActionTxt  = (JLabel) groupOrAddActionItem.getClientProperty("labelRef");

        quickActions.add(muteActionItem);
        quickActions.add(pinActionItem);
        quickActions.add(groupOrAddActionItem);

        profileSec.add(infoAvatar);
        profileSec.add(verticalStrut(10));
        profileSec.add(infoNameLbl);
        profileSec.add(verticalStrut(14));
        profileSec.add(quickActions);

        JPanel metaSec = createRightInfoBoxSection(new CompoundBorder(
                new MatteBorder(0, 0, 6, 0, ChatColor.BG_PAGE),
                new EmptyBorder(12, INFO_PAD_X, 12, INFO_PAD_X)));

        JLabel reminderRow = new JLabel("Danh sách nhắc hẹn",
                FluentIcons.of(FluentIcons.Type.REMINDER, 18, FluentIcons.ICON_DEFAULT), SwingConstants.LEFT);
        reminderRow.setIconTextGap(10);
        reminderRow.setFont(ChatFonts.regular(13));
        reminderRow.setForeground(ChatColor.TEXT_MAIN);
        reminderRow.setAlignmentX(Component.CENTER_ALIGNMENT);
        reminderRow.setMinimumSize(new Dimension(0, reminderRow.getPreferredSize().height));
        reminderRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, reminderRow.getPreferredSize().height));

        commonGroupRow = new JLabel("1 nhóm chung",
                FluentIcons.of(FluentIcons.Type.GROUP_ADD, 18, FluentIcons.ICON_DEFAULT), SwingConstants.LEFT);
        commonGroupRow.setIconTextGap(10);
        commonGroupRow.setFont(ChatFonts.regular(13));
        commonGroupRow.setForeground(ChatColor.TEXT_MAIN);
        commonGroupRow.setAlignmentX(Component.CENTER_ALIGNMENT);
        commonGroupRow.setMinimumSize(new Dimension(0, commonGroupRow.getPreferredSize().height));
        commonGroupRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, commonGroupRow.getPreferredSize().height));

        metaSec.add(reminderRow);
        metaSec.add(verticalStrut(10));
        metaSec.add(commonGroupRow);

        JPanel mediaSec = createRightInfoSection(new BorderLayout(0, 10), new CompoundBorder(
                new MatteBorder(0, 0, 6, 0, ChatColor.BG_PAGE),
                new EmptyBorder(12, INFO_PAD_X, 14, INFO_PAD_X)));

        JLabel mediaHeader = new JLabel("Ảnh/Video",
                FluentIcons.of(FluentIcons.Type.MEDIA_GALLERY, 18, FluentIcons.ICON_DEFAULT), SwingConstants.LEFT);
        mediaHeader.setIconTextGap(8);
        mediaHeader.setFont(ChatFonts.semibold(14));
        mediaHeader.setForeground(ChatColor.TEXT_MAIN);

        infoMediaGridPanel = new JPanel();
        infoMediaGridPanel.setOpaque(false);

        viewAllMediaBtn = createRightInfoViewAllButton();
        viewAllMediaBtn.addActionListener(e -> openSharedArchive("MEDIA"));

        mediaSec.add(mediaHeader,        BorderLayout.NORTH);
        mediaSec.add(infoMediaGridPanel, BorderLayout.CENTER);
        mediaSec.add(viewAllMediaBtn,    BorderLayout.SOUTH);

        JPanel fileSec = createRightInfoSection(new BorderLayout(0, 10),
                new EmptyBorder(12, INFO_PAD_X, 16, INFO_PAD_X));

        JLabel fileHeader = new JLabel("File",
                FluentIcons.of(FluentIcons.Type.FILE_FOLDER, 18, FluentIcons.ICON_DEFAULT), SwingConstants.LEFT);
        fileHeader.setIconTextGap(8);
        fileHeader.setFont(ChatFonts.semibold(14));
        fileHeader.setForeground(ChatColor.TEXT_MAIN);

        infoFileListPanel = new JPanel();
        infoFileListPanel.setLayout(new BoxLayout(infoFileListPanel, BoxLayout.Y_AXIS));
        infoFileListPanel.setOpaque(false);

        viewAllFilesBtn = createRightInfoViewAllButton();
        viewAllFilesBtn.addActionListener(e -> openSharedArchive("FILES"));

        fileSec.add(fileHeader,        BorderLayout.NORTH);
        fileSec.add(infoFileListPanel, BorderLayout.CENTER);
        fileSec.add(viewAllFilesBtn,   BorderLayout.SOUTH);

        dangerSec = createRightInfoBoxSection(new CompoundBorder(
                new MatteBorder(6, 0, 0, 0, ChatColor.BG_PAGE),
                new EmptyBorder(10, INFO_PAD_X, 12, INFO_PAD_X)));
        JPanel leaveRow = buildLeaveGroupRow();
        dangerSec.add(leaveRow);

        JComponent bottomGlue = (JComponent) Box.createVerticalGlue();
        bottomGlue.setAlignmentX(Component.CENTER_ALIGNMENT);

        rightInfoBody.add(profileSec);
        rightInfoBody.add(metaSec);
        rightInfoBody.add(mediaSec);
        rightInfoBody.add(fileSec);
        rightInfoBody.add(dangerSec);
        rightInfoBody.add(bottomGlue);

        refreshRightInfoSharedContent();

        JScrollPane scroll = new JScrollPane(rightInfoBody);
        scroll.setBorder(null);
        scroll.getViewport().setBackground(ChatColor.BG_PANEL);
        scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.getVerticalScrollBar().setUnitIncrement(16);

        mainCard.add(header, BorderLayout.NORTH);
        mainCard.add(scroll, BorderLayout.CENTER);

        JPanel archiveCard = buildSharedArchiveCard();

        themeRefreshers.add(() -> {
            panel.setBackground(ChatColor.BG_PANEL);
            panel.setBorder(new MatteBorder(0, 1, 0, 0, ChatColor.DIVIDER));
            mainCard.setBackground(ChatColor.BG_PANEL);
            header.setBackground(ChatColor.BG_PANEL);
            header.setBorder(new MatteBorder(0, 0, 1, 0, ChatColor.DIVIDER));
            title.setForeground(ChatColor.TEXT_MAIN);
            rightInfoBody.setBackground(ChatColor.BG_PANEL);
            scroll.getViewport().setBackground(ChatColor.BG_PANEL);
            profileSec.setBackground(ChatColor.BG_PANEL);
            profileSec.setBorder(new CompoundBorder(
                    new MatteBorder(0, 0, 6, 0, ChatColor.BG_PAGE),
                    new EmptyBorder(20, INFO_PAD_X, 16, INFO_PAD_X)));
            infoNameLbl.setForeground(ChatColor.TEXT_MAIN);
            metaSec.setBackground(ChatColor.BG_PANEL);
            metaSec.setBorder(new CompoundBorder(
                    new MatteBorder(0, 0, 6, 0, ChatColor.BG_PAGE),
                    new EmptyBorder(12, INFO_PAD_X, 12, INFO_PAD_X)));
            reminderRow.setForeground(ChatColor.TEXT_MAIN);
            commonGroupRow.setForeground(ChatColor.TEXT_MAIN);
            mediaSec.setBackground(ChatColor.BG_PANEL);
            mediaSec.setBorder(new CompoundBorder(
                    new MatteBorder(0, 0, 6, 0, ChatColor.BG_PAGE),
                    new EmptyBorder(12, INFO_PAD_X, 14, INFO_PAD_X)));
            mediaHeader.setForeground(ChatColor.TEXT_MAIN);
            restyleRightInfoSoftButton(viewAllMediaBtn);
            fileSec.setBackground(ChatColor.BG_PANEL);
            fileHeader.setForeground(ChatColor.TEXT_MAIN);
            restyleRightInfoSoftButton(viewAllFilesBtn);
            dangerSec.setBackground(ChatColor.BG_PANEL);
            dangerSec.setBorder(new CompoundBorder(
                    new MatteBorder(6, 0, 0, 0, ChatColor.BG_PAGE),
                    new EmptyBorder(10, INFO_PAD_X, 12, INFO_PAD_X)));
            updateRightPanelActionStates();
        });

        panel.add(mainCard,    "MAIN");
        panel.add(archiveCard, "ARCHIVE");
        rightInfoCardLayout.show(panel, "MAIN");
        return panel;
    }

    private JPanel buildLeaveGroupRow() {
        final boolean[] hovered = {false};
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 6)) {
            @Override protected void paintComponent(Graphics g) {
                if (hovered[0]) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.setColor(ChatColor.ROW_HOVER_BG);
                    g2.fillRoundRect(0, 0, getWidth(), getHeight(), 8, 8);
                    g2.dispose();
                }
                super.paintComponent(g);
            }
            @Override public Dimension getMaximumSize() {
                Dimension pref = getPreferredSize();
                return new Dimension(Integer.MAX_VALUE, Math.max(36, pref != null ? pref.height : 36));
            }
        };
        row.setOpaque(false);
        row.setAlignmentX(Component.CENTER_ALIGNMENT);
        row.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        JLabel iconLbl = new JLabel(new Icon() {
            @Override public int getIconWidth() { return 18; }
            @Override public int getIconHeight() { return 18; }
            @Override public void paintIcon(Component c, Graphics g, int x, int y) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(ChatColor.DANGER);
                g2.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.drawRoundRect(x + 2, y + 2, 8, 14, 2, 2);
                g2.drawLine(x + 8, y + 9, x + 16, y + 9);
                g2.drawLine(x + 13, y + 6, x + 16, y + 9);
                g2.drawLine(x + 13, y + 12, x + 16, y + 9);
                g2.dispose();
            }
        });
        JLabel textLbl = new JLabel("Rời nhóm");
        textLbl.setFont(ChatFonts.semibold(13));
        textLbl.setForeground(ChatColor.DANGER);

        row.add(iconLbl);
        row.add(textLbl);

        MouseAdapter listener = new MouseAdapter() {
            @Override public void mouseEntered(MouseEvent e) { hovered[0] = true; row.repaint(); }
            @Override public void mouseExited(MouseEvent e)  { hovered[0] = false; row.repaint(); }
            @Override public void mouseClicked(MouseEvent e) {
                if (SwingUtilities.isLeftMouseButton(e)) handleLeaveGroupClick();
            }
        };
        row.addMouseListener(listener);
        iconLbl.addMouseListener(listener);
        textLbl.addMouseListener(listener);
        return row;
    }

    private void handleLeaveGroupClick() {
        if (GROUP_ID.equals(activeConversation)) {
            JOptionPane.showMessageDialog(this,
                    "\"Nhóm chat\" là nhóm chung mặc định của hệ thống nên không thể rời khỏi.\n"
                            + "Bạn có thể sử dụng chức năng Rời nhóm trong các nhóm trò chuyện tự tạo.",
                    "Không thể rời nhóm chung", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        if (!isRoomId(activeConversation)) return;

        int ans = JOptionPane.showConfirmDialog(
                this,
                "Bạn có chắc chắn muốn rời khỏi nhóm \"" + activeLabel + "\"?\n"
                        + "Sau khi rời, bạn sẽ không còn nhận tin nhắn từ nhóm này.",
                "Xác nhận rời nhóm",
                JOptionPane.YES_NO_OPTION,
                JOptionPane.WARNING_MESSAGE
        );
        if (ans == JOptionPane.YES_OPTION) {
            client.leaveRoom(activeConversation);
        }
    }

    private JPanel buildSharedArchiveCard() {
        JPanel card = new JPanel(new BorderLayout());
        card.setBackground(ChatColor.BG_PANEL);

        JPanel header = new JPanel(new BorderLayout(8, 0));
        header.setBackground(ChatColor.BG_PANEL);
        header.setPreferredSize(new Dimension(INFO_PANEL_WIDTH, 63));
        header.setBorder(new CompoundBorder(
                new MatteBorder(0, 0, 1, 0, ChatColor.DIVIDER),
                new EmptyBorder(0, 10, 0, 10)));

        final boolean[] backHovered = {false};
        JButton backBtn = new JButton() {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                if (backHovered[0]) {
                    g2.setColor(ChatColor.ROW_HOVER_BG);
                    g2.fillRoundRect(0, 0, getWidth(), getHeight(), 8, 8);
                }
                g2.setColor(ChatColor.TEXT_MAIN);
                g2.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                int cx = getWidth() / 2;
                int cy = getHeight() / 2;
                g2.drawLine(cx - 5, cy, cx + 6, cy);
                g2.drawLine(cx - 5, cy, cx, cy - 5);
                g2.drawLine(cx - 5, cy, cx, cy + 5);
                g2.dispose();
            }
        };
        backBtn.setOpaque(false);
        backBtn.setContentAreaFilled(false);
        backBtn.setBorderPainted(false);
        backBtn.setFocusPainted(false);
        backBtn.setPreferredSize(new Dimension(32, 32));
        backBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        backBtn.setToolTipText("Quay lại Thông tin hội thoại");
        backBtn.addMouseListener(new MouseAdapter() {
            @Override public void mouseEntered(MouseEvent e) { backHovered[0] = true; backBtn.repaint(); }
            @Override public void mouseExited(MouseEvent e)  { backHovered[0] = false; backBtn.repaint(); }
        });
        backBtn.addActionListener(e -> closeSharedArchive());

        JLabel archiveTitle = new JLabel("Kho lưu trữ", SwingConstants.CENTER);
        archiveTitle.setFont(ChatFonts.semibold(16));
        archiveTitle.setForeground(ChatColor.TEXT_MAIN);

        JPanel backWrap = new JPanel(new GridBagLayout());
        backWrap.setOpaque(false);
        backWrap.add(backBtn);

        JPanel rightSpacer = new JPanel();
        rightSpacer.setOpaque(false);
        rightSpacer.setPreferredSize(new Dimension(32, 32));

        header.add(backWrap,     BorderLayout.WEST);
        header.add(archiveTitle, BorderLayout.CENTER);
        header.add(rightSpacer,  BorderLayout.EAST);

        JPanel tabBar = new JPanel(new GridLayout(1, 2));
        tabBar.setBackground(ChatColor.BG_PANEL);
        tabBar.setBorder(new MatteBorder(0, 0, 1, 0, ChatColor.DIVIDER));

        archiveTabMediaLbl = new JLabel("Ảnh/Video", SwingConstants.CENTER);
        archiveTabFilesLbl = new JLabel("File", SwingConstants.CENTER);
        archiveTabMediaLbl.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) { openSharedArchive("MEDIA"); }
        });
        archiveTabFilesLbl.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) { openSharedArchive("FILES"); }
        });
        tabBar.add(archiveTabMediaLbl);
        tabBar.add(archiveTabFilesLbl);

        archiveSearchWrap = new JPanel(new BorderLayout());
        archiveSearchWrap.setBackground(ChatColor.BG_PANEL);
        archiveSearchWrap.setBorder(new EmptyBorder(8, 12, 6, 12));

        archiveSearchField = new JTextField();
        archiveSearchField.setFont(ChatFonts.regular(12));
        archiveSearchField.putClientProperty("JTextField.placeholderText", "Tìm tên tệp tin...");
        archiveSearchField.putClientProperty("FlatLaf.style", "arc:8; margin:4,8,4,8");
        archiveSearchField.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e)  { if (archiveViewOpen) refreshSharedArchiveContent(); }
            public void removeUpdate(DocumentEvent e)  { if (archiveViewOpen) refreshSharedArchiveContent(); }
            public void changedUpdate(DocumentEvent e) { if (archiveViewOpen) refreshSharedArchiveContent(); }
        });
        archiveSearchWrap.add(archiveSearchField, BorderLayout.CENTER);
        archiveSearchWrap.setVisible(false);

        JPanel topStack = new JPanel();
        topStack.setLayout(new BoxLayout(topStack, BoxLayout.Y_AXIS));
        topStack.setBackground(ChatColor.BG_PANEL);
        topStack.add(header);
        topStack.add(tabBar);
        topStack.add(archiveSearchWrap);

        archiveContentPanel = new RightInfoBodyPanel();
        archiveContentPanel.setBorder(new EmptyBorder(10, 12, 16, 12));

        archiveScroll = new JScrollPane(archiveContentPanel);
        archiveScroll.setBorder(null);
        archiveScroll.getViewport().setBackground(ChatColor.BG_PANEL);
        archiveScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        archiveScroll.getVerticalScrollBar().setUnitIncrement(16);

        card.add(topStack,      BorderLayout.NORTH);
        card.add(archiveScroll, BorderLayout.CENTER);

        themeRefreshers.add(() -> {
            card.setBackground(ChatColor.BG_PANEL);
            topStack.setBackground(ChatColor.BG_PANEL);
            header.setBackground(ChatColor.BG_PANEL);
            header.setBorder(new CompoundBorder(
                    new MatteBorder(0, 0, 1, 0, ChatColor.DIVIDER),
                    new EmptyBorder(0, 10, 0, 10)));
            archiveTitle.setForeground(ChatColor.TEXT_MAIN);
            tabBar.setBackground(ChatColor.BG_PANEL);
            tabBar.setBorder(new MatteBorder(0, 0, 1, 0, ChatColor.DIVIDER));
            archiveSearchWrap.setBackground(ChatColor.BG_PANEL);
            archiveContentPanel.setBackground(ChatColor.BG_PANEL);
            archiveScroll.getViewport().setBackground(ChatColor.BG_PANEL);
            updateArchiveTabStyles();
            if (archiveViewOpen) refreshSharedArchiveContent();
        });

        return card;
    }

    private void updateArchiveTabStyles() {
        if (archiveTabMediaLbl != null) styleArchiveTab(archiveTabMediaLbl, "MEDIA".equals(activeArchiveTab));
        if (archiveTabFilesLbl != null) styleArchiveTab(archiveTabFilesLbl, "FILES".equals(activeArchiveTab));
    }

    private static void styleArchiveTab(JLabel lbl, boolean selected) {
        lbl.setFont(selected ? ChatFonts.semibold(13) : ChatFonts.regular(13));
        lbl.setForeground(selected ? ChatColor.ACCENT : ChatColor.TEXT_SUB);
        lbl.setBorder(selected
                ? new CompoundBorder(new MatteBorder(0, 0, 2, 0, ChatColor.ACCENT), new EmptyBorder(9, 4, 7, 4))
                : new EmptyBorder(9, 4, 9, 4));
        lbl.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    }

    private void openSharedArchive(String tabKey) {
        if (rightInfoCardLayout == null || rightInfoPanel == null) return;
        activeArchiveTab = "FILES".equals(tabKey) ? "FILES" : "MEDIA";
        archiveViewOpen = true;
        updateArchiveTabStyles();
        if (archiveSearchWrap != null) {
            archiveSearchWrap.setVisible("FILES".equals(activeArchiveTab));
        }
        refreshSharedArchiveContent();
        rightInfoCardLayout.show(rightInfoPanel, "ARCHIVE");
    }

    private void closeSharedArchive() {
        archiveViewOpen = false;
        if (archiveSearchField != null && !archiveSearchField.getText().isEmpty()) {
            archiveSearchField.setText("");
        }
        if (rightInfoCardLayout != null && rightInfoPanel != null) {
            rightInfoCardLayout.show(rightInfoPanel, "MAIN");
        }
    }

    private void refreshSharedArchiveContent() {
        if (archiveContentPanel == null) return;
        archiveContentPanel.removeAll();

        List<FileEntry> allEntries = sharedFilesMap.getOrDefault(activeConversation, List.of());
        List<FileEntry> imageEntries = new ArrayList<>();
        List<FileEntry> docEntries   = new ArrayList<>();
        for (FileEntry fe : allEntries) {
            if (ChatFile.isImageFile(fe.name())) imageEntries.add(fe);
            else docEntries.add(fe);
        }

        if ("MEDIA".equals(activeArchiveTab)) {
            if (imageEntries.isEmpty()) {
                JLabel emptyLbl = new JLabel("Chưa có ảnh/video nào", SwingConstants.CENTER);
                emptyLbl.setFont(ChatColor.FONT_SMALL);
                emptyLbl.setForeground(ChatColor.TEXT_SUB);
                emptyLbl.setBorder(new EmptyBorder(28, 8, 28, 8));
                emptyLbl.setAlignmentX(Component.CENTER_ALIGNMENT);
                archiveContentPanel.add(emptyLbl);
            } else {
                int cols = 3;
                int total = imageEntries.size();
                int rows = (total + cols - 1) / cols;
                JPanel grid = new JPanel(new GridLayout(rows, cols, 6, 6)) {
                    @Override public Dimension getMaximumSize() {
                        Dimension pref = getPreferredSize();
                        return new Dimension(Integer.MAX_VALUE, pref != null ? pref.height : Integer.MAX_VALUE);
                    }
                };
                grid.setOpaque(false);
                grid.setAlignmentX(Component.CENTER_ALIGNMENT);
                for (int i = total - 1; i >= 0; i--) {
                    grid.add(buildMediaThumb(imageEntries.get(i), 82));
                }
                for (int i = total; i < rows * cols; i++) {
                    JPanel spacer = new JPanel();
                    spacer.setOpaque(false);
                    spacer.setPreferredSize(new Dimension(82, 82));
                    grid.add(spacer);
                }
                archiveContentPanel.add(grid);
            }
        } else {
            String q = archiveSearchField != null && archiveSearchField.getText() != null
                    ? archiveSearchField.getText().trim().toLowerCase() : "";
            int shown = 0;
            for (int i = docEntries.size() - 1; i >= 0; i--) {
                FileEntry fe = docEntries.get(i);
                if (!q.isEmpty() && !fe.name().toLowerCase().contains(q)) continue;
                archiveContentPanel.add(buildSharedFileRow(fe));
                shown++;
            }
            if (shown == 0) {
                JLabel emptyLbl = new JLabel(
                        docEntries.isEmpty() ? "Chưa có tệp đính kèm" : "Không tìm thấy tệp phù hợp",
                        SwingConstants.CENTER);
                emptyLbl.setFont(ChatColor.FONT_SMALL);
                emptyLbl.setForeground(ChatColor.TEXT_SUB);
                emptyLbl.setBorder(new EmptyBorder(28, 8, 28, 8));
                emptyLbl.setAlignmentX(Component.CENTER_ALIGNMENT);
                archiveContentPanel.add(emptyLbl);
            }
        }

        archiveContentPanel.revalidate();
        archiveContentPanel.repaint();
        SwingUtilities.invokeLater(() -> {
            if (archiveScroll != null) archiveScroll.getVerticalScrollBar().setValue(0);
        });
    }

    private JPanel buildCircleActionItem(FluentIcons.Type iconType, String htmlText, Runnable onClick) {
        JPanel item = new JPanel();
        item.setLayout(new BoxLayout(item, BoxLayout.Y_AXIS));
        item.setOpaque(false);
        item.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        final boolean[] hovered = {false};
        Icon normalIcon = FluentIcons.of(iconType, 18, FluentIcons.ICON_DEFAULT, false);
        Icon hoverIcon  = FluentIcons.of(iconType, 18, FluentIcons.ICON_ACTIVE, true);
        Icon activeIcon = FluentIcons.filled(iconType, 18, FluentIcons.ICON_ACTIVE, false);

        JLabel circle = new JLabel(normalIcon, SwingConstants.CENTER) {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                boolean active = Boolean.TRUE.equals(item.getClientProperty("actionActive"));
                if (active) {
                    g2.setColor(ChatColor.SIDEBAR_SEL);
                } else if (hovered[0]) {
                    g2.setColor(ChatColor.BG_BUTTON_SOFT_HOVER);
                } else {
                    g2.setColor(ChatColor.BG_BUTTON_SOFT);
                }
                g2.fillOval(0, 0, 34, 34);
                g2.dispose();
                super.paintComponent(g);
            }
        };
        circle.setPreferredSize(new Dimension(34, 34));
        circle.setMinimumSize(new Dimension(34, 34));
        circle.setMaximumSize(new Dimension(34, 34));
        circle.setAlignmentX(Component.CENTER_ALIGNMENT);

        JLabel txt = new JLabel(htmlText, SwingConstants.CENTER);
        txt.setFont(ChatFonts.regular(12));
        txt.setForeground(ChatColor.TEXT_SUB);
        txt.setAlignmentX(Component.CENTER_ALIGNMENT);
        item.putClientProperty("labelRef", txt);
        item.putClientProperty("circleRef", circle);
        item.putClientProperty("normalIcon", normalIcon);
        item.putClientProperty("activeIcon", activeIcon);

        MouseAdapter hoverAdapter = new MouseAdapter() {
            @Override public void mouseEntered(MouseEvent e) {
                hovered[0] = true;
                circle.setIcon(hoverIcon);
                txt.setForeground(FluentIcons.ICON_ACTIVE);
                circle.repaint();
            }
            @Override public void mouseExited(MouseEvent e) {
                hovered[0] = false;
                boolean active = Boolean.TRUE.equals(item.getClientProperty("actionActive"));
                circle.setIcon(active ? activeIcon : normalIcon);
                txt.setForeground(active ? FluentIcons.ICON_ACTIVE : ChatColor.TEXT_SUB);
                circle.repaint();
            }
            @Override public void mouseClicked(MouseEvent e) {
                if (SwingUtilities.isLeftMouseButton(e) && onClick != null) {
                    onClick.run();
                }
            }
        };
        item.addMouseListener(hoverAdapter);
        circle.addMouseListener(hoverAdapter);
        txt.addMouseListener(hoverAdapter);

        item.add(circle);
        item.add(verticalStrut(4));
        item.add(txt);
        return item;
    }

    private void refreshRightInfoSharedContent() {
        if (infoFileListPanel == null || infoMediaGridPanel == null) return;
        infoFileListPanel.removeAll();
        infoMediaGridPanel.removeAll();

        List<FileEntry> allEntries = sharedFilesMap.getOrDefault(activeConversation, List.of());
        List<FileEntry> imageEntries = new ArrayList<>();
        List<FileEntry> docEntries   = new ArrayList<>();

        for (FileEntry fe : allEntries) {
            if (ChatFile.isImageFile(fe.name())) imageEntries.add(fe);
            else docEntries.add(fe);
        }

        if (imageEntries.isEmpty()) {
            infoMediaGridPanel.setLayout(new BorderLayout());
            JLabel emptyMediaLbl = new JLabel("Chưa có ảnh/video", SwingConstants.LEFT);
            emptyMediaLbl.setFont(ChatColor.FONT_SMALL);
            emptyMediaLbl.setForeground(ChatColor.TEXT_SUB);
            infoMediaGridPanel.add(emptyMediaLbl, BorderLayout.CENTER);
            if (viewAllMediaBtn != null) viewAllMediaBtn.setVisible(false);
        } else {
            int displayCount = Math.min(8, imageEntries.size());
            int cols = 4;
            int rows = (displayCount + cols - 1) / cols;
            infoMediaGridPanel.setLayout(new GridLayout(rows, cols, 6, 6));
            if (viewAllMediaBtn != null) viewAllMediaBtn.setVisible(true);

            for (int i = 0; i < displayCount; i++) {
                FileEntry imgFe = imageEntries.get(imageEntries.size() - 1 - i);
                infoMediaGridPanel.add(buildMediaThumb(imgFe, 58));
            }

            int totalSlots = rows * cols;
            for (int i = displayCount; i < totalSlots; i++) {
                JPanel spacer = new JPanel();
                spacer.setOpaque(false);
                spacer.setPreferredSize(new Dimension(58, 58));
                spacer.setMinimumSize(new Dimension(0, 58));
                infoMediaGridPanel.add(spacer);
            }
        }

        if (docEntries.isEmpty()) {
            JLabel emptyLbl = new JLabel("Chưa có tệp đính kèm", SwingConstants.LEFT);
            emptyLbl.setFont(ChatColor.FONT_SMALL);
            emptyLbl.setForeground(ChatColor.TEXT_SUB);
            emptyLbl.setAlignmentX(Component.CENTER_ALIGNMENT);
            emptyLbl.setMinimumSize(new Dimension(0, emptyLbl.getPreferredSize().height));
            emptyLbl.setMaximumSize(new Dimension(Integer.MAX_VALUE, emptyLbl.getPreferredSize().height));
            infoFileListPanel.add(emptyLbl);
            if (viewAllFilesBtn != null) viewAllFilesBtn.setVisible(false);
        } else {
            if (viewAllFilesBtn != null) viewAllFilesBtn.setVisible(true);
            for (int i = docEntries.size() - 1; i >= Math.max(0, docEntries.size() - 3); i--) {
                infoFileListPanel.add(buildSharedFileRow(docEntries.get(i)));
            }
        }
        infoFileListPanel.revalidate();
        infoFileListPanel.repaint();
        infoMediaGridPanel.revalidate();
        infoMediaGridPanel.repaint();
        if (rightInfoBody != null) {
            rightInfoBody.revalidate();
            rightInfoBody.repaint();
        }
        if (archiveViewOpen) {
            refreshSharedArchiveContent();
        }
    }

    private JPanel buildMediaThumb(FileEntry imgFe, int thumbSize) {
        BufferedImage loadedBi = null;
        if (imgFe.file() != null && imgFe.file().exists()) {
            try {
                loadedBi = ImageIO.read(imgFe.file());
            } catch (Exception ignored) {}
        }
        final BufferedImage bi = loadedBi;
        JPanel thumb = new JPanel(new BorderLayout()) {
            @Override protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                if (bi != null) {
                    int w = getWidth();
                    int h = getHeight();
                    if (w > 0 && h > 0) {
                        double scale = Math.max((double) w / bi.getWidth(), (double) h / bi.getHeight());
                        int sw = (int) Math.ceil(bi.getWidth() * scale);
                        int sh = (int) Math.ceil(bi.getHeight() * scale);
                        int sx = (w - sw) / 2;
                        int sy = (h - sh) / 2;
                        Graphics2D g2 = (Graphics2D) g.create();
                        g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                        g2.drawImage(bi, sx, sy, sw, sh, null);
                        g2.dispose();
                    }
                }
            }
        };
        thumb.setPreferredSize(new Dimension(thumbSize, thumbSize));
        thumb.setMinimumSize(new Dimension(0, thumbSize));
        thumb.setBackground(ChatColor.BG_SEARCH_BAR);
        thumb.setBorder(new LineBorder(ChatColor.DIVIDER, 1, true));
        if (bi != null) {
            thumb.setToolTipText(imgFe.name());
            thumb.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            thumb.addMouseListener(new MouseAdapter() {
                @Override public void mouseClicked(MouseEvent e) {
                    ChatFile.openImageViewer(imgFe.name(), imgFe.file(), bi);
                }
            });
        }
        return thumb;
    }

    private JPanel buildSharedFileRow(FileEntry fe) {
        final boolean existsOnDisk = fe.file() != null && fe.file().exists();
        final boolean[] hovered = {false};

        JPanel row = new JPanel(new BorderLayout(10, 0)) {
            @Override protected void paintComponent(Graphics g) {
                if (existsOnDisk && hovered[0]) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.setColor(ChatColor.ROW_HOVER_BG);
                    g2.fillRoundRect(0, 1, getWidth(), getHeight() - 2, 8, 8);
                    g2.dispose();
                }
                super.paintComponent(g);
            }
        };
        row.setOpaque(false);
        row.setBorder(new EmptyBorder(6, 0, 6, 0));
        row.setAlignmentX(Component.CENTER_ALIGNMENT);
        row.setMinimumSize(new Dimension(0, 50));
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 52));

        JComponent badge = ChatFile.buildFileTypeBadge(fe.name());
        badge.setPreferredSize(new Dimension(34, 38));

        JPanel meta = new JPanel(new BorderLayout(0, 2));
        meta.setOpaque(false);
        meta.setMinimumSize(new Dimension(0, 38));
        meta.setPreferredSize(new Dimension(0, 38));
        JLabel fn = new JLabel(fe.name());
        fn.setFont(ChatFonts.semibold(12));
        fn.setForeground(ChatColor.TEXT_MAIN);
        fn.setToolTipText(fe.name());
        fn.setMinimumSize(new Dimension(0, 18));

        JPanel sub = new JPanel(new BorderLayout());
        sub.setOpaque(false);
        sub.setMinimumSize(new Dimension(0, 16));
        JLabel sz = new JLabel(ChatFile.formatSize(fe.size()));
        sz.setFont(ChatFonts.regular(11));
        sz.setForeground(ChatColor.TEXT_SUB);
        JLabel dt = new JLabel((fe.time() == null || fe.time().isBlank()) ? "Hôm nay" : fe.time());
        dt.setFont(ChatFonts.regular(11));
        dt.setForeground(ChatColor.TEXT_SUB);
        sub.add(sz, BorderLayout.WEST);
        sub.add(dt, BorderLayout.EAST);

        meta.add(fn,  BorderLayout.NORTH);
        meta.add(sub, BorderLayout.SOUTH);

        row.add(badge, BorderLayout.WEST);
        row.add(meta,  BorderLayout.CENTER);

        if (existsOnDisk) {
            MouseAdapter fileRowListener = new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) {
                    hovered[0] = true;
                    row.repaint();
                }
                @Override public void mouseExited(MouseEvent e) {
                    Point p = SwingUtilities.convertPoint(e.getComponent(), e.getPoint(), row);
                    if (!row.contains(p)) {
                        hovered[0] = false;
                        row.repaint();
                    }
                }
                @Override public void mouseClicked(MouseEvent e) {
                    if (SwingUtilities.isLeftMouseButton(e)) {
                        ChatFile.openWithDesktop(fe.file());
                    }
                }
            };
            Cursor handCursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR);
            for (JComponent target : new JComponent[]{row, badge, meta, fn, sub, sz, dt}) {
                target.setCursor(handCursor);
                target.addMouseListener(fileRowListener);
            }
        }
        return row;
    }

    private void switchConversation(String convId, String label) {
        activeConversation = convId;
        activeLabel        = label;
        boolean isMainGroup = GROUP_ID.equals(convId);
        boolean isRoom      = isRoomId(convId);
        boolean isGroup     = isMainGroup || isRoom;

        String statusStr;
        if (isRoom) {
            RoomInfo r = customRooms.get(convId);
            int cnt = (r != null && r.members() != null) ? r.members().size() : 1;
            statusStr = cnt + " thành viên";
        } else {
            statusStr = isMainGroup ? "Nhóm chat chung" : "Vừa truy cập";
        }

        chatTitleLbl.setText(label);
        chatStatusLbl.setForeground(ChatColor.TEXT_SUB);
        chatStatusLbl.setText(statusStr);
        headerAvatar.updateIdentity(label, isGroup, isGroup ? null : convId);

        if (infoAvatar != null && infoNameLbl != null) {
            infoAvatar.updateIdentity(label, isGroup, isGroup ? null : convId);
            infoNameLbl.setText(label);
            if (commonGroupRow != null) {
                commonGroupRow.setText(isRoom ? statusStr : "1 nhóm chung");
            }
            if (dangerSec != null) {
                dangerSec.setVisible(isGroup);
            }
            closeSharedArchive();
            updateRightPanelActionStates();
            refreshRightInfoSharedContent();
        }

        clearReply();
        clearAllSearchHighlights();
        if (chatSearchBar != null && chatSearchBar.isVisible()) {
            runInChatSearch();
        }

        MessageFeedPanel feed = conversationFeeds.computeIfAbsent(convId, k -> new MessageFeedPanel());
        chatScroll.setViewportView(feed);
        scrollToBottom(convId);
        inputField.repaint();
        inputField.requestFocusInWindow();

        if (isRoom && feed.getComponentCount() == 0) {
            client.requestRoomHistory(convId);
        } else if (!isMainGroup && !isRoom && feed.getComponentCount() == 0) {
            client.requestPrivateHistory(convId);
        }
        client.markConversationSeen(convId);
    }

    private void sendMessage() {
        String text = inputField.getRawTextWithEmojis().trim();
        if (text.isEmpty()) return;

        String now = java.time.LocalTime.now()
                .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"));
        if (replyingToId > 0) {
            long rId = replyingToId;
            String rSender = replyingToSender;
            String rPreview = replyingToPreview;
            appendMessage(activeConversation, selfDisplayName, text, true, now, -1L, "",
                    false, rId, rSender, rPreview, "sent");
            client.sendReplyMessage(activeConversation, rId, rSender, rPreview, text);
            clearReply();
        } else {
            sendTextToConversation(activeConversation, text, now);
        }
        inputField.setRawTextWithEmojis("");
    }

    private void sendTextToConversation(String convId, String text, String timeLabel) {
        appendMessage(convId, selfDisplayName, text, true, timeLabel, -1L, "",
                false, -1L, null, null, "sent");
        if (GROUP_ID.equals(convId)) {
            client.sendMessage(text);
        } else if (isRoomId(convId)) {
            client.sendRoomMessage(convId, text);
        } else {
            client.sendPrivateMessage(convId, text);
        }
    }

    private void openForwardDialog(String textContent, File fileToForward, String fileName) {
        boolean isFile = fileName != null && !fileName.isBlank();
        if (isFile && (fileToForward == null || !fileToForward.exists())) {
            JOptionPane.showMessageDialog(this,
                    "Tệp này chưa được tải hoặc không còn tồn tại trên máy để chuyển tiếp.",
                    "Không thể chuyển tiếp", JOptionPane.WARNING_MESSAGE);
            return;
        }
        List<ForwardMessageDialog.TargetConversation> candidates = new ArrayList<>();
        Set<String> seenIds = new LinkedHashSet<>();
        candidates.add(new ForwardMessageDialog.TargetConversation(GROUP_ID, GROUP_LABEL, true));
        seenIds.add(GROUP_ID);

        for (RoomInfo room : customRooms.values()) {
            if (seenIds.add(room.roomKey())) {
                candidates.add(new ForwardMessageDialog.TargetConversation(room.roomKey(), room.name(), true));
            }
        }
        List<String[]> userSource = !allRegisteredUsers.isEmpty() ? allRegisteredUsers : cachedUsers;
        for (String[] u : userSource) {
            if (u.length >= 2 && !u[1].equals(selfUsername) && seenIds.add(u[1])) {
                candidates.add(new ForwardMessageDialog.TargetConversation(u[1], u[0], false));
            }
        }
        for (String[] u : cachedUsers) {
            if (u.length >= 2 && !u[1].equals(selfUsername) && seenIds.add(u[1])) {
                candidates.add(new ForwardMessageDialog.TargetConversation(u[1], u[0], false));
            }
        }

        String previewTitle = isFile ? "Chuyển tiếp tệp tin" : "Chuyển tiếp tin nhắn";
        String previewBody = isFile ? ChatBubble.formatFilePreviewLabel(fileName)
                : ChatBubble.formatPreviewContent(textContent);

        List<ForwardMessageDialog.TargetConversation> selected =
                ForwardMessageDialog.showAndGet(this, previewTitle, previewBody, candidates);
        if (selected == null || selected.isEmpty()) return;

        String now = java.time.LocalTime.now()
                .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"));
        for (ForwardMessageDialog.TargetConversation target : selected) {
            if (isFile) {
                String to = GROUP_ID.equals(target.convId()) ? "ALL" : target.convId();
                client.sendFile(fileToForward, to);
            } else if (textContent != null && !textContent.isEmpty()) {
                sendTextToConversation(target.convId(), textContent, now);
            }
        }
    }

    private void sendImageOnly() {
        JFileChooser fc = new JFileChooser(FileSystemView.getFileSystemView().getHomeDirectory());
        fc.setDialogTitle("Chọn hình ảnh để gửi");
        fc.setFileFilter(new FileNameExtensionFilter("Hình ảnh (PNG, JPG, JPEG, GIF, WEBP)", "png", "jpg", "jpeg", "gif", "webp", "bmp"));
        if (fc.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;
        String to = GROUP_ID.equals(activeConversation) ? "ALL" : activeConversation;
        client.sendFile(fc.getSelectedFile(), to);
    }

    private void sendFile() {
        JFileChooser fc = new JFileChooser(FileSystemView.getFileSystemView().getHomeDirectory());
        fc.setDialogTitle("Chọn tệp đính kèm để gửi");
        if (fc.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;
        String to = GROUP_ID.equals(activeConversation) ? "ALL" : activeConversation;
        client.sendFile(fc.getSelectedFile(), to);
    }

    public void updateUserList(List<String[]> users) {
        this.cachedUsers = new ArrayList<>(users);
        for (String[] u : users) {
            if (u.length >= 2) displayToUsername.put(u[0], u[1]);
        }
        refreshConversationListModel();
    }

    public void updateAllUsers(List<String[]> users) {
        this.allRegisteredUsers = new ArrayList<>(users);
        for (String[] u : users) {
            if (u.length >= 2) displayToUsername.put(u[0], u[1]);
        }
    }

    public void updateRoomsList(List<String[]> rooms) {
        for (String[] r : rooms) {
            if (r.length >= 3) {
                List<String> members = new ArrayList<>();
                for (String m : r[2].split(",")) {
                    if (!m.trim().isEmpty()) members.add(m.trim());
                }
                addOrUpdateRoomInternal(r[0], r[1], members);
            }
        }
        refreshConversationListModel();
    }

    public void addOrUpdateRoom(String roomKey, String name, List<String> members) {
        addOrUpdateRoomInternal(roomKey, name, members);
        refreshConversationListModel();
        if (roomKey.equals(activeConversation)) {
            chatStatusLbl.setText(members.size() + " thành viên");
            if (commonGroupRow != null) commonGroupRow.setText(members.size() + " thành viên");
        }
    }

    private void addOrUpdateRoomInternal(String roomKey, String name, List<String> members) {
        customRooms.put(roomKey, new RoomInfo(roomKey, name, new ArrayList<>(members)));
        conversationFeeds.computeIfAbsent(roomKey, k -> new MessageFeedPanel());
        lastMsgPreview.putIfAbsent(roomKey, members.size() + " thành viên");
        lastMsgTime.putIfAbsent(roomKey, "Mới tạo");
    }

    public void onRoomLeft(String roomKey) {
        if (roomKey == null || roomKey.isBlank()) return;
        customRooms.remove(roomKey);
        conversationFeeds.remove(roomKey);
        sharedFilesMap.remove(roomKey);
        unreadCounts.remove(roomKey);
        lastMsgPreview.remove(roomKey);
        lastMsgTime.remove(roomKey);
        lastSenderPerConv.remove(roomKey);
        lastMessageCompPerConv.remove(roomKey);
        pinnedConvs.remove(roomKey);
        mutedConvs.remove(roomKey);

        if (roomKey.equals(activeConversation)) {
            switchConversation(GROUP_ID, GROUP_LABEL);
        }
        refreshConversationListModel();
    }

    public void onRoomMemberLeft(String roomKey, String leftUser, String leftDN, List<String> remainingMembers) {
        if (roomKey == null || roomKey.isBlank()) return;
        RoomInfo existing = customRooms.get(roomKey);
        if (existing != null) {
            customRooms.put(roomKey, new RoomInfo(roomKey, existing.name(), new ArrayList<>(remainingMembers)));
        }
        String label = (leftDN != null && !leftDN.isBlank()) ? leftDN : leftUser;
        appendSystem(roomKey, label + " đã rời khỏi nhóm.");
        if (roomKey.equals(activeConversation)) {
            String cntStr = remainingMembers.size() + " thành viên";
            chatStatusLbl.setText(cntStr);
            if (commonGroupRow != null) commonGroupRow.setText(cntStr);
        }
    }

    public void onRoomMembersAdded(String roomKey, String adderDN, String addedDisplayNames, List<String> allMembers) {
        if (roomKey == null || roomKey.isBlank()) return;
        RoomInfo existing = customRooms.get(roomKey);
        if (existing != null) {
            customRooms.put(roomKey, new RoomInfo(roomKey, existing.name(), new ArrayList<>(allMembers)));
        }
        String cntStr = allMembers.size() + " thành viên";
        if (lastMsgPreview.getOrDefault(roomKey, "").endsWith(" thành viên")) {
            lastMsgPreview.put(roomKey, cntStr);
            if (convList != null) convList.repaint();
        }
        MessageFeedPanel existingFeed = conversationFeeds.get(roomKey);
        if (roomKey.equals(activeConversation) || (existingFeed != null && existingFeed.getComponentCount() > 0)) {
            String addedText = (addedDisplayNames == null || addedDisplayNames.isBlank()) ? "thành viên mới" : addedDisplayNames;
            appendSystem(roomKey, adderDN + " đã thêm " + addedText + " vào nhóm.");
        }
        if (roomKey.equals(activeConversation)) {
            chatStatusLbl.setText(cntStr);
            if (commonGroupRow != null) commonGroupRow.setText(cntStr);
        }
    }

    private void openSettingsDialog() {
        SettingsDialog dlg = new SettingsDialog(
                this,
                client,
                selfUsername,
                selfDisplayName,
                serverHost,
                () -> CUSTOM_AVATARS.get(selfUsername),
                this::chooseAndUploadAvatar,
                client::logout,
                dark -> {
                    ChatClient.applyTheme(dark);
                    applyThemeAndSettings();
                },
                this::applyThemeAndSettings
        );
        dlg.setVisible(true);
    }

    public void applyThemeAndSettings() {
        emojiPickerPopup = null;
        for (Runnable r : themeRefreshers) {
            r.run();
        }
        for (MessageFeedPanel feed : conversationFeeds.values()) {
            feed.setBackground(ChatColor.BG_PAGE);
            for (Component c : feed.getComponents()) {
                if (c instanceof JComponent jc) {
                    Object mc = jc.getClientProperty("messageComp");
                    if (mc instanceof ChatBubble cb) {
                        cb.refreshThemeAndSettings();
                        relayoutComponentRow(cb);
                    } else if (mc instanceof ChatFile cf) {
                        cf.refreshThemeAndSettings();
                        relayoutComponentRow(cf);
                    }
                }
            }
            feed.revalidate();
            feed.repaint();
        }
        refreshRightInfoSharedContent();
        if (convList != null) convList.repaint();
        SwingUtilities.updateComponentTreeUI(this);
        revalidate();
        repaint();
    }

    public void updateSelfDisplayName(String newName) {
        if (newName == null || newName.isBlank()) return;
        this.selfDisplayName = newName.trim();
        setTitle("Zalo - " + this.selfDisplayName);
        if (selfAvatarLabel != null) {
            selfAvatarLabel.updateIdentity(this.selfDisplayName, false, selfUsername);
        }
    }

    public void updateUserAvatar(String username, BufferedImage img) {
        if (username == null || username.isBlank() || img == null) return;
        CUSTOM_AVATARS.put(username, img);
        if (username.equals(selfUsername) && selfAvatarLabel != null) {
            selfAvatarLabel.repaint();
        }
        if (username.equals(activeConversation)) {
            if (headerAvatar != null) headerAvatar.repaint();
            if (infoAvatar != null) infoAvatar.repaint();
        }
        if (convList != null) convList.repaint();
        if (chatScroll != null) chatScroll.repaint();
    }

    public void clearUserAvatar(String username) {
        if (username == null || username.isBlank()) return;
        CUSTOM_AVATARS.remove(username);
        if (username.equals(selfUsername) && selfAvatarLabel != null) {
            selfAvatarLabel.repaint();
        }
        if (username.equals(activeConversation)) {
            if (headerAvatar != null) headerAvatar.repaint();
            if (infoAvatar != null) infoAvatar.repaint();
        }
        if (convList != null) convList.repaint();
        if (chatScroll != null) chatScroll.repaint();
    }

    public void applyConvPrefs(List<String[]> prefs) {
        pinnedConvs.clear();
        mutedConvs.clear();
        for (String[] p : prefs) {
            if (p.length < 3) continue;
            String cid = p[0];
            if ("1".equals(p[1])) pinnedConvs.add(cid);
            if ("1".equals(p[2])) mutedConvs.add(cid);
        }
        refreshConversationListModel();
        updateRightPanelActionStates();
    }

    private void togglePinConversation(String convId) {
        if (convId == null || convId.isBlank()) return;
        if (!pinnedConvs.remove(convId)) {
            pinnedConvs.add(convId);
        }
        client.updateConversationPref(convId, pinnedConvs.contains(convId), mutedConvs.contains(convId));
        refreshConversationListModel();
        updateRightPanelActionStates();
    }

    private void toggleMuteConversation(String convId) {
        if (convId == null || convId.isBlank()) return;
        if (!mutedConvs.remove(convId)) {
            mutedConvs.add(convId);
        }
        client.updateConversationPref(convId, pinnedConvs.contains(convId), mutedConvs.contains(convId));
        if (convList != null) convList.repaint();
        updateRightPanelActionStates();
    }

    private void updateRightPanelActionStates() {
        applyCircleActionState(muteActionItem, muteActionTxt, mutedConvs.contains(activeConversation),
                "<html><center>Bật thông<br>báo</center></html>",
                "<html><center>Tắt thông<br>báo</center></html>");
        applyCircleActionState(pinActionItem, pinActionTxt, pinnedConvs.contains(activeConversation),
                "<html><center>Bỏ ghim<br>hội thoại</center></html>",
                "<html><center>Ghim hội<br>thoại</center></html>");
        if (groupOrAddActionItem != null && groupOrAddActionTxt != null) {
            boolean isGroup = GROUP_ID.equals(activeConversation) || isRoomId(activeConversation);
            groupOrAddActionTxt.setText(isGroup
                    ? "<html><center>Thêm<br>thành viên</center></html>"
                    : "<html><center>Tạo nhóm<br>trò chuyện</center></html>");
            groupOrAddActionTxt.setForeground(ChatColor.TEXT_SUB);
            groupOrAddActionItem.revalidate();
            groupOrAddActionItem.repaint();
        }
    }

    private static void applyCircleActionState(JPanel item, JLabel txt, boolean active,
                                               String activeText, String inactiveText) {
        if (item == null || txt == null) return;
        item.putClientProperty("actionActive", active);
        txt.setText(active ? activeText : inactiveText);
        txt.setForeground(active ? FluentIcons.ICON_ACTIVE : ChatColor.TEXT_SUB);
        JLabel circle = (JLabel) item.getClientProperty("circleRef");
        Icon activeIcon = (Icon) item.getClientProperty("activeIcon");
        Icon normalIcon = (Icon) item.getClientProperty("normalIcon");
        if (circle != null && activeIcon != null && normalIcon != null) {
            circle.setIcon(active ? activeIcon : normalIcon);
        }
        item.repaint();
    }

    private void handleGroupOrAddMemberAction() {
        if (!GROUP_ID.equals(activeConversation) && !isRoomId(activeConversation)) {
            openCreateGroupDialog();
            return;
        }
        if (GROUP_ID.equals(activeConversation)) {
            JOptionPane.showMessageDialog(this,
                    "\"Nhóm chat\" là nhóm chung mặc định đã bao gồm tất cả người dùng.\n"
                            + "Bạn có thể sử dụng chức năng Thêm thành viên trong các nhóm trò chuyện tự tạo.",
                    "Nhóm chung mặc định", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        openAddMembersDialog(activeConversation);
    }

    private void openAddMembersDialog(String roomKey) {
        RoomInfo room = customRooms.get(roomKey);
        if (room == null) return;

        Set<String> existingMembers = new HashSet<>(room.members());
        existingMembers.add(selfUsername);

        Set<String> seen = new LinkedHashSet<>();
        List<String[]> candidates = new ArrayList<>();
        for (String[] u : allRegisteredUsers) {
            if (u != null && u.length >= 2 && !existingMembers.contains(u[1]) && seen.add(u[1])) {
                candidates.add(u);
            }
        }
        for (String[] u : cachedUsers) {
            if (u != null && u.length >= 2 && !existingMembers.contains(u[1]) && seen.add(u[1])) {
                candidates.add(u);
            }
        }
        if (candidates.isEmpty()) {
            client.requestAllUsers();
            JOptionPane.showMessageDialog(this,
                    "Tất cả người dùng hiện đã có trong nhóm này.",
                    "Thông báo", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        List<String> selected = AddGroupMembersDialog.showAndGet(this, room.name(), candidates);
        if (selected != null && !selected.isEmpty()) {
            client.addRoomMembers(roomKey, selected);
        }
    }

    private void openCreateGroupDialog() {
        List<String[]> source = !allRegisteredUsers.isEmpty() ? allRegisteredUsers : cachedUsers;
        List<String[]> candidates = new ArrayList<>();
        for (String[] u : source) {
            if (u.length >= 2 && !u[1].equals(selfUsername)) {
                candidates.add(u);
            }
        }
        if (candidates.isEmpty()) {
            client.requestAllUsers();
            JOptionPane.showMessageDialog(this,
                    "Chưa có người dùng khác để tạo nhóm.",
                    "Thông báo", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        String preselected = (!GROUP_ID.equals(activeConversation) && !isRoomId(activeConversation))
                ? activeConversation : null;
        CreateGroupDialog.Result res = CreateGroupDialog.showAndGet(this, candidates, preselected);
        if (res != null) {
            client.createRoom(res.groupName(), res.selectedUsernames());
        }
    }

    private void chooseAndUploadAvatar() {
        JFileChooser fc = new JFileChooser(FileSystemView.getFileSystemView().getHomeDirectory());
        fc.setDialogTitle("Chọn ảnh đại diện mới");
        fc.setFileFilter(new FileNameExtensionFilter("Hình ảnh (PNG, JPG, JPEG, GIF, WEBP)", "png", "jpg", "jpeg", "gif", "webp", "bmp"));
        if (fc.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;
        File selected = fc.getSelectedFile();
        try {
            BufferedImage src = ImageIO.read(selected);
            if (src == null) {
                JOptionPane.showMessageDialog(this, "Không đọc được tệp hình ảnh.", "Lỗi", JOptionPane.ERROR_MESSAGE);
                return;
            }
            int side = Math.min(src.getWidth(), src.getHeight());
            int sx = (src.getWidth() - side) / 2;
            int sy = (src.getHeight() - side) / 2;
            BufferedImage square = src.getSubimage(sx, sy, side, side);

            BufferedImage scaled = new BufferedImage(128, 128, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g2 = scaled.createGraphics();
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g2.drawImage(square, 0, 0, 128, 128, null);
            g2.dispose();

            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            ImageIO.write(scaled, "png", baos);
            String b64 = Base64.getEncoder().encodeToString(baos.toByteArray());
            updateUserAvatar(selfUsername, scaled);
            client.updateAvatar(b64);
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Không thể cập nhật ảnh đại diện:\n" + ex.getMessage(),
                    "Lỗi", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void refreshConversationListModel() {
        if (convListModel == null) return;
        ConvItem selected = convList != null ? convList.getSelectedValue() : null;
        String targetId = (activeConversation != null && !activeConversation.isEmpty())
                ? activeConversation : (selected != null ? selected.id : null);

        refreshingConvList = true;
        try {
            convListModel.clear();

            List<ConvItem> allItems = new ArrayList<>();
            if (matchesSearchAndFilter(GROUP_ID, GROUP_LABEL)) {
                allItems.add(new ConvItem(GROUP_ID, GROUP_LABEL, true));
            }
            for (RoomInfo room : customRooms.values()) {
                if (matchesSearchAndFilter(room.roomKey(), room.name())) {
                    allItems.add(new ConvItem(room.roomKey(), room.name(), true));
                }
            }
            for (String[] u : cachedUsers) {
                if (u[1].equals(selfUsername)) continue;
                if (matchesSearchAndFilter(u[1], u[0])) {
                    allItems.add(new ConvItem(u[1], u[0], false));
                }
            }

            // Đặt các hội thoại đã ghim lên đầu danh sách, giữ thứ tự tương đối còn lại
            for (ConvItem item : allItems) {
                if (pinnedConvs.contains(item.id)) convListModel.addElement(item);
            }
            for (ConvItem item : allItems) {
                if (!pinnedConvs.contains(item.id)) convListModel.addElement(item);
            }

            if (targetId != null && convList != null && convListModel.size() > 0) {
                for (int i = 0; i < convListModel.size(); i++) {
                    if (convListModel.get(i).id.equals(targetId)) {
                        convList.setSelectedIndex(i);
                        break;
                    }
                }
            }
        } finally {
            refreshingConvList = false;
        }
    }

    private boolean matchesSearchAndFilter(String id, String label) {
        if (filterUnreadOnly && unreadCounts.getOrDefault(id, 0) <= 0) return false;
        if (!searchQuery.isEmpty() && !label.toLowerCase().contains(searchQuery)) return false;
        return true;
    }

    public void updateConversationPreview(String convId, String senderLabel, String rawContent,
                                          boolean isSelf, String timeLabel) {
        String cleanBody = ChatBubble.formatPreviewContent(rawContent);
        String prefix = isSelf ? "Bạn: " : (senderLabel + ": ");
        lastMsgPreview.put(convId, prefix + cleanBody);
        lastMsgTime.put(convId, (timeLabel == null || timeLabel.isEmpty()) ? "Vừa xong" : timeLabel);
        if (convList != null) convList.repaint();
    }

    public void appendMessage(String convId, String from, String text, boolean isSelf) {
        String now = java.time.LocalTime.now()
                .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"));
        appendMessage(convId, from, text, isSelf, now, -1L, "");
    }

    public void appendMessage(String convId, String from, String text, boolean isSelf, String sentAt) {
        appendMessage(convId, from, text, isSelf, sentAt, -1L, "");
    }

    public void appendMessage(String convId, String from, String text, boolean isSelf,
                              String sentAt, long messageId, String reactions) {
        appendMessage(convId, from, text, isSelf, sentAt, messageId, reactions,
                false, -1L, null, null, "delivered");
    }

    public void appendMessage(String convId, String from, String text, boolean isSelf,
                              String sentAt, long messageId, String reactions,
                              boolean recalled, long replyToId, String replySender,
                              String replyPreview, String deliveryStatus) {
        String timeLabel = "", dateLabel = "";
        if (sentAt != null && sentAt.contains(" ")) {
            String[] p = sentAt.split(" ", 2);
            timeLabel = p[0].replace(".", ":");
            dateLabel = p[1];
        } else if (sentAt != null) {
            timeLabel = sentAt;
        }

        if (!dateLabel.isEmpty()) {
            String last = lastDatePerConv.get(convId);
            if (!dateLabel.equals(last)) {
                lastDatePerConv.put(convId, dateLabel);
                appendDateDivider(convId, formatDateDivider(dateLabel));
            }
        }

        String previewText = (recalled || "[RECALLED]".equals(text)) ? "Tin nhắn đã được thu hồi" : text;
        updateConversationPreview(convId, from, previewText, isSelf, timeLabel);

        final ChatBubble[] ref = new ChatBubble[1];
        String senderLabel = isSelf ? selfDisplayName : from;
        String safeReplyPrev = ChatBubble.formatPreviewContent(text);
        ChatBubble bubble = new ChatBubble(
                text,
                isSelf,
                timeLabel,
                messageId,
                selfUsername,
                client::sendReaction,
                reactions,
                recalled,
                replyToId,
                replySender,
                replyPreview,
                deliveryStatus,
                () -> startReply(ref[0].getMessageId(), senderLabel, safeReplyPrev),
                () -> client.recallMessage(ref[0].getMessageId()),
                () -> client.deleteMessageForMe(ref[0].getMessageId()),
                this::scrollToMessage,
                () -> openForwardDialog(text, null, null)
        );
        ref[0] = bubble;
        appendBlock(convId, from, bubble, isSelf, messageId, recalled ? "" : text);
    }

    public void appendSystem(String convId, String msg) {
        lastSenderPerConv.remove(convId);
        lastMessageCompPerConv.remove(convId);
        appendPillDivider(convId, msg);
    }

    public void setDisconnected() {
        appendSystem(GROUP_ID, "Mất kết nối với máy chủ");
        chatStatusLbl.setForeground(ChatColor.DANGER);
        chatStatusLbl.setText("Mất kết nối với máy chủ");
    }

    public void appendFileCard(String convId, String sender, String name, long size, File file, boolean isSelf) {
        String now = java.time.LocalTime.now()
                .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"));
        appendFileCard(convId, sender, name, size, file, isSelf, now, -1L, "", "sent", false);
    }

    public void appendFileCard(String convId, String sender, String name, long size, File file, boolean isSelf, String timeLabel) {
        appendFileCard(convId, sender, name, size, file, isSelf, timeLabel, -1L, "", "delivered", false);
    }

    public void appendFileCard(String convId, String sender, String name, long size, File file,
                               boolean isSelf, String timeLabel, long messageId, String reactions) {
        appendFileCard(convId, sender, name, size, file, isSelf, timeLabel, messageId, reactions, "delivered", false);
    }

    public void appendFileCard(String convId, String sender, String name, long size, File file,
                               boolean isSelf, String timeLabel, long messageId, String reactions,
                               String deliveryStatus, boolean recalled) {
        String filePreviewBody = recalled ? "Tin nhắn đã được thu hồi" : ChatBubble.formatFilePreviewLabel(name);
        String prefix = isSelf ? "Bạn: " : (sender + ": ");
        lastMsgPreview.put(convId, prefix + filePreviewBody);
        lastMsgTime.put(convId, (timeLabel == null || timeLabel.isEmpty()) ? "Vừa xong" : timeLabel);
        if (convList != null) convList.repaint();

        if (!recalled) {
            sharedFilesMap.computeIfAbsent(convId, k -> new ArrayList<>())
                    .add(new FileEntry(name, size, file, timeLabel));
            if (convId.equals(activeConversation)) {
                refreshRightInfoSharedContent();
            }
        }

        final ChatFile[] ref = new ChatFile[1];
        String senderLabel = isSelf ? selfDisplayName : sender;
        ChatFile fileCard = new ChatFile(
                name,
                size,
                file,
                isSelf,
                timeLabel,
                messageId,
                selfUsername,
                client::sendReaction,
                reactions,
                deliveryStatus,
                recalled,
                () -> startReply(ref[0].getMessageId(), senderLabel, ChatBubble.formatFilePreviewLabel(name)),
                () -> client.recallMessage(ref[0].getMessageId()),
                () -> client.deleteMessageForMe(ref[0].getMessageId()),
                () -> openForwardDialog(null, file, name)
        );
        ref[0] = fileCard;
        appendBlock(convId, sender, fileCard, isSelf, messageId, recalled ? "" : name);
    }

    /**
     * Gắn messageId chính thức từ Server trả về (MSG_ACK) vào bong bóng tin nhắn vừa gửi
     * để người gửi hoặc người nhận có thể thả cảm xúc, trả lời, thu hồi ngay lập tức.
     */
    public void bindPendingSelfMessageId(String convId, long messageId) {
        if (messageId <= 0) return;
        Deque<JComponent> queue = pendingSelfMessages.get(convId);
        if (queue != null && !queue.isEmpty()) {
            JComponent comp = queue.pollFirst();
            if (comp instanceof ChatBubble cb) {
                cb.setMessageId(messageId);
            } else if (comp instanceof ChatFile cf) {
                cf.setMessageId(messageId);
            }
            messageComponentMap.put(messageId, comp);
            selfMessageIdsByConv.computeIfAbsent(convId, k -> new ArrayList<>()).add(messageId);
            JPanel row = (JPanel) comp.getClientProperty("messageRow");
            if (row != null) {
                messageRowMap.put(messageId, row);
                String textKey = (String) comp.getClientProperty("searchText");
                if (textKey != null) {
                    searchableMessages.computeIfAbsent(convId, k -> new ArrayList<>())
                            .add(new SearchableEntry(messageId, row, comp, textKey));
                }
            }
            String bufferedStatus = pendingStatusMap.remove(messageId);
            if (bufferedStatus != null) {
                updateMessageDeliveryStatus(convId, messageId, bufferedStatus);
            }
        }
    }

    public void updateMessageDeliveryStatus(String convId, long messageId, String status) {
        if (messageId <= 0 || status == null) return;
        JComponent comp = messageComponentMap.get(messageId);
        if (comp == null) {
            pendingStatusMap.put(messageId, status);
            return;
        }
        if (comp instanceof ChatBubble cb) {
            cb.updateDeliveryStatus(status);
        } else if (comp instanceof ChatFile cf) {
            cf.updateDeliveryStatus(status);
        }
        relayoutMessageRow(messageId);
    }

    public void markOwnMessagesSeenUpTo(String convId, long maxMsgId) {
        List<Long> ids = selfMessageIdsByConv.get(convId);
        if (ids == null) return;
        for (Long id : ids) {
            if (id <= maxMsgId) {
                updateMessageDeliveryStatus(convId, id, "seen");
            }
        }
    }

    public void onMessageRecalled(String convId, long messageId) {
        JComponent comp = messageComponentMap.get(messageId);
        if (comp instanceof ChatBubble cb) {
            cb.markRecalled();
        } else if (comp instanceof ChatFile cf) {
            cf.markRecalled();
        }
        List<SearchableEntry> entries = searchableMessages.get(convId);
        if (entries != null) {
            entries.removeIf(e -> e.msgId() == messageId);
        }
        relayoutMessageRow(messageId);
    }

    public void onMessageDeletedForMe(String convId, long messageId) {
        JPanel row = messageRowMap.remove(messageId);
        JComponent removedComp = messageComponentMap.remove(messageId);
        List<Long> selfIds = selfMessageIdsByConv.get(convId);
        if (selfIds != null) selfIds.remove(messageId);
        List<SearchableEntry> entries = searchableMessages.get(convId);
        if (entries != null) entries.removeIf(e -> e.msgId() == messageId);

        if (row != null) {
            Container parent = row.getParent();
            if (parent != null) {
                parent.remove(row);
                if (removedComp != null && removedComp == lastMessageCompPerConv.get(convId)) {
                    JComponent newLastComp = null;
                    for (int i = parent.getComponentCount() - 1; i >= 0; i--) {
                        if (parent.getComponent(i) instanceof JComponent jc) {
                            Object mc = jc.getClientProperty("messageComp");
                            if (mc instanceof JComponent comp) {
                                newLastComp = comp;
                            }
                            break;
                        }
                    }
                    if (newLastComp != null) {
                        lastMessageCompPerConv.put(convId, newLastComp);
                        Object sk = newLastComp.getClientProperty("senderKey");
                        if (sk instanceof String sKey) {
                            lastSenderPerConv.put(convId, sKey);
                            if ("__SELF__".equals(sKey)) {
                                setComponentDeliveryVisible(newLastComp, true);
                                relayoutComponentRow(newLastComp);
                            }
                        }
                    } else {
                        lastMessageCompPerConv.remove(convId);
                        lastSenderPerConv.remove(convId);
                    }
                }
                parent.revalidate();
                parent.repaint();
            }
        }
    }

    private static void setComponentDeliveryVisible(JComponent comp, boolean show) {
        if (comp instanceof ChatBubble cb) cb.setShowDeliveryStatus(show);
        else if (comp instanceof ChatFile cf) cf.setShowDeliveryStatus(show);
    }

    private void relayoutComponentRow(JComponent comp) {
        if (comp == null) return;
        relayoutRowPanel((JPanel) comp.getClientProperty("messageRow"));
    }

    private void relayoutMessageRow(long messageId) {
        relayoutRowPanel(messageRowMap.get(messageId));
    }

    private void relayoutRowPanel(JPanel messageRow) {
        if (messageRow != null) {
            messageRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, Integer.MAX_VALUE));
            messageRow.invalidate();
            Dimension pref = messageRow.getPreferredSize();
            messageRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, pref.height));
            messageRow.revalidate();
            messageRow.repaint();

            Container parent = messageRow.getParent();
            if (parent != null) {
                parent.revalidate();
                parent.repaint();
            }
        }
    }

    private void startReply(long msgId, String sender, String preview) {
        if (msgId <= 0) return;
        this.replyingToId = msgId;
        this.replyingToSender = sender == null ? "" : sender;
        this.replyingToPreview = ChatBubble.truncateUnicodeSafe(preview == null ? "[Tin nhắn]" : preview, 60);
        if (replyBannerTitleLbl != null) {
            replyBannerTitleLbl.setText("Trả lời " + this.replyingToSender);
        }
        if (replyBannerPreviewLbl != null) {
            replyBannerPreviewLbl.setText(this.replyingToPreview);
        }
        if (replyBannerPanel != null) {
            replyBannerPanel.setVisible(true);
            replyBannerPanel.revalidate();
        }
        if (inputField != null) inputField.requestFocusInWindow();
    }

    private void clearReply() {
        this.replyingToId = -1L;
        this.replyingToSender = null;
        this.replyingToPreview = null;
        if (replyBannerPanel != null) {
            replyBannerPanel.setVisible(false);
            replyBannerPanel.revalidate();
        }
    }

    private void scrollToMessage(long targetId) {
        JPanel row = messageRowMap.get(targetId);
        JComponent comp = messageComponentMap.get(targetId);
        MessageFeedPanel feed = conversationFeeds.get(activeConversation);
        if (row == null || feed == null) return;
        SwingUtilities.invokeLater(() -> {
            feed.scrollRectToVisible(row.getBounds());
            if (comp instanceof ChatBubble cb) {
                cb.setSearchHighlight(true, true);
                javax.swing.Timer t = new javax.swing.Timer(1400, e -> cb.setSearchHighlight(false, false));
                t.setRepeats(false);
                t.start();
            } else if (comp instanceof ChatFile cf) {
                cf.setSearchHighlight(true, true);
                javax.swing.Timer t = new javax.swing.Timer(1400, e -> cf.setSearchHighlight(false, false));
                t.setRepeats(false);
                t.start();
            }
        });
    }

    private void toggleChatSearchBar() {
        if (chatSearchBar == null) return;
        if (chatSearchBar.isVisible()) closeChatSearchBar();
        else openChatSearchBar();
    }

    private void openChatSearchBar() {
        if (chatSearchBar == null) return;
        chatSearchBar.setVisible(true);
        setHeaderButtonActive(chatSearchBtn, true);
        chatSearchBar.revalidate();
        chatSearchField.requestFocusInWindow();
        chatSearchField.selectAll();
        runInChatSearch();
    }

    private void closeChatSearchBar() {
        if (chatSearchBar == null) return;
        chatSearchBar.setVisible(false);
        setHeaderButtonActive(chatSearchBtn, false);
        clearAllSearchHighlights();
    }

    private void clearAllSearchHighlights() {
        for (SearchableEntry e : currentSearchHits) {
            setComponentHighlight(e.comp(), false, false);
        }
        currentSearchHits.clear();
        currentSearchHitIdx = -1;
        if (chatSearchCountLbl != null) chatSearchCountLbl.setText("0/0");
    }

    private void runInChatSearch() {
        for (SearchableEntry e : currentSearchHits) {
            setComponentHighlight(e.comp(), false, false);
        }
        currentSearchHits.clear();
        currentSearchHitIdx = -1;

        String q = (chatSearchField != null && chatSearchField.getText() != null)
                ? chatSearchField.getText().trim().toLowerCase() : "";
        if (q.isEmpty()) {
            if (chatSearchCountLbl != null) chatSearchCountLbl.setText("0/0");
            return;
        }

        List<SearchableEntry> entries = searchableMessages.getOrDefault(activeConversation, List.of());
        for (SearchableEntry e : entries) {
            if (e.text() != null && !e.text().isEmpty() && e.text().toLowerCase().contains(q)) {
                currentSearchHits.add(e);
            }
        }
        if (!currentSearchHits.isEmpty()) {
            currentSearchHitIdx = currentSearchHits.size() - 1; // Bắt đầu từ tin nhắn khớp gần nhất
            applySearchHitHighlights();
        } else {
            if (chatSearchCountLbl != null) chatSearchCountLbl.setText("0/0");
        }
    }

    private void stepSearchMatch(int delta) {
        if (currentSearchHits.isEmpty()) return;
        int n = currentSearchHits.size();
        currentSearchHitIdx = ((currentSearchHitIdx + delta) % n + n) % n;
        applySearchHitHighlights();
    }

    private void applySearchHitHighlights() {
        int n = currentSearchHits.size();
        for (int i = 0; i < n; i++) {
            setComponentHighlight(currentSearchHits.get(i).comp(), true, i == currentSearchHitIdx);
        }
        if (chatSearchCountLbl != null) {
            chatSearchCountLbl.setText((currentSearchHitIdx + 1) + "/" + n);
        }
        if (currentSearchHitIdx >= 0 && currentSearchHitIdx < n) {
            SearchableEntry active = currentSearchHits.get(currentSearchHitIdx);
            MessageFeedPanel feed = conversationFeeds.get(activeConversation);
            if (feed != null) {
                SwingUtilities.invokeLater(() -> feed.scrollRectToVisible(active.row().getBounds()));
            }
        }
    }

    private static void setComponentHighlight(JComponent comp, boolean matched, boolean active) {
        if (comp instanceof ChatBubble cb) cb.setSearchHighlight(matched, active);
        else if (comp instanceof ChatFile cf) cf.setSearchHighlight(matched, active);
    }

    /**
     * Cập nhật hiển thị Reaction realtime dưới bong bóng tin nhắn mà không làm nhảy khung chat.
     */
    public void updateMessageReactions(String convId, long messageId, String reactionSummary) {
        JComponent comp = messageComponentMap.get(messageId);
        if (comp == null) return;

        if (comp instanceof ChatBubble cb) {
            cb.updateReactions(reactionSummary);
        } else if (comp instanceof ChatFile cf) {
            cf.updateReactions(reactionSummary);
        }

        JPanel messageRow = messageRowMap.get(messageId);
        if (messageRow != null) {
            messageRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, Integer.MAX_VALUE));
            messageRow.invalidate();
            Dimension pref = messageRow.getPreferredSize();
            messageRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, pref.height));
            messageRow.revalidate();
            messageRow.repaint();

            Container parent = messageRow.getParent();
            if (parent != null) {
                parent.revalidate();
                parent.repaint();
            }
        }
    }

    private void appendDateDivider(String convId, String label) {
        lastSenderPerConv.remove(convId);
        lastMessageCompPerConv.remove(convId);
        appendPillDivider(convId, label);
    }

    private void appendPillDivider(String convId, String text) {
        MessageFeedPanel feed = conversationFeeds.computeIfAbsent(convId, k -> new MessageFeedPanel());

        JLabel pill = new JLabel(text, SwingConstants.CENTER) {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(ChatColor.isDarkMode() ? new Color(0x2C3038) : new Color(0xB6BEC9));
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), getHeight(), getHeight());
                g2.dispose();
                super.paintComponent(g);
            }
        };
        pill.setFont(ChatFonts.regular(11));
        pill.setForeground(ChatColor.isDarkMode() ? ChatColor.TEXT_MAIN : Color.WHITE);
        pill.setBorder(new EmptyBorder(3, 14, 3, 14));

        JPanel row = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 6));
        row.setOpaque(false);
        row.add(pill);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height + 8));

        feed.add(row);
        feed.revalidate();
        feed.repaint();
        scrollToBottom(convId);
    }

    private String formatDateDivider(String ddMMyyyy) {
        try {
            var fmt   = java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy");
            var date  = java.time.LocalDate.parse(ddMMyyyy, fmt);
            var today = java.time.LocalDate.now();
            if (date.equals(today))              return "Hôm nay";
            if (date.equals(today.minusDays(1))) return "Hôm qua";
            return ddMMyyyy;
        } catch (Exception e) { return ddMMyyyy; }
    }

    private void appendBlock(String convId, String sender, JComponent content, boolean isSelf) {
        appendBlock(convId, sender, content, isSelf, -1L, "");
    }

    private void appendBlock(String convId, String sender, JComponent content, boolean isSelf, long messageId, String searchText) {
        MessageFeedPanel feed = conversationFeeds.computeIfAbsent(convId, k -> new MessageFeedPanel());

        String senderKey = isSelf ? "__SELF__" : sender;
        boolean sameAsPrevious = senderKey.equals(lastSenderPerConv.get(convId));
        if (sameAsPrevious && isSelf) {
            JComponent prevComp = lastMessageCompPerConv.get(convId);
            if (prevComp != null) {
                setComponentDeliveryVisible(prevComp, false);
                relayoutComponentRow(prevComp);
            }
        }
        lastSenderPerConv.put(convId, senderKey);
        lastMessageCompPerConv.put(convId, content);

        JPanel messageRow = new JPanel(new BorderLayout());
        messageRow.setOpaque(false);
        messageRow.setBorder(new EmptyBorder(sameAsPrevious ? 0 : 8, 0, 0, 0));

        if (isSelf) {
            JPanel rightWrapper = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
            rightWrapper.setOpaque(false);
            rightWrapper.add(content);
            messageRow.add(rightWrapper, BorderLayout.EAST);
        } else {
            JPanel leftWrapper = new JPanel(new BorderLayout(8, 0));
            leftWrapper.setOpaque(false);

            JPanel avatarSlot = new JPanel(new BorderLayout());
            avatarSlot.setOpaque(false);
            avatarSlot.setPreferredSize(new Dimension(36, sameAsPrevious ? 1 : 36));
            if (!sameAsPrevious) {
                String senderUsername = (GROUP_ID.equals(convId) || isRoomId(convId))
                        ? displayToUsername.get(sender) : convId;
                avatarSlot.add(new AvatarLabel(sender, false, 34, senderUsername), BorderLayout.NORTH);
            }

            JPanel bubbleStack = new JPanel(new BorderLayout(0, 2));
            bubbleStack.setOpaque(false);
            if ((GROUP_ID.equals(convId) || isRoomId(convId)) && !sameAsPrevious) {
                JLabel senderLbl = new JLabel(sender);
                senderLbl.setFont(ChatFonts.regular(11));
                senderLbl.setForeground(ChatColor.TEXT_SUB);
                senderLbl.setBorder(new EmptyBorder(0, 4, 0, 0));
                bubbleStack.add(senderLbl, BorderLayout.NORTH);
            }
            bubbleStack.add(content, BorderLayout.CENTER);

            leftWrapper.add(avatarSlot,  BorderLayout.WEST);
            leftWrapper.add(bubbleStack, BorderLayout.CENTER);
            messageRow.add(leftWrapper,  BorderLayout.WEST);
        }

        messageRow.putClientProperty("messageComp", content);
        content.putClientProperty("messageRow", messageRow);
        content.putClientProperty("searchText", searchText);
        content.putClientProperty("senderKey", senderKey);
        if (messageId > 0) {
            messageComponentMap.put(messageId, content);
            messageRowMap.put(messageId, messageRow);
            if (isSelf) {
                selfMessageIdsByConv.computeIfAbsent(convId, k -> new ArrayList<>()).add(messageId);
            }
            if (searchText != null && !searchText.isEmpty()) {
                searchableMessages.computeIfAbsent(convId, k -> new ArrayList<>())
                        .add(new SearchableEntry(messageId, messageRow, content, searchText));
            }
        } else if (isSelf) {
            pendingSelfMessages.computeIfAbsent(convId, k -> new ArrayDeque<>()).addLast(content);
        }

        Dimension pref = messageRow.getPreferredSize();
        messageRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, pref.height));

        feed.add(messageRow);
        feed.revalidate();
        feed.repaint();

        if (convId.equals(activeConversation)) {
            scrollToBottom(convId);
            if (!isSelf && messageId > 0) {
                client.markConversationSeen(convId);
            }
        } else if (!isSelf) {
            unreadCounts.merge(convId, 1, Integer::sum);
            if (convList != null) convList.repaint();
            if (AppSettings.isSoundEnabled() && !mutedConvs.contains(convId) && isDisplayable()) {
                Toolkit.getDefaultToolkit().beep();
            }
        }
    }

    private void scrollToBottom(String convId) {
        if (!convId.equals(activeConversation) || chatScroll == null) return;
        SwingUtilities.invokeLater(() -> {
            JScrollBar bar = chatScroll.getVerticalScrollBar();
            bar.setValue(bar.getMaximum());
        });
    }
}