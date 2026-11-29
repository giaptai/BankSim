package common;

public record FileTransfer(
                String transferId,
                String senderId,
                String receiverId,
                String fileName,
                long fileSize) {

        public static builder Builder() {
                return new builder();
        }

        public static class builder {
                private String transferId;
                private String senderId;
                private String receiverId;
                private String fileName;
                private long fileSize;

                public builder transferId(String transferId) {
                        this.transferId = transferId;
                        return this;
                }

                public builder senderId(String senderId) {
                        this.senderId = senderId;
                        return this;
                }

                public builder receiverId(String receiverId) {
                        this.receiverId = receiverId;
                        return this;
                }

                public builder fileName(String fileName) {
                        this.fileName = fileName;
                        return this;
                }

                public builder fileSize(long fileSize) {
                        this.fileSize = fileSize;
                        return this;
                }

                public FileTransfer build() {
                        return new FileTransfer(transferId, senderId, receiverId, fileName, fileSize);
                }
        }
}
