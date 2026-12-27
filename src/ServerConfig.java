import java.nio.file.*;
import java.util.*;

record ServerConfig(Path root, int port, int threads, int capacity, String policy, long bytes) {
    static ServerConfig parse(String[] args) throws Exception {
        Map<String,String> opts = new HashMap<>();
        for (int i=0; i<args.length; i+=2) {
            String key = args[i];
            if (!Set.of("-d","-p","-t","-b","-s","-c").contains(key)
                    || i+1==args.length || args[i+1].isBlank() || opts.put(key,args[i+1])!=null)
                throw new IllegalArgumentException("Invalid, repeated or incomplete option: "+key);
        }
        Path root = Path.of(opts.getOrDefault("-d",".")).toRealPath();
        if (!Files.isDirectory(root) || !Files.isReadable(root))
            throw new IllegalArgumentException("Invalid directory: "+root);
        int p = Integer.parseInt(opts.getOrDefault("-p","10000"));
        int t = Integer.parseInt(opts.getOrDefault("-t","1"));
        int b = Integer.parseInt(opts.getOrDefault("-b","1"));
        long c = Math.multiplyExact(Long.parseLong(opts.getOrDefault("-c","0")),1024L);
        String s = opts.getOrDefault("-s","FIFO");
        if (p<1024 || p>65535 || t<1 || b<1 || c<0 || !Set.of("FIFO","SFF").contains(s))
            throw new IllegalArgumentException("Need port 1024..65535, positive t/b, FIFO or SFF, nonnegative KB");
        return new ServerConfig(root,p,t,b,s,c);
    }
}
