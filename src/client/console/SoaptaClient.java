package client.console;

import java.io.BufferedReader;
import java.io.EOFException;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Deque;
import java.util.Scanner;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.ConcurrentMap;
import java.util.logging.Logger;

import common.constants.AppConstants;
import common.alert.Alert;

/**
 * Nhap du lieu toi server
 * va hien thu du lieu tren console
 */
public class SoaptaClient {
    private static final Logger LOGGER = Logger.getLogger(SoaptaClient.class.getName());
    private final String host;
    private final int port;
    private Socket socket;

    private String clientId;
    private final Deque<Path> sendQueue;
    private final ConcurrentMap<String, Path> pendingUploads;
    private final ConcurrentMap<String, String> pendingDownloads;
    private final ConcurrentMap<String, Long> pendingDownloadSizes;

    private final Scanner sc;

    {
        sendQueue = new ConcurrentLinkedDeque<>();
        pendingUploads = new ConcurrentHashMap<>();
        pendingDownloads = new ConcurrentHashMap<>();
        pendingDownloadSizes = new ConcurrentHashMap<>();
        sc = new Scanner(System.in);
    }

    public SoaptaClient() {
        String ip = "";
        String port = "";
        do {
            System.out.print("Enter host IP: ");
            ip = sc.nextLine();
            if (!ip.matches(AppConstants.VALIDATE_IP)) {
                System.out.println("Invalid host ip!");
                continue;
            }
            System.out.print("Enter host port: ");
            port = sc.nextLine();
            if (Integer.parseInt(port) < 0 || Integer.parseInt(port) > 65535) {
                System.out.println("Invalid host port!");
                continue;
            }
            this.host = ip;
            this.port = Integer.parseInt(port);
            break;
        } while (true);
    }

