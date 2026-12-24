package com.mycompany.bai4.ui;

import com.mycompany.bai4.util.ChatColor;
import com.mycompany.bai4.util.ChatFonts;

import javax.swing.*;
import javax.swing.border.CompoundBorder;
import javax.swing.border.EmptyBorder;
import javax.swing.border.MatteBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.*;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Hộp thoại chọn thành viên chưa tham gia để thêm vào nhóm trò chuyện hiện tại.
 */
public class AddGroupMembersDialog extends JDialog {

    private List<String> result = null;
    private final JTextField searchField;
    private final JPanel membersPanel;
    private final JLabel countLbl;
    private final JButton addBtn;
    private final List<String[]> allCandidates;
    private final Set<String> selectedUsernames = new LinkedHashSet<>();

    public AddGroupMembersDialog(Frame owner, String groupName, List<String[]> candidates) {
        super(owner, "Thêm thành viên", true);
        this.allCandidates = candidates != null ? new ArrayList<>(candidates) : List.of();
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);

        setSize(420, 500);
        setMinimumSize(new Dimension(360, 420));
        setLocationRelativeTo(owner);
        setLayout(new BorderLayout());
        getContentPane().setBackground(ChatColor.BG_PANEL);

        JPanel top = new JPanel();
        top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));
        top.setBackground(ChatColor.BG_PANEL);
        top.setBorder(new CompoundBorder(
                new MatteBorder(0, 0, 1, 0, ChatColor.DIVIDER),
                new EmptyBorder(14, 16, 12, 16)));

        String safeName = (groupName == null || groupName.isBlank()) ? "nhóm" : "\"" + groupName + "\"";
        JLabel titleLbl = new JLabel("Thêm thành viên vào " + safeName);
        titleLbl.setFont(ChatFonts.semibold(14));
        titleLbl.setForeground(ChatColor.TEXT_MAIN);
        titleLbl.setAlignmentX(Component.LEFT_ALIGNMENT);

        searchField = new JTextField();
        searchField.setFont(ChatFonts.regular(13));
        searchField.putClientProperty("JTextField.placeholderText", "Tìm kiếm người dùng...");
        searchField.putClientProperty("FlatLaf.style", "arc:8; margin:4,8,4,8");
        searchField.setAlignmentX(Component.LEFT_ALIGNMENT);
        searchField.setMaximumSize(new Dimension(Integer.MAX_VALUE, 34));
        searchField.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e)  { rebuildMemberCheckboxes(); }
            public void removeUpdate(DocumentEvent e)  { rebuildMemberCheckboxes(); }
            public void changedUpdate(DocumentEvent e) { rebuildMemberCheckboxes(); }
        });

        top.add(titleLbl);
        top.add(Box.createVerticalStrut(10));
        top.add(searchField);

        membersPanel = new JPanel();
        membersPanel.setLayout(new BoxLayout(membersPanel, BoxLayout.Y_AXIS));
        membersPanel.setBackground(ChatColor.BG_PANEL);
        membersPanel.setBorder(new EmptyBorder(8, 12, 8, 12));

        JScrollPane scroll = new JScrollPane(membersPanel);
        scroll.setBorder(null);
        scroll.getViewport().setBackground(ChatColor.BG_PANEL);
        scroll.getVerticalScrollBar().setUnitIncrement(16);

        JPanel footer = new JPanel(new BorderLayout(8, 0));
        footer.setBackground(ChatColor.BG_PANEL);
        footer.setBorder(new CompoundBorder(
                new MatteBorder(1, 0, 0, 0, ChatColor.DIVIDER),
                new EmptyBorder(10, 16, 10, 16)));

        countLbl = new JLabel("Đã chọn: 0 thành viên");
        countLbl.setFont(ChatFonts.regular(12));
        countLbl.setForeground(ChatColor.TEXT_SUB);
        countLbl.setPreferredSize(new Dimension(170, 24));

        JPanel btns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        btns.setOpaque(false);

        JButton cancelBtn = new JButton("Hủy");
        cancelBtn.setFont(ChatFonts.regular(13));
        cancelBtn.setFocusPainted(false);
        cancelBtn.putClientProperty("FlatLaf.style", "arc:8; margin:6,14,6,14");
        cancelBtn.addActionListener(e -> {
            result = null;
            dispose();
        });

        addBtn = new JButton("Thêm");
        addBtn.setFont(ChatFonts.semibold(13));
        addBtn.setFocusPainted(false);
        addBtn.setEnabled(false);
        addBtn.putClientProperty("FlatLaf.style",
                "arc:8; margin:6,16,6,16; background:#0068FF; hoverBackground:#0056D6; pressedBackground:#0046B0; foreground:#FFFFFF; borderWidth:0");
        addBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        addBtn.addActionListener(e -> onSubmit());

        btns.add(cancelBtn);
        btns.add(addBtn);

        footer.add(countLbl, BorderLayout.WEST);
        footer.add(btns, BorderLayout.EAST);

        rebuildMemberCheckboxes();

        add(top, BorderLayout.NORTH);
        add(scroll, BorderLayout.CENTER);
        add(footer, BorderLayout.SOUTH);
    }

    private void rebuildMemberCheckboxes() {
        membersPanel.removeAll();
        String q = searchField.getText() == null ? "" : searchField.getText().trim().toLowerCase();
        int count = 0;
        for (String[] u : allCandidates) {
            if (u == null || u.length < 2) continue;
            String dn = u[0];
            String un = u[1];
            if (!q.isEmpty() && !dn.toLowerCase().contains(q) && !un.toLowerCase().contains(q)) {
                continue;
            }
            JCheckBox cb = new JCheckBox(dn + " (" + un + ")");
            cb.setOpaque(false);
            cb.setFont(ChatFonts.regular(13));
            cb.setForeground(ChatColor.TEXT_MAIN);
            cb.setAlignmentX(Component.LEFT_ALIGNMENT);
            cb.setMaximumSize(new Dimension(Integer.MAX_VALUE, 34));
            cb.setSelected(selectedUsernames.contains(un));
            cb.setBorder(new EmptyBorder(6, 4, 6, 4));
            cb.addActionListener(e -> {
                if (cb.isSelected()) {
                    selectedUsernames.add(un);
                } else {
                    selectedUsernames.remove(un);
                }
                updateSelectionState();
            });
            membersPanel.add(cb);
            count++;
        }
        if (count == 0) {
            JLabel empty = new JLabel("Không tìm thấy người dùng phù hợp");
            empty.setFont(ChatFonts.italic(12));
            empty.setForeground(ChatColor.TEXT_SUB);
            empty.setAlignmentX(Component.LEFT_ALIGNMENT);
            empty.setBorder(new EmptyBorder(12, 4, 12, 4));
            membersPanel.add(empty);
        }
        membersPanel.revalidate();
        membersPanel.repaint();
    }

    private void updateSelectionState() {
        int count = selectedUsernames.size();
        countLbl.setText("Đã chọn: " + count + " thành viên");
        addBtn.setEnabled(count > 0);
    }

    private void onSubmit() {
        if (selectedUsernames.isEmpty()) return;
        result = new ArrayList<>(selectedUsernames);
        dispose();
    }

    public List<String> getResult() {
        return result;
    }

    public static List<String> showAndGet(Frame owner, String groupName, List<String[]> candidates) {
        AddGroupMembersDialog dlg = new AddGroupMembersDialog(owner, groupName, candidates);
        dlg.setVisible(true);
        return dlg.result;
    }
}
