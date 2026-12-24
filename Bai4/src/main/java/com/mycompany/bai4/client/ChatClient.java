package com.mycompany.bai4.client;

import com.formdev.flatlaf.FlatDarkLaf;
import com.formdev.flatlaf.FlatLaf;
import com.formdev.flatlaf.FlatLightLaf;
import com.mycompany.bai4.net.UdpCallEngine;
import com.mycompany.bai4.ui.CallWindow;
import com.mycompany.bai4.ui.ChatUI;
import com.mycompany.bai4.ui.LoginDialog;
import com.mycompany.bai4.util.AppSettings;
import com.mycompany.bai4.util.ChatColor;
import com.mycompany.bai4.util.ChatFonts;
import com.mycompany.bai4.ui.RegisterDialog;
import com.mycompany.bai4.server.ChatServer;

import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.Color;
import java.awt.Insets;
import java.awt.image.BufferedImage;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.Base64;
import java.util.function.BiConsumer;

public class ChatClient {

    public enum CallState {
        IDLE, CALLING, RINGING, ACCEPTED, CONNECTING, CONNECTED,
        REJECTED, BUSY, CANCELLED, ENDED, FAILED, TIMEOUT
    }

    public static void main(String[] args) {
        System.setProperty("sun.java2d.dpiaware", "true");
        System.setProperty("awt.useSystemAAFontSettings", "on");
        System.setProperty("swing.aatext", "true");
        setupFlatLaf();
        SwingUtilities.invokeLater(() -> new ChatClient().launch());
    }

    /**
     * Khởi tạo giao diện FlatLightLaf và cấu hình mặc định chuẩn Zalo PC.
     */
    public static void setupFlatLaf() {
        applyTheme(AppSettings.isDarkTheme());
    }

    public static void applyTheme(boolean dark) {
        ChatColor.applyTheme(dark);
        if (dark) {
            FlatDarkLaf.setup();
        } else {
            FlatLightLaf.setup();
        }
        applyFlatDefaults(dark);
        FlatLaf.updateUI();
    }

    private static void applyFlatDefaults(boolean dark) {
        UIManager.put("defaultFont", ChatFonts.regular(13));
        UIManager.put("Component.accentColor", new Color(0x0068FF));
        UIManager.put("Component.focusColor", new Color(0x0068FF));
        UIManager.put("Component.focusedBorderColor", new Color(0x0068FF));
        UIManager.put("Component.focusWidth", 1);

        UIManager.put("Button.arc", 8);
        UIManager.put("Component.arc", 8);
        UIManager.put("TextComponent.arc", 8);
        UIManager.put("CheckBox.arc", 4);

        UIManager.put("ScrollBar.width", 8);
        UIManager.put("ScrollBar.thumbArc", 999);
        UIManager.put("ScrollBar.trackArc", 999);
        UIManager.put("ScrollBar.thumbInsets", new Insets(2, 2, 2, 2));
        UIManager.put("ScrollBar.trackInsets", new Insets(0, 0, 0, 0));
        UIManager.put("ScrollBar.showButtons", false);
        UIManager.put("ScrollBar.thumb", dark ? new Color(0x475569) : new Color(0xCBD5E1));
        UIManager.put("ScrollBar.hoverThumbColor", dark ? new Color(0x64748B) : new Color(0x94A3B8));
        UIManager.put("ScrollBar.pressedThumbColor", dark ? new Color(0x94A3B8) : new Color(0x64748B));
        UIManager.put("ScrollBar.track", new Color(0, 0, 0, 0));

        UIManager.put("TitlePane.unifiedBackground", true);
        UIManager.put("PopupMenu.borderInsets", new Insets(4, 0, 4, 0));
        UIManager.put("MenuItem.selectionArc", 6);
    }

    private Socket         socket;
    private BufferedReader netIn;
    private PrintWriter    netOut;

    private String username;
    private String displayName;
    private String lastServerHost = "localhost";
    private int    lastServerPort = ChatServer.PORT;
    private volatile boolean intentionalLogout = false;

    private ChatUI window;
    private final Map<String, String> userDisplayMap = new HashMap<>();
    private volatile File downloadDir;

    private volatile BiConsumer<Boolean, String> profileUpdateListener;
    private volatile BiConsumer<Boolean, String> passwordChangeListener;

    private volatile CallState callState = CallState.IDLE;
    private volatile long currentCallId = 0L;
    private volatile String callPeerUser = null;
    private volatile String callPeerDisplay = null;
    private volatile boolean currentVideoCall = false;
    private volatile String pendingRemoteIp = null;
    private volatile int pendingRemoteUdpPort = -1;

    private UdpCallEngine udpEngine;
    private CallWindow callWindow;
    private javax.swing.Timer callRingTimeoutTimer;

    public ChatClient() {
        downloadDir = AppSettings.getDownloadDir();
    }

    public File getDownloadDir() {
        return downloadDir;
    }

    public void setDownloadDir(File dir) {
        if (dir != null) {
            AppSettings.setDownloadDir(dir);
            this.downloadDir = AppSettings.getDownloadDir();
        }
    }

    public void launch() {
        showLogin("localhost", ChatServer.PORT, "");
    }

    private void showLogin(String host, int port, String prefillUser) {
        LoginDialog dlg = LoginDialog.showAndGet(host, port, prefillUser);

        if (dlg.openRegisterFlag) {
            String lastHost = (host != null && !host.isEmpty()) ? host : "localhost";
            showRegister(lastHost, ChatServer.PORT);
            return;
        }

        LoginDialog.Result r = dlg.getResult();
        if (r == null) return;

        try {
            openSocket(r.host, r.port);
            String err = doAuth(false, r.username, r.password, null);
            if (err != null) {
                closeSocket();
                JOptionPane.showMessageDialog(null, err, "Đăng nhập thất bại", JOptionPane.ERROR_MESSAGE);
                showLogin(r.host, r.port, r.username);
                return;
            }
            this.lastServerHost = r.host;
            this.lastServerPort = r.port;
            netOut.println("JOIN:" + username);
            window = new ChatUI(this, username, displayName, r.host);
            window.setVisible(true);
            startReceiver();
            sendLine("GET_HISTORY");

        } catch (IOException ex) {
            closeSocket();
            JOptionPane.showMessageDialog(null,
                    "Không thể kết nối tới " + r.host + ":" + r.port + "\n" + ex.getMessage(),
                    "Lỗi kết nối", JOptionPane.ERROR_MESSAGE);
            showLogin(r.host, r.port, r.username);
        }
    }

