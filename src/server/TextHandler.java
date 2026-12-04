package server;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.logging.Logger;

import common.constants.AppConstants;
import server.command.CommandDispatcher;

/**
 * ClientHandler
 * each instance represent of client who is connecting and process I/O on a
 * virtual thread
 */

public class TextHandler implements Runnable {
    private static final Logger LOGGER = Logger.getLogger(TextHandler.class.getName());
    private final Socket socket;
    private String clientId;
    private String displayName;
    private BufferedReader reader;
    private PrintWriter writer;
    private final CommandDispatcher dispatcher;
    private final SoaptaServer server;

    protected TextHandler(Socket socket, SoaptaServer server) {
        this.socket = socket;
        this.dispatcher = new CommandDispatcher();
        this.server = server;
    }

    public String getClientId() {
        return clientId;
    }

    public String getDisplayName() {
        return displayName;
    }

    public void notifyMessage(String message) {
        writer.println(message);
    }

    public void close() {
        try {
            ChatHub chatHub = ChatHub.getInstance();
            chatHub.unregisterClient(this.clientId);
            displayName = null;
            clientId = null;
            socket.close();
        } catch (IOException e) {
            LOGGER.warning("TextHandler: " + e.getMessage());
        } finally {
            server.releaseConn();
        }
    }

    @Override
    public void run() {
        try {
            this.reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            this.writer = new PrintWriter(socket.getOutputStream(), true, StandardCharsets.UTF_8);

            while (true) {
                this.displayName = reader.readLine();
                if (this.displayName == null) {
                    LOGGER.warning("Client disconnected before sending display name");
                    return;
                } else if (!this.displayName.matches(AppConstants.VALIDATE_DISPLAY_NAME)) {
                    notifyMessage(
                            "[ERROR] DisplayName contains characters, number, underscore and hyphen only and length from 2 to 20.");
                    continue;
                }
                break;
            }

            // register displayName
            ChatHub chatHub = ChatHub.getInstance();
            String clientId = chatHub.registerClient(displayName, this);
            this.clientId = clientId;

            String line;
            while ((line = reader.readLine()) != null) {
                dispatcher.dispatch(this, line);
                if ("/exit".equalsIgnoreCase(line.trim())) {
                    break;
                }
            }
        } catch (Exception e) {
            LOGGER.warning("ClientHandler close: " + e.getMessage());
        } finally {
            close();
        }
    }
}
