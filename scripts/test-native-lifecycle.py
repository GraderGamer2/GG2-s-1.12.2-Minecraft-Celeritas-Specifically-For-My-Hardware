#!/usr/bin/env python3
"""Compile actual patched NativeBuffer against a deterministic allocation test double.

Tests Java-side lifetime/accounting and map ownership, not real native allocation,
OpenGL, or nondeterministic JVM phantom collection. Manually enqueued references
exercise the reclaim path without relying on System.gc timing.
"""
import pathlib
import subprocess
import sys
import tempfile

SOURCE = pathlib.Path(sys.argv[1]).resolve(strict=True)
ACTUAL = SOURCE / "common/src/main/java/org/embeddedt/embeddium/impl/common/util/NativeBuffer.java"


def main():
    with tempfile.TemporaryDirectory() as tmp:
        root = pathlib.Path(tmp)

        def write(package, name, body):
            path = root / package.replace(".", "/") / (name + ".java")
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text("package " + package + ";\n" + body, encoding="utf-8")

        write("it.unimi.dsi.fastutil.objects", "Reference2ReferenceMap", """
public interface Reference2ReferenceMap<K,V> extends java.util.Map<K,V> {}
""")
        write("it.unimi.dsi.fastutil.objects", "Reference2ReferenceOpenHashMap", """
public class Reference2ReferenceOpenHashMap<K,V> extends java.util.IdentityHashMap<K,V>
        implements Reference2ReferenceMap<K,V> {
    @Override public synchronized V put(K key,V value) { return super.put(key,value); }
    @Override public synchronized V remove(Object key) { return super.remove(key); }
    @Override public synchronized int size() { return super.size(); }
}
""")
        write("it.unimi.dsi.fastutil.objects", "Reference2ReferenceMaps", """
public final class Reference2ReferenceMaps {
    public static <K,V> Reference2ReferenceMap<K,V> synchronize(Reference2ReferenceMap<K,V> map) {
        return map;
    }
}
""")
        write("org.apache.logging.log4j", "LogManager", """
public final class LogManager { public static Logger getLogger(Class<?> type) { return new Logger(); } }
""")
        write("org.apache.logging.log4j", "Logger", """
public final class Logger {
    public void warn(String text,Object... args) {}
    public void error(String text,Object... args) {}
}
""")
        write("org.taumc.celeritas.lwjgl", "LWJGLServiceProvider", """
import java.nio.ByteBuffer;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
public final class LWJGLServiceProvider {
    public static final long NULL=0L;
    public static final Fake LWJGL=new Fake();
    public static final class Fake {
        private final AtomicLong next=new AtomicLong(1);
        private final ConcurrentHashMap<Long,ByteBuffer> buffers=new ConcurrentHashMap<>();
        public volatile boolean failCopy;
        public long nmemAlloc(int bytes) {
            long address=next.getAndIncrement();
            buffers.put(address,ByteBuffer.allocateDirect(bytes));
            return address;
        }
        public void nmemFree(long address) {
            if(buffers.remove(address)==null) throw new AssertionError("double free");
        }
        public ByteBuffer memByteBuffer(long address,int length) {
            ByteBuffer buffer=buffers.get(address);
            if(buffer==null||length<0||buffer.capacity()<length) throw new AssertionError("invalid address");
            return buffer.slice(0,length);
        }
        public void memCopy(ByteBuffer src,ByteBuffer dst) {
            if(failCopy) throw new IllegalStateException("simulated copy failure");
            dst.put(src.duplicate());
        }
        public int liveCount() { return buffers.size(); }
    }
}
""")
        probe = root / "NativeLifecycleProbe.java"
        probe.write_text("""
import org.embeddedt.embeddium.impl.common.util.NativeBuffer;
import java.lang.ref.Reference;
import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import static org.taumc.celeritas.lwjgl.LWJGLServiceProvider.LWJGL;

public final class NativeLifecycleProbe {
    static void check(boolean condition) { if(!condition) throw new AssertionError(); }
    static final Field TRACKED;
    static final Field KEY;
    static {
        try {
            TRACKED=NativeBuffer.class.getDeclaredField("ACTIVE_BUFFERS");
            KEY=NativeBuffer.class.getDeclaredField("trackingKey");
            TRACKED.setAccessible(true);
            KEY.setAccessible(true);
        } catch(ReflectiveOperationException e) { throw new AssertionError(e); }
    }
    static int tracked() throws Exception { return ((Map<?,?>)TRACKED.get(null)).size(); }
    static Reference<?> key(NativeBuffer b) throws Exception { return (Reference<?>)KEY.get(b); }
    static void empty() throws Exception {
        check(tracked()==0 && LWJGL.liveCount()==0 && NativeBuffer.getTotalAllocated()==0);
    }
    static void fails(Runnable action) {
        try { action.run(); throw new AssertionError("expected exception"); }
        catch(IllegalStateException expected) {}
    }
    static void poolProbe() throws Exception {
        empty();
        var first=new NativeBuffer(32);
        Reference<?> stale=key(first);
        first.free();
        check(tracked()==0 && LWJGL.liveCount()==1 && NativeBuffer.getTotalAllocated()==32);
        var second=new NativeBuffer(32);
        check(tracked()==1 && LWJGL.liveCount()==1 && NativeBuffer.getTotalAllocated()==32);
        fails(first::free);
        fails(first::getDirectBuffer);
        stale.enqueue();
        NativeBuffer.reclaim(false);
        second.getDirectBuffer().putInt(0,123);
        check(second.getDirectBuffer().getInt(0)==123);
        second.free();
        var distinct=new NativeBuffer(64);
        check(LWJGL.liveCount()==2 && NativeBuffer.getTotalAllocated()==96);
        distinct.free();
        NativeBuffer.trimPool();
        empty();

        // Retention bounded by slots and byte limit; leak recovery never pools.
        NativeBuffer[] many=new NativeBuffer[80];
        for(int i=0;i<many.length;i++) many[i]=new NativeBuffer(32768);
        for(var buffer:many) buffer.free();
        check(tracked()==0 && NativeBuffer.getTotalAllocated()<=1024*1024
                && LWJGL.liveCount()<=32);
        NativeBuffer.trimPool();
        empty();
        var huge=new NativeBuffer(1024*1024+1);
        huge.free();
        empty();
        var leaked=new NativeBuffer(64);
        key(leaked).enqueue();
        NativeBuffer.reclaim(false);
        empty();

        ByteBuffer src=ByteBuffer.allocateDirect(32);
        LWJGL.failCopy=true;
        fails(()->NativeBuffer.copy(src));
        LWJGL.failCopy=false;
        check(tracked()==0);
        NativeBuffer.trimPool();
        empty();

        for(int i=0;i<100;i++) {
            var b=new NativeBuffer(32);
            var gate=new CountDownLatch(1);
            var accepted=new AtomicInteger();
            var rejected=new AtomicInteger();
            var unexpected=new AtomicReference<Throwable>();
            Runnable release=()->{
                try { gate.await(); b.free(); accepted.incrementAndGet(); }
                catch(IllegalStateException expected) { rejected.incrementAndGet(); }
                catch(Throwable error) { unexpected.compareAndSet(null,error); }
            };
            Thread a=new Thread(release),c=new Thread(release);
            a.start();c.start();gate.countDown();a.join();c.join();
            check(accepted.get()==1 && rejected.get()==1 && unexpected.get()==null);
            check(tracked()==0 && LWJGL.liveCount()==1);
        }
        NativeBuffer.trimPool();
        empty();
        System.out.println("NativeBuffer opt-in pool probe passed");
    }
    static void adoptionProbe() throws Exception {
        empty();
        long address=LWJGL.nmemAlloc(128);
        LWJGL.memByteBuffer(address,128).putInt(0,12345);
        var owner=NativeBuffer.adoptExactAllocation(address,128);
        check(owner.getLength()==128 && tracked()==1 && NativeBuffer.getTotalAllocated()==128);
        check(LWJGL.liveCount()==1 && owner.getDirectBuffer().getInt(0)==12345);
        owner.free();
        fails(owner::free);
        fails(owner::getDirectBuffer);
        NativeBuffer.trimPool();
        empty();
        try {
            NativeBuffer.adoptExactAllocation(0,128);
            throw new AssertionError("null address accepted");
        } catch(IllegalArgumentException expected) {}
        try {
            NativeBuffer.adoptExactAllocation(1,0);
            throw new AssertionError("zero length accepted");
        } catch(IllegalArgumentException expected) {}
    }
    static void segmentedProbe() throws Exception {
        empty();
        for(int trial=0;trial<256;trial++){
            NativeBuffer a=new NativeBuffer(8),b=new NativeBuffer(12);
            a.getDirectBuffer().putLong(0,123456789L);
            b.getDirectBuffer().putInt(0,42).putLong(4,987654321L);
            try { NativeBuffer.joinOwned(new NativeBuffer[]{a,a});throw new AssertionError(); }
            catch(IllegalArgumentException expected){}
            NativeBuffer joined=NativeBuffer.joinOwned(new NativeBuffer[]{a,b});
            check(joined.getLength()==20 && joined.getChunkCount()==2 && tracked()==2);
            check(joined.getChunk(0).getLong(0)==123456789L);
            check(joined.getChunk(1).getInt(0)==42 && joined.getChunk(1).getLong(4)==987654321L);
            if((trial&1)==0){
                ByteBuffer merged=joined.getDirectBuffer();
                check(joined.getChunkCount()==1 && tracked()==1);
                check(merged.getLong(0)==123456789L && merged.getInt(8)==42 && merged.getLong(12)==987654321L);
                merged.putInt(8,88);
                check(joined.getChunk(0).getInt(8)==88);
                fails(a::getDirectBuffer);fails(b::getDirectBuffer);
            }
            joined.free();fails(joined::free);fails(joined::getDirectBuffer);fails(joined::getChunkCount);
            fails(a::getDirectBuffer);fails(b::getDirectBuffer);
            NativeBuffer.trimPool();empty();
        }
        // Simulate GC of the composite's constituent native owners. Their
        // independent tracking keys must remain the only accounting records.
        NativeBuffer a=new NativeBuffer(8),b=new NativeBuffer(12);
        NativeBuffer joined=NativeBuffer.joinOwned(new NativeBuffer[]{a,b});
        check(joined.getChunkCount()==2 && tracked()==2);
        key(a).enqueue();key(b).enqueue();NativeBuffer.reclaim(false);empty();
        System.out.println("Segmented owner and lazy materialization probe passed");
    }
    public static void main(String[] args) throws Exception {
        adoptionProbe();
        segmentedProbe();
        long address=LWJGL.nmemAlloc(128);
        LWJGL.memByteBuffer(address,128).putInt(0,56789);
        var prefix=NativeBuffer.adoptAllocation(address,64,128);
        check(prefix.getLength()==64 && prefix.getDirectBuffer().capacity()==64);
        check(prefix.getDirectBuffer().getInt(0)==56789 && NativeBuffer.getTotalAllocated()==128);
        prefix.free();
        if(Integer.getInteger("gg2.celeritas.nativePoolMiB",0)>0) {
            check(NativeBuffer.getTotalAllocated()==128);
            var reused=new NativeBuffer(128);
            check(LWJGL.liveCount()==1 && reused.getLength()==128);
            reused.free();
        }
        NativeBuffer.trimPool();
        empty();
        long leakedAddress=LWJGL.nmemAlloc(128);
        var leakedPrefix=NativeBuffer.adoptAllocation(leakedAddress,96,128);
        key(leakedPrefix).enqueue();
        NativeBuffer.reclaim(false);
        empty();
        fails(leakedPrefix::free);
        try {
            NativeBuffer.adoptAllocation(1,128,64);
            throw new AssertionError("invalid physical size accepted");
        } catch(IllegalArgumentException expected) {}
        if(Integer.getInteger("gg2.celeritas.nativePoolMiB",0)>0) {
            poolProbe();
            return;
        }
        empty();
        for(int i=0;i<10000;i++) {
            var b=new NativeBuffer(16);
            check(tracked()==1 && NativeBuffer.getTotalAllocated()==16);
            b.getDirectBuffer().putInt(0,i);
            check(b.getDirectBuffer().getInt(0)==i);
            Reference<?> ref=key(b);
            b.free();
            empty();
            fails(b::free);
            fails(b::getDirectBuffer);
            ref.enqueue(); // stale entry must be ignored
            NativeBuffer.reclaim(false);
            empty();
        }
        var leaked=new NativeBuffer(32);
        key(leaked).enqueue(); // deterministic stand-in for GC enqueue
        NativeBuffer.reclaim(false);
        empty();
        fails(leaked::free);
        fails(leaked::getDirectBuffer);

        ByteBuffer src=ByteBuffer.allocateDirect(8);
        src.putInt(0,123456).putInt(4,98765);
        src.position(4);
        var copy=NativeBuffer.copy(src);
        check(src.position()==4 && copy.getLength()==4);
        check(copy.getDirectBuffer().getInt(0)==98765);
        copy.free();
        LWJGL.failCopy=true;
        fails(()->NativeBuffer.copy(src));
        LWJGL.failCopy=false;
        empty();

        for(int i=0;i<200;i++) {
            var b=new NativeBuffer(8);
            var gate=new CountDownLatch(1);
            var succeeded=new AtomicInteger();
            var rejected=new AtomicInteger();
            var unexpected=new AtomicReference<Throwable>();
            Runnable release=()->{
                try { gate.await(); b.free(); succeeded.incrementAndGet(); }
                catch(IllegalStateException expected) { rejected.incrementAndGet(); }
                catch(Throwable error) { unexpected.compareAndSet(null,error); }
            };
            Thread a=new Thread(release), c=new Thread(release);
            a.start(); c.start(); gate.countDown(); a.join(); c.join();
            check(unexpected.get()==null && succeeded.get()==1 && rejected.get()==1);
            empty();
        }
        System.out.println("NativeBuffer lifecycle probe passed (allocation test double)");
    }
}
""", encoding="utf-8")
        classes = root / "classes"
        classes.mkdir()
        subprocess.run(["javac", "-d", str(classes), *map(str, root.rglob("*.java")), str(ACTUAL)], check=True)
        subprocess.run(["java", "-cp", str(classes), "NativeLifecycleProbe"], check=True)
        subprocess.run(["java", "-Dgg2.celeritas.nativePoolMiB=1", "-cp", str(classes), "NativeLifecycleProbe"], check=True)


if __name__ == "__main__":
    main()
