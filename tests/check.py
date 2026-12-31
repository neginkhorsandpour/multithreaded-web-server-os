"""Local integration tests. Run via bash tests/run_all.sh."""
from http.client import HTTPConnection
import threading, contextlib, json, os, pathlib, socket, subprocess, sys, tempfile, time
from multiprocessing.dummy import Pool as Clients
from pathlib import Path


def start_args(t=4,b=8,s='FIFO',c=1):
    return ['java','-jar','wserver.jar','-d',str(root),'-p',str(port),'-t',str(t),'-b',str(b),'-s',s,'-c',str(c)]

@contextlib.contextmanager
def server(*args,**kw):
    global port,proc
    with socket.socket() as sock:
        sock.bind(('127.0.0.1',0))
        port=sock.getsockname()[1]
    with tempfile.TemporaryFile() as log:
        proc=subprocess.Popen(start_args(*args,**kw),stdout=log,stderr=log)
        try:
            for _ in range(150):
                if proc.poll() is not None: raise RuntimeError('startup failed')
                if os.fstat(log.fileno()).st_size: break
                time.sleep(.025)
            else: raise TimeoutError('startup')
            yield
        finally:
            proc.terminate()
            try: proc.wait(4)
            except subprocess.TimeoutExpired: proc.kill();proc.wait()
            log.seek(0)
            for line in log.read().decode().splitlines():
                if not line.startswith('Ready'): print(line)

def get(path,code=200):
    conn=HTTPConnection('127.0.0.1',port,timeout=10)
    try:
        conn.request('GET','/'+path)
        resp=conn.getresponse()
        data=resp.read()
        assert resp.status==code and int(resp.getheader('Content-Length'))==len(data),path
        assert resp.getheader('Connection')=='close' and resp.getheader('Content-Type')
        return data
    finally: conn.close()

def stats():
    d=json.loads(get('stats'))
    assert sum(d['workers'])==d['total'] and 0<=d['queue']<=d['peak']<=d['capacity']
    assert 0<=d['bytes']<=d['limit'] and d['avg_wait_ms']>=0
    return d

def raw(line):
    s=socket.create_connection(('127.0.0.1',port),timeout=8)
    s.sendall((line+'\r\nHost: localhost\r\n\r\n').encode())
    return s

def http():
    with server(c=1024):
        for path,method,status in [('a','GET',200),('missing','GET',404),('../x','GET',403),
                                   ('a','POST',501),('a','GET',200),('spin?ms=1','GET',200),
                                   ('spin?ms=-1','GET',400)]:
            out=subprocess.check_output(['curl','-sS','--max-time','5','--path-as-is','-o',os.devnull,
                  '-w','%{http_code}','-X',method,f'http://127.0.0.1:{port}/{path}'],timeout=6)
            assert int(out)==status,(path,out)
        d=stats()
        assert (d['hits'],d['misses'])==(1,1)
        for p in ['text.txt','big.bin','empty','a']:
            assert get(p)==(root/p).read_bytes()

def security():
    with server():
        for path in ['%2e%2e/x','a..b','%2Fetc/passwd','%5Cfoo']:
            get(path,403)
        for path in ['spin','spin?ms=x','spin?ms=','spin?ms=999999999999999999999','%zz']:
            get(path,400)
        try: (root/'link').symlink_to(root.parent/'secret')
        except OSError: print('SKIP symlink unavailable')
        else: get('link',403)
        for line,code in [('POST /../x HTTP/1.1',501),('broken',400),('GET / HTTP/1.1\r\nBad',400),
                          ('GET / HTTP/1.1\r\nX: '+'x'*17000,400)]:
            with raw(line) as s: assert s.recv(64).startswith(f'HTTP/1.1 {code}'.encode())
        raw('GET /big.bin HTTP/1.1').close()
        assert get('a')==A

def config():
    for flags in ['-t 0','-b 0','-t -1','-b -1','-p 1023','-p 65536','-s BAD','-c -1','-c 999999999999999999',
                  '-t abc','-p','-z 1','-d nonexistent','-p 999999999999']:
        p=subprocess.run(['java','-jar','wserver.jar']+flags.split(),capture_output=True,timeout=4)
        assert p.returncode!=0 and p.stderr,flags

