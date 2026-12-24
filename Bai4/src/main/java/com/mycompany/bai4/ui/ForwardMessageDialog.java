package com.mycompany.bai4.ui;

import com.mycompany.bai4.util.ChatColor;
import com.mycompany.bai4.util.EmojiManager;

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
 * Hộp thoại chọn một hoặc nhiều hội thoại để chuyển tiếp tin nhắn/tệp tin.
 */
public class ForwardMessageDialog extends JDialog {

    public record TargetConversation(String convId, String displayName, boolean isGroup) {}

    private List<TargetConversation> result = null;
    private final JTextField searchField;
    private final JPanel listPanel;
    private final JLabel countLbl;
    private final JButton forwardBtn;
    private final List<TargetConversation> candidates;
    private final Set<String> selectedConvIds = new LinkedHashSet<>();

    private ForwardMessageDialog(Frame owner,
                                 String previewTitle,
                                 String previewBody,
                                 List<TargetConversation> candidates) {
        super(owner, "Chuyển tiếp tin nhắn", true);
        this.candidates = new ArrayList<>(candidates);

        setSize(420, 520);
        setMinimumSize(new Dimension(380, 440));
        setLocationRelativeTo(owner);
        setLayout(new BorderLayout());
        getContentPane().setBackground(Color.WHITE);

        JPanel top = new JPanel();
        top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));
        top.setBackground(Color.WHITE);
        top.setBorder(new CompoundBorder(
                new MatteBorder(0, 0, 1, 0, ChatColor.DIVIDER),
                new EmptyBorder(12, 16, 12, 16)));

        JPanel previewBox = new JPanel(new BorderLayout(0, 3)) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(new Color(0xF8FAFC));
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 8, 8);
                g2.setColor(ChatColor.ACCENT);
                g2.fillRoundRect(0, 0, 3, getHeight(), 3, 3);
                g2.dispose();
            }
        };
        previewBox.setOpaque(false);
        previewBox.setBorder(new EmptyBorder(8, 12, 8, 10));
        previewBox.setAlignmentX(Component.LEFT_ALIGNMENT);
        previewBox.setMaximumSize(new Dimension(Integer.MAX_VALUE, 56));

        JLabel pTitle = new JLabel(previewTitle == null || previewTitle.isBlank() ? "Nội dung chia sẻ" : previewTitle);
        pTitle.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 11));
        pTitle.setForeground(ChatColor.ACCENT);

        EmojiManager.SingleLineEmojiLabel pBody = new EmojiManager.SingleLineEmojiLabel(
                previewBody == null || previewBody.isBlank() ? "[Tin nhắn]" : previewBody,
                new Font(Font.SANS_SERIF, Font.PLAIN, 12),
                ChatColor.TEXT_MAIN,
                16);
        previewBox.add(pTitle, BorderLayout.NORTH);
        previewBox.add(pBody, BorderLayout.SOUTH);

        searchField = new JTextField();
        searchField.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 13));
        searchField.putClientProperty("JTextField.placeholderText", "Tìm kiếm người dùng hoặc nhóm...");
        searchField.putClientProperty("FlatLaf.style", "arc:8; margin:4,8,4,8");
        searchField.setAlignmentX(Component.LEFT_ALIGNMENT);
        searchField.setMaximumSize(new Dimension(Integer.MAX_VALUE, 34));
        searchField.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e)  { rebuildList(); }
            public void removeUpdate(DocumentEvent e)  { rebuildList(); }
            public void changedUpdate(DocumentEvent e) { rebuildList(); }
        });

        top.add(previewBox);
        top.add(Box.createVerticalStrut(10));
        top.add(searchField);

        listPanel = new JPanel();
        listPanel.setLayout(new BoxLayout(listPanel, BoxLayout.Y_AXIS));
        listPanel.setBackground(Color.WHITE);
        listPanel.setBorder(new EmptyBorder(6, 12, 6, 12));

        JScrollPane scroll = new JScrollPane(listPanel);
        scroll.setBorder(null);
        scroll.getViewport().setBackground(Color.WHITE);
        scroll.getVerticalScrollBar().setUnitIncrement(16);

        JPanel footer = new JPanel(new BorderLayout(8, 0));
        footer.setBackground(Color.WHITE);
        footer.setBorder(new CompoundBorder(
                new MatteBorder(1, 0, 0, 0, ChatColor.DIVIDER),
                new EmptyBorder(10, 16, 10, 16)));

        countLbl = new JLabel("Đã chọn: 0 hội thoại");
        countLbl.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
        countLbl.setForeground(ChatColor.TEXT_SUB);
        countLbl.setPreferredSize(new Dimension(165, 24));

        JPanel btns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        btns.setOpaque(false);

        JButton cancelBtn = new JButton("Hủy");
        cancelBtn.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 13));
        cancelBtn.setFocusPainted(false);
        cancelBtn.putClientProperty("FlatLaf.style", "arc:8");
        cancelBtn.addActionListener(e -> {
            result = null;
            dispose();
        });

        forwardBtn = new JButton("Chuyển tiếp");
        forwardBtn.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 13));
        forwardBtn.setFocusPainted(false);
        forwardBtn.setEnabled(false);
        forwardBtn.putClientProperty("FlatLaf.style",
                "arc:8; background:#0068FF; hoverBackground:#0056D6; pressedBackground:#0046B0; foreground:#FFFFFF; borderWidth:0");
        forwardBtn.setBorder(new EmptyBorder(7, 16, 7, 16));
        forwardBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        forwardBtn.addActionListener(e -> onSubmit());

        btns.add(cancelBtn);
        btns.add(forwardBtn);

        footer.add(countLbl, BorderLayout.WEST);
        footer.add(btns, BorderLayout.EAST);

        rebuildList();
        add(top, BorderLayout.NORTH);
        add(scroll, BorderLayout.CENTER);
        add(footer, BorderLayout.SOUTH);
    }

    private void rebuildList() {
        listPanel.removeAll();
        String q = searchField.getText() == null ? "" : searchField.getText().trim().toLowerCase();
        int shown = 0;
        for (TargetConversation tc : candidates) {
            String label = tc.isGroup() ? "[Nhóm] " + tc.displayName() : tc.displayName();
            if (!q.isEmpty() && !tc.displayName().toLowerCase().contains(q)
                    && !tc.convId().toLowerCase().contains(q)) {
                continue;
            }
            JCheckBox cb = new JCheckBox(label);
            cb.setOpaque(false);
            cb.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 13));
            cb.setForeground(ChatColor.TEXT_MAIN);
            cb.setAlignmentX(Component.LEFT_ALIGNMENT);
            cb.setMaximumSize(new Dimension(Integer.MAX_VALUE, 34));
            cb.setSelected(selectedConvIds.contains(tc.convId()));
            cb.setBorder(new EmptyBorder(6, 4, 6, 4));
            cb.addActionListener(e -> {
                if (cb.isSelected()) {
                    selectedConvIds.add(tc.convId());
                } else {
                    selectedConvIds.remove(tc.convId());
                }
                updateSelectionState();
            });
            listPanel.add(cb);
            shown++;
        }
        if (shown == 0) {
            JLabel emptyLbl = new JLabel("Không tìm thấy hội thoại phù hợp");
            emptyLbl.setFont(new Font(Font.SANS_SERIF, Font.ITALIC, 12));
            emptyLbl.setForeground(ChatColor.TEXT_SUB);
            emptyLbl.setBorder(new EmptyBorder(12, 4, 12, 4));
            listPanel.add(emptyLbl);
        }
        listPanel.revalidate();
        listPanel.repaint();
    }

    private void updateSelectionState() {
        int count = selectedConvIds.size();
        countLbl.setText("Đã chọn: " + count + " hội thoại");
        forwardBtn.setEnabled(count > 0);
    }

    private void onSubmit() {
        List<TargetConversation> chosen = new ArrayList<>();
        for (TargetConversation tc : candidates) {
            if (selectedConvIds.contains(tc.convId())) {
                chosen.add(tc);
            }
        }
        if (chosen.isEmpty()) return;
        this.result = chosen;
        dispose();
    }

    public static List<TargetConversation> showAndGet(Frame owner,
                                                      String previewTitle,
                                                      String previewBody,
                                                      List<TargetConversation> candidates) {
        ForwardMessageDialog dlg = new ForwardMessageDialog(owner, previewTitle, previewBody, candidates);
        dlg.setVisible(true);
        return dlg.result;
    }
}
