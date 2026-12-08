package org.embeddedt.embeddium.impl.render.chunk.sorting;

import java.lang.foreign.MemorySegment;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import jdk.incubator.vector.IntVector;
import jdk.incubator.vector.VectorSpecies;

/** Java25-only resource, using checked views of the caller-owned native buffer. */
public final class NativeVectorKernel {
    private static final VectorSpecies<Integer> S = IntVector.SPECIES_256;
    private static final ByteOrder ORDER = ByteOrder.nativeOrder();
    private static final IntVector DIRECT = v(0,1,2,3,4,5,6,7);
    private static final IntVector DIRECT_CORNER = v(0,1,2,3,0,1,2,3);
    private static final int[] DIRECT_MAP = {0,0,0,0,1,1,1,1};
    private static final IntVector T0 = v(0,1,2,2,3,0,4,5);
    private static final IntVector T1 = v(6,6,7,4,8,9,10,10);
    private static final IntVector T2 = v(11,8,12,13,14,14,15,12);
    private static final IntVector C0 = T0.and(3), C1 = T1.and(3), C2 = T2.and(3);
    private static final int[] M0 = {0,0,0,0,0,0,1,1};
    private static final int[] M1 = {1,1,1,1,2,2,2,2};
    private static final int[] M2 = {2,2,3,3,3,3,3,3};
    private static IntVector v(int... lanes) { return IntVector.fromArray(S, lanes, 0); }
    private NativeVectorKernel() {}
    public static void fillQuadIndices(ByteBuffer target, int[] order, int count, boolean triangles) {
        // ofBuffer covers position..limit. No change to caller position/order.
        ByteBuffer view = target.slice().order(ORDER);
        MemorySegment segment = MemorySegment.ofBuffer(view);
        int i=0;
        if (triangles) {
            for(;i<=count-4;i+=4) {
                long offset=(long)i*24;
                if(order==null) {
                    int base=i*4;
                    T0.add(base).intoMemorySegment(segment,offset,ORDER);
                    T1.add(base).intoMemorySegment(segment,offset+32,ORDER);
                    T2.add(base).intoMemorySegment(segment,offset+64,ORDER);
                } else {
                    IntVector.fromArray(S,order,i,M0,0).mul(4).add(C0).intoMemorySegment(segment,offset,ORDER);
                    IntVector.fromArray(S,order,i,M1,0).mul(4).add(C1).intoMemorySegment(segment,offset+32,ORDER);
                    IntVector.fromArray(S,order,i,M2,0).mul(4).add(C2).intoMemorySegment(segment,offset+64,ORDER);
                }
            }
        } else {
            for(;i<=count-2;i+=2) {
                IntVector indices = order==null ? DIRECT.add(i*4)
                        : IntVector.fromArray(S,order,i,DIRECT_MAP,0).mul(4).add(DIRECT_CORNER);
                indices.intoMemorySegment(segment,(long)i*16,ORDER);
            }
        }
        int stride=triangles?24:16;
        for(;i<count;i++) {
            int vertex=(order==null?i:order[i])*4, offset=i*stride;
            view.putInt(offset,vertex);
            view.putInt(offset+4,vertex+1);
            view.putInt(offset+8,vertex+2);
            view.putInt(offset+12,vertex+(triangles?2:3));
            if(triangles){view.putInt(offset+16,vertex+3);view.putInt(offset+20,vertex);}
        }
    }
}
