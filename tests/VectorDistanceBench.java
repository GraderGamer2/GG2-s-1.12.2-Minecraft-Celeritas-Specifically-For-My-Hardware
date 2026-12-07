// Standalone JDK 25 experiment. Not packaged in the Minecraft mod.
// The scalar formula mirrors TranslucentSorter.sortByDistance.
import java.util.Arrays;
import java.util.Random;
import jdk.incubator.vector.FloatVector;
import jdk.incubator.vector.VectorSpecies;

public final class VectorDistanceBench {
    private static final VectorSpecies<Float> S = FloatVector.SPECIES_256;
    private static final int[] STRIDE = new int[S.length()];
    private static volatile float sink;
    static { for (int i=0;i<STRIDE.length;i++) STRIDE[i]=3*i; }

    static void scalar(float[] centers,float[] out,float x,float y,float z) {
        for(int i=0;i<out.length;i++) {
            int j=3*i;
            float dx=centers[j]-x,dy=centers[j+1]-y,dz=centers[j+2]-z;
            out[i]=dx*dx+dy*dy+dz*dz;
        }
    }
    static void vector(float[] centers,float[] out,float x,float y,float z) {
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
    static void verify() {
        Random rng=new Random(7735);
        for(int trial=0;trial<10000;trial++) {
            int n=trial%513;
            float[] centers=new float[n*3];
            for(int i=0;i<centers.length;i++) centers[i]=trial%4==0
                ? Float.intBitsToFloat(rng.nextInt()) : rng.nextFloat()*64f-32f;
            float x=rng.nextFloat()*64f-32f,y=rng.nextFloat()*64f-32f,z=rng.nextFloat()*64f-32f;
            float[] expected=new float[n],actual=new float[n];
            scalar(centers,expected,x,y,z);
            vector(centers,actual,x,y,z);
            for(int i=0;i<n;i++) if(Float.floatToIntBits(expected[i])!=Float.floatToIntBits(actual[i]))
                throw new AssertionError("distance differs at trial "+trial+", lane "+i);
        }
        System.out.println("Vector distance equivalence passed; species="+S.vectorBitSize()+" bits");
    }
    static long measure(boolean simd,float[] centers,float[] out,int iterations) {
        long begin=System.nanoTime();
        for(int i=0;i<iterations;i++) {
            float x=(i&255)*0.125f;
            if(simd) vector(centers,out,x,1.25f,2.5f); else scalar(centers,out,x,1.25f,2.5f);
            // Escape one varied element every invocation; both paths do the same work.
            sink=out[i%out.length];
        }
        return System.nanoTime()-begin;
    }
    public static void main(String[] args) {
        verify();
        if(args.length==1 && args[0].equals("--verify")) return;
        if(args.length!=0) throw new IllegalArgumentException("Usage: [--verify]");
        System.out.println("Kernel-only diagnostic; not FPS or end-to-end sorting throughput.");
        System.out.println(System.getProperty("java.runtime.version")+" "+System.getProperty("os.arch"));
        Random rng=new Random(680);
        for(int n:new int[]{32,128,512,2048,8192}) {
            float[] centers=new float[n*3],out=new float[n];
            for(int i=0;i<centers.length;i++)centers[i]=rng.nextFloat()*32f-16f;
            int iterations=Math.max(1024,4_000_000/n);
            for(int warm=0;warm<4;warm++){measure(false,centers,out,iterations);measure(true,centers,out,iterations);}
            long[] scalarNs=new long[9],vectorNs=new long[9];
            for(int trial=0;trial<9;trial++){
                if((trial&1)==0){scalarNs[trial]=measure(false,centers,out,iterations);vectorNs[trial]=measure(true,centers,out,iterations);}
                else{vectorNs[trial]=measure(true,centers,out,iterations);scalarNs[trial]=measure(false,centers,out,iterations);}
            }
            Arrays.sort(scalarNs);Arrays.sort(vectorNs);
            double denom=(double)iterations*n;
            System.out.printf(java.util.Locale.ROOT,"quads=%d scalar=%.3f ns/quad vector=%.3f ns/quad ratio=%.3fx%n",
                n,scalarNs[4]/denom,vectorNs[4]/denom,(double)scalarNs[4]/vectorNs[4]);
        }
    }
}
