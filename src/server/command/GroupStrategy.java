package server.command;

import server.ChatHub;
import server.TextHandler;

public class GroupStrategy implements CommandStrategy {

    @Override
    public void execute(TextHandler sender, String args) {
        ChatHub hub = ChatHub.getInstance();
        String[] commands = args.split("\\s+", 2);
        if (commands.length == 0) {
            sender.notifyMessage("[ERROR] Unknown /group command. Type /help for assistance.\n");
        }
        String payload = commands.length > 1 ? commands[1].trim() : "";
        switch (commands[0]) {
            case "list" -> hub.getGroups(sender);
            case "my" -> hub.myGroup(sender);
            case "create" -> hub.createGroup(sender, payload);
            case "join" -> hub.joinGroup(sender, payload);
            case "leave" -> hub.leaveGroup(sender, payload);
            case "members" -> hub.memOfmyGroup(sender, payload);
            case "send" -> hub.sendGroupMsg(sender, payload);
            default -> {
                sender.notifyMessage("[ERROR] Unknown /group command. Type /help for assistance.\n");
            }
        }
    }
}
