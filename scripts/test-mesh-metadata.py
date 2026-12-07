#!/usr/bin/env python3
"""Compile actual mesh metadata layout code against byte-addressed memory test doubles."""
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
    write(base+"model.quad.properties","ModelQuadFacing","public enum ModelQuadFacing { A,B,C,D,E,F,G; public static final int COUNT=7; public static final ModelQuadFacing[] VALUES=values(); }")
    write(base+"render.chunk.region","RenderRegion","public class RenderRegion { public static final int REGION_SIZE=256; }")
    write(base+"render.chunk.compile.sorting","ChunkPrimitiveType","public interface ChunkPrimitiveType { int getVerticesPerPrimitive(); int getIndexBufferElementsPerPrimitive(); }")
    write("org.taumc.celeritas.lwjgl","LWJGLServiceProvider","""
import java.nio.*;
import java.util.Arrays;
public class LWJGLServiceProvider {
    public static final Fake LWJGL=new Fake();
    public static class Fake {
        public ByteBuffer heap;
        public int writes;
        public long nmemAlignedAlloc(int alignment,long size){
            if(heap!=null)throw new AssertionError();
            heap=ByteBuffer.allocate(Math.toIntExact(size)).order(ByteOrder.nativeOrder());
            return 4096;
        }
        public void nmemAlignedFree(long ptr){if(ptr!=4096||heap==null)throw new AssertionError();heap=null;}
        public void memSet(long ptr,int value,long bytes){Arrays.fill(heap.array(),(int)(ptr-4096),(int)(ptr-4096+bytes),(byte)value);}
        public int memGetInt(long p){return heap.getInt((int)(p-4096));}
        public void memPutInt(long p,int v){heap.putInt((int)(p-4096),v);writes++;}
        public byte memGetByte(long p){return heap.get((int)(p-4096));}
        public void memPutByte(long p,byte v){heap.put((int)(p-4096),v);writes++;}
    }
}
""")
    write(base+"render.chunk.data","MetadataProbe","""
import java.util.*;
import org.embeddedt.embeddium.impl.gl.util.VertexRange;
import org.embeddedt.embeddium.impl.model.quad.properties.ModelQuadFacing;
import org.embeddedt.embeddium.impl.render.chunk.compile.sorting.ChunkPrimitiveType;
import static org.taumc.celeritas.lwjgl.LWJGLServiceProvider.LWJGL;
public class MetadataProbe {
    static void check(boolean x){if(!x)throw new AssertionError();}
    static ChunkPrimitiveType primitive(int v,int e){
        return new ChunkPrimitiveType(){
            public int getVerticesPerPrimitive(){return v;}
            public int getIndexBufferElementsPerPrimitive(){return e;}
        };
    }
    static void verify(SectionRenderDataUnsafe.Strategy strategy,long heap,int section,int base,int index,int[] counts,ChunkPrimitiveType type){
        long row=strategy.heapPointer(heap,section);
        int expectedMask=0;
        var oldOrder=new ArrayList<Integer>();
        var newOrder=new ArrayList<Integer>();
        for(int f=0;f<7;f++){
            int elements=SectionRenderDataUnsafe.elementsForVertices(counts[f],type);
            check(strategy.getVertexOffset(row,f)==base);
            check(strategy.getElementCount(row,f,type)==elements);
            check(strategy.getIndexOffset(row,f)==(strategy==SectionRenderDataUnsafe.Strategy.FULL?index:0));
            check(strategy.getRunVertexEnd(row,f,type)==base+counts[f]);
            if(counts[f]>0)expectedMask|=1<<f;
            if(elements!=0)oldOrder.add(f);
            base+=counts[f];index+=elements*4;
        }
        int mask=strategy.getSliceMask(heap,section);
        check(mask==expectedMask);
        while(mask!=0){
            int f=Integer.numberOfTrailingZeros(mask);mask&=mask-1;
            if(strategy.getElementCount(row,f,type)!=0)newOrder.add(f);
        }
        check(oldOrder.equals(newOrder));
    }
    public static void main(String[] args){
        Random rng=new Random(7735);
        for(var strategy:SectionRenderDataUnsafe.Strategy.values()){
            long heap=strategy.allocateHeap();
            for(int trial=0;trial<5000;trial++){
                ChunkPrimitiveType type=trial%2==0?primitive(4,6):primitive(3,3);
                int section=rng.nextInt(256),base=rng.nextInt(100000),index=4*rng.nextInt(100000);
                int[] counts=new int[7];
                int offset=0;
                var ranges=new EnumMap<ModelQuadFacing,VertexRange>(ModelQuadFacing.class);
                for(int f=0;f<7;f++){
                    counts[f]=rng.nextInt(5)==0?0:type.getVerticesPerPrimitive()*rng.nextInt(64);
                    if(counts[f]>0)ranges.put(ModelQuadFacing.VALUES[f],new VertexRange(offset,counts[f]));
                    offset+=counts[f];
                }
                strategy.writeMeshesAndSliceMask(heap,section,base,index,ranges,type);
                verify(strategy,heap,section,base,index,counts,type);
                long row=strategy.heapPointer(heap,section);
                int before=LWJGL.writes;
                strategy.rebase(row,base,index,type);
                check(before==LWJGL.writes);
                verify(strategy,heap,section,base,index,counts,type);
                // Move one or both arena bases, including index-only movement.
                if(trial%3!=0)base+=type.getVerticesPerPrimitive();
                if(trial%3!=1)index+=24;
                strategy.rebase(row,base,index,type);
                verify(strategy,heap,section,base,index,counts,type);
                if(strategy==SectionRenderDataUnsafe.Strategy.FULL){
                    index+=48;
                    strategy.writeIndexOffsets(row,index,type);
                    verify(strategy,heap,section,base,index,counts,type);
                    before=LWJGL.writes;strategy.rebase(row,base,index,type);
                    check(before==LWJGL.writes);
                }
                strategy.clearRow(heap,section);
                verify(strategy,heap,section,0,0,new int[7],type);
            }
            strategy.freeHeap(heap);
        }
        System.out.println("Actual mesh metadata layout and rebase probe passed");
    }
}
""")
    actual=source/"common/src/main/java"/base.replace(".","/")
    classes=root/"classes"
    classes.mkdir()
    production=[actual/"render/chunk/data/SectionRenderDataUnsafe.java",actual/"gl/util/VertexRange.java"]
    subprocess.run(["javac","-d",str(classes),*map(str,root.rglob("*.java")),*map(str,production)],check=True)
    subprocess.run(["java","-cp",str(classes),base+"render.chunk.data.MetadataProbe"],check=True)
