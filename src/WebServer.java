import java.io.*;
import java.net.*;

final class WebServer {
    private final ServerConfig cfg;
    WebServer(ServerConfig cfg) { this.cfg=cfg; }

    void run() throws IOException, InterruptedException {
        RequestBuffer buffer=new RequestBuffer(cfg);
        FileCache cache=new FileCache(cfg.bytes());
        try (ServerSocket server=new ServerSocket(cfg.port())) {
            for (int i=0;i<cfg.threads();i++)
                new Thread(new Worker(i,cfg,buffer,cache),"worker-"+i).start();
            System.out.println("Ready "+cfg);
            while (true) {
                Socket s=server.accept();
                boolean handedOff=false;
                try {
                    Request r;
                    try { r=HttpRequest.read(s,cfg.root()); }
                    catch (IOException | RuntimeException e) { r=Request.error(s,400); }
                    buffer.put(r);
                    handedOff=true;
                } finally {
                    if (!handedOff) s.close();
                }
            }
        }
    }
}
