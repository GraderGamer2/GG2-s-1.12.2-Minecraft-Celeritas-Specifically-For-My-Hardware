#!/usr/bin/env python3
"""Test actual indirect command assembly with deterministic memory/GL doubles."""
import pathlib
import subprocess
import sys
import tempfile

source=pathlib.Path(sys.argv[1]).resolve(strict=True)
base="org.embeddedt.embeddium.impl."
with tempfile.TemporaryDirectory() as tmp:
    root=pathlib.Path(tmp)
    def write(pkg,name,body):
        path=root/pkg.replace(".","/")/(name+".java")
        path.parent.mkdir(parents=True,exist_ok=True)
        path.write_text("package "+pkg+";\n"+body,encoding="utf-8")
    write(base+"model.quad.properties","ModelQuadFacing","public class ModelQuadFacing { public static final int COUNT=7; }")
    write(base+"render.chunk.region","RenderRegion","public class RenderRegion { public static final int REGION_SIZE=256; }")
    write(base+"gl.buffer","GlBufferTarget","public enum GlBufferTarget { DRAW_INDIRECT_BUFFER }")
    write(base+"gl.buffer","GlBufferUsage","public enum GlBufferUsage { STATIC_DRAW }")
    write(base+"gl.buffer","GlMutableBuffer","public class GlMutableBuffer { public static boolean fail; public byte[] bytes; public GlMutableBuffer(){if(fail)throw new IllegalStateException();} }")
    write(base+"gl.tessellation","GlIndexType","public enum GlIndexType { UNSIGNED_INT }")
    write(base+"gl.tessellation","GlPrimitiveType","public enum GlPrimitiveType { TRIANGLES }")
    write(base+"gl.tessellation","GlTessellation","public class GlTessellation {}")
    write(base+"gl.device","DrawCommandList","""
import org.embeddedt.embeddium.impl.gl.buffer.*;
import org.embeddedt.embeddium.impl.gl.tessellation.*;
public class DrawCommandList implements AutoCloseable {
    public void multiDrawElementsIndirect(GlMutableBuffer b,int count,GlPrimitiveType p,GlIndexType i){}
    public void close(){}
}
""")
    write("org.taumc.celeritas.lwjgl","LWJGLServiceProvider","""
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
public final class LWJGLServiceProvider {
    public static final long NULL=0L;
    public static final Fake LWJGL=new Fake();
    public static class Fake {
        public ByteBuffer storage;
        public int writes,allocations,frees;
        public long nmemAlignedAlloc(int alignment,long bytes){
            if(storage!=null)throw new AssertionError("double allocation");
            byte[] poison=new byte[(int)bytes];Arrays.fill(poison,(byte)0xA5);
            storage=ByteBuffer.wrap(poison).order(ByteOrder.nativeOrder());allocations++;return 4096;
        }
        public void nmemAlignedFree(long p){if(p!=4096||storage==null)throw new AssertionError("bad free");storage=null;frees++;}
        public void memPutInt(long p,int value){storage.putInt((int)(p-4096),value);writes++;}
        public int memGetInt(long p){return storage.getInt((int)(p-4096));}
    }
}
""")
    write(base+"gl.device","CommandList","""
import org.embeddedt.embeddium.impl.gl.buffer.*;
import org.embeddedt.embeddium.impl.gl.tessellation.*;
import static org.taumc.celeritas.lwjgl.LWJGLServiceProvider.LWJGL;
import java.util.Arrays;
public class CommandList {
    public byte[] uploaded;
    public void uploadData(GlMutableBuffer b,long ptr,long bytes,GlBufferUsage usage){
        if(ptr!=4096)throw new AssertionError();
        uploaded=b.bytes=Arrays.copyOf(LWJGL.storage.array(),(int)bytes);
    }
    public void deleteBuffer(GlMutableBuffer b){b.bytes=null;}
    public void bindBuffer(GlBufferTarget target,GlMutableBuffer b){}
    public DrawCommandList beginTessellating(GlTessellation t){return new DrawCommandList();}
}
""")
    write(base+"gl.device","BatchProbe","""
import java.nio.*;
import java.util.*;
import org.embeddedt.embeddium.impl.gl.buffer.GlMutableBuffer;
import static org.taumc.celeritas.lwjgl.LWJGLServiceProvider.LWJGL;
public class BatchProbe {
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args){
        var commands=new CommandList();
        GlMutableBuffer.fail=true;
        try { new IndirectMultiDrawBatch(8);throw new AssertionError(); }
        catch(IllegalStateException expected){}
        GlMutableBuffer.fail=false;
        check(LWJGL.storage==null && LWJGL.allocations==LWJGL.frees);
        var rng=new Random(7735);
        for(int trial=0;trial<2000;trial++){
            int capacity=1+rng.nextInt(128);
            int initialWrites=LWJGL.writes;
            var batch=new IndirectMultiDrawBatch(capacity);
            check(LWJGL.writes==initialWrites);
            var expected=new ArrayList<int[]>();
            for(int i=0;i<capacity;i++){
                int base=rng.nextInt(100000),count=rng.nextInt(4)==0?0:6*(1+rng.nextInt(1000)),index=rng.nextInt(100000);
                int before=LWJGL.writes;
                batch.appendDrawCommand(base,count,4L*index);
                check(LWJGL.writes-before==(count==0?0:5));
                if(count!=0){
                    expected.add(new int[]{count,1,index,base,0});
                    if(rng.nextBoolean()){
                        batch.mergeIntoLastCommand(6);
                        expected.get(expected.size()-1)[0]+=6;
                    }
                }
                if(i==capacity/2 && trial%3==0){batch.clear();expected.clear();}
            }
            check(batch.size()==expected.size());
            int max=expected.stream().mapToInt(a->a[0]).max().orElse(0);
            check(batch.getIndexBufferSize()==max);
            batch.upload(commands);
            check(commands.uploaded.length==expected.size()*20);
            var bytes=ByteBuffer.wrap(commands.uploaded).order(ByteOrder.nativeOrder());
            for(var record:expected)for(int value:record)check(bytes.getInt()==value);
            check(!bytes.hasRemaining() && LWJGL.storage==null);
            batch.delete(commands);
            check(LWJGL.allocations==LWJGL.frees);
        }
        System.out.println("Indirect draw command byte/lifecycle probe passed");
    }
}
""")
    actual=source/"common/src/main/java"/base.replace(".","/")/"gl/device"
    classes=root/"classes"
    classes.mkdir()
    subprocess.run(["javac","-d",str(classes),*map(str,root.rglob("*.java")),str(actual/"MultiDrawBatch.java"),str(actual/"IndirectMultiDrawBatch.java")],check=True)
    subprocess.run(["java","-cp",str(classes),base+"gl.device.BatchProbe"],check=True)