    public void start() {
        try {
            System.out.printf("Connecting to SOAPTA Server (%s:%d)...\n", this.host, this.port);
            this.socket = new Socket();
            this.socket.connect(new InetSocketAddress(this.host, this.port), 30000);
            try (
                    BufferedReader in = new BufferedReader(
                            new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
                    PrintWriter out = new PrintWriter(socket.getOutputStream(), true, StandardCharsets.UTF_8)) {
                System.out.println("Connected!\n");
                System.out.print("Enter display name: ");
                out.println(sc.nextLine());
                while (true) {
                    String res = in.readLine();
                    if (res == null) {
                        return;
                    }
                    System.out.println(res);
                    if (res.startsWith("[ERROR]")) {
                        System.out.print("\nRe-enter display name: ");
                        String displayName = sc.nextLine();
                        out.println(displayName);
                    } else {
                        break;
                    }
                }
                // System.out.println();

                // receive message from server
                Thread.ofPlatform().daemon(true).start(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            String serverMsg;
                            while ((serverMsg = in.readLine()) != null) {
                                System.out.print("\r\033[K");
                                System.out.println(serverMsg);
                                // get client id
                                if (serverMsg.matches("^Client ID\\s{4}:\\s{1}.*")) {
                                    SoaptaClient.this.clientId = serverMsg.split(":")[1].trim();
                                } else if (serverMsg.contains("Disconnected from server")) {
                                    break;
                                } else if (serverMsg.startsWith("[FILE_REJECTED]")) {
                                    sendQueue.poll();
                                } else if (serverMsg.startsWith("[FILE]")) {
                                    if (serverMsg.contains("File request sent to")) {
                                        _putPendingUploads(serverMsg);
                                    } else {
                                        _acceptFileReq(serverMsg);
                                    }
                                }
                                System.out.print("> ");
                                System.out.flush();
                            }
                        } catch (IOException e) {
                            System.out.println("SoapClient: " + e.getMessage());
                        }
                    }
                });

                // send message to server
                String input = "";
                do {
                    System.out.print("> ");
                    if (!sc.hasNextLine()) {
                        break;
                    }
                    input = sc.nextLine().trim();
                    if (input.isEmpty()) {
                        continue;
                    }
                    // send file private or group
                    if (input.matches("^/file send.*") || input.matches("^/file group.*")) {
                        _sendFile(input, out);
                    } else {
                        out.println(input);
                    }
                } while (!"/exit".equalsIgnoreCase(input));
            } catch (Exception e) {
                LOGGER.warning(e.getMessage());
            }
        } catch (Exception e) {
            LOGGER.warning(e.getMessage());
        }
    }

    private void _sendFile(String input, PrintWriter out) {
        try {
            String[] parts = input.split("\\s+", 4);
            if (parts.length != 4) {
                return;
            }
            String action = parts[1];
            String targetId = parts[2];
            String filePath = parts[3];

            File file = new File(filePath);
            if (!file.isFile()) {
                return;
            }
            long filesize = Files.size(file.toPath());
            if (filesize <= 0 || filesize > AppConstants.MAX_FILE_SIZE) {
                return;
            }
            sendQueue.offer(file.toPath());
            out.println(String.format("/file %s %s %d %s", action, targetId, filesize, file.getName()));
        } catch (IOException e) {
            System.out.println(e.getMessage());
        } catch (Exception e) {
            System.out.println(e.getMessage());
        }
    }

    private void _acceptFileReq(String serverMsg) {
        String role = null;
        if (serverMsg.contains("You accepted the file transfer request")) {
            role = "RECEIVER";
        } else if (serverMsg.contains("accepted your file transfer request for")) {
            role = "SENDER";
        } else if (role == null) {
            return;
        }

        final String transferId = serverMsg
                .substring(serverMsg.lastIndexOf("[ID:") + 4, serverMsg.lastIndexOf("]"))
                .trim();

        if ("RECEIVER".equals(role)) {
            long filesize = 0;
            String fileName = serverMsg.substring(serverMsg.lastIndexOf("for '") + 5, serverMsg.lastIndexOf("' ("));
            String fileSize = serverMsg.substring(serverMsg.lastIndexOf("(") + 1, serverMsg.lastIndexOf("bytes)"))
                    .trim();
            try {
                filesize = Long.parseLong(fileSize);
            } catch (NumberFormatException e) {
                throw new NumberFormatException(e.getMessage());
            }
            pendingDownloads.put(transferId, fileName);
            pendingDownloadSizes.put(transferId, filesize);
        }
        final String finalRole = role;
        if (transferId != null && !transferId.isBlank() && finalRole != null && !finalRole.isBlank()) {
            Thread.ofVirtual().start(() -> _connFileServer(transferId, finalRole));
        }
    }

    private void _putPendingUploads(String serverMsg) {
        String transferId = serverMsg
                .substring(serverMsg.lastIndexOf("[ID:") + 4, serverMsg.lastIndexOf("]"))
                .trim();
        Path path = sendQueue.poll();
        if (path != null) {
            for (String id : transferId.split(",")) {
                pendingUploads.put(id.trim(), path);
            }
        }
    }

    private void _connFileServer(String transferId, String role) {
        try (Socket socket = new Socket(this.host, 8081);
                OutputStream out = socket.getOutputStream();) {
            // sender header through OutputStream in bytes diractly
            String header = "[%s] %s %s\n".formatted(role, transferId, this.clientId);
            out.write(header.getBytes(StandardCharsets.UTF_8));
            out.flush();

            if ("SENDER".equals(role)) {
                Path path = pendingUploads.remove(transferId);
                try (InputStream inpStream = Files.newInputStream(path);) {
                    byte[] bs = new byte[16384];
                    int bytesRead;
                    while ((bytesRead = inpStream.read(bs)) != -1) {
                        out.write(bs, 0, bytesRead);
                    }
                    out.flush();
                } catch (Exception e) {
                    System.out.println(e.getMessage());
                }
            } else if ("RECEIVER".equals(role)) {
                String fileName = pendingDownloads.remove(transferId);
                long fileSzie = pendingDownloadSizes.remove(transferId);
                File file = new File(System.getProperty("user.home"), "Downloads");
                if (!file.exists()) {
                    file.mkdir();
                }
                long remaining = fileSzie;
                byte[] bs = new byte[16384];
                InputStream in = socket.getInputStream();
                // create new file
                Path newFilePath = Paths.get(file.toURI());
                Path targetFile = Files.createFile(newFilePath.resolve(transferId + "_" + fileName));
                try (OutputStream fileOut = Files.newOutputStream(targetFile)) {
                    while (remaining > 0) {
                        int read = in.read(bs, 0, (int) Math.min(bs.length, remaining));
                        if (read == -1) {
                            throw new EOFException("[ERROR] File transfer interrupted.");
                        }
                        remaining -= read;
                        fileOut.write(bs, 0, read);
                    }
                    fileOut.flush();
                }
                System.out.print("\r\033[K");
                System.out.println(Alert.DOWNLOAD_COMPLETE.format(targetFile));
                System.out.print("> ");
            }
        } catch (Exception e) {
            System.out.println(e.getMessage());
        }
    }

    public static void main(String[] args) {
        new SoaptaClient().start();
        // File file = new File(System.getProperty("user.home"), "Downloads");
        // System.out.println(file.toURI().toString());
    }
}
