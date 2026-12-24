package com.mycompany.bai4.ui;

import com.mycompany.bai4.model.UserStore;
import com.mycompany.bai4.util.ChatColor;
import com.mycompany.bai4.util.ChatFonts;

import javax.swing.*;
import javax.swing.border.CompoundBorder;
import javax.swing.border.EmptyBorder;
import javax.swing.border.MatteBorder;
import java.awt.*;

/**
 * Hộp thoại Thêm mới / Chỉnh sửa tài khoản người dùng từ phía Server.
 */
public class ServerUserDialog extends JDialog {

    public record Result(
            String username,
            String displayName,
            String newPassword,
            boolean locked,
            boolean clearAvatar
    ) {}

    private Result result;
    private final boolean createMode;
    private final JTextField usernameField;
    private final JTextField displayNameField;
    private final JPasswordField passwordField;
    private final JCheckBox lockedCheckBox;
    private final JCheckBox clearAvatarCheckBox;

    public ServerUserDialog(Frame owner, UserStore.UserRecord existing) {
        super(owner, existing == null ? "Thêm tài khoản mới" : "Chỉnh sửa tài khoản", true);
        this.createMode = (existing == null);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setSize(470, existing == null ? 365 : 420);
        setMinimumSize(new Dimension(430, existing == null ? 345 : 395));
        setLocationRelativeTo(owner);
        setLayout(new BorderLayout());
        getContentPane().setBackground(ChatColor.BG_PANEL);

        JPanel header = new JPanel(new BorderLayout());
        header.setBackground(ChatColor.BG_PANEL);
        header.setBorder(new CompoundBorder(
                new MatteBorder(0, 0, 1, 0, ChatColor.DIVIDER),
                new EmptyBorder(14, 18, 12, 18)));
        JLabel titleLbl = new JLabel(existing == null
                ? "Tạo tài khoản người dùng mới"
                : "Chỉnh sửa tài khoản: " + existing.username());
        titleLbl.setFont(ChatFonts.semibold(15));
        titleLbl.setForeground(ChatColor.TEXT_MAIN);
        header.add(titleLbl, BorderLayout.CENTER);

        JPanel form = new JPanel();
        form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));
        form.setBackground(ChatColor.BG_PANEL);
        form.setBorder(new EmptyBorder(14, 18, 14, 18));

        usernameField = new JTextField(existing != null ? existing.username() : "");
        usernameField.setFont(ChatFonts.regular(13));
        usernameField.putClientProperty("JTextField.placeholderText", "VD: minh_nguyen (2-30 ký tự)");
        usernameField.putClientProperty("FlatLaf.style", "arc:8; margin:5,8,5,8");
        usernameField.setMaximumSize(new Dimension(Integer.MAX_VALUE, 36));
        usernameField.setAlignmentX(Component.LEFT_ALIGNMENT);
        if (!createMode) {
            usernameField.setEditable(false);
            usernameField.setFocusable(false);
        }

        displayNameField = new JTextField(existing != null ? existing.displayName() : "");
        displayNameField.setFont(ChatFonts.regular(13));
        displayNameField.putClientProperty("JTextField.placeholderText", "Nhập tên hiển thị...");
        displayNameField.putClientProperty("FlatLaf.style", "arc:8; margin:5,8,5,8");
        displayNameField.setMaximumSize(new Dimension(Integer.MAX_VALUE, 36));
        displayNameField.setAlignmentX(Component.LEFT_ALIGNMENT);

        passwordField = new JPasswordField();
        passwordField.setFont(ChatFonts.regular(13));
        passwordField.putClientProperty("JTextField.placeholderText",
                createMode ? "Tối thiểu 6 ký tự" : "Để trống nếu giữ mật khẩu cũ");
        passwordField.putClientProperty("FlatLaf.style", "arc:8; margin:5,8,5,8; showRevealButton:true");
        passwordField.setMaximumSize(new Dimension(Integer.MAX_VALUE, 36));
        passwordField.setAlignmentX(Component.LEFT_ALIGNMENT);

        form.add(fieldLabel("Tên đăng nhập (Username)"));
        form.add(Box.createVerticalStrut(4));
        form.add(usernameField);
        form.add(Box.createVerticalStrut(10));
        form.add(fieldLabel("Tên hiển thị"));
        form.add(Box.createVerticalStrut(4));
        form.add(displayNameField);
        form.add(Box.createVerticalStrut(10));
        form.add(fieldLabel(createMode ? "Mật khẩu" : "Mật khẩu mới (tùy chọn)"));
        form.add(Box.createVerticalStrut(4));
        form.add(passwordField);

        lockedCheckBox = new JCheckBox("Khóa tài khoản (chặn đăng nhập)");
        lockedCheckBox.setOpaque(false);
        lockedCheckBox.setFont(ChatFonts.regular(13));
        lockedCheckBox.setForeground(ChatColor.TEXT_MAIN);
        lockedCheckBox.setAlignmentX(Component.LEFT_ALIGNMENT);
        lockedCheckBox.setMaximumSize(new Dimension(Integer.MAX_VALUE, 28));

        clearAvatarCheckBox = new JCheckBox("Xóa ảnh đại diện về mặc định");
        clearAvatarCheckBox.setOpaque(false);
        clearAvatarCheckBox.setFont(ChatFonts.regular(13));
        clearAvatarCheckBox.setForeground(ChatColor.TEXT_MAIN);
        clearAvatarCheckBox.setAlignmentX(Component.LEFT_ALIGNMENT);
        clearAvatarCheckBox.setMaximumSize(new Dimension(Integer.MAX_VALUE, 28));

        if (!createMode && existing != null) {
            lockedCheckBox.setSelected(existing.locked());
            boolean hasAvatar = existing.hasAvatar();
            clearAvatarCheckBox.setEnabled(hasAvatar);
            if (!hasAvatar) {
                clearAvatarCheckBox.setText("Chưa có ảnh đại diện tùy chỉnh");
                clearAvatarCheckBox.setForeground(ChatColor.TEXT_SUB);
            }
            form.add(Box.createVerticalStrut(12));
            form.add(lockedCheckBox);
            form.add(Box.createVerticalStrut(6));
            form.add(clearAvatarCheckBox);
        }

        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 10));
        footer.setBackground(ChatColor.BG_PANEL);
        footer.setBorder(new CompoundBorder(
                new MatteBorder(1, 0, 0, 0, ChatColor.DIVIDER),
                new EmptyBorder(2, 10, 2, 10)));

        JButton cancelBtn = new JButton("Hủy");
        cancelBtn.setFont(ChatFonts.regular(13));
        cancelBtn.setFocusPainted(false);
        cancelBtn.putClientProperty("FlatLaf.style", "arc:8; margin:6,14,6,14");
        cancelBtn.addActionListener(e -> {
            result = null;
            dispose();
        });

        JButton saveBtn = new JButton(createMode ? "Tạo tài khoản" : "Lưu thay đổi");
        saveBtn.setFont(ChatFonts.semibold(13));
        saveBtn.setFocusPainted(false);
        saveBtn.putClientProperty("FlatLaf.style",
                "arc:8; margin:6,16,6,16; background:#0068FF; hoverBackground:#0056D6; pressedBackground:#0046B0; foreground:#FFFFFF; borderWidth:0");
        saveBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        saveBtn.addActionListener(e -> onSave());

        footer.add(cancelBtn);
        footer.add(saveBtn);

        add(header, BorderLayout.NORTH);
        add(form, BorderLayout.CENTER);
        add(footer, BorderLayout.SOUTH);
    }

    private static JLabel fieldLabel(String text) {
        JLabel lbl = new JLabel(text);
        lbl.setFont(ChatFonts.semibold(12));
        lbl.setForeground(ChatColor.TEXT_MAIN);
        lbl.setAlignmentX(Component.LEFT_ALIGNMENT);
        return lbl;
    }

    private void onSave() {
        String user = usernameField.getText() == null ? "" : usernameField.getText().trim();
        String dn = displayNameField.getText() == null ? "" : displayNameField.getText().trim();
        String pwd = new String(passwordField.getPassword());

        if (createMode && !user.matches("[\\w\\-\\.]{2,30}")) {
            JOptionPane.showMessageDialog(this,
                    "Tên đăng nhập chỉ gồm chữ, số, _ - . (2-30 ký tự).",
                    "Dữ liệu không hợp lệ", JOptionPane.WARNING_MESSAGE);
            usernameField.requestFocusInWindow();
            return;
        }
        if (dn.isEmpty() || dn.length() > 60) {
            JOptionPane.showMessageDialog(this,
                    "Tên hiển thị phải từ 1 đến 60 ký tự.",
                    "Dữ liệu không hợp lệ", JOptionPane.WARNING_MESSAGE);
            displayNameField.requestFocusInWindow();
            return;
        }
        if (createMode && pwd.length() < 6) {
            JOptionPane.showMessageDialog(this,
                    "Mật khẩu phải có ít nhất 6 ký tự.",
                    "Dữ liệu không hợp lệ", JOptionPane.WARNING_MESSAGE);
            passwordField.requestFocusInWindow();
            return;
        }
        if (!createMode && !pwd.isEmpty() && pwd.length() < 6) {
            JOptionPane.showMessageDialog(this,
                    "Mật khẩu mới phải có ít nhất 6 ký tự (hoặc để trống).",
                    "Dữ liệu không hợp lệ", JOptionPane.WARNING_MESSAGE);
            passwordField.requestFocusInWindow();
            return;
        }

        result = new Result(
                user,
                dn,
                pwd.isEmpty() ? null : pwd,
                !createMode && lockedCheckBox.isSelected(),
                !createMode && clearAvatarCheckBox.isEnabled() && clearAvatarCheckBox.isSelected()
        );
        dispose();
    }

    public Result getResult() {
        return result;
    }

    public static Result showCreate(Frame owner) {
        ServerUserDialog dlg = new ServerUserDialog(owner, null);
        dlg.setVisible(true);
        return dlg.result;
    }

    public static Result showEdit(Frame owner, UserStore.UserRecord existing) {
        if (existing == null) return null;
        ServerUserDialog dlg = new ServerUserDialog(owner, existing);
        dlg.setVisible(true);
        return dlg.result;
    }
}
