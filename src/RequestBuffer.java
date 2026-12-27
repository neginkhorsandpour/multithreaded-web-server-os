import java.util.*;
import java.util.concurrent.locks.*;

final class RequestBuffer {
    private record Entry(Request request,long entered) {}
    private final List<Entry> queue = new ArrayList<>();
    private final ReentrantLock lock = new ReentrantLock();
    private final Condition notEmpty = lock.newCondition(), notFull = lock.newCondition();
    private final ServerConfig cfg;
    private final long[] counts;
    private long total, fullWaits, emptyWaits;
    private int peak;
    private double meanMs;

    RequestBuffer(ServerConfig cfg) {
        this.cfg = cfg;
        counts = new long[cfg.threads()];
    }

    void put(Request req) throws InterruptedException {
        lock.lock();
        try {
            while (queue.size()==cfg.capacity()) {
                fullWaits++;
                notFull.await();
            }
            queue.add(new Entry(req,System.nanoTime()));
            peak = Math.max(peak,queue.size());
            notEmpty.signal();
        } finally { lock.unlock(); }
    }

    Request take(int id) throws InterruptedException {
        lock.lock();
        try {
            while (queue.isEmpty()) {
                emptyWaits++;
                notEmpty.await();
            }
            int pick = 0;
            // Strict comparison keeps the earliest entry on ties.
            if (cfg.policy().equals("SFF"))
                for (int i=1;i<queue.size();i++)
                    if (queue.get(i).request.size()<queue.get(pick).request.size()) pick=i;
            Entry e = queue.remove(pick);
            double ms = (System.nanoTime()-e.entered)/1e6;
            counts[id]++;
            meanMs += (ms-meanMs)/++total;
            notFull.signal();
            return e.request;
        } finally { lock.unlock(); }
    }

    String stats() {
        lock.lock();
        try {
            return "{\"total\":"+total+",\"workers\":"+Arrays.toString(counts)
                +",\"queue\":"+queue.size()+",\"peak\":"+peak+",\"capacity\":"+cfg.capacity()
                +",\"policy\":\""+cfg.policy()+"\",\"avg_wait_ms\":"+meanMs
                +",\"full_waits\":"+fullWaits+",\"empty_waits\":"+emptyWaits;
        } finally { lock.unlock(); }
    }
}
