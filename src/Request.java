import java.net.Socket;
import java.nio.file.Path;

record Request(Socket socket, int status, Path file, long size, long delay) {
    // Successful requests without a file use -1 for stats, otherwise spin.
    static Request error(Socket s,int code) { return new Request(s,code,null,0,-1); }
}
