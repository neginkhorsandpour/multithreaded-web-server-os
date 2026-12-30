import java.io.*;
import java.nio.charset.StandardCharsets;

final class HttpResponse {
    static void header(OutputStream out,int code,String type,long length) throws IOException {
        String reason=switch(code) {
            case 200 -> "OK";
            case 400 -> "Bad Request";
            case 403 -> "Forbidden";
            case 404 -> "Not Found";
            case 501 -> "Not Implemented";
            default -> "Internal Server Error";
        };
        String h="HTTP/1.1 "+code+" "+reason+"\r\nContent-Type: "+type+
            "\r\nContent-Length: "+length+"\r\nConnection: close\r\n\r\n";
        out.write(h.getBytes(StandardCharsets.US_ASCII));
    }
    static void text(OutputStream out,int code,String body) throws IOException {
        byte[] bytes=(body+"\n").getBytes(StandardCharsets.UTF_8);
        header(out,code,(body.startsWith("{")?"application/json":"text/plain")+"; charset=utf-8",bytes.length);
        out.write(bytes);
    }
}
