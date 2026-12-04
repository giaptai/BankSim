package server;

import java.net.Socket;

import common.constants.AppConstants;

public class FileServer extends SoaptaServer {
    protected FileServer() {
        super(8081, AppConstants.MAX_FILE_CONNECTIONS);
    }

    private static class Holder {
        public static FileServer HOLDER = new FileServer();
    }

    public static FileServer getInstance() {
        return Holder.HOLDER;
    }

    @Override
    protected Runnable createHandler(Socket socket) {
        return new FileHandler(socket, this);
    }
}
