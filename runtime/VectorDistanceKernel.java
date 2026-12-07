package org.embeddedt.embeddium.impl.render.chunk.sorting;

import jdk.incubator.vector.FloatVector;
import jdk.incubator.vector.VectorSpecies;
import jdk.incubator.vector.VectorShuffle;
import jdk.incubator.vector.VectorMask;
import jdk.incubator.vector.VectorOperators;
import jdk.incubator.vector.LongVector;
import jdk.incubator.vector.IntVector;

/** Separately compiled resource. Not a classpath-visible Minecraft mod class. */
public final class VectorDistanceKernel {
    private static final VectorSpecies<Float> S = FloatVector.SPECIES_256;
    private static final int[] STRIDE = new int[S.length()];
    static { for (int i=0;i<STRIDE.length;i++) STRIDE[i]=3*i; }
    private static final boolean CONTIGUOUS = Boolean.getBoolean("gg2.celeritas.vectorContiguousLoads");
    // Eight xyz triplets occupy exactly three contiguous 256-bit vectors.
    private static final VectorShuffle<Float> X = shuffle(0), Y = shuffle(1), Z = shuffle(2);
    private static final VectorMask<Float> XB = sourceMask(0,1), XC = sourceMask(0,2);
    private static final VectorMask<Float> YB = sourceMask(1,1), YC = sourceMask(1,2);
    private static final VectorMask<Float> ZB = sourceMask(2,1), ZC = sourceMask(2,2);

    private static VectorShuffle<Float> shuffle(int component) {
        int[] lanes = new int[S.length()];
        for(int i=0;i<lanes.length;i++) lanes[i]=(3*i+component)%S.length();
        return VectorShuffle.fromArray(S,lanes,0);
    }

    private static VectorMask<Float> sourceMask(int component,int source) {
        boolean[] lanes = new boolean[S.length()];
        for(int i=0;i<lanes.length;i++) lanes[i]=(3*i+component)/S.length()==source;
        return VectorMask.fromArray(S,lanes,0);
    }

    private static FloatVector component(FloatVector a, FloatVector b, FloatVector c,
                                         VectorShuffle<Float> order, VectorMask<Float> useB, VectorMask<Float> useC) {
        return a.rearrange(order).blend(b.rearrange(order),useB).blend(c.rearrange(order),useC);
    }

    private VectorDistanceKernel() {}

    public static void fill(float[] centers,float[] out,float x,float y,float z) {
        int i=0, bound=S.loopBound(out.length);
        for(;i<bound;i+=S.length()) {
            int base=3*i;
            FloatVector dx,dy,dz;
            if(CONTIGUOUS) {
                var a=FloatVector.fromArray(S,centers,base);
                var b=FloatVector.fromArray(S,centers,base+S.length());
                var c=FloatVector.fromArray(S,centers,base+2*S.length());
                dx=component(a,b,c,X,XB,XC).sub(x);
                dy=component(a,b,c,Y,YB,YC).sub(y);
                dz=component(a,b,c,Z,ZB,ZC).sub(z);
            } else {
                dx=FloatVector.fromArray(S,centers,base,STRIDE,0).sub(x);
                dy=FloatVector.fromArray(S,centers,base+1,STRIDE,0).sub(y);
                dz=FloatVector.fromArray(S,centers,base+2,STRIDE,0).sub(z);
            }
            dx.mul(dx).add(dy.mul(dy)).add(dz.mul(dz)).intoArray(out,i);
        }
        for(;i<out.length;i++) {
            int j=3*i;
            float dx=centers[j]-x,dy=centers[j+1]-y,dz=centers[j+2]-z;
            out[i]=dx*dx+dy*dy+dz*dz;
        }
    }

    public static boolean fillParallelKeys(float[] centers,float[] normals,int[] group,float[] keys,
            float nx,float ny,float nz,float cx,float cy,float cz,float limit) {
        int i=0, bound=S.loopBound(group.length);
        int[] index=new int[S.length()];
        for(;i<bound;i+=S.length()) {
            for(int lane=0;lane<S.length();lane++) index[lane]=group[i+lane]*3;
            var dot=FloatVector.fromArray(S,normals,0,index,0).mul(nx)
                    .add(FloatVector.fromArray(S,normals,1,index,0).mul(ny))
                    .add(FloatVector.fromArray(S,normals,2,index,0).mul(nz));
            if(dot.abs().compare(VectorOperators.LT,limit).anyTrue()) return false;
            var sign=FloatVector.broadcast(S,-1f).blend(1f,dot.compare(VectorOperators.LT,0f));
            var key=FloatVector.fromArray(S,centers,0,index,0).sub(cx).mul(nx)
                    .add(FloatVector.fromArray(S,centers,1,index,0).sub(cy).mul(ny))
                    .add(FloatVector.fromArray(S,centers,2,index,0).sub(cz).mul(nz));
            key.mul(sign).intoArray(keys,i);
        }
        for(;i<group.length;i++){
            int c=group[i]*3;
            float dot=normals[c]*nx+normals[c+1]*ny+normals[c+2]*nz;
            if(Math.abs(dot)<limit)return false;
            keys[i]=(nx*(centers[c]-cx)+ny*(centers[c+1]-cy)+nz*(centers[c+2]-cz))*(dot<0?1:-1);
        }
        return true;
    }

    private static final VectorSpecies<Long> FRAME_SRC = LongVector.SPECIES_256;
    private static final VectorSpecies<Integer> FRAME_DST = IntVector.SPECIES_128;

    // Four 64-bit stamps to four 32-bit decoded frames, with exact truncation.
    public static void decodeFrames(long[] src, int[] dst) {
        int i=0, bound=FRAME_SRC.loopBound(src.length);
        for(;i<bound;i+=FRAME_SRC.length()) {
            var shifted=LongVector.fromArray(FRAME_SRC,src,i).lanewise(VectorOperators.LSHR,8);
            ((IntVector)shifted.convertShape(VectorOperators.L2I,FRAME_DST,0)).intoArray(dst,i);
        }
        for(;i<src.length;i++) dst[i]=(int)(src[i]>>>8);
    }
}