    private void showRegister(String host, int port) {
        RegisterDialog dlg = RegisterDialog.showAndGet(host, port);

        if (dlg.openLoginFlag) {
            showLogin(host, port, "");
            return;
        }

        RegisterDialog.Result r = dlg.getResult();
        if (r == null) return;

        try {
            openSocket(r.host, r.port);
            String err = doAuth(true, r.username, r.password, r.displayName);
            if (err != null) {
                closeSocket();
                JOptionPane.showMessageDialog(null, err, "Đăng ký thất bại", JOptionPane.ERROR_MESSAGE);
                showRegister(r.host, r.port);
                return;
            }
            closeSocket();
            JOptionPane.showMessageDialog(null,
                    "Đăng ký tài khoản \"" + r.username + "\" thành công!\nVui lòng đăng nhập để vào phòng chat.",
                    "Đăng ký thành công", JOptionPane.INFORMATION_MESSAGE);
            showLogin(r.host, r.port, r.username);

        } catch (IOException ex) {
            closeSocket();
            JOptionPane.showMessageDialog(null,
                    "Không thể kết nối tới " + r.host + ":" + r.port + "\n" + ex.getMessage(),
                    "Lỗi kết nối", JOptionPane.ERROR_MESSAGE);
            showRegister(r.host, r.port);
        }
    }

