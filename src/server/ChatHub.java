package server;

import java.net.Socket;
import java.util.ArrayList;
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
import java.util.stream.Collectors;

import common.FileTransfer;
import common.constants.AppConstants;
import common.alert.Alert;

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
            client.notifyMessage(Alert.VALIDATE_GROUP_NAME.message());
            return;
        }
        if (groups.containsKey(groupName)) {
            client.notifyMessage(Alert.GROUP_EXSITS.message());
            return;
        }

        Set<String> members = new HashSet<>();
        members.add(client.getClientId());
        groups.put(groupName, members);

        client.notifyMessage(Alert.GROUP_CREATED_SUCCESSFUL.format(groupName));
        client.notifyMessage(Alert.JOIN_GROUP_SUCCESSFUL.format(groupName));

        LOGGER.info(String.format("Client %s (%s) created %s group", client.getDisplayName(), client.getClientId(),
                groupName));
    }

    public void joinGroup(TextHandler client, String groupName) {
        if (!groupName.matches("^[\\p{Lower}\\p{Upper}\\d_-]{2,20}$")) {
            client.notifyMessage(Alert.VALIDATE_GROUP_NAME.message());
            return;
        }
        if (!groups.containsKey(groupName)) {
            client.notifyMessage(Alert.GROUP_NOT_EXISTS.format(groupName));
            return;
        }
        Set<String> mems = groups.get(groupName);
        if (mems.contains(client.getClientId())) {
            client.notifyMessage(Alert.ALREADY_A_MEMBER.format(groupName));
            return;
        }
        for (String mem : mems) {
            TextHandler receiver = clients.get(mem);
            receiver.notifyMessage(
                    Alert.NOTIFY_JOIN_GROUP.format(client.getDisplayName(), client.getClientId(), groupName));
        }
        mems.add(client.getClientId());
        LOGGER.log(Level.INFO, "Client {0}@{1} joined group",
                new String[] { client.getDisplayName(), client.getClientId() });
        client.notifyMessage(Alert.JOIN_GROUP_SUCCESSFUL.format(groupName));
    }

    public void sendGroupMsg(TextHandler client, String groupAndMsg) {
        String[] data = groupAndMsg.split("\\s+", 2);
        if (!groups.containsKey(data[0])) {
            client.notifyMessage(Alert.GROUP_NOT_EXISTS.format(data[0]));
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
            client.notifyMessage(Alert.NOT_JOIN_ANY_GROUP.message());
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
            client.notifyMessage(Alert.MUST_HAS_GROUP_NAME.message());
            return;
        }
        if (!groups.containsKey(groupName)) {
            client.notifyMessage(Alert.GROUP_NOT_EXISTS.message());
            return;
        }
        List<String> groupJoined = groups.get(groupName).stream().toList();
        if (groupJoined == null) {
            client.notifyMessage(Alert.NOT_JOIN_THIS_GROUP.message());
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
            client.notifyMessage(Alert.VALIDATE_GROUP_NAME.message());
            return;
        }
        if (!groups.containsKey(groupName)) {
            client.notifyMessage(Alert.GROUP_NOT_EXISTS.format(groupName));
            return;
        }
        Set<String> mems = groups.get(groupName);
        if (mems.contains(client.getClientId())) {
            client.notifyMessage(Alert.LEFT_GROUP.format(groupName));
            mems.remove(client.getClientId());
            LOGGER.info(String.format("Client %s (%s) left %s group", client.getDisplayName(), client.getClientId(),
                    groupName));

            for (String mem : mems) {
                TextHandler m = clients.get(mem);
                m.notifyMessage(Alert.NOTIFY_LEFT_GROUP.format(client.getDisplayName(), client.getClientId()));
            }

            if (mems.isEmpty()) {
                groups.remove(groupName);
                LOGGER.info("Group '" + groupName + "' was automatically removed (0 members remaining).");
            }
        } else {
            client.notifyMessage(Alert.NOT_A_MEMBER.format(groupName));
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
            sender.notifyMessage(Alert.FILE_REQUEST_REJECTED.format(Alert.RECEIVER_NOT_EXISTS.format(receiverId)));
            return;
        }
        if (receiver.getClientId().equals(sender.getClientId())) {
            sender.notifyMessage(Alert.FILE_REQUEST_REJECTED.format(Alert.CANNOT_SEND_TO_YOURSELF.message()));
            return;
        }
        long filesize = 0;
        try {
            filesize = Long.parseLong(fileSize);
            if (filesize > AppConstants.MAX_FILE_SIZE) {
                sender.notifyMessage(Alert.FILE_REQUEST_REJECTED.format(Alert.FILE_EXCEED.message()));
                return;
            }
        } catch (NumberFormatException e) {
            sender.notifyMessage(
                    Alert.FILE_REQUEST_REJECTED.format("Invalid file size."));
            return;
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
        sender.notifyMessage(Alert.FILE_REQUEST_SEND.format(receiverId, fileName, transferId));
        receiver.notifyMessage(
                Alert.FILE_INCOMING_REQUEST.format(fileName, filesize, sender.getClientId(), transferId));
    }

    public void fileAccept(TextHandler receiver, String args) {
        String transferId = args;
        FileTransfer ft = pendingFiles.get(transferId);
        if (ft == null) {
            receiver.notifyMessage(Alert.TRANSFER_ID_NOT_EXISTS.message());
            return;
        }
        TextHandler sender = clients.get(ft.senderId());
        if (sender == null) {
            receiver.notifyMessage(Alert.SENDER_ID_NOT_EXISTS.format(ft.senderId()));
            return;
        }
        if (!ft.receiverId().equals(receiver.getClientId())) {
            receiver.notifyMessage(Alert.NOT_RECEIVER_OF_FILETRANSFER.message());
            return;
        }
        sender.notifyMessage(
                Alert.FILE_ACCEPT.format(ft.receiverId(), ft.fileName(), ft.transferId()));
        receiver.notifyMessage(
                Alert.ACCEPT_FILE_REQUEST.format(ft.senderId(), ft.fileName(), ft.fileSize(), ft.transferId()));
    }

    public void fileDecline(TextHandler receiver, String args) {
        String transferId = args;
        FileTransfer ft = pendingFiles.get(transferId);
        if (ft == null) {
            receiver.notifyMessage(Alert.TRANSFER_ID_NOT_EXISTS.message());
            return;
        }
        if (!ft.receiverId().equals(receiver.getClientId())) {
            receiver.notifyMessage(Alert.NOT_RECEIVER_OF_FILETRANSFER.message());
            return;
        }

        pendingFiles.remove(transferId);

        TextHandler sender = clients.get(ft.senderId());
        sender.notifyMessage(Alert.NOTIFY_FILE_DECLINE.format(ft.receiverId(), ft.fileName(), ft.transferId()));
        receiver.notifyMessage(Alert.FILE_DECLINE.format(ft.senderId(), ft.fileName(), ft.transferId()));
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

    public void fileGroupSend(TextHandler client, String args) {
        String[] parts = args.split("\\s+", 3);
        String groupId = parts[0];
        String fileSize = parts[1];
        String fileName = parts[2];

        if (!groups.containsKey(groupId)) {
            client.notifyMessage(Alert.FILE_REQUEST_REJECTED.format("Group does not exist."));
            return;
        }
        long filesize = 0;
        try {
            filesize = Long.parseLong(fileSize);
            if (filesize > AppConstants.MAX_FILE_SIZE) {
                client.notifyMessage(Alert.FILE_REQUEST_REJECTED.format(Alert.FILE_EXCEED.message()));
                return;
            }
        } catch (NumberFormatException e) {
            client.notifyMessage(
                    Alert.FILE_REQUEST_REJECTED.format("Invalid file size."));
            return;
        }
        Set<String> mems = groups.get(groupId);

        if (!mems.contains(client.getClientId())) {
            client.notifyMessage(Alert.FILE_REQUEST_REJECTED.format(Alert.NOT_A_MEMBER.format(groupId)));
            return;
        }

        List<TextHandler> receivers = mems.stream()
                .filter(receiverId -> !receiverId.equals(client.getClientId()))
                .filter(receiverId -> clients.containsKey(receiverId))
                .map(receiverId -> clients.get(receiverId))
                .toList();
        if (receivers.isEmpty()) {
            client.notifyMessage(Alert.FILE_REQUEST_REJECTED.format("[ERROR] No other online members in this group."));
            return;
        }
        List<FileTransfer> transfers = new ArrayList<>();
        for (TextHandler receiver : receivers) {
            String transferId = "ft-" + fileCounter.incrementAndGet();
            FileTransfer ft = FileTransfer.Builder()
                    .transferId(transferId)
                    .senderId(client.getClientId())
                    .receiverId(receiver.getClientId())
                    .fileName(fileName)
                    .fileSize(filesize)
                    .build();
            pendingFiles.put(transferId, ft);
            transfers.add(ft);
        }
        String tranferIds = transfers.stream().map(t -> t.transferId()).collect(Collectors.joining(","));
        client.notifyMessage(Alert.FILE_REQUEST_GROUP_SEND.format(groupId, tranferIds));

        for (FileTransfer ft : transfers) {
            TextHandler receiver = clients.get(ft.receiverId());
            if (receiver == null) {
                continue;
            }
            receiver.notifyMessage(
                    Alert.FILE_INCOMING_REQUEST.format(ft.fileName(), ft.fileSize(), ft.senderId(), ft.transferId()));
        }
    }
}
