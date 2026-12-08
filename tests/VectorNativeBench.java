import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.Random;
import org.embeddedt.embeddium.impl.render.chunk.sorting.NativeVectorBridge;

/** Packaged Java25 native index kernel verification and standalone diagnostic. */
public final class VectorNativeBench {
    private static volatile int sink;
    static void reference(ByteBuffer buffer,int[] order,int count,boolean triangles) {
        ByteBuffer view=buffer.slice().order(ByteOrder.nativeOrder());
        int stride=triangles?24:16;
        for(int i=0;i<count;i++){
            int vertex=(order==null?i:order[i])*4,offset=i*stride;
            view.putInt(offset,vertex);
            view.putInt(offset+4,vertex+1);
            view.putInt(offset+8,vertex+2);
            view.putInt(offset+12,vertex+(triangles?2:3));
            if(triangles){view.putInt(offset+16,vertex+3);view.putInt(offset+20,vertex);}
        }
    }
    static void check(boolean b){if(!b)throw new AssertionError();}
    static void verify(){
        Random rng=new Random(7735);
        for(int trial=0;trial<2048;trial++){
            int count=128+trial%513,offset=4*(trial%8);
            for(boolean triangles:new boolean[]{false,true}){
                int size=count*(triangles?24:16);
                byte[] poison=new byte[offset+size+17];rng.nextBytes(poison);
                ByteBuffer expected=ByteBuffer.wrap(poison.clone());
                ByteBuffer actual=ByteBuffer.allocateDirect(poison.length);actual.put(poison);
                actual.position(offset).limit(offset+size);
                expected.position(offset).limit(offset+size);
                int[] order=trial%2==0?null:new int[count];
                if(order!=null)for(int i=0;i<count;i++)order[i]=trial%3==0?rng.nextInt():rng.nextInt(count);
                reference(expected,order,count,triangles);
                ByteOrder original=actual.order();
                check(NativeVectorBridge.tryFillQuadIndices(actual,order,count,triangles));
                check(actual.position()==offset && actual.limit()==offset+size && actual.order()==original);
                actual.clear();
                byte[] observed=new byte[poison.length];actual.get(observed);
                if(!Arrays.equals(expected.array(),observed))throw new AssertionError("native index bytes differ: "+trial+"/"+triangles);
            }
        }
        ByteBuffer shortBuffer=ByteBuffer.allocateDirect(128);
        check(!NativeVectorBridge.tryFillQuadIndices(shortBuffer,null,128,true));
        check(!NativeVectorBridge.tryFillQuadIndices(ByteBuffer.allocate(4096),null,128,true));
        check(!NativeVectorBridge.tryFillQuadIndices(ByteBuffer.allocateDirect(4096).asReadOnlyBuffer(),null,128,true));
        check(!NativeVectorBridge.tryFillQuadIndices(ByteBuffer.allocateDirect(4096),null,127,true));
        check(!NativeVectorBridge.tryFillQuadIndices(ByteBuffer.allocateDirect(4096),new int[129],128,true));
        System.out.println("Native vector quad index byte equivalence passed: 4096 cases");
    }
    static long measure(boolean vector,ByteBuffer dst,int[] order,int count,boolean triangles,int iterations){
        long begin=System.nanoTime();
        ByteBuffer observe=dst.duplicate().order(ByteOrder.nativeOrder());
        for(int i=0;i<iterations;i++){
            if(vector)check(NativeVectorBridge.tryFillQuadIndices(dst,order,count,triangles));
            else reference(dst,order,count,triangles);
            sink=observe.getInt((i%(dst.capacity()/4))*4);
        }
        return System.nanoTime()-begin;
    }
    static void benchmark(){
        Random rng=new Random(680);
        for(int count:new int[]{128,512,2048,8192,32768}){
            for(boolean triangles:new boolean[]{false,true})for(boolean sorted:new boolean[]{false,true}){
                ByteBuffer dst=ByteBuffer.allocateDirect(count*(triangles?24:16));
                int[] order=sorted?new int[count]:null;
                if(order!=null)for(int i=0;i<count;i++)order[i]=rng.nextInt(count);
                int iterations=Math.max(32,1000000/count);
                for(int w=0;w<4;w++){measure(false,dst,order,count,triangles,iterations);measure(true,dst,order,count,triangles,iterations);}
                long[] scalar=new long[9],vector=new long[9];
                for(int t=0;t<9;t++){
                    if((t&1)==0){scalar[t]=measure(false,dst,order,count,triangles,iterations);vector[t]=measure(true,dst,order,count,triangles,iterations);}
                    else{vector[t]=measure(true,dst,order,count,triangles,iterations);scalar[t]=measure(false,dst,order,count,triangles,iterations);}
                }
                Arrays.sort(scalar);Arrays.sort(vector);
                double denom=(double)iterations*count;
                System.out.printf(java.util.Locale.ROOT,"indices quads=%d triangles=%s sorted=%s scalar=%.3f ns/quad vector=%.3f ns/quad ratio=%.3fx%n",count,triangles,sorted,scalar[4]/denom,vector[4]/denom,(double)scalar[4]/vector[4]);
            }
        }
    }
    public static void main(String[] args){
        if(args.length==1&&args[0].equals("--fallback")){
            ByteBuffer dst=ByteBuffer.allocateDirect(4096);
            dst.putInt(0,123);
            check(!NativeVectorBridge.tryFillQuadIndices(dst,null,128,true)&&dst.getInt(0)==123);
            System.out.println("Native vector fallback passed");
            return;
        }
        verify();
        if(args.length==1&&args[0].equals("--verify"))return;
        if(args.length!=0)throw new IllegalArgumentException("Usage: [--verify]");
        System.out.println("Native index kernel diagnostic; ByteBuffer scalar reference, not LWJGL/game FPS.");
        benchmark();
    }
}
