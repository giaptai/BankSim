package server;

import java.net.Socket;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Level;
import java.util.logging.Logger;

import common.FileTransfer;
import common.constants.AppConstants;

/**
 * Manage user status, chat groups, and message coordination.
 */
public class ChatHub {
    private static final Logger LOGGER = Logger.getLogger(ChatHub.class.getName());
    // private static final ChatHub INSTANCE;
    private final AtomicLong idCounter;
    private final ConcurrentMap<String, TextHandler> clients;
    private final ConcurrentMap<String, Set<String>> groups;
    private final AtomicLong fileCounter;
    private final ConcurrentMap<String, FileTransfer> pendingFiles;
    private final ConcurrentMap<String, CompletableFuture<Socket>> receiverSockets;
    private final ConcurrentMap<String, CompletableFuture<Boolean>> transferDoneMap;

    {
        pendingFiles = new ConcurrentHashMap<>();
        receiverSockets = new ConcurrentHashMap<>();
        transferDoneMap = new ConcurrentHashMap<>();
    }

    private ChatHub() {
        idCounter = new AtomicLong(1000);
        clients = new ConcurrentHashMap<>();
        groups = new ConcurrentHashMap<>();
        fileCounter = new AtomicLong(100);
    }

    private static class Holder {
        private final static ChatHub INSTANCE = new ChatHub();
    }

    public static ChatHub getInstance() {
        return Holder.INSTANCE;
    }

    public String registerClient(String displayName, TextHandler handler) {
        String clientId = "u-" + idCounter.incrementAndGet();
        clients.put(clientId, handler);
        TextHandler clientHandler = clients.get(clientId);
        String welcome = """
                ========================================
                           WELCOME TO SOAPTA
                ========================================
                Display name : %s
                Client ID    : %s
                ----------------------------------------
                Type /help to view available commands.
                Type /exit to disconnect.
                ----------------------------------------
                """.formatted(displayName, clientId);
        clientHandler.notifyMessage(welcome);
        LOGGER.info(String.format("Client %s (%s) joined the server", displayName, clientId));
        return clientId;
    }

    public void unregisterClient(String clientId) {
        // remove client
        TextHandler client = clients.remove(clientId);
        // remove client in group
        for (Map.Entry<String, Set<String>> group : groups.entrySet()) {
            group.getValue().remove(clientId);
        }
        LOGGER.info(String.format("Client %s@%s left server", client.getDisplayName(), client.getClientId()));
    }

    public void sendPrivateMsg(TextHandler sender, String receiverId, String msg) {
        TextHandler receiver = clients.getOrDefault(receiverId, null);
        if (receiver == null) {
            return;
        }
        if (sender.getClientId().equals(receiverId)) {
            receiver.notifyMessage("[You]: " + msg);
            return;
        }
        String formatMsg = String.format("[PM | %s@%s]: %s", sender.getDisplayName(), sender.getClientId(), msg);
        receiver.notifyMessage(formatMsg);
        LOGGER.info(String.format("Client %s@%s sent msg to %s@%s", sender.getDisplayName(),
                sender.getClientId(), receiver.getDisplayName(), receiver.getClientId()));
    }

    public void createGroup(TextHandler client, String groupName) {
        if (!groupName.matches("^[a-zA-Z0-9_-]{2,20}$")) {
            client.notifyMessage(
                    "[SYSTEM] Group name must only contain chracter, number, space and length from 2 to 20\n");
            return;
        }
        if (groups.containsKey(groupName)) {
            client.notifyMessage("[SYSTEM] This group name already exists!\n");
            return;
        }

        Set<String> members = new HashSet<>();
        members.add(client.getClientId());
        groups.put(groupName, members);

        client.notifyMessage("[SYSTEM] Group '" + groupName + "' created successfully.");
        client.notifyMessage("[SYSTEM] You have joined group '" + groupName + "'.\n");

        LOGGER.info(String.format("Client %s (%s) created %s group", client.getDisplayName(), client.getClientId(),
                groupName));
    }

    public void joinGroup(TextHandler client, String groupName) {
        if (!groupName.matches("^[\\p{Lower}\\p{Upper}\\d_-]{2,20}$")) {
            client.notifyMessage(
                    "[SYSTEM] Group name must only contain chracter, number, space and length from 2 to 20\n");
            return;
        }
        if (!groups.containsKey(groupName)) {
            client.notifyMessage("[ERROR] Group '" + groupName + "' does not exist.\n");
            return;
        }
        Set<String> mems = groups.get(groupName);
        if (mems.contains(client.getClientId())) {
            client.notifyMessage("[SYSTEM] You are already a member of group '" + groupName + "'.\n");
            return;
        }
        for (String mem : mems) {
            TextHandler receiver = clients.get(mem);
            receiver.notifyMessage(
                    "[SYSTEM] %s@%s joined '%s'.".formatted(client.getDisplayName(), client.getClientId(), groupName));
        }
        mems.add(client.getClientId());
        LOGGER.log(Level.INFO, "Client {0}@{1} joined group",
                new String[] { client.getDisplayName(), client.getClientId() });
        client.notifyMessage("[SYSTEM] You have joined group '" + groupName + "'.\n");
    }

