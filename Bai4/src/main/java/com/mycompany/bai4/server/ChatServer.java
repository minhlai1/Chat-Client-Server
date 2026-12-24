package com.mycompany.bai4.server;

import com.mycompany.bai4.client.ChatClient;
import com.mycompany.bai4.model.MessageStore;
import com.mycompany.bai4.model.MessageStore.Message;
import com.mycompany.bai4.model.UserStore;
import com.mycompany.bai4.ui.ServerAdminUI;

import javax.swing.SwingUtilities;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.*;

public class ChatServer {

    public static final int PORT = 9999;
    private static final DateTimeFormatter LOG_TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final int MAX_LOG_HISTORY = 2000;

    public record SessionInfo(String username, String displayName, String remoteIp, String connectedAt, String callStatus) {}
    public record ActiveCallInfo(long callId, String caller, String callee, String callType, String state) {}
    public record LogEntry(String time, String category, String message) {}

    public interface ServerEventListener {
        default void onServerStateChanged(boolean running, int port) {}
        default void onLog(LogEntry entry) {}
        default void onSessionsChanged() {}
        default void onCallsChanged() {}
        default void onDataChanged() {}
    }

    private final UserStore userStore = new UserStore();
    private final ConcurrentHashMap<String, ClientHandler> clients = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, CallSession> activeCalls = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Long> userCallMap = new ConcurrentHashMap<>();

    private final CopyOnWriteArrayList<ServerEventListener> listeners = new CopyOnWriteArrayList<>();
    private final Deque<LogEntry> logHistory = new ArrayDeque<>();

    private volatile ServerSocket serverSocket;
    private volatile Thread acceptThread;
    private volatile boolean running = false;
    private volatile int port = PORT;
    private volatile long startedAtMillis = 0L;

    private static class CallSession {
        final long callId;
        final String caller;
        final String callee;
        final String callType;
        final String callerIp;
        final int callerUdpPort;
        volatile String state;

        CallSession(long callId, String caller, String callee, String callType, String callerIp, int callerUdpPort) {
            this.callId = callId;
            this.caller = caller;
            this.callee = callee;
            this.callType = callType;
            this.callerIp = callerIp;
            this.callerUdpPort = callerUdpPort;
            this.state = "RINGING";
        }
    }

    public static void main(String[] args) throws IOException {
        if (args != null && args.length > 0 && "--headless".equalsIgnoreCase(args[0])) {
            new ChatServer().start();
            return;
        }
        System.setProperty("sun.java2d.dpiaware", "true");
        System.setProperty("awt.useSystemAAFontSettings", "on");
        System.setProperty("swing.aatext", "true");
        ChatClient.setupFlatLaf();
        SwingUtilities.invokeLater(() -> {
            ChatServer server = new ChatServer();
            ServerAdminUI adminUI = new ServerAdminUI(server);
            adminUI.setVisible(true);
            adminUI.startServerOnPort(PORT);
        });
    }

    public UserStore getUserStore() {
        return userStore;
    }

    public void addListener(ServerEventListener listener) {
        if (listener != null) listeners.addIfAbsent(listener);
    }

    public void removeListener(ServerEventListener listener) {
        listeners.remove(listener);
    }

    public boolean isRunning() {
        return running;
    }

    public int getPort() {
        return port;
    }

    public long getStartedAtMillis() {
        return startedAtMillis;
    }

    public List<LogEntry> getLogHistory() {
        synchronized (logHistory) {
            return new ArrayList<>(logHistory);
        }
    }

    void log(String category, String message) {
        String time = LocalTime.now().format(LOG_TIME_FMT);
        LogEntry entry = new LogEntry(time, category, message);
        synchronized (logHistory) {
            if (logHistory.size() >= MAX_LOG_HISTORY) logHistory.removeFirst();
            logHistory.addLast(entry);
        }
        System.out.printf("[%s %s] %s%n", time, category, message);
        for (ServerEventListener l : listeners) {
            try { l.onLog(entry); } catch (Exception ignored) {}
        }
    }

    private void notifyServerState() {
        for (ServerEventListener l : listeners) {
            try { l.onServerStateChanged(running, port); } catch (Exception ignored) {}
        }
    }

    private void notifySessionsChanged() {
        for (ServerEventListener l : listeners) {
            try { l.onSessionsChanged(); } catch (Exception ignored) {}
        }
    }

    private void notifyCallsChanged() {
        for (ServerEventListener l : listeners) {
            try { l.onCallsChanged(); } catch (Exception ignored) {}
        }
    }

    private void notifyDataChanged() {
        for (ServerEventListener l : listeners) {
            try { l.onDataChanged(); } catch (Exception ignored) {}
        }
    }

    public static String detectLocalLanIp() {
        try {
            Enumeration<NetworkInterface> ifaces = NetworkInterface.getNetworkInterfaces();
            while (ifaces != null && ifaces.hasMoreElements()) {
                NetworkInterface ni = ifaces.nextElement();
                if (!ni.isUp() || ni.isLoopback() || ni.isVirtual()) continue;
                Enumeration<InetAddress> addrs = ni.getInetAddresses();
                while (addrs.hasMoreElements()) {
                    InetAddress addr = addrs.nextElement();
                    if (addr instanceof Inet4Address v4 && !v4.isLoopbackAddress() && v4.isSiteLocalAddress()) {
                        return v4.getHostAddress();
                    }
                }
            }
        } catch (Exception ignored) {}
        return "127.0.0.1";
    }

    public synchronized void startAsync(int listenPort) throws IOException {
        if (running) return;
        ServerSocket ss = new ServerSocket(listenPort);
        this.serverSocket = ss;
        this.port = ss.getLocalPort();
        this.running = true;
        this.startedAtMillis = System.currentTimeMillis();

        Thread t = new Thread(() -> {
            while (running) {
                try {
                    Socket socket = ss.accept();
                    new Thread(new ClientHandler(socket)).start();
                } catch (IOException ex) {
                    if (running) {
                        log("ERROR", "Lỗi tiếp nhận kết nối: " + ex.getMessage());
                    }
                }
            }
        }, "ChatServer-Accept-" + this.port);
        t.setDaemon(false);
        this.acceptThread = t;
        t.start();

        log("SYSTEM", "Server đang lắng nghe trên cổng " + this.port + " (LAN: " + detectLocalLanIp() + ")");
        notifyServerState();
    }

    public synchronized void stopServer() {
        if (!running && serverSocket == null) return;
        running = false;
        startedAtMillis = 0L;

        ServerSocket ss = this.serverSocket;
        this.serverSocket = null;
        if (ss != null) {
            try { ss.close(); } catch (IOException ignored) {}
        }

        String kickPacket = "ADMIN_KICK:" + b64Enc("Máy chủ đã tạm dừng hoạt động.");
        List<ClientHandler> snapshot = new ArrayList<>(clients.values());
        clients.clear();
        activeCalls.clear();
        userCallMap.clear();
        for (ClientHandler h : snapshot) {
            h.sendLine(kickPacket);
            h.forceClose();
        }

        log("SYSTEM", "Server đã dừng lắng nghe trên cổng " + port + ".");
        notifyServerState();
        notifySessionsChanged();
        notifyCallsChanged();
    }

