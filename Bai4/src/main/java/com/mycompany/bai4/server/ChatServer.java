package com.mycompany.bai4.server;

import com.mycompany.bai4.model.UserStore;
import com.mycompany.bai4.model.MessageStore;
import com.mycompany.bai4.model.MessageStore.Message;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

public class ChatServer {

    public static final int PORT = 9999;

    private final UserStore userStore = new UserStore();
    private final ConcurrentHashMap<String, ClientHandler> clients = new ConcurrentHashMap<>();

    private final ConcurrentHashMap<Long, CallSession> activeCalls = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Long> userCallMap      = new ConcurrentHashMap<>();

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
        new ChatServer().start();
    }

    public void start() throws IOException {
        ServerSocket serverSocket = new ServerSocket(PORT);
        System.out.println("[Server] Đang lắng nghe trên cổng " + PORT);
        while (true) {
            Socket socket = serverSocket.accept();
            new Thread(new ClientHandler(socket)).start();
        }
    }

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

    private synchronized void releaseCallSession(long callId) {
        CallSession s = activeCalls.remove(callId);
        if (s != null) {
            userCallMap.remove(s.caller, callId);
            userCallMap.remove(s.callee, callId);
        }
    }

    private class ClientHandler implements Runnable {
        private final Socket socket;
        private BufferedReader in;
        private PrintWriter    out;
        private String username;
        private String displayName;

        ClientHandler(Socket socket) { this.socket = socket; }

        void sendLine(String line) { if (out != null) out.println(line); }

        @Override
        public void run() {
            try {
                in  = new BufferedReader(new InputStreamReader(socket.getInputStream(),  StandardCharsets.UTF_8));
                out = new PrintWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8), true);

                if (!authenticate()) { socket.close(); return; }

                String joinLine = in.readLine();
                if (joinLine == null || !joinLine.startsWith("JOIN:")) { socket.close(); return; }
                if (!joinLine.substring(5).trim().equals(username))    { socket.close(); return; }

                String base = username; int suffix = 2;
                while (clients.containsKey(username)) username = base + "_" + suffix++;

                clients.put(username, this);
                System.out.printf("[Server] %s (%s) kết nối từ %s%n",
                        displayName, username, socket.getInetAddress());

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
                String pwd  = parts[1];
                String dn   = parts[2].trim();

                if (user.isEmpty()) { sendLine("AUTH_FAIL:Tên đăng nhập không được để trống."); return false; }
                if (dn.isEmpty())   { sendLine("AUTH_FAIL:Tên người dùng không được để trống."); return false; }
                if (pwd.length() < 6) { sendLine("AUTH_FAIL:Mật khẩu phải có ít nhất 6 ký tự."); return false; }
                if (!user.matches("[\\w\\-\\.]{2,30}")) {
                    sendLine("AUTH_FAIL:Tên đăng nhập chỉ gồm chữ, số, _ - . (2-30 ký tự).");
                    return false;
                }
                if (!userStore.register(user, pwd, dn)) {
                    sendLine("AUTH_FAIL:Tên đăng nhập đã tồn tại.");
                    return false;
                }
                username    = user;
                displayName = dn;
                sendLine("AUTH_OK:" + username + ":" + displayName);
                return true;

            } else if (line.startsWith("LOGIN:")) {
                String[] parts = line.substring(6).split(":", 2);
                if (parts.length < 2) { sendLine("AUTH_FAIL:Dữ liệu đăng nhập không hợp lệ."); return false; }

                String user = parts[0].trim();
                String pwd  = parts[1];

                if (!userStore.login(user, pwd)) {
                    sendLine("AUTH_FAIL:Sai tên đăng nhập hoặc mật khẩu.");
                    return false;
                }
                if (clients.containsKey(user)) {
                    sendLine("AUTH_FAIL:Tài khoản đang được sử dụng ở nơi khác.");
                    return false;
                }
                username    = user;
                displayName = userStore.getDisplayName(user);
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
                    String text  = p[2];
                    String status = clients.size() > 1 ? "delivered" : "sent";
                    long msgId   = MessageStore.saveGroupMessage(username, displayName, text, -1L, null, null, status);
                    sendLine("MSG_ACK:GROUP:" + msgId);
                    if ("delivered".equals(status)) {
                        sendLine("MSG_STATUS:GROUP:" + msgId + ":delivered");
                    }
                    String forwardLine = "MSG_ID:" + msgId + ":" + username + ":" + displayName + ":" + text;
                    broadcast(forwardLine, username);
                }
            } else if (line.startsWith("PM:")) {
                String[] p = line.split(":", 4);
                if (p.length == 4) {
                    String toUser = p[2];
                    String text   = p[3];
                    String status = clients.containsKey(toUser) ? "delivered" : "sent";
                    long msgId    = MessageStore.savePrivateMessage(username, displayName, toUser, text, -1L, null, null, status);
                    sendLine("MSG_ACK:" + toUser + ":" + msgId);
                    if ("delivered".equals(status)) {
                        sendLine("MSG_STATUS:" + toUser + ":" + msgId + ":delivered");
                    }
                    String forwardLine = "PM_ID:" + msgId + ":" + username + ":" + displayName + ":" + text;
                    sendTo(toUser, forwardLine);
                }
            } else if (line.startsWith("ROOM_MSG:")) {
                String[] p = line.split(":", 3);
                if (p.length == 3) {
                    String roomKey = p[1].trim();
                    String text    = p[2];
                    if (!MessageStore.isRoomMember(roomKey, username)) return;
                    String status = isAnyOtherRoomMemberOnline(roomKey, username) ? "delivered" : "sent";
                    long msgId    = MessageStore.saveRoomMessage(roomKey, username, displayName, text, -1L, null, null, status);
                    sendLine("MSG_ACK:" + roomKey + ":" + msgId);
                    if ("delivered".equals(status)) {
                        sendLine("MSG_STATUS:" + roomKey + ":" + msgId + ":delivered");
                    }
                    String forward = "ROOM_MSG_ID:" + roomKey + ":" + msgId + ":" + username + ":" + displayName + ":" + text;
                    sendToRoom(roomKey, forward, username);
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
                }
            } else if (line.startsWith("UPDATE_PROFILE:")) {
                String newDn = b64Dec(line.substring(15).trim()).trim();
                if (newDn.isEmpty() || newDn.length() > 60) {
                    sendLine("PROFILE_UPDATED:FAIL:" + b64Enc("Tên hiển thị phải từ 1 đến 60 ký tự."));
                } else if (userStore.updateDisplayName(username, newDn)) {
                    this.displayName = newDn;
                    sendLine("PROFILE_UPDATED:OK:" + b64Enc(newDn));
                    broadcastUserList();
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
                    } else {
                        sendLine("PASSWORD_CHANGED:FAIL:" + b64Enc("Mật khẩu hiện tại không đúng."));
                    }
                }
            } else if (line.startsWith("SET_CONV_PREF:")) {
                String[] p = line.split(":", 4);
                if (p.length == 4) {
                    String convId = p[1].trim();
                    boolean pinned = "1".equals(p[2].trim());
                    boolean muted  = "1".equals(p[3].trim());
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
                String otherUser = line.substring(15).trim();
                sendPrivateHistory(otherUser);
            } else if (line.startsWith("GET_ROOM_HISTORY:")) {
                String roomKey = line.substring(17).trim();
                sendRoomHistory(roomKey);
            } else if (line.startsWith("FILE_META:") || line.startsWith("FILE_DATA:")) {
                routeFilePacket(line);
            } else if (line.startsWith("CALL_")) {
                handleCallSignaling(line);
            }
        }

        private void handleReplyCommand(String line) {
            // REPLY_MSG:<convTarget>:<replyToId>:<b64ReplySender>:<b64ReplyPreview>:<text>
            String[] p = line.split(":", 6);
            if (p.length < 6) return;
            String convTarget = p[1].trim();
            long replyToId;
            try {
                replyToId = Long.parseLong(p[2].trim());
            } catch (NumberFormatException e) {
                replyToId = -1L;
            }
            String b64Sender  = p[3];
            String b64Preview = p[4];
            String replySender  = b64Dec(b64Sender);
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
                    if (!u2.equals(u1)) {
                        sendTo(u2, "MSG_RECALLED:" + u1 + ":" + msgId);
                    }
                }
            }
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
            // CREATE_ROOM:<b64RoomName>:<membersCsv>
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
        }

        private void handleAddRoomMembersCommand(String line) {
            // ADD_ROOM_MEMBERS:<roomKey>:<membersCsv>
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

            for (String u : added) {
                sendTo(u, createdPacket);
            }
            for (String m : allMembers) {
                if (!addedSet.contains(m)) {
                    sendTo(m, addedPacket);
                }
            }
        }

        private void handleMarkSeenCommand(String convId) {
            if (convId == null || convId.isEmpty()) return;
            if ("GROUP".equals(convId)) {
                long maxId = MessageStore.markConversationSeen("group", null, username);
                if (maxId > 0) {
                    broadcast("CONV_SEEN:GROUP:" + username + ":" + maxId, username);
                }
            } else if (convId.startsWith("ROOM_")) {
                if (!MessageStore.isRoomMember(convId, username)) return;
                long maxId = MessageStore.markConversationSeen("room", convId, username);
                if (maxId > 0) {
                    sendToRoom(convId, "CONV_SEEN:" + convId + ":" + username + ":" + maxId, username);
                }
            } else {
                long maxId = MessageStore.markConversationSeen("private", convId, username);
                if (maxId > 0) {
                    sendTo(convId, "CONV_SEEN:" + username + ":" + username + ":" + maxId);
                }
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
                String packet = "REACTION_UPDATE:GROUP:" + msgId + ":" + updatedSummary;
                broadcast(packet, null);
            } else if ("room".equalsIgnoreCase(targetMsg.type())) {
                String packet = "REACTION_UPDATE:" + targetMsg.toUser() + ":" + msgId + ":" + updatedSummary;
                sendToRoom(targetMsg.toUser(), packet, null);
            } else {
                String u1 = targetMsg.fromUser();
                String u2 = targetMsg.toUser();
                if (u1 != null && u2 != null) {
                    sendTo(u1, "REACTION_UPDATE:" + u2 + ":" + msgId + ":" + updatedSummary);
                    if (!u2.equals(u1)) {
                        sendTo(u2, "REACTION_UPDATE:" + u1 + ":" + msgId + ":" + updatedSummary);
                    }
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
                String callType   = p[3].trim();
                String reportedIp = p[4].trim();
                String callerIp   = resolveClientLanIp(reportedIp);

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

            } else if (line.startsWith("CALL_REJECT:")) {
                long callId = parseCallId(line.substring(12));
                CallSession session = activeCalls.get(callId);
                if (session != null && session.callee.equals(username)) {
                    releaseCallSession(callId);
                    sendTo(session.caller, "CALL_REJECTED:" + callId);
                }

            } else if (line.startsWith("CALL_CANCEL:")) {
                long callId = parseCallId(line.substring(12));
                CallSession session = activeCalls.get(callId);
                if (session != null && session.caller.equals(username)) {
                    releaseCallSession(callId);
                    sendTo(session.callee, "CALL_CANCELLED:" + callId);
                }

            } else if (line.startsWith("CALL_END:")) {
                long callId = parseCallId(line.substring(9));
                CallSession session = activeCalls.get(callId);
                if (session != null && (session.caller.equals(username) || session.callee.equals(username))) {
                    releaseCallSession(callId);
                    String other = session.caller.equals(username) ? session.callee : session.caller;
                    sendTo(other, "CALL_ENDED:" + callId);
                }
            }
        }

        private long parseCallId(String s) {
            try { return Long.parseLong(s.trim()); }
            catch (NumberFormatException e) { return -1L; }
        }

        private String resolveClientLanIp(String reportedIp) {
            String socketRemoteIp = socket.getInetAddress().getHostAddress();
            if (!"127.0.0.1".equals(socketRemoteIp) && !"0:0:0:0:0:0:0:1".equals(socketRemoteIp)) {
                return socketRemoteIp;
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
                if (fp.length >= 2) {
                    return "[FILE_DATA]:" + fp[1];
                }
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
            List<Message> history = MessageStore.loadGroupHistory(username);
            sendHistoryV3("GROUP", history);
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
            List<Message> history = MessageStore.loadPrivateHistory(username, otherUser);
            sendHistoryV3(otherUser, history);
        }

        private void sendRoomHistory(String roomKey) {
            if (!MessageStore.isRoomMember(roomKey, username)) return;
            List<Message> history = MessageStore.loadRoomHistory(roomKey, username);
            sendHistoryV3(roomKey, history);
        }

        private void routeFilePacket(String line) {
            String[] parts = line.split(":", 5);
            if (parts.length < 4) return;
            String to = parts[2];

            if (line.startsWith("FILE_DATA:") && parts.length == 5) {
                String fileName = parts[3];
                String b64Data  = parts[4];
                String dbContent = "[FILE_DATA]:" + fileName + ":" + b64Data;
                long msgId;
                if ("ALL".equalsIgnoreCase(to)) {
                    String status = clients.size() > 1 ? "delivered" : "sent";
                    msgId = MessageStore.saveGroupMessage(username, displayName, dbContent, -1L, null, null, status);
                    sendLine("MSG_ACK:GROUP:" + msgId);
                    if ("delivered".equals(status)) sendLine("MSG_STATUS:GROUP:" + msgId + ":delivered");
                    String forward = "FILE_DATA_ID:" + msgId + ":" + username + ":" + to + ":" + fileName + ":" + b64Data;
                    broadcast(forward, username);
                } else if (to.startsWith("ROOM_")) {
                    if (!MessageStore.isRoomMember(to, username)) return;
                    String status = isAnyOtherRoomMemberOnline(to, username) ? "delivered" : "sent";
                    msgId = MessageStore.saveRoomMessage(to, username, displayName, dbContent, -1L, null, null, status);
                    sendLine("MSG_ACK:" + to + ":" + msgId);
                    if ("delivered".equals(status)) sendLine("MSG_STATUS:" + to + ":" + msgId + ":delivered");
                    String forward = "FILE_DATA_ID:" + msgId + ":" + username + ":" + to + ":" + fileName + ":" + b64Data;
                    sendToRoom(to, forward, username);
                } else {
                    String status = clients.containsKey(to) ? "delivered" : "sent";
                    msgId = MessageStore.savePrivateMessage(username, displayName, to, dbContent, -1L, null, null, status);
                    sendLine("MSG_ACK:" + to + ":" + msgId);
                    if ("delivered".equals(status)) sendLine("MSG_STATUS:" + to + ":" + msgId + ":delivered");
                    String forward = "FILE_DATA_ID:" + msgId + ":" + username + ":" + to + ":" + fileName + ":" + b64Data;
                    sendTo(to, forward);
                }
                return;
            }

            if ("ALL".equalsIgnoreCase(to)) broadcast(line, username);
            else if (to.startsWith("ROOM_")) sendToRoom(to, line, username);
            else sendTo(to, line);
        }

        private void cleanup() {
            if (username != null) {
                Long activeCallId = userCallMap.get(username);
                if (activeCallId != null) {
                    CallSession s = activeCalls.get(activeCallId);
                    releaseCallSession(activeCallId);
                    if (s != null) {
                        String other = s.caller.equals(username) ? s.callee : s.caller;
                        sendTo(other, "CALL_ENDED:" + activeCallId);
                    }
                }

                clients.remove(username);
                broadcast("SERVER:" + displayName + " đã rời phòng chat.", null);
                broadcast("LEAVE:" + username, null);
                broadcastUserList();
            }
            try { socket.close(); } catch (IOException ignored) {}
        }
    }
}