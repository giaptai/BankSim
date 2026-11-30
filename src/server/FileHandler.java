package server;

import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.OutputStream;
import java.net.Socket;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import common.FileTransfer;

public class FileHandler implements Runnable {
    private final Socket socket;
    private final SoaptaServer server;
    private final ChatHub hub;
    {
        hub = ChatHub.getInstance();
    }

    public FileHandler(Socket socket, SoaptaServer server) {
        this.socket = socket;
        this.server = server;
    }

    @Override
    public void run() {
        String transferId = null;
        boolean authorized = false;
        try (
                DataInputStream in = new DataInputStream(socket.getInputStream());) {
            int b = 0;
            StringBuilder sb = new StringBuilder();
            while ((b = in.read()) != -1 && b != '\n') {
                sb.append((char) b);
            }
            String[] parts = sb.toString().trim().split("\\s+", 3);
            if (parts.length < 3 || !parts[0].startsWith("[") || parts[0].lastIndexOf(']') == -1) {
                return;
            }
            String role = parts[0].substring(1, parts[0].lastIndexOf(']'));
            transferId = parts[1];
            String clientId = parts[2];
            FileTransfer ft = hub.getFileTransfer(transferId);
            if (ft == null) {
                return;
            }
            if ("SENDER".equals(role) && ft.senderId().equals(clientId)) {
                authorized = true;
                Socket socketReceiver = hub.getReceiverSocketFuture(transferId).get(120, TimeUnit.SECONDS);
                byte[] buffer = new byte[16384];
                long remaining = ft.fileSize();
                OutputStream outReceiver = socketReceiver.getOutputStream();
                while (remaining > 0) {
                    // đọc dữ liệu gửi tới từ socket kết nối tới file server (sender)
                    int read = in.read(buffer, 0, (int) Math.min(buffer.length, remaining));
                    if (read == -1) {
                        throw new EOFException("Sender disconnected early");
                    }
                    // gửi dữ liệu cho socket receiver
                    outReceiver.write(buffer, 0, read);
                    remaining -= read;
                }
                outReceiver.flush();
                // Without this, the "RECEIVER" thread won't wake up when the file finishes—it
                // will sit stuck for 60 seconds and throw a TimeoutException.
                hub.getTransferDoneFuture(transferId).complete(true);
            } else if ("RECEIVER".equals(role) && ft.receiverId().equals(clientId)) {
                authorized = true;
                hub.getReceiverSocketFuture(transferId).complete(socket);
                hub.getTransferDoneFuture(transferId).get(120, TimeUnit.SECONDS); // keep socket alive
            }

        } catch (InterruptedException | TimeoutException | IOException | ExecutionException e) {
            if (authorized && transferId != null) {
                hub.getTransferDoneFuture(transferId).completeExceptionally(e);
            }
        } finally {
            if (authorized && transferId != null) {
                hub.cleanupFileFutures(transferId);
            }
            server.releaseConn();
        }
    }
}
