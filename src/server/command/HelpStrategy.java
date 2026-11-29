package server.command;

import server.TextHandler;

public class HelpStrategy implements CommandStrategy {
    private static final String HELP_TEXT = """
            GENERAL
                /users                          Online users
                /msg <clientId> <text>          Private message
                /exit                           Disconnect
                /help                           Instruction commands

            FILE TRANSFER
                /file send <clientId> <path>    Send a file
                /file accept <transferId>       Accept request
                /file decline <transferId>      Decline request
                /file list                      Pending requests

            GROUP CHAT
                /group list                     List groups
                /group my                       My groups
                /group create <groupId>         Create group
                /group join <groupId>           Join group
                /group leave <groupId>          Leave group
                /group members <groupId>        List members
                /group send <groupId> <text>    Send group message
            """;

    @Override
    public void execute(TextHandler sender, String args) {
        if (!args.isBlank()) {
            sender.notifyMessage("[ERROR] Unknown command. Type /help for assistance.");
        }
        sender.notifyMessage(HELP_TEXT);
    }

}
