#!/usr/bin/env python3
"""Compile real patched arena/segment with in-memory GL command doubles.

Checks best-fit selection, tie order, free index updates and relocation bytes.
Does not simulate GPU concurrency, fences, driver timings or allocation costs.
"""
import pathlib
import subprocess
import sys
import tempfile

source=pathlib.Path(sys.argv[1]).resolve(strict=True)
base="org.embeddedt.embeddium.impl."
with tempfile.TemporaryDirectory() as tmp:
    root=pathlib.Path(tmp)
    def write(package,name,body):
        path=root/package.replace(".","/")/(name+".java")
        path.parent.mkdir(parents=True,exist_ok=True)
        path.write_text("package "+package+";\n"+body,encoding="utf-8")
    write(base+"gl.buffer","GlBuffer","public class GlBuffer { public byte[] bytes; }")
    write(base+"gl.buffer","GlMutableBuffer","public class GlMutableBuffer extends GlBuffer {}")
    write(base+"gl.buffer","GlBufferUsage","public enum GlBufferUsage { STATIC_DRAW }")
    write(base+"gl.device","CommandList","""
import org.embeddedt.embeddium.impl.gl.buffer.*;
public class CommandList {
    public boolean failAllocation, failCopy;
    public int liveBuffers;
    public GlMutableBuffer createMutableBuffer() { liveBuffers++; return new GlMutableBuffer(); }
    public void allocateStorage(GlMutableBuffer b,long size,GlBufferUsage usage) {
        if(failAllocation) throw new IllegalStateException("injected allocation failure");
        b.bytes=new byte[Math.toIntExact(size)];
    }
    public void copyBufferSubData(GlBuffer src,GlBuffer dst,long read,long write,long size) {
        if(failCopy) throw new IllegalStateException("injected copy failure");
        System.arraycopy(src.bytes,Math.toIntExact(read),dst.bytes,Math.toIntExact(write),Math.toIntExact(size));
    }
    public void deleteBuffer(GlBuffer b) { liveBuffers--; b.bytes=null; }
}
""")
    write(base+"common.util","NativeBuffer","""
import java.nio.ByteBuffer;
public class NativeBuffer {
    private final ByteBuffer[] chunks;
    public NativeBuffer(int size) { chunks=new ByteBuffer[]{ByteBuffer.allocate(size)}; }
    public NativeBuffer(byte[]... parts) {
        chunks=new ByteBuffer[parts.length];
        for(int i=0;i<parts.length;i++)chunks[i]=ByteBuffer.wrap(parts[i]);
    }
    public int getLength() { int n=0;for(ByteBuffer b:chunks)n+=b.capacity();return n; }
    public int getChunkCount(){return chunks.length;}
    public ByteBuffer getChunk(int i){return chunks[i].duplicate();}
    public ByteBuffer getDirectBuffer() {
        if(chunks.length!=1)throw new AssertionError("segmented upload materialized");
        return chunks[0].duplicate();
    }
}
""")
    write(base+"gl.arena","PendingUpload","""
import org.embeddedt.embeddium.impl.common.util.NativeBuffer;
public class PendingUpload {
    private final NativeBuffer data;
    private GlBufferSegment segment;
    public PendingUpload(NativeBuffer data) { this.data=data; }
    public NativeBuffer getDataBuffer() { return data; }
    public void setResult(GlBufferSegment result) { if(segment!=null)throw new AssertionError();segment=result; }
    public GlBufferSegment getResult() { return segment; }
}
""")
    write(base+"gl.arena.staging","StagingBuffer","""
import org.embeddedt.embeddium.impl.gl.device.CommandList;
import org.embeddedt.embeddium.impl.gl.buffer.GlBuffer;
import java.nio.ByteBuffer;
public class StagingBuffer {
    public void enqueueCopy(CommandList c,ByteBuffer data,GlBuffer dst,long offset) {
        data.duplicate().get(dst.bytes,Math.toIntExact(offset),data.remaining());
    }
    public void flush(CommandList c) {}
}
""")
    write(base+"gl.arena","ArenaProbe","""
import org.embeddedt.embeddium.impl.gl.device.CommandList;
import org.embeddedt.embeddium.impl.gl.arena.staging.StagingBuffer;
import org.embeddedt.embeddium.impl.common.util.NativeBuffer;
import java.lang.reflect.*;
import java.util.*;
public class ArenaProbe {
    static void check(boolean b) { if(!b)throw new AssertionError(); }
    static final int STRIDE=4;
    static final Field HEAD,INDEX,CAPACITY;
    static final Method FIND,ALLOC,RESIZE,ASSERT;
    static {
        try {
            HEAD=GlBufferArena.class.getDeclaredField("head");
            INDEX=GlBufferArena.class.getDeclaredField("freeIndex");
            CAPACITY=GlBufferArena.class.getDeclaredField("capacity");
            FIND=GlBufferArena.class.getDeclaredMethod("findFree",int.class);
            ALLOC=GlBufferArena.class.getDeclaredMethod("alloc",int.class);
            RESIZE=GlBufferArena.class.getDeclaredMethod("resize",CommandList.class,int.class);
            ASSERT=GlBufferArena.class.getDeclaredMethod("checkAssertions0");
            for(var f:new Field[]{HEAD,INDEX,CAPACITY})f.setAccessible(true);
            for(var m:new Method[]{FIND,ALLOC,RESIZE,ASSERT})m.setAccessible(true);
        }catch(Exception e){throw new AssertionError(e);}
    }
    static GlBufferSegment linear(GlBufferArena a,int size)throws Exception {
        GlBufferSegment best=null;
        for(var s=(GlBufferSegment)HEAD.get(a);s!=null;s=s.getNext()){
            if(s.isFree()&&s.getLength()>=size&&(best==null||s.getLength()<best.getLength()))best=s;
        }
        return best;
    }
    static void validate(GlBufferArena a,Map<GlBufferSegment,Byte> live)throws Exception {
        ASSERT.invoke(a);
        int offset=0,free=0,used=0;
        var index=(Map<?,?>)INDEX.get(a);
        for(var s=(GlBufferSegment)HEAD.get(a);s!=null;s=s.getNext()){
            check(s.getOffset()==offset && s.getLength()>0);
            if(s.isFree()){
                free++;
                if(index!=null)check(index.get(((long)s.getLength()<<32)|Integer.toUnsignedLong(s.getOffset()))==s);
            }else{
                used+=s.getLength();
                check(live.containsKey(s));
                byte value=live.get(s);
                for(int i=s.getOffset()*STRIDE;i<s.getEnd()*STRIDE;i++)check(a.getBufferObject().bytes[i]==value);
            }
            offset=s.getEnd();
        }
        check(offset==CAPACITY.getInt(a));
        check((long)used*STRIDE==a.getDeviceUsedMemoryL());
        if(index!=null)check(index.size()==free);
    }
    public static void main(String[] args)throws Exception {
        var c=new CommandList();
        var a=new GlBufferArena(c,STRIDE,256,new StagingBuffer());
        var live=new LinkedHashMap<GlBufferSegment,Byte>();
        var rng=new Random(7735);
        RESIZE.invoke(a,c,128);
        // The actual arena must use one contiguous allocation and preserve each
        // part's exact byte length, even when boundaries are not stride aligned.
        for(int trial=0;trial<500;trial++){
            byte[][] parts=new byte[2+rng.nextInt(6)][];
            int length=0;
            for(int i=0;i<parts.length;i++){parts[i]=new byte[1+rng.nextInt(32)];rng.nextBytes(parts[i]);length+=parts[i].length;}
            var upload=new PendingUpload(new NativeBuffer(parts));
            check(!a.upload(c,java.util.stream.Stream.of(upload)));
            var segment=upload.getResult();
            check(segment.getLength()==(length+STRIDE-1)/STRIDE);
            int offset=segment.getOffset()*STRIDE;
            for(byte[] part:parts)for(byte value:part)check(a.getBufferObject().bytes[offset++]==value);
            a.free(segment);validate(a,live);
        }
        for(int step=0;step<10000;step++){
            if(!live.isEmpty()&&(live.size()>32||rng.nextInt(3)==0)){
                var entries=new ArrayList<>(live.keySet());
                var s=entries.get(rng.nextInt(entries.size()));
                live.remove(s);a.free(s);
            }else{
                int size=1+rng.nextInt(48);
                var expected=linear(a,size);
                check(FIND.invoke(a,size)==expected);
                if(expected==null){
                    int used=(int)(a.getDeviceUsedMemoryL()/STRIDE);
                    RESIZE.invoke(a,c,Math.max(CAPACITY.getInt(a),used+size+16));
                    expected=linear(a,size);
                }
                int expectedOffset=expected.getEnd()-size;
                byte value=(byte)rng.nextInt(256);
                var data=new NativeBuffer(size*STRIDE);
                var view=data.getDirectBuffer();
                while(view.hasRemaining())view.put(value);
                var upload=new PendingUpload(data);
                check(!a.upload(c,java.util.stream.Stream.of(upload)));
                var s=upload.getResult();
                check(s.getOffset()==expectedOffset&&s.getLength()==size);
                live.put(s,value);
            }
            if(step%31==0){
                int used=(int)(a.getDeviceUsedMemoryL()/STRIDE);
                RESIZE.invoke(a,c,used+rng.nextInt(100));
            }
            validate(a,live);
            if(step%97==0 && !live.isEmpty()){
                var oldBuffer=a.getBufferObject();
                int oldCap=CAPACITY.getInt(a);
                var oldHead=HEAD.get(a);
                var bytes=oldBuffer.bytes.clone();
                int[] offsets=live.keySet().stream().mapToInt(GlBufferSegment::getOffset).toArray();
                for(int fault=0;fault<2;fault++){
                    c.failAllocation=fault==0;
                    c.failCopy=fault==1;
                    try {
                        RESIZE.invoke(a,c,oldCap+17);
                        throw new AssertionError("injected failure did not propagate");
                    } catch(InvocationTargetException expected) {
                        check(expected.getCause() instanceof IllegalStateException);
                    } finally {
                        c.failAllocation=false;c.failCopy=false;
                    }
                    check(a.getBufferObject()==oldBuffer && HEAD.get(a)==oldHead && CAPACITY.getInt(a)==oldCap);
                    check(c.liveBuffers==1 && Arrays.equals(bytes,oldBuffer.bytes));
                    check(Arrays.equals(offsets,live.keySet().stream().mapToInt(GlBufferSegment::getOffset).toArray()));
                    validate(a,live);
                }
            }
            for(int size=1;size<=48;size+=7)check(FIND.invoke(a,size)==linear(a,size));
        }
        for(var s:live.keySet())a.free(s);
        live.clear();validate(a,live);
        a.delete(c);
        check(c.liveBuffers==0);
        var index=(Map<?,?>)INDEX.get(a);
        check(index==null||index.isEmpty());
        System.out.println("Arena index/relocation probe passed");
    }
}
""")
    actual=source/"common/src/main/java"/base.replace(".","/")/"gl/arena"
    classes=root/"classes"
    classes.mkdir()
    # Compile the real transfer command as well as the arena and segment.
    # Keep the isolated source set explicit; do not substitute a fake copy command.
    production_sources = [actual / name for name in (
        "GlBufferArena.java", "GlBufferSegment.java", "PendingBufferCopyCommand.java")]
    for path in production_sources:
        if not path.is_file():
            raise FileNotFoundError(path)
    subprocess.run(["javac","-d",str(classes),*map(str,root.rglob("*.java")),
                    *map(str,production_sources)],check=True)
    for options in [[],["-Dgg2.celeritas.indexFreeSegments=true"]]:
        subprocess.run(["java",*options,"-cp",str(classes),base+"gl.arena.ArenaProbe"],check=True)
