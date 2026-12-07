package org.embeddedt.embeddium.impl.render.chunk.sorting;

import jdk.incubator.vector.FloatVector;
import jdk.incubator.vector.VectorSpecies;

/** Separately compiled resource. Not a classpath-visible Minecraft mod class. */
public final class VectorDistanceKernel {
    private static final VectorSpecies<Float> S = FloatVector.SPECIES_256;
    private static final int[] STRIDE = new int[S.length()];
    static { for (int i=0;i<STRIDE.length;i++) STRIDE[i]=3*i; }
    private VectorDistanceKernel() {}

    public static void fill(float[] centers,float[] out,float x,float y,float z) {
        int i=0, bound=S.loopBound(out.length);
        for(;i<bound;i+=S.length()) {
            int base=3*i;
            var dx=FloatVector.fromArray(S,centers,base,STRIDE,0).sub(x);
            var dy=FloatVector.fromArray(S,centers,base+1,STRIDE,0).sub(y);
            var dz=FloatVector.fromArray(S,centers,base+2,STRIDE,0).sub(z);
            dx.mul(dx).add(dy.mul(dy)).add(dz.mul(dz)).intoArray(out,i);
        }
        for(;i<out.length;i++) {
            int j=3*i;
            float dx=centers[j]-x,dy=centers[j+1]-y,dz=centers[j+2]-z;
            out[i]=dx*dx+dy*dy+dz*dz;
        }
    }
}