    public void start() throws IOException {
        startAsync(PORT);
        Thread t = acceptThread;
        if (t != null) {
            try {
                t.join();
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Telemetry & Admin API (chỉ phía Server)
    // ══════════════════════════════════════════════════════════════════════════

    public List<SessionInfo> getOnlineSessions() {
        List<SessionInfo> list = new ArrayList<>();
        for (Map.Entry<String, ClientHandler> e : clients.entrySet()) {
            ClientHandler h = e.getValue();
            Long callId = userCallMap.get(e.getKey());
            String callStatus = "Rảnh";
            if (callId != null) {
                CallSession s = activeCalls.get(callId);
                if (s != null) {
                    callStatus = s.callType + " (" + s.state + ")";
                }
            }
            list.add(new SessionInfo(h.username, h.displayName, h.remoteIp, h.connectedAt, callStatus));
        }
        list.sort(Comparator.comparing(SessionInfo::username, String.CASE_INSENSITIVE_ORDER));
        return list;
    }

    public List<ActiveCallInfo> getActiveCalls() {
        List<ActiveCallInfo> list = new ArrayList<>();
        for (CallSession s : activeCalls.values()) {
            list.add(new ActiveCallInfo(s.callId, s.caller, s.callee, s.callType, s.state));
        }
        list.sort(Comparator.comparingLong(ActiveCallInfo::callId).reversed());
        return list;
    }

    public boolean isUserOnline(String username) {
        return username != null && clients.containsKey(username);
    }

    public String getUserRemoteIp(String username) {
        ClientHandler h = username == null ? null : clients.get(username);
        return h != null ? h.remoteIp : "—";
    }

    public String adminCreateUser(String username, String password, String displayName) {
        String u = username == null ? "" : username.trim();
        String dn = displayName == null ? "" : displayName.trim();
        if (u.isEmpty() || !u.matches("[\\w\\-\\.]{2,30}")) {
            return "Tên đăng nhập chỉ gồm chữ, số, _ - . (2-30 ký tự).";
        }
        if (dn.isEmpty() || dn.length() > 60) {
            return "Tên hiển thị phải từ 1 đến 60 ký tự.";
        }
        if (password == null || password.length() < 6) {
            return "Mật khẩu phải có ít nhất 6 ký tự.";
        }
        if (!userStore.register(u, password, dn)) {
            return "Tên đăng nhập đã tồn tại hoặc không thể lưu vào CSDL.";
        }
        log("ADMIN", "Tạo tài khoản mới: " + u + " (" + dn + ")");
        broadcastAllRegisteredUsers();
        notifyDataChanged();
        return null;
    }

    public boolean adminUpdateDisplayName(String username, String newDisplayName) {
        if (username == null || username.isBlank() || newDisplayName == null) return false;
        String clean = newDisplayName.trim();
        if (clean.isEmpty() || clean.length() > 60) return false;
        if (!userStore.updateDisplayName(username, clean)) return false;

        ClientHandler h = clients.get(username);
        if (h != null) {
            h.displayName = clean;
            h.sendLine("PROFILE_UPDATED:OK:" + b64Enc(clean));
        }
        broadcastUserList();
        broadcastAllRegisteredUsers();
        log("ADMIN", "Đổi tên hiển thị của " + username + " -> " + clean);
        notifySessionsChanged();
        notifyDataChanged();
        return true;
    }

    public boolean adminResetPassword(String username, String newPassword) {
        if (!userStore.resetPassword(username, newPassword)) return false;
        log("ADMIN", "Đã đặt lại mật khẩu cho tài khoản: " + username);
        return true;
    }

    public boolean adminClearAvatar(String username) {
        if (!userStore.clearAvatar(username)) return false;
        broadcast("AVATAR_CLEARED:" + username, null);
        log("ADMIN", "Đã xóa ảnh đại diện của tài khoản: " + username);
        notifyDataChanged();
        return true;
    }

    public boolean adminSetUserLocked(String username, boolean locked) {
        if (!userStore.setLocked(username, locked)) return false;
        log("ADMIN", (locked ? "Khóa" : "Mở khóa") + " tài khoản: " + username);
        if (locked) {
            adminKickUser(username, "Tài khoản của bạn đã bị quản trị viên khóa.");
        }
        notifyDataChanged();
        return true;
    }

    public boolean adminDeleteUser(String username, boolean deleteMessages) {
        if (username == null || username.isBlank()) return false;
        adminKickUser(username, "Tài khoản của bạn đã bị quản trị viên xóa khỏi hệ thống.");
        if (!userStore.deleteUser(username, deleteMessages)) return false;
        broadcastUserList();
        broadcastAllRegisteredUsers();
        log("ADMIN", "Đã xóa tài khoản: " + username + (deleteMessages ? " (kèm tin nhắn)" : " (giữ tin nhắn)"));
        notifyDataChanged();
        return true;
    }

    public boolean adminKickUser(String username, String reason) {
        ClientHandler h = username == null ? null : clients.get(username);
        if (h == null) return false;
        String safeReason = (reason == null || reason.isBlank())
                ? "Bạn đã bị ngắt kết nối bởi quản trị viên."
                : reason.trim();
        h.sendLine("ADMIN_KICK:" + b64Enc(safeReason));
        boolean removed = clients.remove(username, h);
        h.forceClose();
        if (removed) {
            Long activeCallId = userCallMap.get(username);
            if (activeCallId != null) {
                CallSession s = activeCalls.get(activeCallId);
                releaseCallSession(activeCallId);
                if (s != null) {
                    String other = s.caller.equals(username) ? s.callee : s.caller;
                    sendTo(other, "CALL_ENDED:" + activeCallId);
                }
                notifyCallsChanged();
            }
            broadcast("SERVER:" + h.displayName + " đã bị quản trị viên ngắt kết nối.", null);
            broadcast("LEAVE:" + username, null);
            broadcastUserList();
            notifySessionsChanged();
        }
        log("ADMIN", "Ngắt kết nối client: " + username + " (" + safeReason + ")");
        return true;
    }

    public boolean adminEndCall(long callId) {
        CallSession s = activeCalls.get(callId);
        if (s == null) return false;
        releaseCallSession(callId);
        sendTo(s.caller, "CALL_ENDED:" + callId);
        sendTo(s.callee, "CALL_ENDED:" + callId);
        log("ADMIN", "Ngắt cuộc gọi #" + callId + " (" + s.caller + " <-> " + s.callee + ")");
        notifyCallsChanged();
        notifySessionsChanged();
        return true;
    }

    public int adminBroadcastNotice(String scope, String targetId, String message) {
        if (message == null || message.isBlank()) return 0;
        String cleanMsg = message.trim();
        String b64 = b64Enc(cleanMsg);
        int delivered = 0;

        if ("USER".equalsIgnoreCase(scope)) {
            if (targetId != null && clients.containsKey(targetId)) {
                sendTo(targetId, "ADMIN_NOTICE:POPUP:" + b64);
                delivered = 1;
            }
        } else if ("ROOM".equalsIgnoreCase(scope)) {
            if (targetId != null && targetId.startsWith("ROOM_")) {
                String packet = "ADMIN_NOTICE:" + targetId + ":" + b64;
                for (String m : MessageStore.getRoomMembers(targetId)) {
                    if (clients.containsKey(m)) {
                        sendTo(m, packet);
                        delivered++;
                    }
                }
            }
        } else {
            String packet = "ADMIN_NOTICE:GROUP:" + b64;
            for (ClientHandler h : clients.values()) {
                h.sendLine(packet);
                delivered++;
            }
        }
        log("ADMIN", "Gửi thông báo [" + scope + (targetId != null ? ":" + targetId : "")
                + "] tới " + delivered + " client: " + cleanMsg);
        return delivered;
    }

    public boolean adminRenameRoom(String roomKey, String newName) {
        if (roomKey == null || newName == null || newName.isBlank()) return false;
        String clean = newName.trim();
        if (!MessageStore.renameRoom(roomKey, clean)) return false;

        List<String> allMembers = MessageStore.getRoomMembers(roomKey);
        String packet = "ROOM_CREATED:" + roomKey + ":" + b64Enc(clean) + ":" + String.join(",", allMembers);
        for (String m : allMembers) {
            sendTo(m, packet);
        }
        log("ADMIN", "Đổi tên nhóm " + roomKey + " -> " + clean);
        notifyDataChanged();
        return true;
    }

    public List<String> adminAddRoomMembers(String roomKey, List<String> usernames) {
        if (roomKey == null || !roomKey.startsWith("ROOM_") || usernames == null || usernames.isEmpty()) {
            return List.of();
        }
        List<String> valid = new ArrayList<>();
        for (String u : usernames) {
            if (u != null && !u.isBlank() && userStore.exists(u.trim())) {
                valid.add(u.trim());
            }
        }
        if (valid.isEmpty()) return List.of();

        List<String> added = MessageStore.addRoomMembers(roomKey, valid);
        if (added.isEmpty()) return List.of();

        String roomName = MessageStore.getRoomName(roomKey);
        if (roomName == null || roomName.isBlank()) roomName = roomKey;
        List<String> allMembers = MessageStore.getRoomMembers(roomKey);
        String allCsv = String.join(",", allMembers);

        List<String> addedDisplay = new ArrayList<>();
        for (String u : added) addedDisplay.add(userStore.getDisplayName(u));

        Set<String> addedSet = new HashSet<>(added);
        String createdPacket = "ROOM_CREATED:" + roomKey + ":" + b64Enc(roomName) + ":" + allCsv;
        String addedPacket = "ROOM_MEMBERS_ADDED:" + roomKey + ":admin:"
                + b64Enc("Quản trị viên") + ":" + b64Enc(String.join(", ", addedDisplay)) + ":" + allCsv;

        for (String u : added) sendTo(u, createdPacket);
        for (String m : allMembers) {
            if (!addedSet.contains(m)) sendTo(m, addedPacket);
        }

        log("ADMIN", "Thêm thành viên vào nhóm " + roomKey + ": " + String.join(", ", added));
        notifyDataChanged();
        return added;
    }

    public boolean adminRemoveRoomMember(String roomKey, String username) {
        if (!MessageStore.removeRoomMember(roomKey, username)) return false;
        String dn = userStore.getDisplayName(username);
        sendTo(username, "ROOM_LEFT:" + roomKey);
        List<String> remaining = MessageStore.getRoomMembers(roomKey);
        String packet = "ROOM_MEMBER_LEFT:" + roomKey + ":" + username + ":" + b64Enc(dn) + ":"
                + String.join(",", remaining);
        for (String m : remaining) {
            sendTo(m, packet);
        }
        log("ADMIN", "Xóa thành viên " + username + " khỏi nhóm " + roomKey);
        notifyDataChanged();
        return true;
    }

    public boolean adminDissolveRoom(String roomKey) {
        List<String> prevMembers = MessageStore.dissolveRoom(roomKey);
        if (prevMembers.isEmpty() && MessageStore.getRoomName(roomKey) == null) return false;
        for (String m : prevMembers) {
            sendTo(m, "ROOM_LEFT:" + roomKey);
        }
        log("ADMIN", "Đã giải tán nhóm: " + roomKey);
        notifyDataChanged();
        return true;
    }

    public boolean adminRecallMessage(long msgId) {
        Message targetMsg = MessageStore.findMessageById(msgId);
        if (targetMsg == null) return false;
        if (!MessageStore.adminRecallMessage(msgId)) return false;

        if ("group".equalsIgnoreCase(targetMsg.type())) {
            broadcast("MSG_RECALLED:GROUP:" + msgId, null);
        } else if ("room".equalsIgnoreCase(targetMsg.type())) {
            sendToRoom(targetMsg.toUser(), "MSG_RECALLED:" + targetMsg.toUser() + ":" + msgId, null);
        } else {
            String u1 = targetMsg.fromUser();
            String u2 = targetMsg.toUser();
            if (u1 != null && u2 != null) {
                sendTo(u1, "MSG_RECALLED:" + u2 + ":" + msgId);
                if (!u2.equals(u1)) sendTo(u2, "MSG_RECALLED:" + u1 + ":" + msgId);
            }
        }
        log("ADMIN", "Đã thu hồi tin nhắn #" + msgId + " (từ " + targetMsg.fromUser() + ")");
        notifyDataChanged();
        return true;
    }

    public boolean adminHardDeleteMessage(long msgId) {
        Message targetMsg = MessageStore.findMessageById(msgId);
        if (targetMsg == null) return false;
        if (!MessageStore.adminHardDeleteMessage(msgId)) return false;

        if ("group".equalsIgnoreCase(targetMsg.type())) {
            broadcast("MSG_DELETED:GROUP:" + msgId, null);
        } else if ("room".equalsIgnoreCase(targetMsg.type())) {
            sendToRoom(targetMsg.toUser(), "MSG_DELETED:" + targetMsg.toUser() + ":" + msgId, null);
        } else {
            String u1 = targetMsg.fromUser();
            String u2 = targetMsg.toUser();
            if (u1 != null && u2 != null) {
                sendTo(u1, "MSG_DELETED:" + u2 + ":" + msgId);
                if (!u2.equals(u1)) sendTo(u2, "MSG_DELETED:" + u1 + ":" + msgId);
            }
        }
        log("ADMIN", "Đã xóa vĩnh viễn tin nhắn #" + msgId + " (từ " + targetMsg.fromUser() + ")");
        notifyDataChanged();
        return true;
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Routing & Broadcast Helpers
    // ══════════════════════════════════════════════════════════════════════════

    private void broadcast(String line, String excludeUser) {
        for (Map.Entry<String, ClientHandler> e : clients.entrySet()) {
            if (!e.getKey().equals(excludeUser)) e.getValue().sendLine(line);
        }
    }

    private void sendTo(String username, String line) {
        ClientHandler h = clients.get(username);
        if (h != null) h.sendLine(line);
    }

    private void sendToRoom(String roomKey, String line, String excludeUser) {
        List<String> members = MessageStore.getRoomMembers(roomKey);
        for (String m : members) {
            if (excludeUser != null && excludeUser.equals(m)) continue;
            sendTo(m, line);
        }
    }

    private boolean isAnyOtherRoomMemberOnline(String roomKey, String excludeUser) {
        List<String> members = MessageStore.getRoomMembers(roomKey);
        for (String m : members) {
            if (excludeUser != null && excludeUser.equals(m)) continue;
            if (clients.containsKey(m)) return true;
        }
        return false;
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

    private void broadcastUserList() {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, ClientHandler> e : clients.entrySet()) {
            if (sb.length() > 0) sb.append(",");
            String dn = userStore.getDisplayName(e.getKey());
            sb.append(dn).append("|").append(e.getKey());
        }
        String packet = "USERS:" + sb;
        for (ClientHandler h : clients.values()) h.sendLine(packet);
    }

    private void broadcastAllRegisteredUsers() {
        List<String[]> all = userStore.getAllUsers();
        StringBuilder sb = new StringBuilder();
        for (String[] u : all) {
            if (sb.length() > 0) sb.append(",");
            sb.append(u[0]).append("|").append(u[1]);
        }
        String packet = "ALL_USERS:" + sb;
        for (ClientHandler h : clients.values()) h.sendLine(packet);
    }

    private synchronized void releaseCallSession(long callId) {
        CallSession s = activeCalls.remove(callId);
        if (s != null) {
            userCallMap.remove(s.caller, callId);
            userCallMap.remove(s.callee, callId);
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Client Connection Handler
    // ══════════════════════════════════════════════════════════════════════════

    private class ClientHandler implements Runnable {
        private final Socket socket;
        private final String remoteIp;
        private final String connectedAt;
        private BufferedReader in;
        private PrintWriter out;
        private volatile String username;
        private volatile String displayName;

        ClientHandler(Socket socket) {
            this.socket = socket;
            this.remoteIp = socket.getInetAddress() != null ? socket.getInetAddress().getHostAddress() : "unknown";
            this.connectedAt = LocalTime.now().format(LOG_TIME_FMT);
        }

        void sendLine(String line) {
            PrintWriter w = this.out;
            if (w != null) w.println(line);
        }

        void forceClose() {
            try { socket.close(); } catch (IOException ignored) {}
        }

        @Override
        public void run() {
            try {
                in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
                out = new PrintWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8), true);

                if (!authenticate()) { socket.close(); return; }

                String joinLine = in.readLine();
                if (joinLine == null || !joinLine.startsWith("JOIN:")) { socket.close(); return; }
                if (!joinLine.substring(5).trim().equals(username)) { socket.close(); return; }

                String base = username;
                int suffix = 2;
                while (clients.containsKey(username)) username = base + "_" + suffix++;

                clients.put(username, this);
                log("AUTH", displayName + " (" + username + ") kết nối từ " + remoteIp);
                notifySessionsChanged();

                broadcast("SERVER:" + displayName + " đã tham gia phòng chat.", username);
                broadcastUserList();

                String line;
                while ((line = in.readLine()) != null) handleLine(line);

            } catch (IOException ignored) {
            } finally {
                cleanup();
            }
        }

        private boolean authenticate() throws IOException {
            String line = in.readLine();
            if (line == null) return false;

            if (line.startsWith("REGISTER:")) {
                String[] parts = line.substring(9).split(":", 3);
                if (parts.length < 3) { sendLine("AUTH_FAIL:Dữ liệu đăng ký không hợp lệ."); return false; }

                String user = parts[0].trim();
                String pwd = parts[1];
                String dn = parts[2].trim();

                if (user.isEmpty()) { sendLine("AUTH_FAIL:Tên đăng nhập không được để trống."); return false; }
                if (dn.isEmpty()) { sendLine("AUTH_FAIL:Tên người dùng không được để trống."); return false; }
                if (pwd.length() < 6) { sendLine("AUTH_FAIL:Mật khẩu phải có ít nhất 6 ký tự."); return false; }
                if (!user.matches("[\\w\\-\\.]{2,30}")) {
                    sendLine("AUTH_FAIL:Tên đăng nhập chỉ gồm chữ, số, _ - . (2-30 ký tự).");
                    return false;
                }
                if (!userStore.register(user, pwd, dn)) {
                    log("AUTH", "Đăng ký trùng tên đăng nhập: " + user + " (" + remoteIp + ")");
                    sendLine("AUTH_FAIL:Tên đăng nhập đã tồn tại.");
                    return false;
                }
                username = user;
                displayName = dn;
                userStore.recordLastLogin(user);
                sendLine("AUTH_OK:" + username + ":" + displayName);
                log("AUTH", "Đăng ký thành công: " + user + " (" + dn + ")");
                notifyDataChanged();
                return true;

            } else if (line.startsWith("LOGIN:")) {
                String[] parts = line.substring(6).split(":", 2);
                if (parts.length < 2) { sendLine("AUTH_FAIL:Dữ liệu đăng nhập không hợp lệ."); return false; }

                String user = parts[0].trim();
                String pwd = parts[1];

                if (!userStore.login(user, pwd)) {
                    log("AUTH", "Đăng nhập thất bại (sai mật khẩu/tài khoản): " + user + " từ " + remoteIp);
                    sendLine("AUTH_FAIL:Sai tên đăng nhập hoặc mật khẩu.");
                    return false;
                }
                if (userStore.isLocked(user)) {
                    log("AUTH", "Chặn đăng nhập tài khoản bị khóa: " + user + " từ " + remoteIp);
                    sendLine("AUTH_FAIL:Tài khoản đã bị quản trị viên khóa.");
                    return false;
                }
                if (clients.containsKey(user)) {
                    log("AUTH", "Từ chối đăng nhập trùng phiên: " + user);
                    sendLine("AUTH_FAIL:Tài khoản đang được sử dụng ở nơi khác.");
                    return false;
                }
                username = user;
                displayName = userStore.getDisplayName(user);
                userStore.recordLastLogin(user);
                sendLine("AUTH_OK:" + username + ":" + displayName);
                return true;

            } else {
                sendLine("AUTH_FAIL:Vui lòng đăng nhập hoặc đăng ký.");
                return false;
            }
        }

        private void handleLine(String line) {
            if (line.startsWith("MSG:")) {
                String[] p = line.split(":", 3);
                if (p.length == 3) {
                    String text = p[2];
                    String status = clients.size() > 1 ? "delivered" : "sent";
                    long msgId = MessageStore.saveGroupMessage(username, displayName, text, -1L, null, null, status);
                    sendLine("MSG_ACK:GROUP:" + msgId);
                    if ("delivered".equals(status)) sendLine("MSG_STATUS:GROUP:" + msgId + ":delivered");
                    broadcast("MSG_ID:" + msgId + ":" + username + ":" + displayName + ":" + text, username);
                    log("CHAT", "[Nhóm chung] " + username + ": " + previewForLog(text));
                    notifyDataChanged();
                }
            } else if (line.startsWith("PM:")) {
                String[] p = line.split(":", 4);
                if (p.length == 4) {
                    String toUser = p[2];
                    String text = p[3];
                    String status = clients.containsKey(toUser) ? "delivered" : "sent";
                    long msgId = MessageStore.savePrivateMessage(username, displayName, toUser, text, -1L, null, null, status);
                    sendLine("MSG_ACK:" + toUser + ":" + msgId);
                    if ("delivered".equals(status)) sendLine("MSG_STATUS:" + toUser + ":" + msgId + ":delivered");
                    sendTo(toUser, "PM_ID:" + msgId + ":" + username + ":" + displayName + ":" + text);
                    log("CHAT", "[1-1 " + username + " -> " + toUser + "]: " + previewForLog(text));
                    notifyDataChanged();
                }
            } else if (line.startsWith("ROOM_MSG:")) {
                String[] p = line.split(":", 3);
                if (p.length == 3) {
                    String roomKey = p[1].trim();
                    String text = p[2];
                    if (!MessageStore.isRoomMember(roomKey, username)) return;
                    String status = isAnyOtherRoomMemberOnline(roomKey, username) ? "delivered" : "sent";
                    long msgId = MessageStore.saveRoomMessage(roomKey, username, displayName, text, -1L, null, null, status);
                    sendLine("MSG_ACK:" + roomKey + ":" + msgId);
                    if ("delivered".equals(status)) sendLine("MSG_STATUS:" + roomKey + ":" + msgId + ":delivered");
                    sendToRoom(roomKey, "ROOM_MSG_ID:" + roomKey + ":" + msgId + ":" + username + ":" + displayName + ":" + text, username);
                    log("CHAT", "[" + roomKey + "] " + username + ": " + previewForLog(text));
                    notifyDataChanged();
                }
            } else if (line.startsWith("REPLY_MSG:")) {
                handleReplyCommand(line);
            } else if (line.startsWith("RECALL:")) {
                handleRecallCommand(line);
            } else if (line.startsWith("DELETE_FOR_ME:")) {
                handleDeleteForMeCommand(line);
            } else if (line.startsWith("CREATE_ROOM:")) {
                handleCreateRoomCommand(line);
            } else if (line.startsWith("LEAVE_ROOM:")) {
                handleLeaveRoomCommand(line.substring(11).trim());
            } else if (line.startsWith("ADD_ROOM_MEMBERS:")) {
                handleAddRoomMembersCommand(line);
            } else if (line.equals("GET_ALL_USERS")) {
                sendAllRegisteredUsers();
            } else if (line.startsWith("MARK_SEEN:")) {
                handleMarkSeenCommand(line.substring(10).trim());
            } else if (line.startsWith("SET_AVATAR:")) {
                String b64 = line.substring(11).trim();
                if (userStore.updateAvatar(username, b64)) {
                    broadcast("AVATAR_UPDATE:" + username + ":" + b64, null);
                    log("AUTH", username + " đã cập nhật ảnh đại diện.");
                    notifyDataChanged();
                }
            } else if (line.startsWith("UPDATE_PROFILE:")) {
                String newDn = b64Dec(line.substring(15).trim()).trim();
                if (newDn.isEmpty() || newDn.length() > 60) {
                    sendLine("PROFILE_UPDATED:FAIL:" + b64Enc("Tên hiển thị phải từ 1 đến 60 ký tự."));
                } else if (userStore.updateDisplayName(username, newDn)) {
                    this.displayName = newDn;
                    sendLine("PROFILE_UPDATED:OK:" + b64Enc(newDn));
                    broadcastUserList();
                    log("AUTH", username + " đổi tên hiển thị -> " + newDn);
                    notifySessionsChanged();
                    notifyDataChanged();
                } else {
                    sendLine("PROFILE_UPDATED:FAIL:" + b64Enc("Không thể cập nhật tên hiển thị."));
                }
            } else if (line.startsWith("CHANGE_PASSWORD:")) {
                String[] p = line.split(":", 3);
                if (p.length == 3) {
                    String oldPwd = b64Dec(p[1]);
                    String newPwd = b64Dec(p[2]);
                    if (newPwd.length() < 6) {
                        sendLine("PASSWORD_CHANGED:FAIL:" + b64Enc("Mật khẩu mới phải có ít nhất 6 ký tự."));
                    } else if (userStore.updatePassword(username, oldPwd, newPwd)) {
                        sendLine("PASSWORD_CHANGED:OK:" + b64Enc("Đổi mật khẩu thành công."));
                        log("AUTH", username + " đã đổi mật khẩu.");
                    } else {
                        sendLine("PASSWORD_CHANGED:FAIL:" + b64Enc("Mật khẩu hiện tại không đúng."));
                    }
                }
            } else if (line.startsWith("SET_CONV_PREF:")) {
                String[] p = line.split(":", 4);
                if (p.length == 4) {
                    String convId = p[1].trim();
                    boolean pinned = "1".equals(p[2].trim());
                    boolean muted = "1".equals(p[3].trim());
                    MessageStore.saveConvPref(username, convId, pinned, muted);
                }
            } else if (line.startsWith("REACT:")) {
                handleReactionCommand(line);
            } else if (line.equals("GET_HISTORY")) {
                sendAllAvatars();
                sendAllRegisteredUsers();
                sendConvPrefs();
                sendUserRooms();
                sendLatestRoomPreviews();
                sendGroupHistory();
                sendLatestPrivatePreviews();
            } else if (line.startsWith("GET_PM_HISTORY:")) {
                sendPrivateHistory(line.substring(15).trim());
            } else if (line.startsWith("GET_ROOM_HISTORY:")) {
                sendRoomHistory(line.substring(17).trim());
            } else if (line.startsWith("FILE_META:") || line.startsWith("FILE_DATA:")) {
                routeFilePacket(line);
            } else if (line.startsWith("CALL_")) {
                handleCallSignaling(line);
            }
        }

        private String previewForLog(String text) {
            if (text == null) return "";
            String single = text.replaceAll("\\s+", " ").trim();
            return single.length() > 70 ? single.substring(0, 70) + "..." : single;
        }

        private void handleReplyCommand(String line) {
            String[] p = line.split(":", 6);
            if (p.length < 6) return;
            String convTarget = p[1].trim();
            long replyToId;
            try {
                replyToId = Long.parseLong(p[2].trim());
            } catch (NumberFormatException e) {
                replyToId = -1L;
            }
            String b64Sender = p[3];
            String b64Preview = p[4];
            String replySender = b64Dec(b64Sender);
            String replyPreview = b64Dec(b64Preview);
            String text = p[5];

            if ("GROUP".equals(convTarget)) {
                String status = clients.size() > 1 ? "delivered" : "sent";
                long msgId = MessageStore.saveGroupMessage(
                        username, displayName, text, replyToId, replySender, replyPreview, status);
                sendLine("MSG_ACK:GROUP:" + msgId);
                if ("delivered".equals(status)) sendLine("MSG_STATUS:GROUP:" + msgId + ":delivered");
                String fwd = "REPLY_FWD:GROUP:" + msgId + ":" + username + ":" + displayName + ":"
                        + replyToId + ":" + b64Sender + ":" + b64Preview + ":" + text;
                broadcast(fwd, username);
            } else if (convTarget.startsWith("ROOM_")) {
                if (!MessageStore.isRoomMember(convTarget, username)) return;
                String status = isAnyOtherRoomMemberOnline(convTarget, username) ? "delivered" : "sent";
                long msgId = MessageStore.saveRoomMessage(
                        convTarget, username, displayName, text, replyToId, replySender, replyPreview, status);
                sendLine("MSG_ACK:" + convTarget + ":" + msgId);
                if ("delivered".equals(status)) sendLine("MSG_STATUS:" + convTarget + ":" + msgId + ":delivered");
                String fwd = "REPLY_FWD:" + convTarget + ":" + msgId + ":" + username + ":" + displayName + ":"
                        + replyToId + ":" + b64Sender + ":" + b64Preview + ":" + text;
                sendToRoom(convTarget, fwd, username);
            } else {
                String status = clients.containsKey(convTarget) ? "delivered" : "sent";
                long msgId = MessageStore.savePrivateMessage(
                        username, displayName, convTarget, text, replyToId, replySender, replyPreview, status);
                sendLine("MSG_ACK:" + convTarget + ":" + msgId);
                if ("delivered".equals(status)) sendLine("MSG_STATUS:" + convTarget + ":" + msgId + ":delivered");
                String fwd = "REPLY_FWD:" + username + ":" + msgId + ":" + username + ":" + displayName + ":"
                        + replyToId + ":" + b64Sender + ":" + b64Preview + ":" + text;
                sendTo(convTarget, fwd);
            }
            log("CHAT", "[Trả lời -> " + convTarget + "] " + username + ": " + previewForLog(text));
            notifyDataChanged();
        }

        private void handleRecallCommand(String line) {
            long msgId = parseCallId(line.substring(7));
            if (msgId <= 0) return;
            Message targetMsg = MessageStore.findMessageById(msgId);
            if (targetMsg == null) return;
            if (!MessageStore.recallMessage(msgId, username)) return;

            if ("group".equalsIgnoreCase(targetMsg.type())) {
                broadcast("MSG_RECALLED:GROUP:" + msgId, null);
            } else if ("room".equalsIgnoreCase(targetMsg.type())) {
                sendToRoom(targetMsg.toUser(), "MSG_RECALLED:" + targetMsg.toUser() + ":" + msgId, null);
            } else {
                String u1 = targetMsg.fromUser();
                String u2 = targetMsg.toUser();
                if (u1 != null && u2 != null) {
                    sendTo(u1, "MSG_RECALLED:" + u2 + ":" + msgId);
                    if (!u2.equals(u1)) sendTo(u2, "MSG_RECALLED:" + u1 + ":" + msgId);
                }
            }
            log("CHAT", username + " thu hồi tin nhắn #" + msgId);
            notifyDataChanged();
        }

        private void handleDeleteForMeCommand(String line) {
            long msgId = parseCallId(line.substring(14));
            if (msgId <= 0) return;
            Message targetMsg = MessageStore.findMessageById(msgId);
            if (targetMsg == null) return;
            if (!MessageStore.deleteMessageForUser(msgId, username)) return;

            String convKey;
            if ("group".equalsIgnoreCase(targetMsg.type())) {
                convKey = "GROUP";
            } else if ("room".equalsIgnoreCase(targetMsg.type())) {
                convKey = targetMsg.toUser();
            } else {
                convKey = username.equals(targetMsg.fromUser()) ? targetMsg.toUser() : targetMsg.fromUser();
            }
            sendLine("MSG_DELETED:" + convKey + ":" + msgId);
        }

        private void handleCreateRoomCommand(String line) {
            String[] p = line.split(":", 3);
            if (p.length < 3) return;
            String roomName = b64Dec(p[1]);
            List<String> members = new ArrayList<>();
            for (String m : p[2].split(",")) {
                if (!m.trim().isEmpty()) members.add(m.trim());
            }
            MessageStore.ChatRoom room = MessageStore.createRoom(roomName, username, members);
            if (room == null) return;

            String packet = "ROOM_CREATED:" + room.roomKey() + ":" + b64Enc(room.name()) + ":"
                    + String.join(",", room.members());
            for (String member : room.members()) {
                sendTo(member, packet);
            }
            log("CHAT", username + " tạo nhóm " + room.roomKey() + " (" + room.name() + ")");
            notifyDataChanged();
        }

        private void handleLeaveRoomCommand(String roomKey) {
            if (roomKey == null || !roomKey.startsWith("ROOM_")) return;
            if (!MessageStore.leaveRoom(roomKey, username)) return;

            sendLine("ROOM_LEFT:" + roomKey);
            List<String> remaining = MessageStore.getRoomMembers(roomKey);
            String packet = "ROOM_MEMBER_LEFT:" + roomKey + ":" + username + ":"
                    + b64Enc(displayName) + ":" + String.join(",", remaining);
            for (String member : remaining) {
                sendTo(member, packet);
            }
            log("CHAT", username + " rời nhóm " + roomKey);
            notifyDataChanged();
        }

        private void handleAddRoomMembersCommand(String line) {
            String[] p = line.split(":", 3);
            if (p.length < 3) return;
            String roomKey = p[1].trim();
            if (!roomKey.startsWith("ROOM_") || !MessageStore.isRoomMember(roomKey, username)) return;

            List<String> requested = new ArrayList<>();
            for (String m : p[2].split(",")) {
                String trimmed = m.trim();
                if (!trimmed.isEmpty() && userStore.exists(trimmed)) {
                    requested.add(trimmed);
                }
            }
            if (requested.isEmpty()) return;

            List<String> added = MessageStore.addRoomMembers(roomKey, requested);
            if (added.isEmpty()) return;

            String roomName = MessageStore.getRoomName(roomKey);
            if (roomName == null || roomName.isBlank()) roomName = roomKey;
            List<String> allMembers = MessageStore.getRoomMembers(roomKey);
            String allCsv = String.join(",", allMembers);

            List<String> addedDisplayList = new ArrayList<>();
            for (String u : added) {
                addedDisplayList.add(userStore.getDisplayName(u));
            }
            String addedDisplayNames = String.join(", ", addedDisplayList);

            Set<String> addedSet = new HashSet<>(added);
            String createdPacket = "ROOM_CREATED:" + roomKey + ":" + b64Enc(roomName) + ":" + allCsv;
            String addedPacket = "ROOM_MEMBERS_ADDED:" + roomKey + ":" + username + ":"
                    + b64Enc(displayName) + ":" + b64Enc(addedDisplayNames) + ":" + allCsv;

            for (String u : added) sendTo(u, createdPacket);
            for (String m : allMembers) {
                if (!addedSet.contains(m)) sendTo(m, addedPacket);
            }
            log("CHAT", username + " thêm " + addedDisplayNames + " vào nhóm " + roomKey);
            notifyDataChanged();
        }

        private void handleMarkSeenCommand(String convId) {
            if (convId == null || convId.isEmpty()) return;
            if ("GROUP".equals(convId)) {
                long maxId = MessageStore.markConversationSeen("group", null, username);
                if (maxId > 0) broadcast("CONV_SEEN:GROUP:" + username + ":" + maxId, username);
            } else if (convId.startsWith("ROOM_")) {
                if (!MessageStore.isRoomMember(convId, username)) return;
                long maxId = MessageStore.markConversationSeen("room", convId, username);
                if (maxId > 0) sendToRoom(convId, "CONV_SEEN:" + convId + ":" + username + ":" + maxId, username);
            } else {
                long maxId = MessageStore.markConversationSeen("private", convId, username);
                if (maxId > 0) sendTo(convId, "CONV_SEEN:" + username + ":" + username + ":" + maxId);
            }
        }

        private void handleReactionCommand(String line) {
            String[] p = line.split(":", 3);
            if (p.length < 3) return;
            long msgId;
            try {
                msgId = Long.parseLong(p[1].trim());
            } catch (NumberFormatException e) {
                return;
            }
            String emoji = p[2].trim();
            if (msgId <= 0 || emoji.isEmpty()) return;

            Message targetMsg = MessageStore.findMessageById(msgId);
            if (targetMsg == null || targetMsg.recalled()) return;

            String updatedSummary = MessageStore.toggleReaction(msgId, username, emoji);
            if ("group".equalsIgnoreCase(targetMsg.type())) {
                broadcast("REACTION_UPDATE:GROUP:" + msgId + ":" + updatedSummary, null);
            } else if ("room".equalsIgnoreCase(targetMsg.type())) {
                sendToRoom(targetMsg.toUser(), "REACTION_UPDATE:" + targetMsg.toUser() + ":" + msgId + ":" + updatedSummary, null);
            } else {
                String u1 = targetMsg.fromUser();
                String u2 = targetMsg.toUser();
                if (u1 != null && u2 != null) {
                    sendTo(u1, "REACTION_UPDATE:" + u2 + ":" + msgId + ":" + updatedSummary);
                    if (!u2.equals(u1)) sendTo(u2, "REACTION_UPDATE:" + u1 + ":" + msgId + ":" + updatedSummary);
                }
            }
        }

        private void handleCallSignaling(String line) {
            if (line.startsWith("CALL_REQ:")) {
                String[] p = line.split(":", 6);
                if (p.length < 6) return;
                long callId;
                int callerUdpPort;
                try {
                    callId = Long.parseLong(p[1]);
                    callerUdpPort = Integer.parseInt(p[5]);
                } catch (NumberFormatException e) { return; }

                String targetUser = p[2].trim();
                String callType = p[3].trim();
                String reportedIp = p[4].trim();
                String callerIp = resolveClientLanIp(reportedIp);

                if (targetUser.equals(username)) {
                    sendLine("CALL_FAIL:" + callId + ":Không thể tự gọi cho chính mình.");
                    return;
                }

                ClientHandler targetHandler = clients.get(targetUser);
                if (targetHandler == null) {
                    sendLine("CALL_OFFLINE:" + callId + ":" + targetUser);
                    return;
                }

                synchronized (ChatServer.this) {
                    if (userCallMap.containsKey(username) || userCallMap.containsKey(targetUser)) {
                        sendLine("CALL_BUSY:" + callId + ":" + targetUser);
                        return;
                    }
                    CallSession session = new CallSession(callId, username, targetUser, callType, callerIp, callerUdpPort);
                    activeCalls.put(callId, session);
                    userCallMap.put(username, callId);
                    userCallMap.put(targetUser, callId);
                }

                targetHandler.sendLine("CALL_INCOMING:" + callId + ":" + username + ":" + displayName
                        + ":" + callType + ":" + callerIp + ":" + callerUdpPort);
                log("CALL", username + " gọi " + callType + " tới " + targetUser + " (#" + callId + ")");
                notifyCallsChanged();
                notifySessionsChanged();

            } else if (line.startsWith("CALL_ACCEPT:")) {
                String[] p = line.split(":", 4);
                if (p.length < 4) return;
                long callId;
                int calleeUdpPort;
                try {
                    callId = Long.parseLong(p[1]);
                    calleeUdpPort = Integer.parseInt(p[3]);
                } catch (NumberFormatException e) { return; }

                CallSession session = activeCalls.get(callId);
                if (session == null || !session.callee.equals(username)) return;

                String calleeIp = resolveClientLanIp(p[2].trim());
                session.state = "ACCEPTED";
                sendTo(session.caller, "CALL_ACCEPTED:" + callId + ":" + calleeIp + ":" + calleeUdpPort);
                log("CALL", username + " chấp nhận cuộc gọi #" + callId);
                notifyCallsChanged();
                notifySessionsChanged();

            } else if (line.startsWith("CALL_REJECT:")) {
                long callId = parseCallId(line.substring(12));
                CallSession session = activeCalls.get(callId);
                if (session != null && session.callee.equals(username)) {
                    releaseCallSession(callId);
                    sendTo(session.caller, "CALL_REJECTED:" + callId);
                    log("CALL", username + " từ chối cuộc gọi #" + callId);
                    notifyCallsChanged();
                    notifySessionsChanged();
                }

            } else if (line.startsWith("CALL_CANCEL:")) {
                long callId = parseCallId(line.substring(12));
                CallSession session = activeCalls.get(callId);
                if (session != null && session.caller.equals(username)) {
                    releaseCallSession(callId);
                    sendTo(session.callee, "CALL_CANCELLED:" + callId);
                    log("CALL", username + " hủy cuộc gọi #" + callId);
                    notifyCallsChanged();
                    notifySessionsChanged();
                }

            } else if (line.startsWith("CALL_END:")) {
                long callId = parseCallId(line.substring(9));
                CallSession session = activeCalls.get(callId);
                if (session != null && (session.caller.equals(username) || session.callee.equals(username))) {
                    releaseCallSession(callId);
                    String other = session.caller.equals(username) ? session.callee : session.caller;
                    sendTo(other, "CALL_ENDED:" + callId);
                    log("CALL", username + " kết thúc cuộc gọi #" + callId);
                    notifyCallsChanged();
                    notifySessionsChanged();
                }
            }
        }

        private long parseCallId(String s) {
            try { return Long.parseLong(s.trim()); }
            catch (NumberFormatException e) { return -1L; }
        }

        private String resolveClientLanIp(String reportedIp) {
            if (!"127.0.0.1".equals(remoteIp) && !"0:0:0:0:0:0:0:1".equals(remoteIp)) {
                return remoteIp;
            }
            return reportedIp;
        }

        private void sendAllAvatars() {
            Map<String, String> avatars = userStore.getAllAvatars();
            for (var entry : avatars.entrySet()) {
                sendLine("AVATAR_UPDATE:" + entry.getKey() + ":" + entry.getValue());
            }
        }

        private void sendAllRegisteredUsers() {
            List<String[]> all = userStore.getAllUsers();
            StringBuilder sb = new StringBuilder();
            for (String[] u : all) {
                if (sb.length() > 0) sb.append(",");
                sb.append(u[0]).append("|").append(u[1]);
            }
            sendLine("ALL_USERS:" + sb);
        }

        private void sendConvPrefs() {
            List<MessageStore.ConvPref> prefs = MessageStore.loadConvPrefs(username);
            if (prefs.isEmpty()) return;
            StringBuilder sb = new StringBuilder();
            for (var pref : prefs) {
                if (sb.length() > 0) sb.append(";");
                sb.append(pref.convId()).append("|")
                        .append(pref.pinned() ? "1" : "0").append("|")
                        .append(pref.muted() ? "1" : "0");
            }
            sendLine("CONV_PREFS:" + sb);
        }

        private void sendUserRooms() {
            List<MessageStore.ChatRoom> rooms = MessageStore.loadRoomsForUser(username);
            if (rooms.isEmpty()) return;
            StringBuilder sb = new StringBuilder();
            for (var r : rooms) {
                if (sb.length() > 0) sb.append(";");
                sb.append(r.roomKey()).append("|")
                        .append(b64Enc(r.name())).append("|")
                        .append(String.join(",", r.members()));
            }
            sendLine("ROOMS_LIST:" + sb);
        }

        private void sendLatestRoomPreviews() {
            List<Message> latestList = MessageStore.loadLatestRoomMessagesForUser(username);
            for (Message msg : latestList) {
                String roomKey = msg.toUser();
                if (roomKey == null || roomKey.isEmpty()) continue;
                String previewContent = msg.recalled() ? "[RECALLED]" : sanitizePreviewContent(msg.content());
                sendLine("LAST_ROOM_PREVIEW:" + roomKey + ":" + msg.fromUser() + ":"
                        + msg.fromDisplay() + ":" + msg.sentAt() + ":" + previewContent);
            }
        }

        private String sanitizePreviewContent(String content) {
            if (content != null && content.startsWith("[FILE_DATA]:")) {
                String[] fp = content.split(":", 3);
                if (fp.length >= 2) return "[FILE_DATA]:" + fp[1];
            }
            return content == null ? "" : content;
        }

        private void sendHistoryV3(String convKey, List<Message> history) {
            if (history.isEmpty()) return;
            sendLine("HISTORY_START:" + convKey);
            for (Message msg : history) {
                sendLine("HISTORY_MSG_V3:" + convKey + ":" + msg.id() + ":" + msg.fromUser() + ":"
                        + msg.fromDisplay() + ":" + msg.sentAt() + ":" + msg.deliveryStatus() + ":"
                        + (msg.recalled() ? "1" : "0") + ":" + msg.replyToId() + ":"
                        + b64Enc(msg.replySender()) + ":" + b64Enc(msg.replyPreview()) + ":"
                        + msg.reactions() + ":" + msg.content());
            }
            sendLine("HISTORY_END:" + convKey);
        }

        private void sendGroupHistory() {
            sendHistoryV3("GROUP", MessageStore.loadGroupHistory(username));
        }

        private void sendLatestPrivatePreviews() {
            List<Message> latestList = MessageStore.loadLatestPrivateMessagesForUser(username);
            for (Message msg : latestList) {
                String otherUser = msg.fromUser().equals(username) ? msg.toUser() : msg.fromUser();
                if (otherUser == null || otherUser.isEmpty()) continue;

                String previewContent = msg.recalled() ? "[RECALLED]" : sanitizePreviewContent(msg.content());
                sendLine("LAST_PM_PREVIEW:" + otherUser + ":" + msg.fromUser() + ":"
                        + msg.fromDisplay() + ":" + msg.sentAt() + ":" + previewContent);
            }
        }

        private void sendPrivateHistory(String otherUser) {
            long maxDelivered = MessageStore.markPendingPrivateDelivered(otherUser, username);
            if (maxDelivered > 0) {
                sendTo(otherUser, "MSG_STATUS:" + username + ":" + maxDelivered + ":delivered");
            }
            sendHistoryV3(otherUser, MessageStore.loadPrivateHistory(username, otherUser));
        }

        private void sendRoomHistory(String roomKey) {
            if (!MessageStore.isRoomMember(roomKey, username)) return;
            sendHistoryV3(roomKey, MessageStore.loadRoomHistory(roomKey, username));
        }

        private void routeFilePacket(String line) {
            String[] parts = line.split(":", 5);
            if (parts.length < 4) return;
            String to = parts[2];

            if (line.startsWith("FILE_DATA:") && parts.length == 5) {
                String fileName = parts[3];
                String b64Data = parts[4];
                String dbContent = "[FILE_DATA]:" + fileName + ":" + b64Data;
                long msgId;
                if ("ALL".equalsIgnoreCase(to)) {
                    String status = clients.size() > 1 ? "delivered" : "sent";
                    msgId = MessageStore.saveGroupMessage(username, displayName, dbContent, -1L, null, null, status);
                    sendLine("MSG_ACK:GROUP:" + msgId);
                    if ("delivered".equals(status)) sendLine("MSG_STATUS:GROUP:" + msgId + ":delivered");
                    broadcast("FILE_DATA_ID:" + msgId + ":" + username + ":" + to + ":" + fileName + ":" + b64Data, username);
                } else if (to.startsWith("ROOM_")) {
                    if (!MessageStore.isRoomMember(to, username)) return;
                    String status = isAnyOtherRoomMemberOnline(to, username) ? "delivered" : "sent";
                    msgId = MessageStore.saveRoomMessage(to, username, displayName, dbContent, -1L, null, null, status);
                    sendLine("MSG_ACK:" + to + ":" + msgId);
                    if ("delivered".equals(status)) sendLine("MSG_STATUS:" + to + ":" + msgId + ":delivered");
                    sendToRoom(to, "FILE_DATA_ID:" + msgId + ":" + username + ":" + to + ":" + fileName + ":" + b64Data, username);
                } else {
                    String status = clients.containsKey(to) ? "delivered" : "sent";
                    msgId = MessageStore.savePrivateMessage(username, displayName, to, dbContent, -1L, null, null, status);
                    sendLine("MSG_ACK:" + to + ":" + msgId);
                    if ("delivered".equals(status)) sendLine("MSG_STATUS:" + to + ":" + msgId + ":delivered");
                    sendTo(to, "FILE_DATA_ID:" + msgId + ":" + username + ":" + to + ":" + fileName + ":" + b64Data);
                }
                log("CHAT", "[Tệp -> " + to + "] " + username + " gửi \"" + fileName + "\"");
                notifyDataChanged();
                return;
            }

            if ("ALL".equalsIgnoreCase(to)) broadcast(line, username);
            else if (to.startsWith("ROOM_")) sendToRoom(to, line, username);
            else sendTo(to, line);
        }

        private void cleanup() {
            if (username != null) {
                boolean callCleared = false;
                Long activeCallId = userCallMap.get(username);
                if (activeCallId != null) {
                    CallSession s = activeCalls.get(activeCallId);
                    releaseCallSession(activeCallId);
                    callCleared = true;
                    if (s != null) {
                        String other = s.caller.equals(username) ? s.callee : s.caller;
                        sendTo(other, "CALL_ENDED:" + activeCallId);
                    }
                }

                if (clients.remove(username, this)) {
                    log("AUTH", displayName + " (" + username + ") ngắt kết nối.");
                    broadcast("SERVER:" + displayName + " đã rời phòng chat.", null);
                    broadcast("LEAVE:" + username, null);
                    broadcastUserList();
                }
                notifySessionsChanged();
                if (callCleared) notifyCallsChanged();
            }
            try { socket.close(); } catch (IOException ignored) {}
        }
    }
}
