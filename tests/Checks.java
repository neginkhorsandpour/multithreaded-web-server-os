import java.nio.file.*;
import java.util.*;
import java.lang.reflect.*;

public class Checks {
    static Object field(Object o,String name) throws Exception {
        Field f=o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(o);
    }
    static void audit(FileCache c) throws Exception {
        Map<?,?> m=(Map<?,?>)field(c,"map");
        Object last=null;
        long bytes=0;
        int count=0;
        for (Object n=field(c,"head");n!=null;n=field(n,"next")) {
            assert ++count<=m.size() && field(n,"prev")==last && m.get(field(n,"path"))==n;
            bytes+=((byte[])field(n,"data")).length;
            last=n;
        }
        assert count==m.size() && last==field(c,"tail") && bytes==(long)field(c,"used") && bytes<=1024;
    }
    public static void main(String[] args) throws Exception {
        for (String policy:List.of("FIFO","SFF")) {
            var q=new RequestBuffer(new ServerConfig(Path.of("."),8003,1,3,policy,0));
            Request a=new Request(null,200,null,90,0),b=new Request(null,200,null,1,0),
                    c=new Request(null,200,null,1,0);
            q.put(a); q.put(b); q.put(c);
            var expected=policy.equals("FIFO")?List.of(a,b,c):List.of(b,c,a);
            for (Request r:expected) assert q.take(0)==r;
        }
        var cache=new FileCache(1024);
        Thread[] threads=new Thread[8];
        boolean[] ok=new boolean[8];
        for (int i=0;i<8;i++) {
            int id=i;
            threads[i]=new Thread(()->{
                for (int j=0;j<2000;j++) {
                    Path p=Path.of(""+((j+id)%19));
                    if (cache.get(p)==null) cache.put(p,new byte[150]);
                }
                ok[id]=true;
            });
            threads[i].start();
        }
        for (Thread t:threads) t.join();
        for (boolean b:ok) assert b;
        audit(cache);
        System.out.println("PASS stable dispatch and 16000 cache lookups");
    }
}
