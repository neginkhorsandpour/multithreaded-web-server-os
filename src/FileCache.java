import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.locks.*;

final class FileCache {
    private static final class Node {
        final Path path;
        final byte[] data;
        Node prev, next;
        Node(Path p,byte[] d) { path=p; data=d; }
    }
    private final Map<Path,Node> map = new HashMap<>();
    private final ReentrantReadWriteLock rw = new ReentrantReadWriteLock(true);
    private final long limit;
    private Node head, tail;
    private long used, hits, misses, evictions;

FileCache(long bytes) {
    if (bytes < 0)
        throw new IllegalArgumentException("Negative cache capacity");
    limit = bytes;
}
    private void unlink(Node n) {
        if (n.prev==null) head=n.next; else n.prev.next=n.next;
        if (n.next==null) tail=n.prev; else n.next.prev=n.prev;
    }
    private void first(Node n) {
        n.prev=null;
        n.next=head;
        if (head!=null) head.prev=n; else tail=n;
        head=n;
    }

    byte[] get(Path key) {
        if (limit==0) return null;
        // A hit mutates recency. Never upgrade a held read lock.
        rw.writeLock().lock();
        try {
            Node n=map.get(key);
            if (n==null) { misses++; return null; }
            hits++;
            unlink(n);
            first(n);
            return n.data; // Workers only read these bytes, even after eviction.
        } finally { rw.writeLock().unlock(); }
    }

    void put(Path key,byte[] data) {
        if (limit==0 || data.length>limit) return;
        rw.writeLock().lock();
        try {
            // Another worker may have finished the same disk read first.
            if (map.containsKey(key)) return;
            while (used>limit-data.length) {
                Node old=tail;
                unlink(old);
                map.remove(old.path);
                used-=old.data.length;
                evictions++;
            }
            Node n=new Node(key,data);
            map.put(key,n);
            first(n);
            used+=data.length;
        } finally { rw.writeLock().unlock(); }
    }

    String stats() {
        rw.readLock().lock();
        try {
            return ",\"hits\":"+hits+",\"misses\":"+misses+",\"evictions\":"+evictions
                +",\"bytes\":"+used+",\"limit\":"+limit+",\"entries\":"+map.size()+"}";
        } finally { rw.readLock().unlock(); }
    }
}