    public void sendGroupMsg(TextHandler client, String groupAndMsg) {
        String[] data = groupAndMsg.split("\\s+", 2);
        if (!groups.containsKey(data[0])) {
            client.notifyMessage("[ERROR] Group '" + data[0] + "' does not exist.");
            return;
        }
        Set<String> mems = groups.get(data[0]);
        if (!mems.contains(client.getClientId())) {
            client.notifyMessage(groupAndMsg);
            return;
        }
        String formatMsg = String.format("[#%s | %s@%s]: %s", data[0], client.getDisplayName(), client.getClientId(),
                data[1]);
        for (String mem : mems) {
            TextHandler receiver = clients.get(mem);
            if (!receiver.getClientId().equals(client.getClientId())) {
                receiver.notifyMessage(formatMsg);
            }
        }
    }

    public void getGroups(TextHandler client) {
        List<String> listGroup = groups.entrySet().stream()
                .map(group -> String.format("- %s (%d members)", group.getKey(), group.getValue().size())).toList();
        if (listGroup.isEmpty()) {
            client.notifyMessage("Active Groups (0): No groups created yet. Use /group create to start one.\n");
            return;
        }
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("Active Groups (%s):\n", listGroup.size()));
        for (int i = 0; i < listGroup.size(); i++) {
            sb.append(String.format("%-20s", listGroup.get(i)));
            if ((i + 1) % 3 == 0) {
                sb.append("\n");
            }
        }
        sb.append("\n");
        client.notifyMessage(sb.toString());
    }

    public List<String> getOnlineClient() {
        return clients.values().stream().map(client -> {
            String clientId = client.getClientId();
            String displayName = client.getDisplayName();
            return String.format("%s (%s)", displayName, clientId);
        }).toList();
    }

    public void myGroup(TextHandler client) {
        List<String> groupJoined = groups.entrySet().stream().filter(g -> g.getValue().contains(client.getClientId()))
                .map(g -> String.format("- %s (%d members)", g.getKey(), g.getValue().size()))
                .toList();
        if (groupJoined.isEmpty()) {
            client.notifyMessage("[SYSTEM] You have not joined any groups yet. Use /group join or /group create.\n");
            return;
        }
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("Joined Groups (%s):\n", groupJoined.size()));
        for (int i = 0; i < groupJoined.size(); i++) {
            sb.append(String.format("%-20s", groupJoined.get(i)));
            if ((i + 1) % 3 == 0) {
                sb.append("\n");
            }
        }
        sb.append("\n");
        client.notifyMessage(sb.toString());
    }

    public void memOfmyGroup(TextHandler client, String groupName) {
        if (groupName.isBlank()) {
            client.notifyMessage("[ERROR] Must have group name");
            return;
        }
        List<String> groupJoined = groups.get(groupName).stream().toList();
        if (groupJoined == null) {
            client.notifyMessage("[SYSTEM] You have not joined this groups yet. Use /group join or /group create.\n");
            return;
        }
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("Members (%s):\n", groupJoined.size()));
        for (int i = 0; i < groupJoined.size(); i++) {
            sb.append(String.format("- %-20s", groupJoined.get(i)));
            if ((i + 1) % 3 == 0) {
                sb.append("\n");
            }
        }
        sb.append("\n");
        client.notifyMessage(sb.toString());
    }

    public void leaveGroup(TextHandler client, String groupName) {
        if (!groupName.matches("^[\\p{Lower}\\p{Upper}\\d_-]{2,20}$")) {
            client.notifyMessage(
                    "[SYSTEM] Group name must only contain chracter, number, space and length from 2 to 20");
            return;
        }
        if (!groups.containsKey(groupName)) {
            client.notifyMessage("[ERROR] Group '" + groupName + "' does not exist.");
            return;
        }
        Set<String> mems = groups.get(groupName);
        if (mems.contains(client.getClientId())) {
            client.notifyMessage("[SYSTEM] You left group '" + groupName + "'.");
            mems.remove(client.getClientId());
            LOGGER.info(String.format("Client %s (%s) left %s group", client.getDisplayName(), client.getClientId(),
                    groupName));

            for (String mem : mems) {
                TextHandler m = clients.get(mem);
                m.notifyMessage(
                        String.format("[SYSTEM] %s@%s left group", client.getDisplayName(), client.getClientId()));
            }

            if (mems.isEmpty()) {
                groups.remove(groupName);
                LOGGER.info("Group '" + groupName + "' was automatically removed (0 members remaining).");
            }
        } else {
            client.notifyMessage("[ERROR] You are not a member of group '" + groupName + "'.");
        }
    }

    public FileTransfer getFileTransfer(String transferId) {
        return pendingFiles.get(transferId);
    }

    public CompletableFuture<Socket> getReceiverSocketFuture(String transferId) {
        return receiverSockets.computeIfAbsent(transferId, k -> new CompletableFuture<>());
    }

    public CompletableFuture<Boolean> getTransferDoneFuture(String transferId) {
        return transferDoneMap.computeIfAbsent(transferId, k -> new CompletableFuture<>());
    }

    public void cleanupFileFutures(String transferId) {
        receiverSockets.remove(transferId);
        transferDoneMap.remove(transferId);
        pendingFiles.remove(transferId);
    }

    public void fileSend(TextHandler sender, String args) {
        String[] parts = args.split("\\s+", 3);
        String receiverId = parts[0];
        String fileSize = parts[1];
        String fileName = parts[2];

        TextHandler receiver = clients.get(receiverId);
        if (receiver == null) {
            sender.notifyMessage(String.format("[SYSTEM] Receiver ID %s is not exit", receiverId));
            return;
        }
        if (receiver.getClientId().equals(sender.getClientId())) {
            sender.notifyMessage(String.format("[SYSTEM] Cannot send file to yourself", receiverId));
            return;
        }
        long filesize = 0;
        try {
            filesize = Long.parseLong(fileSize);
            if (filesize > AppConstants.MAX_FILE_SIZE) {
                sender.notifyMessage(
                        String.format("[SYSTEM] Your file is exceed " + (AppConstants.MAX_FILE_SIZE / 1048576L) + "MB!",
                                receiverId));
                return;
            }
        } catch (NumberFormatException e) {
            LOGGER.info(e.getMessage());
        }
        String transferId = "ft-" + fileCounter.incrementAndGet();
        FileTransfer fileTransfer = FileTransfer.Builder()
                .transferId(transferId)
                .senderId(sender.getClientId())
                .receiverId(receiverId)
                .fileName(fileName)
                .fileSize(filesize)
                .build();
        pendingFiles.put(transferId, fileTransfer);
        sender.notifyMessage(String.format("[FILE] File request sent to %s for '%s'. [ID: %s]\n",
                receiverId, fileName, transferId));
        receiver.notifyMessage(
                String.format("[FILE] Incoming file request: %s (%d bytes) | From: %s | Transfer Id: %s\n", fileName,
                        filesize, sender.getClientId(), transferId));
    }

    public void fileAccept(TextHandler receiver, String args) {
        String transferId = args;
        FileTransfer ft = pendingFiles.get(transferId);
        if (ft == null) {
            receiver.notifyMessage(String.format("[SYSTEM] file stransfer ID is not exist", ""));
            return;
        }
        TextHandler sender = clients.get(ft.senderId());
        if (sender == null) {
            receiver.notifyMessage(String.format("[SYSTEM] Sender ID %s is not exists", ft.senderId()));
            return;
        }
        if (!ft.receiverId().equals(receiver.getClientId())) {
            receiver.notifyMessage("[ERROR] You are not the receiver of this file transfer.\n");
            return;
        }
        sender.notifyMessage(
                String.format("[FILE] '%s' accepted your file transfer request for '%s'. [ID: %s]\n",
                        ft.receiverId(), ft.fileName(), ft.transferId()));
        receiver.notifyMessage(String.format(
                "[FILE] You accepted the file transfer request from %s for '%s' (%d bytes). [ID: %s]\n",
                ft.senderId(), ft.fileName(), ft.fileSize(), ft.transferId()));
    }

    public void fileDecline(TextHandler receiver, String args) {
        String transferId = args;
        FileTransfer ft = pendingFiles.get(transferId);
        if (ft == null) {
            receiver.notifyMessage(String.format("[SYSTEM] file stransfer ID is not exist", ""));
            return;
        }
        if (!ft.receiverId().equals(receiver.getClientId())) {
            receiver.notifyMessage("[ERROR] You are not the receiver of this file transfer.\n");
            return;
        }

        pendingFiles.remove(transferId);

        TextHandler sender = clients.get(ft.senderId());
        sender.notifyMessage(String.format("[FILE] '%s' declined your file transfer request for '%s'. [ID: %s]\n",
                ft.receiverId(), ft.fileName(), ft.transferId()));
        receiver.notifyMessage(
                String.format("[FILE] You declined the file transfer request from %s for '%s'. [ID: %s]\n",
                        ft.senderId(), ft.fileName(), ft.transferId()));
    }

    public void fileRequest(TextHandler client, String args) {
        List<FileTransfer> ftl = pendingFiles.values().stream()
                .filter(file -> client.getClientId().equals(file.receiverId())).toList();
        StringBuilder sb = new StringBuilder(String.format("Pending File Requests: %d\n", ftl.size()));
        String fFile = "- [%s] '%s' (%.1f KB) from %s\n";

        for (int i = 0; i < ftl.size(); i++) {
            FileTransfer ft = ftl.get(i);
            sb.append(fFile.formatted(ft.transferId(), ft.fileName(), ft.fileSize() / 1020.0, ft.senderId()));
            if ((i + 1) % 3 == 0) {
                sb.append("\n");
            }
        }
        sb.append("\n");
        client.notifyMessage(sb.toString());
    }
}
