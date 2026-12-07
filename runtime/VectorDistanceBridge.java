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
    private static final String KERNEL = "org.embeddedt.embeddium.impl.render.chunk.sorting.VectorDistanceKernel";
    private VectorDistanceBridge() {}

    private static final class Kernel {
        static volatile MethodHandle handle = load();
    }

    private static final class KernelLoader extends ClassLoader {
        KernelLoader(ClassLoader parent) { super(parent); }
        Class<?> define(byte[] bytes) { return defineClass(KERNEL, bytes, 0, bytes.length); }
    }

    private static MethodHandle load() {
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
            return MethodHandles.publicLookup().findStatic(defined, "fill",
                    MethodType.methodType(void.class, float[].class, float[].class,
                            float.class, float.class, float.class));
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
}
