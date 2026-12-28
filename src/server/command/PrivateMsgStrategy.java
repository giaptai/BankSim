package server.command;

import common.alert.Alert;
import server.ChatHub;
import server.TextHandler;

public class PrivateMsgStrategy implements CommandStrategy {

    @Override
    public void execute(TextHandler sender, String args) {
        String[] data = args.split("\\s+", 2);
        if (data.length < 2) {
            sender.notifyMessage(Alert.UNKNOW_COMMAND.message());
            return;
        }
        String receiverId = data[0];
        String msg = data[1];
        ChatHub.getInstance().sendPrivateMsg(sender, receiverId, msg);
    }

}
