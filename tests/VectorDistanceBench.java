// Standalone benchmark driver, not packaged in the mod.
// Exercises the optional runtime bridge and kernel against the original scalar formula.
import java.util.Arrays;
import java.util.Random;
import org.embeddedt.embeddium.impl.render.chunk.sorting.VectorDistanceBridge;

public final class VectorDistanceBench {
    private static volatile float sink;

    static void scalar(float[] centers,float[] out,float x,float y,float z) {
        for(int i=0;i<out.length;i++) {
            int j=3*i;
            float dx=centers[j]-x,dy=centers[j+1]-y,dz=centers[j+2]-z;
            out[i]=dx*dx+dy*dy+dz*dz;
        }
    }
    static void vector(float[] centers,float[] out,float x,float y,float z) {
        if(!VectorDistanceBridge.tryFill(centers,out,x,y,z))
            throw new AssertionError("Vector runtime did not activate");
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
        System.out.println("Vector distance equivalence passed; requested species=256 bits");
    }
    static void verifyParallel() {
        Random rng=new Random(680);
        for(int trial=0;trial<5000;trial++){
            int n=trial%513, sourceCount=n+17;
            float[] centers=new float[sourceCount*3],normals=new float[sourceCount*3];
            int[] group=new int[n];
            for(int i=0;i<centers.length;i++)centers[i]=trial%5==0?Float.intBitsToFloat(rng.nextInt()):rng.nextFloat()*64f-32f;
            float nx=trial%3==0?0f:1f,ny=trial%3==0?1f:0f,nz=0f;
            if(trial%7==0){nx=Float.intBitsToFloat(rng.nextInt());ny=Float.intBitsToFloat(rng.nextInt());nz=Float.intBitsToFloat(rng.nextInt());}
            for(int i=0;i<sourceCount;i++){
                float sign=rng.nextBoolean()?1f:-1f;
                normals[i*3]=nx*sign;normals[i*3+1]=ny*sign;normals[i*3+2]=nz*sign;
            }
            for(int i=0;i<n;i++)group[i]=rng.nextInt(sourceCount);
            if(n>0&&trial%4==0){int c=group[n-1]*3;normals[c]=normals[c+1]=normals[c+2]=0f;}
            float cx=rng.nextFloat(),cy=rng.nextFloat(),cz=rng.nextFloat(),limit=0.9999f;
            float[] expected=new float[n],actual=new float[n];
            boolean valid=true;
            for(int i=0;i<n;i++){
                int c=group[i]*3;
                float dot=normals[c]*nx+normals[c+1]*ny+normals[c+2]*nz;
                if(Math.abs(dot)<limit){valid=false;break;}
                expected[i]=(nx*(centers[c]-cx)+ny*(centers[c+1]-cy)+nz*(centers[c+2]-cz))*(dot<0?1:-1);
            }
            int status=VectorDistanceBridge.tryParallelKeys(centers,normals,group,actual,nx,ny,nz,cx,cy,cz,limit);
            if(status!=(valid?1:-1))throw new AssertionError("parallel classification differs");
            if(valid)for(int i=0;i<n;i++)if(Float.floatToIntBits(expected[i])!=Float.floatToIntBits(actual[i]))
                throw new AssertionError("parallel key differs");
        }
        System.out.println("Vector parallel key equivalence passed");
    }
    static void verifyFrames() {
        Random rng=new Random(7735);
        for(int n=0;n<=4096;n++) {
            long[] src=new long[n];
            int[] dst=new int[n];
            for(int i=0;i<n;i++)src[i]=switch(i%5){
                case 0 -> Long.MAX_VALUE;
                case 1 -> -1L;
                case 2 -> (Integer.toUnsignedLong(rng.nextInt())<<8)|rng.nextInt(256);
                default -> rng.nextLong();
            };
            if(!VectorDistanceBridge.tryDecodeFrames(src,dst))throw new AssertionError("snapshot kernel did not activate");
            for(int i=0;i<n;i++)if(dst[i]!=(int)(src[i]>>>8))throw new AssertionError("snapshot mismatch "+n+"/"+i);
        }
        System.out.println("Vector visibility frame equivalence passed: 4097 lengths");
    }
    static long measureFrames(boolean simd,long[] src,int[] dst,int iterations) {
        long begin=System.nanoTime();
        for(int i=0;i<iterations;i++) {
            src[i%src.length]^=256L;
            if(simd){
                if(!VectorDistanceBridge.tryDecodeFrames(src,dst))throw new AssertionError("snapshot kernel did not activate");
            }else{
                for(int j=0;j<src.length;j++)dst[j]=(int)(src[j]>>>8);
            }
            sink=dst[i%dst.length];
        }
        return System.nanoTime()-begin;
    }
    static void benchmarkFrames(){
        Random rng=new Random(7735);
        for(int n:new int[]{1024,16384,262144,1048576}){
            long[] src=new long[n];int[] dst=new int[n];
            for(int i=0;i<n;i++)src[i]=rng.nextLong();
            int iterations=Math.max(16,4000000/n);
            for(int warm=0;warm<4;warm++){measureFrames(false,src,dst,iterations);measureFrames(true,src,dst,iterations);}
            long[] scalarNs=new long[9],vectorNs=new long[9];
            for(int trial=0;trial<9;trial++){
                if((trial&1)==0){scalarNs[trial]=measureFrames(false,src,dst,iterations);vectorNs[trial]=measureFrames(true,src,dst,iterations);}
                else{vectorNs[trial]=measureFrames(true,src,dst,iterations);scalarNs[trial]=measureFrames(false,src,dst,iterations);}
            }
            Arrays.sort(scalarNs);Arrays.sort(vectorNs);
            double denom=(double)iterations*n;
            System.out.printf(java.util.Locale.ROOT,"snapshot cells=%d scalar=%.3f ns/cell vector=%.3f ns/cell ratio=%.3fx%n",n,scalarNs[4]/denom,vectorNs[4]/denom,(double)scalarNs[4]/vectorNs[4]);
        }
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
    static long measureParallel(boolean simd,float[] centers,float[] normals,int[] group,float[] out,int iterations){
        long begin=System.nanoTime();
        for(int i=0;i<iterations;i++){
            float cx=(i&255)*0.125f;
            if(simd){
                if(VectorDistanceBridge.tryParallelKeys(centers,normals,group,out,1f,0f,0f,cx,1.25f,2.5f,0.9999f)!=1)
                    throw new AssertionError("parallel kernel did not activate");
            }else{
                for(int j=0;j<group.length;j++){
                    int c=group[j]*3;
                    float nx=1f,ny=0f,nz=0f;
                    float dot=normals[c]*nx+normals[c+1]*ny+normals[c+2]*nz;
                    if(Math.abs(dot)<0.9999f)throw new AssertionError("nonparallel benchmark input");
                    out[j]=(nx*(centers[c]-cx)+ny*(centers[c+1]-1.25f)+nz*(centers[c+2]-2.5f))*(dot<0?1:-1);
                }
            }
            sink=out[i%out.length];
        }
        return System.nanoTime()-begin;
    }
    static void benchmarkParallel(){
        Random rng=new Random(19);
        for(int n:new int[]{128,512,2048,8192}){
            float[] centers=new float[n*3],normals=new float[n*3],out=new float[n];
            int[] group=new int[n];
            for(int i=0;i<n;i++){
                group[i]=i;
                normals[i*3]=rng.nextBoolean()?1f:-1f;
                for(int a=0;a<3;a++)centers[i*3+a]=rng.nextFloat()*32f-16f;
            }
            for(int i=n-1;i>0;i--){int j=rng.nextInt(i+1),v=group[i];group[i]=group[j];group[j]=v;}
            int iterations=Math.max(256,1000000/n);
            for(int warm=0;warm<4;warm++){measureParallel(false,centers,normals,group,out,iterations);measureParallel(true,centers,normals,group,out,iterations);}
            long[] scalarNs=new long[9],vectorNs=new long[9];
            for(int trial=0;trial<9;trial++){
                if((trial&1)==0){scalarNs[trial]=measureParallel(false,centers,normals,group,out,iterations);vectorNs[trial]=measureParallel(true,centers,normals,group,out,iterations);}
                else{vectorNs[trial]=measureParallel(true,centers,normals,group,out,iterations);scalarNs[trial]=measureParallel(false,centers,normals,group,out,iterations);}
            }
            Arrays.sort(scalarNs);Arrays.sort(vectorNs);
            double denom=(double)iterations*n;
            System.out.printf(java.util.Locale.ROOT,"parallel quads=%d scalar=%.3f ns/quad vector=%.3f ns/quad ratio=%.3fx%n",
                n,scalarNs[4]/denom,vectorNs[4]/denom,(double)scalarNs[4]/vectorNs[4]);
        }
    }
    public static void main(String[] args) {
        if(args.length==1 && args[0].equals("--fallback")) {
            float[] out={123f};
            if(VectorDistanceBridge.tryFill(new float[3],out,0f,0f,0f)||out[0]!=123f)
                throw new AssertionError("Unavailable or disabled kernel did not fall back");
            if(VectorDistanceBridge.tryParallelKeys(new float[3],new float[3],new int[]{0},out,1f,0f,0f,0f,0f,0f,0.9999f)!=0||out[0]!=123f)
                throw new AssertionError("Parallel kernel fallback failed");
            int[] frames={123};
            if(VectorDistanceBridge.tryDecodeFrames(new long[]{0},frames)||frames[0]!=123)
                throw new AssertionError("Snapshot kernel fallback failed");
            System.out.println("Vector fallback passed");
            return;
        }
        verify();
        verifyParallel();
        verifyFrames();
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
        benchmarkParallel();
        benchmarkFrames();
    }
}
