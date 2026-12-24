package com.mycompany.bai4.ui;

import com.mycompany.bai4.util.ChatColor;

import javax.swing.*;
import javax.swing.border.CompoundBorder;
import javax.swing.border.EmptyBorder;
import javax.swing.border.LineBorder;
import javax.swing.border.MatteBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.*;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Hộp thoại tạo nhóm chat với tên nhóm và danh sách thành viên tuỳ chọn.
 */
public class CreateGroupDialog extends JDialog {

    public record Result(String groupName, List<String> selectedUsernames) {}

    private Result result;
    private final JTextField nameField;
    private final JTextField searchField;
    private final JPanel membersPanel;
    private final List<String[]> allCandidates;
    private final Set<String> selectedUsernames = new LinkedHashSet<>();

    private CreateGroupDialog(Frame owner, List<String[]> candidates, String preselectedUser) {
        super(owner, "Tạo nhóm trò chuyện", true);
        this.allCandidates = new ArrayList<>(candidates);
        if (preselectedUser != null && !preselectedUser.isBlank()) {
            selectedUsernames.add(preselectedUser);
        }

        setSize(400, 500);
        setMinimumSize(new Dimension(360, 420));
        setLocationRelativeTo(owner);
        setLayout(new BorderLayout());
        getContentPane().setBackground(Color.WHITE);

        JPanel top = new JPanel();
        top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));
        top.setBackground(Color.WHITE);
        top.setBorder(new CompoundBorder(
                new MatteBorder(0, 0, 1, 0, ChatColor.DIVIDER),
                new EmptyBorder(14, 16, 12, 16)));

        JLabel titleLbl = new JLabel("Tên nhóm trò chuyện");
        titleLbl.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 13));
        titleLbl.setForeground(ChatColor.TEXT_MAIN);
        titleLbl.setAlignmentX(Component.LEFT_ALIGNMENT);

        nameField = new JTextField();
        nameField.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 13));
        nameField.putClientProperty("JTextField.placeholderText", "Nhập tên nhóm...");
        nameField.putClientProperty("FlatLaf.style", "arc:8; margin:4,8,4,8");
        nameField.setAlignmentX(Component.LEFT_ALIGNMENT);
        nameField.setMaximumSize(new Dimension(Integer.MAX_VALUE, 36));

        JLabel memberHeader = new JLabel("Chọn thành viên tham gia");
        memberHeader.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 13));
        memberHeader.setForeground(ChatColor.TEXT_MAIN);
        memberHeader.setAlignmentX(Component.LEFT_ALIGNMENT);

        searchField = new JTextField();
        searchField.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
        searchField.putClientProperty("JTextField.placeholderText", "Tìm kiếm thành viên...");
        searchField.putClientProperty("FlatLaf.style", "arc:8; margin:3,8,3,8");
        searchField.setAlignmentX(Component.LEFT_ALIGNMENT);
        searchField.setMaximumSize(new Dimension(Integer.MAX_VALUE, 32));
        searchField.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { rebuildMemberCheckboxes(); }
            public void removeUpdate(DocumentEvent e) { rebuildMemberCheckboxes(); }
            public void changedUpdate(DocumentEvent e) { rebuildMemberCheckboxes(); }
        });

        top.add(titleLbl);
        top.add(Box.createVerticalStrut(6));
        top.add(nameField);
        top.add(Box.createVerticalStrut(12));
        top.add(memberHeader);
        top.add(Box.createVerticalStrut(6));
        top.add(searchField);

        membersPanel = new JPanel();
        membersPanel.setLayout(new BoxLayout(membersPanel, BoxLayout.Y_AXIS));
        membersPanel.setBackground(Color.WHITE);
        membersPanel.setBorder(new EmptyBorder(8, 12, 8, 12));
        rebuildMemberCheckboxes();

        JScrollPane scroll = new JScrollPane(membersPanel);
        scroll.setBorder(null);
        scroll.getViewport().setBackground(Color.WHITE);
        scroll.getVerticalScrollBar().setUnitIncrement(16);

        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 10));
        footer.setBackground(Color.WHITE);
        footer.setBorder(new MatteBorder(1, 0, 0, 0, ChatColor.DIVIDER));

        JButton cancelBtn = new JButton("Hủy");
        cancelBtn.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 13));
        cancelBtn.setFocusPainted(false);
        cancelBtn.putClientProperty("FlatLaf.style", "arc:8");
        cancelBtn.addActionListener(e -> {
            result = null;
            dispose();
        });

        JButton createBtn = new JButton("Tạo nhóm");
        createBtn.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 13));
        createBtn.setFocusPainted(false);
        createBtn.putClientProperty("FlatLaf.style",
                "arc:8; background:#0068FF; hoverBackground:#0056D6; pressedBackground:#0046B0; foreground:#FFFFFF; borderWidth:0");
        createBtn.setBorder(new EmptyBorder(7, 16, 7, 16));
        createBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        createBtn.addActionListener(e -> onSubmit());

        footer.add(cancelBtn);
        footer.add(createBtn);

        add(top, BorderLayout.NORTH);
        add(scroll, BorderLayout.CENTER);
        add(footer, BorderLayout.SOUTH);
    }

    private void rebuildMemberCheckboxes() {
        membersPanel.removeAll();
        String q = searchField.getText() == null ? "" : searchField.getText().trim().toLowerCase();
        int count = 0;
        for (String[] u : allCandidates) {
            String dn = u[0];
            String un = u[1];
            if (!q.isEmpty() && !dn.toLowerCase().contains(q) && !un.toLowerCase().contains(q)) {
                continue;
            }
            JCheckBox cb = new JCheckBox(dn + " (" + un + ")");
            cb.setOpaque(false);
            cb.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 13));
            cb.setForeground(ChatColor.TEXT_MAIN);
            cb.setSelected(selectedUsernames.contains(un));
            cb.setBorder(new EmptyBorder(6, 4, 6, 4));
            cb.addActionListener(e -> {
                if (cb.isSelected()) selectedUsernames.add(un);
                else selectedUsernames.remove(un);
            });
            membersPanel.add(cb);
            count++;
        }
        if (count == 0) {
            JLabel empty = new JLabel("Không tìm thấy người dùng phù hợp");
            empty.setFont(ChatColor.FONT_SMALL);
            empty.setForeground(ChatColor.TEXT_SUB);
            empty.setBorder(new EmptyBorder(12, 6, 12, 6));
            membersPanel.add(empty);
        }
        membersPanel.revalidate();
        membersPanel.repaint();
    }

    private void onSubmit() {
        String name = nameField.getText() == null ? "" : nameField.getText().trim();
        if (name.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Vui lòng nhập tên nhóm trò chuyện.", "Thiếu thông tin", JOptionPane.WARNING_MESSAGE);
            nameField.requestFocusInWindow();
            return;
        }
        if (selectedUsernames.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Vui lòng chọn ít nhất 1 thành viên.", "Thiếu thành viên", JOptionPane.WARNING_MESSAGE);
            return;
        }
        result = new Result(name, new ArrayList<>(selectedUsernames));
        dispose();
    }

    public static Result showAndGet(Frame owner, List<String[]> candidates, String preselectedUser) {
        CreateGroupDialog dlg = new CreateGroupDialog(owner, candidates, preselectedUser);
        dlg.setVisible(true);
        return dlg.result;
    }
}
