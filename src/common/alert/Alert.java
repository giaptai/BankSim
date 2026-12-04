package common.alert;

import common.constants.AppConstants;

public enum Alert {
    DOWNLOAD_COMPLETE("[SYSTEM] Download completed: %s."),
    VALIDATE_GROUP_NAME("[SYSTEM] Group name must only contain character, number, space and length from 2 to 20."),
    GROUP_EXSITS("[SYSTEM] This group name already exists!"),
    GROUP_CREATED_SUCCESSFUL("[SYSTEM] Group '%s' created successfully."),
    JOIN_GROUP_SUCCESSFUL("[SYSTEM] You have joined group '%s'."),
    ALREADY_A_MEMBER("[SYSTEM] You are already a member of group '%s'."),
    NOTIFY_JOIN_GROUP("[SYSTEM] %s@%s joined '%s'."),
    NOT_JOIN_ANY_GROUP("[SYSTEM] You have not joined any groups yet. Use /group join or /group create."),
    NOT_JOIN_THIS_GROUP("[SYSTEM] You have not joined this group yet. Use /group join or /group create."),
    LEFT_GROUP("[SYSTEM] You left group '%s'."),
    NOTIFY_LEFT_GROUP("[SYSTEM] %s@%s left group"),
    RECEIVER_NOT_EXISTS("[SYSTEM] Receiver ID %s dose not exist"),
    CANNOT_SEND_TO_YOURSELF("[SYSTEM] Cannot send file to yourself."),
    FILE_EXCEED("[SYSTEM] Your file exceeds " + (AppConstants.MAX_FILE_SIZE / 1048576L) + "MB!"),
    TRANSFER_ID_NOT_EXISTS("[SYSTEM] File transfer ID dose not exist."),
    SENDER_ID_NOT_EXISTS("[SYSTEM] Sender ID %s dose not exist."),
    DISCONNECT_SERVER("[SYSTEM] Disconnected from server. Goodbye!"),

    FILE_REQUEST_SEND("[FILE] File request sent to %s for '%s'. [ID: %s]"),
    FILE_INCOMING_REQUEST("[FILE] Incoming file request: %s (%d bytes) | From: %s | Transfer Id: %s"),
    FILE_ACCEPT("[FILE] '%s' accepted your file transfer request for '%s'. [ID: %s]"),
    ACCEPT_FILE_REQUEST("[FILE] You accepted the file transfer request from %s for '%s' (%d bytes). [ID: %s]"),
    NOTIFY_FILE_DECLINE("[FILE] '%s' declined your file transfer request for '%s'. [ID: %s]"),
    FILE_DECLINE("[FILE] You declined the file transfer request from %s for '%s'. [ID: %s]"),

    NOT_A_MEMBER("[ERROR] You are not a member of group '%s'."),
    GROUP_NOT_EXISTS("[ERROR] Group '%s' does not exist."),
    UNKNOW_GROUP_COMMAND("[ERROR] Unknown /group command. Type /help for assistance."),
    UNKNOW_FILE_COMMAND("[ERROR] Usage: /file <send|accept|decline|list>"),
    UNKNOW_COMMAND("[ERROR] Unknown command. Type /help for assistance."),
    VALIDTAE_DISPLAYNAME(
            "[ERROR] DisplayName contains characters, number, underscore and hyphen only and length from 2 to 20."),
    NOT_RECEIVER_OF_FILETRANSFER("[ERROR] You are not the receiver of this file transfer."),
    MUST_HAS_GROUP_NAME("[ERROR] Must have group name."),
    FILE_TRANSFER_INTERRUPT("[ERROR] File transfer interrupted."),;

    private final String msg;

    private Alert(String msg) {
        this.msg = msg;
    }

    public String message() {
        return msg;
    }

    // varargs
    public String format(Object... args) {
        return msg.formatted(args);
    }
}
