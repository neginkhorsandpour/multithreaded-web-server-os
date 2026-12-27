import java.io.*;
import java.net.Socket;
import java.nio.file.*;

record Worker(int id,ServerConfig cfg,RequestBuffer buffer,FileCache cache) implements Runnable {
    public void run() {
        try {
            while (true) {
                Request r=buffer.take(id);
                try (Socket client=r.socket()) {
                    serve(r,client.getOutputStream());
                } catch (IOException | RuntimeException ex) {
                    System.err.println("worker-"+id+": "+ex);
                }
            }
        } catch (InterruptedException ex) { Thread.currentThread().interrupt(); }
    }

    private void serve(Request r,OutputStream out) throws IOException, InterruptedException {
        if (r.status()!=200) {
            HttpResponse.text(out,r.status(),"HTTP "+r.status());
        } else if (r.file()!=null) {
            sendFile(r.file(),out);
        } else if (r.delay()<0) {
            HttpResponse.text(out,200,buffer.stats()+cache.stats());
        } else {
            Thread.sleep(r.delay());
            HttpResponse.text(out,200,"OK");
        }
    }

    private void sendFile(Path p,OutputStream out) throws IOException {
        boolean started=false;
        try {
            // Recheck the resolved path after waiting in the buffer.
            if (!p.toRealPath().startsWith(cfg.root())) {
                HttpResponse.text(out,403,"Forbidden");
                return;
            }
            String type=Files.probeContentType(p);
            if (type==null) type="application/octet-stream";
            byte[] data=cache.get(p);
            if (data==null) {
                long n=Files.size(p);
                try (InputStream in=Files.newInputStream(p,LinkOption.NOFOLLOW_LINKS)) {
                    if (cfg.bytes()==0 || n>cfg.bytes() || n>Integer.MAX_VALUE-8) {
                        started=true;
                        HttpResponse.header(out,200,type,n);
                        in.transferTo(out);
                        return;
                    }
                    data=in.readNBytes((int)n);
                    if (data.length!=n) throw new EOFException("File changed during read");
                    cache.put(p,data);
                }
            }
            started=true;
            HttpResponse.header(out,200,type,data.length);
            out.write(data);
        } catch (IOException ex) {
            if (started) throw ex;
            HttpResponse.text(out,ex instanceof NoSuchFileException?404:500,"File unavailable");
        }
    }
}
