#!/usr/bin/env python3
"""Compile actual fallback staging with deterministic native/GL test doubles."""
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
    write(base+"gl.buffer","GlBufferUsage","public enum GlBufferUsage { STREAM_COPY }")
    write("org.taumc.celeritas.lwjgl","LWJGLServiceProvider","""
import java.nio.ByteBuffer;
import java.util.Arrays;
public final class LWJGLServiceProvider {
    public static final Fake LWJGL=new Fake();
    public static final class Fake {
        public byte[] scratch;
        public ByteBuffer input;
        public int allocations,frees;
        public long nmemRealloc(long address,long bytes) {
            if(address!=0 && address!=1024) throw new AssertionError();
            scratch=scratch==null?new byte[(int)bytes]:Arrays.copyOf(scratch,(int)bytes);
            allocations++;
            return 1024;
        }
        public long memAddress(ByteBuffer data) { input=data.duplicate();return 1; }
        public void memCopy(long src,long dst,long size) {
            if(src!=1 || scratch==null) throw new AssertionError();
            input.get(scratch,(int)(dst-1024),(int)size);
        }
        public void nmemFree(long address) {
            if(address!=1024 || scratch==null)throw new AssertionError("invalid free");
            scratch=null;frees++;
        }
    }
}
""")
    write(base+"gl.device","CommandList","""
import java.nio.ByteBuffer;
import java.util.Arrays;
import org.embeddedt.embeddium.impl.gl.buffer.*;
import static org.taumc.celeritas.lwjgl.LWJGLServiceProvider.LWJGL;
public class CommandList {
    public GlMutableBuffer createMutableBuffer(){return new GlMutableBuffer();}
    public void uploadData(GlMutableBuffer b,ByteBuffer data,GlBufferUsage usage){
        b.bytes=new byte[data.remaining()];data.duplicate().get(b.bytes);
    }
    public void uploadData(GlMutableBuffer b,long addr,long bytes,GlBufferUsage usage){
        if(addr!=1024)throw new AssertionError();
        b.bytes=Arrays.copyOf(LWJGL.scratch,(int)bytes);
    }
    public void copyBufferSubData(GlBuffer src,GlBuffer dst,long read,long write,long bytes){
        System.arraycopy(src.bytes,(int)read,dst.bytes,(int)write,(int)bytes);
    }
    public void allocateStorage(GlMutableBuffer b,long size,GlBufferUsage usage){b.bytes=new byte[(int)size];}
    public void deleteBuffer(GlBuffer b){b.bytes=null;}
}
""")
    write(base+"gl.arena.staging","StagingBuffer","""
import java.nio.ByteBuffer;
import org.embeddedt.embeddium.impl.gl.device.CommandList;
import org.embeddedt.embeddium.impl.gl.buffer.GlBuffer;
public interface StagingBuffer {
    void enqueueCopy(CommandList c,ByteBuffer data,GlBuffer dst,long offset);
    void flush(CommandList c);
    void flip();
    void delete(CommandList c);
}
""")
    write(base+"gl.arena.staging","FallbackProbe","""
import java.nio.ByteBuffer;
import java.util.Arrays;
import org.embeddedt.embeddium.impl.gl.device.CommandList;
import org.embeddedt.embeddium.impl.gl.buffer.GlBuffer;
import static org.taumc.celeritas.lwjgl.LWJGLServiceProvider.LWJGL;
public class FallbackProbe {
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args){
        var c=new CommandList();
        var s=new FallbackStagingBuffer(c);
        var dst=new GlBuffer();
        byte[] payload=new byte[2*1024*1024];
        Arrays.fill(payload,(byte)91);
        dst.bytes=new byte[payload.length];
        s.enqueueCopy(c,ByteBuffer.wrap(payload),dst,0);
        for(int i=0;i<150;i++)s.flip(); // pending uploads prevent free
        check(LWJGL.scratch!=null && LWJGL.frees==0);
        s.flush(c);
        check(Arrays.equals(payload,dst.bytes));
        // The active flip was consumed while pending. Retain for 119 idle flips.
        for(int i=0;i<119;i++)s.flip();
        check(LWJGL.scratch!=null && LWJGL.frees==0);
        s.flip();
        boolean trim=Integer.getInteger("gg2.celeritas.fallbackRetainMiB",0)>0;
        check((LWJGL.scratch==null)==trim);
        check(LWJGL.frees==(trim?1:0));
        s.enqueueCopy(c,ByteBuffer.wrap(payload),dst,0);
        s.flush(c);
        check(Arrays.equals(payload,dst.bytes));
        s.delete(c);
        check(LWJGL.scratch==null && LWJGL.frees==(trim?2:1));
        System.out.println("Fallback retention probe passed: trim="+trim);
    }
}
""")
    actual=source/"common/src/main/java"/base.replace(".","/")/"gl/arena/staging/FallbackStagingBuffer.java"
    classes=root/"classes"
    classes.mkdir()
    subprocess.run(["javac","-d",str(classes),*map(str,root.rglob("*.java")),str(actual)],check=True)
    for flags in [[],["-Dgg2.celeritas.fallbackRetainMiB=1"]]:
        subprocess.run(["java",*flags,"-cp",str(classes),base+"gl.arena.staging.FallbackProbe"],check=True)