    private void openSocket(String host, int port) throws IOException {
        socket = new Socket(host, port);
        netIn  = new BufferedReader(new InputStreamReader(socket.getInputStream(),  StandardCharsets.UTF_8));
        netOut = new PrintWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8), true);
    }

    private void closeSocket() {
        try { if (socket != null) socket.close(); } catch (IOException ignored) {}
        socket = null; netIn = null; netOut = null;
    }

    private String doAuth(boolean isRegister, String user, String pwd, String dn) throws IOException {
        if (isRegister) {
            netOut.println("REGISTER:" + user + ":" + pwd + ":" + dn);
        } else {
            netOut.println("LOGIN:" + user + ":" + pwd);
        }
        String resp = netIn.readLine();
        if (resp == null) return "Server đóng kết nối bất ngờ.";
        if (resp.startsWith("AUTH_OK:")) {
            String[] parts = resp.substring(8).split(":", 2);
            username    = parts[0].trim();
            displayName = parts.length > 1 ? parts[1].trim() : username;
            return null;
        }
        if (resp.startsWith("AUTH_FAIL:")) return resp.substring(10);
        return "Phản hồi không hợp lệ: " + resp;
    }

    private void sendLine(String line) {
        if (netOut != null) netOut.println(line);
    }

    public boolean isConnected() {
        return socket != null && !socket.isClosed() && netOut != null;
    }

    public void closeConnection() {
        cleanupCallResources(CallState.ENDED);
        try { if (socket != null) socket.close(); } catch (IOException ignored) {}
    }

    public void sendMessage(String text) {
        sendLine("MSG:" + username + ":" + text);
    }

    public void sendPrivateMessage(String toUsername, String text) {
        sendLine("PM:" + username + ":" + toUsername + ":" + text);
    }

    public void sendRoomMessage(String roomKey, String text) {
        sendLine("ROOM_MSG:" + roomKey + ":" + text);
    }

    public void sendReplyMessage(String convTarget, long replyToId, String replySender, String replyPreview, String text) {
        sendLine("REPLY_MSG:" + convTarget + ":" + replyToId + ":" + b64Enc(replySender) + ":"
                + b64Enc(replyPreview) + ":" + text);
    }

    public void recallMessage(long messageId) {
        if (messageId > 0) sendLine("RECALL:" + messageId);
    }

    public void deleteMessageForMe(long messageId) {
        if (messageId > 0) sendLine("DELETE_FOR_ME:" + messageId);
    }

    public void createRoom(String roomName, List<String> members) {
        if (roomName == null || roomName.isBlank()) return;
        String csv = (members == null) ? "" : String.join(",", members);
        sendLine("CREATE_ROOM:" + b64Enc(roomName.trim()) + ":" + csv);
    }

    public void leaveRoom(String roomKey) {
        if (roomKey != null && !roomKey.isBlank()) {
            sendLine("LEAVE_ROOM:" + roomKey.trim());
        }
    }

    public void addRoomMembers(String roomKey, List<String> usernames) {
        if (roomKey == null || roomKey.isBlank() || usernames == null || usernames.isEmpty()) return;
        String csv = String.join(",", usernames);
        sendLine("ADD_ROOM_MEMBERS:" + roomKey.trim() + ":" + csv);
    }

    public void requestAllUsers() {
        sendLine("GET_ALL_USERS");
    }

    public void markConversationSeen(String convId) {
        if (convId != null && !convId.isBlank()) {
            sendLine("MARK_SEEN:" + convId);
        }
    }

    public void updateAvatar(String base64Png) {
        if (base64Png != null && !base64Png.isBlank()) {
            sendLine("SET_AVATAR:" + base64Png);
        }
    }

    public void updateDisplayName(String newDisplayName) {
        if (newDisplayName != null && !newDisplayName.isBlank()) {
            sendLine("UPDATE_PROFILE:" + b64Enc(newDisplayName.trim()));
        }
    }

    public void changePassword(String oldPwd, String newPwd) {
        if (oldPwd != null && newPwd != null) {
            sendLine("CHANGE_PASSWORD:" + b64Enc(oldPwd) + ":" + b64Enc(newPwd));
        }
    }

    public void setProfileUpdateListener(BiConsumer<Boolean, String> listener) {
        this.profileUpdateListener = listener;
    }

    public void setPasswordChangeListener(BiConsumer<Boolean, String> listener) {
        this.passwordChangeListener = listener;
    }

    public void logout() {
        intentionalLogout = true;
        cleanupCallResources(CallState.ENDED);
        String prevUser = username != null ? username : "";
        ChatUI oldWindow = window;
        window = null;
        username = null;
        displayName = null;
        closeSocket();
        SwingUtilities.invokeLater(() -> {
            if (oldWindow != null) oldWindow.dispose();
            intentionalLogout = false;
            showLogin(lastServerHost, lastServerPort, prevUser);
        });
    }

    public void updateConversationPref(String convId, boolean pinned, boolean muted) {
        if (convId != null && !convId.isBlank()) {
            sendLine("SET_CONV_PREF:" + convId + ":" + (pinned ? "1" : "0") + ":" + (muted ? "1" : "0"));
        }
    }

    public void sendReaction(long messageId, String emoji) {
        if (messageId > 0 && emoji != null && !emoji.isEmpty()) {
            sendLine("REACT:" + messageId + ":" + emoji);
        }
    }

    public void requestPrivateHistory(String withUsername) {
        sendLine("GET_PM_HISTORY:" + withUsername);
    }

    public void requestRoomHistory(String roomKey) {
        sendLine("GET_ROOM_HISTORY:" + roomKey);
    }

    private static String b64Enc(String s) {
        if (s == null || s.isEmpty()) return "";
        return Base64.getEncoder().encodeToString(s.getBytes(StandardCharsets.UTF_8));
    }

    private static String b64Dec(String b64) {
        if (b64 == null || b64.isEmpty()) return "";
        try {
            return new String(Base64.getDecoder().decode(b64), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }

    public void sendFile(File file, String toUsername) {
        new Thread(() -> doSendFile(file, toUsername)).start();
    }

    private void doSendFile(File file, String toUsername) {
        String convId = "ALL".equalsIgnoreCase(toUsername) ? ChatUI.GROUP_ID : toUsername;
        try {
            byte[] bytes = Files.readAllBytes(file.toPath());
            String b64   = Base64.getEncoder().encodeToString(bytes);
            try {
                SwingUtilities.invokeAndWait(() ->
                        window.appendFileCard(convId, displayName, file.getName(), file.length(), file, true));
            } catch (Exception ignored) {}
            sendLine("FILE_META:" + username + ":" + toUsername + ":" + file.getName() + ":" + file.length());
            sendLine("FILE_DATA:" + username + ":" + toUsername + ":" + file.getName() + ":" + b64);
        } catch (IOException ex) {
            SwingUtilities.invokeLater(() ->
                    window.appendSystem(ChatUI.GROUP_ID, "Lỗi gửi tệp: " + ex.getMessage()));
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Quản lý Cuộc gọi Thoại & Video (Signaling TCP + Media UDP)
    // ══════════════════════════════════════════════════════════════════════════

    public synchronized void startCall(String targetUser, String targetDisplay, boolean isVideo) {
        if (callState != CallState.IDLE) {
            JOptionPane.showMessageDialog(window,
                    "Bạn đang trong một cuộc gọi khác.",
                    "Không thể gọi", JOptionPane.WARNING_MESSAGE);
            return;
        }
        try {
            currentCallId    = System.currentTimeMillis() ^ System.nanoTime();
            callPeerUser     = targetUser;
            callPeerDisplay  = targetDisplay;
            currentVideoCall = isVideo;
            callState        = CallState.CALLING;

            udpEngine = new UdpCallEngine(currentCallId, isVideo, createEngineListener());
            int localUdpPort = udpEngine.getLocalUdpPort();
            String localLanIp = UdpCallEngine.detectLocalLanIp(socket);

            callWindow = new CallWindow(window, this, currentCallId, targetUser, targetDisplay, isVideo, false);
            callWindow.setVisible(true);

            String callTypeStr = isVideo ? "VIDEO" : "VOICE";
            sendLine("CALL_REQ:" + currentCallId + ":" + targetUser + ":" + callTypeStr
                    + ":" + localLanIp + ":" + localUdpPort);

            startRingTimeoutTimer();

        } catch (SocketException ex) {
            cleanupCallResources(CallState.FAILED);
            JOptionPane.showMessageDialog(window,
                    "Không thể khởi tạo UDP Socket: " + ex.getMessage(),
                    "Lỗi mạng", JOptionPane.ERROR_MESSAGE);
        }
    }

    public synchronized void acceptIncomingCall() {
        if (callState != CallState.RINGING) return;
        stopRingTimeoutTimer();
        try {
            callState = CallState.ACCEPTED;
            udpEngine = new UdpCallEngine(currentCallId, currentVideoCall, createEngineListener());
            int localUdpPort = udpEngine.getLocalUdpPort();
            String localLanIp = UdpCallEngine.detectLocalLanIp(socket);

            if (callWindow != null) {
                callWindow.showConnectingState();
            }

            callState = CallState.CONNECTING;
            sendLine("CALL_ACCEPT:" + currentCallId + ":" + localLanIp + ":" + localUdpPort);
            udpEngine.startHandshakeAndMedia(pendingRemoteIp, pendingRemoteUdpPort);

        } catch (Exception ex) {
            sendLine("CALL_REJECT:" + currentCallId);
            cleanupCallResources(CallState.FAILED);
            JOptionPane.showMessageDialog(window,
                    "Không thể thiết lập UDP Socket: " + ex.getMessage(),
                    "Lỗi cuộc gọi", JOptionPane.ERROR_MESSAGE);
        }
    }

    public synchronized void rejectIncomingCall() {
        if (callState != CallState.RINGING) return;
        long id = currentCallId;
        sendLine("CALL_REJECT:" + id);
        cleanupCallResources(CallState.REJECTED);
    }

    public synchronized void onUserHangupFromUI() {
        if (callState == CallState.IDLE) return;
        long id = currentCallId;
        String peer = callPeerUser;
        if (callState == CallState.CALLING) {
            sendLine("CALL_CANCEL:" + id);
            cleanupCallResources(CallState.CANCELLED);
            if (window != null && peer != null) {
                window.appendSystem(peer, "Đã hủy cuộc gọi");
            }
        } else if (callState == CallState.RINGING) {
            sendLine("CALL_REJECT:" + id);
            cleanupCallResources(CallState.REJECTED);
        } else {
            sendLine("CALL_END:" + id);
            cleanupCallResources(CallState.ENDED);
            if (window != null && peer != null) {
                window.appendSystem(peer, "Cuộc gọi đã kết thúc");
            }
        }
    }

    public void setCallMicMuted(boolean muted) {
        if (udpEngine != null) udpEngine.setMicMuted(muted);
    }

    public void setCallCameraEnabled(boolean enabled) {
        if (udpEngine != null) udpEngine.setCameraEnabled(enabled);
    }

    private UdpCallEngine.CallEngineListener createEngineListener() {
        return new UdpCallEngine.CallEngineListener() {
            @Override
            public void onUdpConnected() {
                callState = CallState.CONNECTED;
                if (callWindow != null) {
                    callWindow.showConnectedState();
                }
            }

            @Override
            public void onRemoteVideoFrame(BufferedImage frame) {
                if (callWindow != null) {
                    callWindow.updateRemoteVideo(frame);
                }
            }

            @Override
            public void onLocalVideoFrame(BufferedImage frame) {
                if (callWindow != null) {
                    callWindow.updateLocalVideo(frame);
                }
            }

            @Override
            public void onRemoteCameraOff() {
                if (callWindow != null) {
                    callWindow.showRemoteCameraOff();
                }
            }

            @Override
            public void onConnectionLost(String reason) {
                String peer = callPeerUser;
                long id = currentCallId;
                sendLine("CALL_END:" + id);
                cleanupCallResources(CallState.FAILED);
                SwingUtilities.invokeLater(() -> {
                    if (window != null && peer != null) {
                        window.appendSystem(peer, reason);
                    }
                    JOptionPane.showMessageDialog(window, reason, "Kết thúc cuộc gọi", JOptionPane.WARNING_MESSAGE);
                });
            }

            @Override
            public void onPeerEndedCall() {
                String peer = callPeerUser;
                cleanupCallResources(CallState.ENDED);
                SwingUtilities.invokeLater(() -> {
                    if (window != null && peer != null) {
                        window.appendSystem(peer, "Cuộc gọi đã kết thúc");
                    }
                });
            }
        };
    }

    private void startRingTimeoutTimer() {
        stopRingTimeoutTimer();
        callRingTimeoutTimer = new javax.swing.Timer(35000, e -> {
            if (callState == CallState.CALLING || callState == CallState.RINGING) {
                long id = currentCallId;
                String peer = callPeerUser;
                if (callState == CallState.CALLING) {
                    sendLine("CALL_CANCEL:" + id);
                }
                cleanupCallResources(CallState.TIMEOUT);
                if (window != null && peer != null) {
                    window.appendSystem(peer, "Cuộc gọi nhỡ (Quá thời gian chờ)");
                }
            }
        });
        callRingTimeoutTimer.setRepeats(false);
        callRingTimeoutTimer.start();
    }

    private void stopRingTimeoutTimer() {
        if (callRingTimeoutTimer != null) {
            callRingTimeoutTimer.stop();
            callRingTimeoutTimer = null;
        }
    }

    private synchronized void cleanupCallResources(CallState finalState) {
        stopRingTimeoutTimer();
        callState = finalState;
        if (udpEngine != null) {
            udpEngine.stop();
            udpEngine = null;
        }
        if (callWindow != null) {
            callWindow.closeWindow();
            callWindow = null;
        }
        currentCallId = 0L;
        callPeerUser = null;
        callPeerDisplay = null;
        pendingRemoteIp = null;
        pendingRemoteUdpPort = -1;
        callState = CallState.IDLE;
    }

    private void startReceiver() {
        Thread t = new Thread(() -> {
            try {
                String line;
                while ((line = netIn.readLine()) != null) handleIncoming(line);
            } catch (IOException e) {
                cleanupCallResources(CallState.FAILED);
                if (!intentionalLogout) {
                    SwingUtilities.invokeLater(() -> { if (window != null) window.setDisconnected(); });
                }
            }
        });
        t.setDaemon(true);
        t.start();
    }

    private void handleIncoming(String line) {
        if (line.startsWith("MSG_ID:")) {
            // MSG_ID:<msgId>:<fromUser>:<fromDN>:<text>
            String[] p = line.split(":", 5);
            if (p.length == 5) {
                long msgId      = parseLongSafe(p[1]);
                String fromUser = p[2];
                String fromDN   = p[3];
                String text     = p[4];
                boolean isSelf  = fromUser.equals(this.username);
                String now      = java.time.LocalTime.now()
                        .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"));
                SwingUtilities.invokeLater(() ->
                        window.appendMessage(ChatUI.GROUP_ID, isSelf ? displayName : fromDN, text, isSelf, now, msgId, ""));
            }

        } else if (line.startsWith("MSG:")) {
            String[] p = line.split(":", 4);
            if (p.length == 4) {
                String fromUser = p[1];
                String fromDN   = p[2];
                String text     = p[3];
                boolean isSelf  = fromUser.equals(this.username);
                String now      = java.time.LocalTime.now()
                        .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"));
                SwingUtilities.invokeLater(() ->
                        window.appendMessage(ChatUI.GROUP_ID, isSelf ? displayName : fromDN, text, isSelf, now));
            }

        } else if (line.startsWith("PM_ID:")) {
            // PM_ID:<msgId>:<fromUser>:<fromDN>:<text>
            String[] p = line.split(":", 5);
            if (p.length == 5) {
                long msgId      = parseLongSafe(p[1]);
                String fromUser = p[2];
                String fromDN   = p[3];
                String text     = p[4];
                boolean isSelf  = fromUser.equals(this.username);
                String now      = java.time.LocalTime.now()
                        .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"));
                SwingUtilities.invokeLater(() ->
                        window.appendMessage(fromUser, fromDN, text, isSelf, now, msgId, ""));
            }

        } else if (line.startsWith("PM:")) {
            String[] p = line.split(":", 4);
            if (p.length == 4) {
                String fromUser = p[1];
                String fromDN   = p[2];
                String text     = p[3];
                boolean isSelf  = fromUser.equals(this.username);
                String now      = java.time.LocalTime.now()
                        .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"));
                SwingUtilities.invokeLater(() ->
                        window.appendMessage(fromUser, fromDN, text, isSelf, now));
            }

        } else if (line.startsWith("MSG_ACK:")) {
            // MSG_ACK:<convKey>:<msgId>
            String[] p = line.split(":", 3);
            if (p.length == 3) {
                String convKey = p[1];
                long msgId     = parseLongSafe(p[2]);
                String convId  = "GROUP".equals(convKey) ? ChatUI.GROUP_ID : convKey;
                SwingUtilities.invokeLater(() -> window.bindPendingSelfMessageId(convId, msgId));
            }

        } else if (line.startsWith("REACTION_UPDATE:")) {
            // REACTION_UPDATE:<convKey>:<msgId>:<summary>
            String[] p = line.split(":", 4);
            if (p.length >= 3) {
                String convKey = p[1];
                long msgId     = parseLongSafe(p[2]);
                String summary = (p.length == 4) ? p[3] : "";
                String convId  = "GROUP".equals(convKey) ? ChatUI.GROUP_ID : convKey;
                SwingUtilities.invokeLater(() -> window.updateMessageReactions(convId, msgId, summary));
            }

        } else if (line.startsWith("ROOM_MSG_ID:")) {
            // ROOM_MSG_ID:<roomKey>:<msgId>:<fromUser>:<fromDN>:<text>
            String[] p = line.split(":", 6);
            if (p.length == 6) {
                String roomKey  = p[1];
                long msgId      = parseLongSafe(p[2]);
                String fromUser = p[3];
                String fromDN   = p[4];
                String text     = p[5];
                boolean isSelf  = fromUser.equals(this.username);
                String now      = java.time.LocalTime.now()
                        .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"));
                SwingUtilities.invokeLater(() ->
                        window.appendMessage(roomKey, isSelf ? displayName : fromDN, text, isSelf, now, msgId, ""));
            }

        } else if (line.startsWith("REPLY_FWD:")) {
            // REPLY_FWD:<convKey>:<msgId>:<fromUser>:<fromDN>:<replyToId>:<b64ReplySender>:<b64ReplyPreview>:<text>
            String[] p = line.split(":", 9);
            if (p.length == 9) {
                String convKey      = p[1];
                long msgId          = parseLongSafe(p[2]);
                String fromUser     = p[3];
                String fromDN       = p[4];
                long replyToId      = parseLongSafe(p[5]);
                String replySender  = b64Dec(p[6]);
                String replyPreview = b64Dec(p[7]);
                String text         = p[8];
                boolean isSelf      = fromUser.equals(this.username);
                String convId       = "GROUP".equals(convKey) ? ChatUI.GROUP_ID : convKey;
                String label        = isSelf ? displayName : fromDN;
                String now          = java.time.LocalTime.now()
                        .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"));
                SwingUtilities.invokeLater(() ->
                        window.appendMessage(convId, label, text, isSelf, now, msgId, "",
                                false, replyToId, replySender, replyPreview, "delivered"));
            }

        } else if (line.startsWith("MSG_RECALLED:")) {
            String[] p = line.split(":", 3);
            if (p.length == 3) {
                String convId = "GROUP".equals(p[1]) ? ChatUI.GROUP_ID : p[1];
                long msgId = parseLongSafe(p[2]);
                SwingUtilities.invokeLater(() -> window.onMessageRecalled(convId, msgId));
            }

        } else if (line.startsWith("MSG_DELETED:")) {
            String[] p = line.split(":", 3);
            if (p.length == 3) {
                String convId = "GROUP".equals(p[1]) ? ChatUI.GROUP_ID : p[1];
                long msgId = parseLongSafe(p[2]);
                SwingUtilities.invokeLater(() -> window.onMessageDeletedForMe(convId, msgId));
            }

        } else if (line.startsWith("MSG_STATUS:")) {
            String[] p = line.split(":", 4);
            if (p.length == 4) {
                String convId = "GROUP".equals(p[1]) ? ChatUI.GROUP_ID : p[1];
                long msgId    = parseLongSafe(p[2]);
                String status = p[3].trim();
                SwingUtilities.invokeLater(() -> window.updateMessageDeliveryStatus(convId, msgId, status));
            }

        } else if (line.startsWith("CONV_SEEN:")) {
            String[] p = line.split(":", 4);
            if (p.length == 4) {
                String convId = "GROUP".equals(p[1]) ? ChatUI.GROUP_ID : p[1];
                long maxId    = parseLongSafe(p[3]);
                SwingUtilities.invokeLater(() -> window.markOwnMessagesSeenUpTo(convId, maxId));
            }

        } else if (line.startsWith("ROOMS_LIST:")) {
            String payload = line.substring(11);
            List<String[]> rooms = new ArrayList<>();
            if (!payload.isEmpty()) {
                for (String item : payload.split(";")) {
                    String[] parts = item.split("\\|", 3);
                    if (parts.length == 3) {
                        rooms.add(new String[]{parts[0], b64Dec(parts[1]), parts[2]});
                    }
                }
            }
            SwingUtilities.invokeLater(() -> window.updateRoomsList(rooms));

        } else if (line.startsWith("ROOM_CREATED:")) {
            String[] p = line.split(":", 4);
            if (p.length == 4) {
                String roomKey = p[1];
                String roomName = b64Dec(p[2]);
                List<String> members = new ArrayList<>();
                for (String m : p[3].split(",")) {
                    if (!m.trim().isEmpty()) members.add(m.trim());
                }
                SwingUtilities.invokeLater(() -> window.addOrUpdateRoom(roomKey, roomName, members));
            }

        } else if (line.startsWith("ROOM_LEFT:")) {
            String roomKey = line.substring(10).trim();
            SwingUtilities.invokeLater(() -> window.onRoomLeft(roomKey));

        } else if (line.startsWith("ROOM_MEMBER_LEFT:")) {
            String[] p = line.split(":", 5);
            if (p.length == 5) {
                String roomKey = p[1];
                String leftUser = p[2];
                String leftDN = b64Dec(p[3]);
                List<String> remaining = new ArrayList<>();
                for (String m : p[4].split(",")) {
                    if (!m.trim().isEmpty()) remaining.add(m.trim());
                }
                SwingUtilities.invokeLater(() -> window.onRoomMemberLeft(roomKey, leftUser, leftDN, remaining));
            }

        } else if (line.startsWith("ROOM_MEMBERS_ADDED:")) {
            // ROOM_MEMBERS_ADDED:<roomKey>:<adderUser>:<b64AdderDN>:<b64AddedDisplayNames>:<allMembersCsv>
            String[] p = line.split(":", 6);
            if (p.length == 6) {
                String roomKey = p[1];
                String adderUser = p[2];
                String adderDN = b64Dec(p[3]);
                String addedNames = b64Dec(p[4]);
                List<String> allMembers = new ArrayList<>();
                for (String m : p[5].split(",")) {
                    if (!m.trim().isEmpty()) allMembers.add(m.trim());
                }
                String label = (adderDN != null && !adderDN.isBlank()) ? adderDN : adderUser;
                SwingUtilities.invokeLater(() -> window.onRoomMembersAdded(roomKey, label, addedNames, allMembers));
            }

        } else if (line.startsWith("LAST_ROOM_PREVIEW:")) {
            String[] p = line.split(":", 6);
            if (p.length == 6) {
                String roomKey   = p[1];
                String fromUser  = p[2];
                String fromDN    = p[3];
                String sentAt    = p[4];
                String content   = p[5];
                boolean isSelf   = fromUser.equals(this.username);
                String senderLbl = isSelf ? displayName : fromDN;
                String timeOnly  = sentAt.contains(" ") ? sentAt.split(" ")[0].replace(".", ":") : sentAt;
                SwingUtilities.invokeLater(() ->
                        window.updateConversationPreview(roomKey, senderLbl, content, isSelf, timeOnly));
            }

        } else if (line.startsWith("ALL_USERS:")) {
            String payload = line.substring(10);
            List<String[]> users = new ArrayList<>();
            if (!payload.isEmpty()) {
                for (String entry : payload.split(",")) {
                    String[] parts = entry.split("\\|", 2);
                    if (parts.length == 2) {
                        users.add(new String[]{parts[0], parts[1]});
                        userDisplayMap.put(parts[1], parts[0]);
                    }
                }
            }
            SwingUtilities.invokeLater(() -> window.updateAllUsers(users));

        } else if (line.startsWith("PROFILE_UPDATED:")) {
            String[] p = line.split(":", 3);
            if (p.length == 3) {
                boolean ok = "OK".equals(p[1]);
                String val = b64Dec(p[2]);
                if (ok && !val.isEmpty()) {
                    this.displayName = val;
                    if (username != null) userDisplayMap.put(username, val);
                }
                SwingUtilities.invokeLater(() -> {
                    if (ok && window != null && !val.isEmpty()) {
                        window.updateSelfDisplayName(val);
                    }
                    BiConsumer<Boolean, String> l = profileUpdateListener;
                    if (l != null) l.accept(ok, val);
                });
            }

        } else if (line.startsWith("PASSWORD_CHANGED:")) {
            String[] p = line.split(":", 3);
            if (p.length == 3) {
                boolean ok = "OK".equals(p[1]);
                String msg = b64Dec(p[2]);
                SwingUtilities.invokeLater(() -> {
                    BiConsumer<Boolean, String> l = passwordChangeListener;
                    if (l != null) l.accept(ok, msg);
                });
            }

        } else if (line.startsWith("AVATAR_UPDATE:")) {
            String[] p = line.split(":", 3);
            if (p.length == 3) {
                String targetUser = p[1].trim();
                String b64        = p[2].trim();
                try {
                    byte[] bytes = Base64.getDecoder().decode(b64);
                    BufferedImage img = ImageIO.read(new ByteArrayInputStream(bytes));
                    if (img != null) {
                        SwingUtilities.invokeLater(() -> window.updateUserAvatar(targetUser, img));
                    }
                } catch (Exception ignored) {}
            }

        } else if (line.startsWith("CONV_PREFS:")) {
            String payload = line.substring(11);
            List<String[]> prefs = new ArrayList<>();
            if (!payload.isEmpty()) {
                for (String entry : payload.split(";")) {
                    String[] parts = entry.split("\\|", 3);
                    if (parts.length == 3) prefs.add(parts);
                }
            }
            SwingUtilities.invokeLater(() -> window.applyConvPrefs(prefs));

        } else if (line.startsWith("SERVER:")) {
            String msg = line.substring(7);
            SwingUtilities.invokeLater(() -> window.appendSystem(ChatUI.GROUP_ID, msg));

        } else if (line.startsWith("ADMIN_KICK:")) {
            String reason = b64Dec(line.substring(11));
            if (reason.isBlank()) reason = "Bạn đã bị ngắt kết nối bởi quản trị viên.";
            final String finalReason = reason;
            intentionalLogout = true;
            cleanupCallResources(CallState.ENDED);
            String prevUser = username != null ? username : "";
            ChatUI oldWindow = window;
            window = null;
            username = null;
            displayName = null;
            closeSocket();
            SwingUtilities.invokeLater(() -> {
                JOptionPane.showMessageDialog(oldWindow, finalReason, "Thông báo từ máy chủ", JOptionPane.WARNING_MESSAGE);
                if (oldWindow != null) oldWindow.dispose();
                intentionalLogout = false;
                showLogin(lastServerHost, lastServerPort, prevUser);
            });

        } else if (line.startsWith("ADMIN_NOTICE:")) {
            String[] p = line.split(":", 3);
            if (p.length == 3) {
                String convKey = p[1];
                String msg = b64Dec(p[2]);
                if (!msg.isBlank() && window != null) {
                    if ("POPUP".equals(convKey)) {
                        SwingUtilities.invokeLater(() -> {
                            window.appendSystem(ChatUI.GROUP_ID, "[Quản trị viên] " + msg);
                            JOptionPane.showMessageDialog(window, msg, "Thông báo từ Quản trị viên", JOptionPane.INFORMATION_MESSAGE);
                        });
                    } else {
                        String convId = "GROUP".equals(convKey) ? ChatUI.GROUP_ID : convKey;
                        SwingUtilities.invokeLater(() -> window.appendSystem(convId, "[Thông báo hệ thống] " + msg));
                    }
                }
            }

        } else if (line.startsWith("AVATAR_CLEARED:")) {
            String targetUser = line.substring(15).trim();
            if (!targetUser.isEmpty() && window != null) {
                SwingUtilities.invokeLater(() -> window.clearUserAvatar(targetUser));
            }

        } else if (line.startsWith("LAST_PM_PREVIEW:")) {
            String[] p = line.split(":", 6);
            if (p.length == 6) {
                String otherUser = p[1];
                String fromUser  = p[2];
                String fromDN    = p[3];
                String sentAt    = p[4];
                String content   = p[5];
                boolean isSelf   = fromUser.equals(this.username);
                String senderLbl = isSelf ? displayName : fromDN;
                String timeOnly  = sentAt.contains(" ") ? sentAt.split(" ")[0].replace(".", ":") : sentAt;
                SwingUtilities.invokeLater(() ->
                        window.updateConversationPreview(otherUser, senderLbl, content, isSelf, timeOnly));
            }

        } else if (line.startsWith("HISTORY_MSG_V3:")) {
            // HISTORY_MSG_V3:<convKey>:<id>:<fromUser>:<fromDN>:<sentAt>:<status>:<recalled>:<replyToId>:<b64ReplySender>:<b64ReplyPreview>:<reactions>:<content>
            String[] p = line.split(":", 13);
            if (p.length == 13) {
                String convKey      = p[1];
                long msgId          = parseLongSafe(p[2]);
                String fromUser     = p[3];
                String fromDN       = p[4];
                String sentAt       = p[5];
                String status       = p[6];
                boolean recalled    = "1".equals(p[7]);
                long replyToId      = parseLongSafe(p[8]);
                String replySender  = b64Dec(p[9]);
                String replyPreview = b64Dec(p[10]);
                String reactions    = p[11];
                String content      = p[12];
                boolean isSelf      = fromUser.equals(this.username);
                String convId       = "GROUP".equals(convKey) ? ChatUI.GROUP_ID : convKey;
                String label        = isSelf ? displayName : fromDN;

                if (!recalled && content.startsWith("[FILE_DATA]:")) {
                    String[] fp = content.split(":", 3);
                    if (fp.length == 3) {
                        String fileName = fp[1];
                        String b64      = fp[2];
                        restoreHistoryFile(convId, label, fileName, b64, isSelf, sentAt, msgId, reactions, status, false);
                    }
                } else {
                    String finalContent = recalled ? "[RECALLED]" : content;
                    SwingUtilities.invokeLater(() ->
                            window.appendMessage(convId, label, finalContent, isSelf, sentAt, msgId, reactions,
                                    recalled, replyToId, replySender, replyPreview, status));
                }
            }

        } else if (line.startsWith("HISTORY_MSG_V2:")) {
            // HISTORY_MSG_V2:<convKey>:<msgId>:<fromUser>:<fromDN>:<sentAt>:<reactions>:<content>
            String[] p = line.split(":", 8);
            if (p.length == 8) {
                String convKey   = p[1];
                long msgId       = parseLongSafe(p[2]);
                String fromUser  = p[3];
                String fromDN    = p[4];
                String sentAt    = p[5];
                String reactions = p[6];
                String content   = p[7];
                boolean isSelf   = fromUser.equals(this.username);
                String convId    = "GROUP".equals(convKey) ? ChatUI.GROUP_ID : convKey;
                String label     = isSelf ? displayName : fromDN;

                if (content.startsWith("[FILE_DATA]:")) {
                    String[] fp = content.split(":", 3);
                    if (fp.length == 3) {
                        String fileName = fp[1];
                        String b64      = fp[2];
                        restoreHistoryFile(convId, label, fileName, b64, isSelf, sentAt, msgId, reactions);
                    }
                } else {
                    SwingUtilities.invokeLater(() ->
                            window.appendMessage(convId, label, content, isSelf, sentAt, msgId, reactions));
                }
            }

        } else if (line.startsWith("HISTORY_MSG:")) {
            String[] p = line.split(":", 6);
            if (p.length == 6) {
                String convKey  = p[1];
                String fromUser = p[2];
                String fromDN   = p[3];
                String sentAt   = p[4];
                String content  = p[5];
                boolean isSelf  = fromUser.equals(this.username);
                String convId   = "GROUP".equals(convKey) ? ChatUI.GROUP_ID : convKey;
                String label    = isSelf ? displayName : fromDN;

                if (content.startsWith("[FILE_DATA]:")) {
                    String[] fp = content.split(":", 3);
                    if (fp.length == 3) {
                        String fileName = fp[1];
                        String b64      = fp[2];
                        restoreHistoryFile(convId, label, fileName, b64, isSelf, sentAt, -1L, "");
                    }
                } else {
                    SwingUtilities.invokeLater(() ->
                            window.appendMessage(convId, label, content, isSelf, sentAt));
                }
            }

        } else if (line.startsWith("HISTORY_END:")) {
            String convKey = line.substring(12);
            String convId  = "GROUP".equals(convKey) ? ChatUI.GROUP_ID : convKey;
            SwingUtilities.invokeLater(() ->
                    window.appendSystem(convId, "Lịch sử tin nhắn"));

        } else if (line.startsWith("USERS:")) {
            String payload = line.substring(6);
            String[] entries = payload.isEmpty() ? new String[0] : payload.split(",");
            List<String[]> pairs = new ArrayList<>();
            for (String entry : entries) {
                String[] parts = entry.split("\\|", 2);
                if (parts.length == 2) pairs.add(new String[]{parts[0], parts[1]});
            }
            userDisplayMap.clear();
            for (String[] pair : pairs) userDisplayMap.put(pair[1], pair[0]);
            SwingUtilities.invokeLater(() -> window.updateUserList(pairs));

        } else if (line.startsWith("FILE_DATA_ID:")) {
            // FILE_DATA_ID:<msgId>:<fromUser>:<toUser>:<fileName>:<b64>
            String[] p = line.split(":", 6);
            if (p.length == 6) {
                long msgId      = parseLongSafe(p[1]);
                String fromUser = p[2];
                String toUser   = p[3];
                String convId   = "ALL".equalsIgnoreCase(toUser) ? ChatUI.GROUP_ID
                        : (toUser.startsWith("ROOM_") ? toUser : fromUser);
                boolean isSelf  = fromUser.equals(this.username);
                receiveFile(convId, fromUser, p[4], p[5], isSelf, msgId);
            }

        } else if (line.startsWith("FILE_DATA:")) {
            String[] p = line.split(":", 5);
            if (p.length == 5) {
                String fromUser = p[1];
                String toUser   = p[2];
                String convId   = "ALL".equalsIgnoreCase(toUser) ? ChatUI.GROUP_ID
                        : (toUser.startsWith("ROOM_") ? toUser : fromUser);
                boolean isSelf  = fromUser.equals(this.username);
                receiveFile(convId, fromUser, p[3], p[4], isSelf, -1L);
            }

        } else if (line.startsWith("CALL_")) {
            handleIncomingCallSignal(line);
        }
    }

    private long parseLongSafe(String s) {
        try { return Long.parseLong(s.trim()); }
        catch (NumberFormatException e) { return -1L; }
    }

    private synchronized void handleIncomingCallSignal(String line) {
        if (line.startsWith("CALL_INCOMING:")) {
            String[] p = line.split(":", 7);
            if (p.length < 7) return;
            long callId = Long.parseLong(p[1]);
            String callerUser = p[2];
            String callerDN   = p[3];
            boolean isVideo   = "VIDEO".equalsIgnoreCase(p[4]);
            String callerIp   = p[5];
            int callerPort    = Integer.parseInt(p[6]);

            if (callState != CallState.IDLE) {
                sendLine("CALL_REJECT:" + callId);
                return;
            }

            currentCallId        = callId;
            callPeerUser         = callerUser;
            callPeerDisplay      = callerDN;
            currentVideoCall     = isVideo;
            pendingRemoteIp      = callerIp;
            pendingRemoteUdpPort = callerPort;
            callState            = CallState.RINGING;

            SwingUtilities.invokeLater(() -> {
                callWindow = new CallWindow(window, this, callId, callerUser, callerDN, isVideo, true);
                callWindow.setVisible(true);
            });
            startRingTimeoutTimer();

        } else if (line.startsWith("CALL_ACCEPTED:")) {
            String[] p = line.split(":", 4);
            if (p.length < 4) return;
            long callId = Long.parseLong(p[1]);
            if (callId != currentCallId || callState != CallState.CALLING) return;

            stopRingTimeoutTimer();
            String calleeIp = p[2];
            int calleePort  = Integer.parseInt(p[3]);
            callState = CallState.CONNECTING;

            if (callWindow != null) {
                callWindow.showConnectingState();
            }
            try {
                udpEngine.startHandshakeAndMedia(calleeIp, calleePort);
            } catch (UnknownHostException ex) {
                sendLine("CALL_END:" + callId);
                cleanupCallResources(CallState.FAILED);
            }

        } else if (line.startsWith("CALL_REJECTED:")) {
            long callId = Long.parseLong(line.substring(14).trim());
            if (callId != currentCallId) return;
            String peer = callPeerUser;
            String peerDN = callPeerDisplay;
            cleanupCallResources(CallState.REJECTED);
            SwingUtilities.invokeLater(() -> {
                if (window != null && peer != null) {
                    window.appendSystem(peer, peerDN + " đã từ chối cuộc gọi");
                }
                JOptionPane.showMessageDialog(window,
                        peerDN + " đã từ chối cuộc gọi.",
                        "Từ chối cuộc gọi", JOptionPane.INFORMATION_MESSAGE);
            });

        } else if (line.startsWith("CALL_BUSY:")) {
            String[] p = line.split(":", 3);
            long callId = Long.parseLong(p[1]);
            if (callId != currentCallId) return;
            String peer = callPeerUser;
            String peerDN = callPeerDisplay;
            cleanupCallResources(CallState.BUSY);
            SwingUtilities.invokeLater(() -> {
                if (window != null && peer != null) {
                    window.appendSystem(peer, peerDN + " đang bận");
                }
                JOptionPane.showMessageDialog(window,
                        peerDN + " hiện đang trong một cuộc gọi khác.",
                        "Người nhận đang bận", JOptionPane.WARNING_MESSAGE);
            });

        } else if (line.startsWith("CALL_OFFLINE:")) {
            String[] p = line.split(":", 3);
            long callId = Long.parseLong(p[1]);
            if (callId != currentCallId) return;
            String peerDN = callPeerDisplay;
            cleanupCallResources(CallState.FAILED);
            SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(window,
                    peerDN + " hiện không trực tuyến.",
                    "Không thể kết nối", JOptionPane.WARNING_MESSAGE));

        } else if (line.startsWith("CALL_CANCELLED:")) {
            long callId = Long.parseLong(line.substring(15).trim());
            if (callId != currentCallId) return;
            String peer = callPeerUser;
            String peerDN = callPeerDisplay;
            cleanupCallResources(CallState.CANCELLED);
            SwingUtilities.invokeLater(() -> {
                if (window != null && peer != null) {
                    window.appendSystem(peer, "Cuộc gọi nhỡ từ " + peerDN);
                }
            });

        } else if (line.startsWith("CALL_ENDED:")) {
            long callId = Long.parseLong(line.substring(11).trim());
            if (callId != currentCallId) return;
            String peer = callPeerUser;
            cleanupCallResources(CallState.ENDED);
            SwingUtilities.invokeLater(() -> {
                if (window != null && peer != null) {
                    window.appendSystem(peer, "Cuộc gọi đã kết thúc");
                }
            });
        }
    }

    private void receiveFile(String convId, String fromUser, String name, String b64, boolean isSelf, long msgId) {
        try {
            byte[] bytes = Base64.getDecoder().decode(b64);
            File   out   = resolveUniqueFile(downloadDir, name);
            Files.write(out.toPath(), bytes);
            String fromDN = userDisplayMap.getOrDefault(fromUser, fromUser);
            String now    = java.time.LocalTime.now()
                    .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"));
            SwingUtilities.invokeLater(() ->
                    window.appendFileCard(convId, fromDN, out.getName(), out.length(), out, isSelf, now, msgId, ""));
        } catch (IOException ex) {
            SwingUtilities.invokeLater(() ->
                    window.appendSystem(ChatUI.GROUP_ID, "Lỗi lưu tệp: " + ex.getMessage()));
        }
    }

    private void restoreHistoryFile(String convId, String senderLabel, String name, String b64,
                                    boolean isSelf, String sentAt, long msgId, String reactions) {
        restoreHistoryFile(convId, senderLabel, name, b64, isSelf, sentAt, msgId, reactions, "sent", false);
    }

    private void restoreHistoryFile(String convId, String senderLabel, String name, String b64,
                                    boolean isSelf, String sentAt, long msgId, String reactions,
                                    String status, boolean recalled) {
        try {
            byte[] bytes = Base64.getDecoder().decode(b64);
            File   out   = new File(downloadDir, name);
            if (!out.exists()) {
                Files.write(out.toPath(), bytes);
            }
            String timeOnly = sentAt.contains(" ") ? sentAt.split(" ")[0].replace(".", ":") : sentAt;
            SwingUtilities.invokeLater(() ->
                    window.appendFileCard(convId, senderLabel, out.getName(), out.length(), out,
                            isSelf, timeOnly, msgId, reactions, status, recalled));
        } catch (Exception ignored) {}
    }

    private File resolveUniqueFile(File dir, String name) {
        File f = new File(dir, name);
        if (!f.exists()) return f;
        String base = name.contains(".") ? name.substring(0, name.lastIndexOf('.')) : name;
        String ext  = name.contains(".") ? name.substring(name.lastIndexOf('.'))    : "";
        int i = 1;
        while (f.exists()) f = new File(dir, base + "_" + i++ + ext);
        return f;
    }
}