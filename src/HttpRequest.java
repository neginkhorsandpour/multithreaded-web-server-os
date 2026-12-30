import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

final class HttpRequest {
    static Request read(Socket s, Path root) throws IOException {
        s.setSoTimeout(3000);
        InputStream input=new BufferedInputStream(s.getInputStream());
        ByteArrayOutputStream buf=new ByteArrayOutputStream();
        int last=0;
        long start=System.nanoTime();
        do {
            int b=input.read();
            if (b<0 || buf.size()>=16384 || System.nanoTime()-start>3_000_000_000L)
                return Request.error(s,400);
            buf.write(b);
            last=(last<<8)|b;
        } while (last!=0x0d0a0d0a);
        String[] lines=buf.toString(StandardCharsets.ISO_8859_1).split("\r\n");
        if (lines.length==0) return Request.error(s,400);
        String[] parts=lines[0].split(" ",-1);
        if (parts.length!=3 || !parts[0].matches("[!#$%&'*+.^_|\u0060~A-Za-z0-9-]+")
                || !parts[2].matches("HTTP/1\\.[01]")) return Request.error(s,400);
        if (!parts[0].equals("GET")) return Request.error(s,501);
        for (int i=1;i<lines.length;i++)
            if (!lines[i].matches("[!#$%&'*+.^_|\u0060~A-Za-z0-9-]+:[^\\p{Cntrl}&&[^\\t]]*"))
                return Request.error(s,400);
        try {
            String[] target=parts[1].split("\\?",2);
            String path=URLDecoder.decode(target[0].replace("+","%2B"),StandardCharsets.UTF_8);
            if (!path.startsWith("/") || path.chars().anyMatch(Character::isISOControl)
                    || path.contains("\uFFFD")) return Request.error(s,400);
            if (path.contains("..") || path.contains("\\") || path.contains(":") || path.startsWith("//"))
                return Request.error(s,403);
            if (path.equals("/stats")) return new Request(s,200,null,0,-1);
            if (path.equals("/spin")) {
                if (target.length!=2 || !target[1].matches("ms=[0-9]+")) return Request.error(s,400);
                return new Request(s,200,null,0,Long.parseLong(target[1].substring(3)));
            }
            Path p=root.resolve(path.substring(1)).toRealPath();
            if (!p.startsWith(root)) return Request.error(s,403);
            if (!Files.isRegularFile(p)) return Request.error(s,404);
            if (!Files.isReadable(p)) return Request.error(s,403);
            return new Request(s,200,p,Files.size(p),-1);
        } catch (IllegalArgumentException ex) { return Request.error(s,400); }
        catch (AccessDeniedException ex) { return Request.error(s,403); }
        catch (IOException ex) { return Request.error(s,404); }
    }
}
