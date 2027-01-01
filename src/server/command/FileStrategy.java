package server.command;

import common.alert.Alert;
import server.ChatHub;
import server.TextHandler;

public class FileStrategy implements CommandStrategy {

    @Override
    public void execute(TextHandler sender, String args) {
        if (args == null || args.isBlank()) {
            sender.notifyMessage(Alert.UNKNOW_FILE_COMMAND.message());
            return;
        }
        String[] parts = args.split("\\s+", 2);
        String subPart = parts.length < 2 ? "" : parts[1].trim();
        switch (parts[0]) {
            case "send":
                ChatHub.getInstance().fileSend(sender, subPart);
                break;
            case "accept":
                ChatHub.getInstance().fileAccept(sender, subPart);
                break;
            case "decline":
                ChatHub.getInstance().fileDecline(sender, subPart);
                break;
            case "list":
                ChatHub.getInstance().fileRequest(sender, subPart);
                break;
            case "group":
                ChatHub.getInstance().fileGroupSend(sender, subPart);
                break;
            default:
                sender.notifyMessage(Alert.UNKNOW_FILE_COMMAND.message());
                break;
        }
    }
}