def concurrency():
    for t in (1,4):
        with server(t,8),Clients(4) as pool:
            def timed(i):
                start=time.monotonic()
                get('spin?ms=1000')
                return time.monotonic()-start
            times=sorted(pool.map(timed,range(4)))
            print(t,'workers seconds',*[round(x,3) for x in times])
            assert all(abs(v-(i//t+1))<.8 for i,v in enumerate(times))

def scheduling():
    for pol in ['FIFO','SFF']:
        with server(1,8,pol,0):
            samples=[]
            for _ in range(3):
                with raw('GET /spin?ms=350 HTTP/1.1') as busy:
                    time.sleep(.06)
                    with raw('GET /big.bin HTTP/1.1') as big,raw('GET /a HTTP/1.1') as small:
                        start=time.monotonic()
                        result=[]
                        def watch_small():
                            data=small.recv(128)
                            if data.startswith(b'HTTP/1.1 200'):
                                result.append(time.monotonic()-start)
                        watcher=threading.Thread(target=watch_small)
                        watcher.start()
                        assert b'200' in busy.recv(128)
                        assert big.recv(128,socket.MSG_PEEK).startswith(b'HTTP/1.1 200')
                        # Delay draining a response larger than the socket buffer.
                        time.sleep(.08)
                        assert bool(result)==(pol=='SFF')
                        count=0
                        while chunk:=big.recv(65536): count+=len(chunk)
                        assert count>=20000000
                        watcher.join(5)
                        assert len(result)==1
                        samples.extend(result)
            print(pol,'small header ms (80ms delayed large reader)',[round(x*1000,1) for x in samples])

def cache():
    with server():
        for key in 'abac': get(key)
        d=stats()
        assert (d['hits'],d['misses'],d['evictions'])==(1,3,1)
        get('a'); assert stats()['hits']==2
        get('b'); assert stats()['misses']==4
        old=stats()['evictions']
        get('d'); d=stats()
        assert d['evictions']==old+2 and d['bytes']==900
        get('big.bin'); assert stats()['bytes']==900
    with server(c=0):
        get('a'); get('a')
        assert not any(stats()[k] for k in ['hits','misses','bytes','evictions'])
    with server(),Clients(12) as pool:
        assert all(x==A for x in pool.map(get,['a']*60))
        d=stats()
        assert d['entries']==1 and d['bytes']==500 and d['hits']+d['misses']==60

def stress():
    with server(4,2),Clients(20) as pool:
        def descriptors():
            p=Path(f'/proc/{proc.pid}/fd')
            return len(list(p.iterdir())) if p.exists() else None
        get('a');time.sleep(.1)
        before=descriptors()
        paths=['spin?ms=25']*32+['a','b','c','d','stats','spin?ms=2']*80
        for path,data in zip(paths,pool.map(get,paths)):
            if path=='stats':
                j=json.loads(data)
                assert j['total']==sum(j['workers']) and j['peak']<=2
            elif len(path)==1: assert data==(root/path).read_bytes()
        d=stats()
        assert d['total']==len(paths)+2 and d['full_waits'] and d['empty_waits'] and len(d['workers'])==4
        time.sleep(.1)
        after=descriptors()
        if before is not None: assert after<=before+2
        print('stress',d,'fd',before,after)

with tempfile.TemporaryDirectory() as tmp:
    root=Path(tmp)/'www';root.mkdir()
    (root.parent/'secret').write_text('outside')
    A=b'a'*500
    for k,n in zip('abcd',[500,500,500,900]): (root/k).write_bytes(k.encode()*n)
    (root/'text.txt').write_bytes('سلام'.encode())
    (root/'empty').touch()
    (root/'big.bin').write_bytes(os.urandom(20000000))
    subprocess.run(['java','-ea','-cp','build','Checks'],check=True,timeout=15)
    for name in sys.argv[1:] or 'http security config concurrency scheduling cache stress'.split():
        globals()[name]()
        print('PASS',name)
