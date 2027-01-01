package server.command;

import server.TextHandler;
import common.alert.Alert;

public class ExitStrategy implements CommandStrategy {
    @Override
    public void execute(TextHandler sender, String args) {
        sender.notifyMessage(Alert.DISCONNECT_SERVER.message());
    }
}
