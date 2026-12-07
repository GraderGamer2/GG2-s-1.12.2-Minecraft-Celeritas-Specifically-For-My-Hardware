package org.embeddedt.embeddium.impl.render.chunk.sorting;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

/** Optional Java Vector API bridge. No static dependency on incubator classes. */
public final class VectorDistanceBridge {
    private static final boolean ENABLED = Boolean.getBoolean("gg2.celeritas.vectorDistances");
    private static final boolean PARALLEL_ENABLED = Boolean.getBoolean("gg2.celeritas.vectorParallelKeys");
    private static final boolean SNAPSHOT_ENABLED = Boolean.getBoolean("gg2.celeritas.vectorVisibilityFrames");
    private static final String KERNEL = "org.embeddedt.embeddium.impl.render.chunk.sorting.VectorDistanceKernel";
    private VectorDistanceBridge() {}

    private static final class Kernel {
        static volatile MethodHandle handle = load("fill",
                MethodType.methodType(void.class, float[].class, float[].class, float.class, float.class, float.class));
    }

    private static final class ParallelKernel {
        static volatile MethodHandle handle = load("fillParallelKeys",
                MethodType.methodType(boolean.class, float[].class, float[].class, int[].class, float[].class,
                        float.class, float.class, float.class, float.class, float.class, float.class, float.class));
    }

    private static final class SnapshotKernel {
        static volatile MethodHandle handle = load("decodeFrames",
                MethodType.methodType(void.class, long[].class, int[].class));
    }

    private static final class KernelLoader extends ClassLoader {
        KernelLoader(ClassLoader parent) { super(parent); }
        Class<?> define(byte[] bytes) { return defineClass(KERNEL, bytes, 0, bytes.length); }
    }

    private static MethodHandle load(String method, MethodType signature) {
        try (InputStream stream = VectorDistanceBridge.class.getResourceAsStream("vector-distance-kernel.bin")) {
            if (stream == null) return null;
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] chunk = new byte[4096];
            int count;
            while ((count = stream.read(chunk)) != -1) {
                if (bytes.size() + count > 65536) return null;
                bytes.write(chunk, 0, count);
            }
            KernelLoader loader = new KernelLoader(VectorDistanceBridge.class.getClassLoader());
            Class<?> defined = loader.define(bytes.toByteArray());
            // Force initialization now so a missing incubator module falls back once.
            Class.forName(defined.getName(), true, loader);
            return MethodHandles.publicLookup().findStatic(defined, method, signature);
        } catch (IOException | ReflectiveOperationException | LinkageError | SecurityException unavailable) {
            return null;
        }
    }

    public static boolean tryFill(float[] centers, float[] out, float x, float y, float z) {
        if (!ENABLED) return false;
        MethodHandle handle = Kernel.handle;
        if (handle == null) return false;
        try {
            handle.invokeExact(centers, out, x, y, z);
            return true;
        } catch (LinkageError unavailable) {
            Kernel.handle = null;
            return false;
        } catch (RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable impossible) {
            throw new AssertionError(impossible);
        }
    }

    // 0 = unavailable (caller computes scalar), -1 = nonparallel, 1 = keys filled.
    public static int tryParallelKeys(float[] centers,float[] normals,int[] group,float[] keys,
            float nx,float ny,float nz,float cx,float cy,float cz,float limit) {
        if (!PARALLEL_ENABLED) return 0;
        MethodHandle handle = ParallelKernel.handle;
        if (handle == null) return 0;
        try {
            boolean result = (boolean)handle.invokeExact(centers,normals,group,keys,nx,ny,nz,cx,cy,cz,limit);
            return result ? 1 : -1;
        } catch (LinkageError unavailable) {
            ParallelKernel.handle = null;
            return 0;
        } catch (RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable impossible) {
            throw new AssertionError(impossible);
        }
    }

    public static boolean tryDecodeFrames(long[] src, int[] dst) {
        if (!SNAPSHOT_ENABLED) return false;
        MethodHandle handle = SnapshotKernel.handle;
        if (handle == null) return false;
        try {
            handle.invokeExact(src, dst);
            return true;
        } catch (LinkageError unavailable) {
            SnapshotKernel.handle = null;
            return false;
        } catch (RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable impossible) {
            throw new AssertionError(impossible);
        }
    }
}
