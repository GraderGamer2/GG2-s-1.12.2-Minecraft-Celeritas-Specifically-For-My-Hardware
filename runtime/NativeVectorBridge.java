package org.embeddedt.embeddium.impl.render.chunk.sorting;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.ByteBuffer;

/** Optional Java25 native-buffer vector operations; Java8-compatible bridge. */
public final class NativeVectorBridge {
    private static final boolean ENABLED = Boolean.getBoolean("gg2.celeritas.vectorQuadIndices");
    private static final String NAME = "org.embeddedt.embeddium.impl.render.chunk.sorting.NativeVectorKernel";
    private NativeVectorBridge() {}
    private static final class Holder {
        static volatile MethodHandle handle = load();
    }
    private static final class Loader extends ClassLoader {
        Loader(ClassLoader parent) { super(parent); }
        Class<?> define(byte[] bytes) { return defineClass(NAME, bytes, 0, bytes.length); }
    }
    private static MethodHandle load() {
        try (InputStream in = NativeVectorBridge.class.getResourceAsStream("native-vector-kernel.bin")) {
            if (in == null) return null;
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] chunk = new byte[4096];
            int n;
            while ((n = in.read(chunk)) != -1) {
                if (bytes.size() + n > 65536) return null;
                bytes.write(chunk, 0, n);
            }
            Loader loader = new Loader(NativeVectorBridge.class.getClassLoader());
            Class<?> kernel = loader.define(bytes.toByteArray());
            Class.forName(NAME, true, loader);
            return MethodHandles.publicLookup().findStatic(kernel, "fillQuadIndices",
                    MethodType.methodType(void.class, ByteBuffer.class, int[].class, int.class, boolean.class));
        } catch (IOException | ReflectiveOperationException | LinkageError | SecurityException unavailable) {
            return null;
        }
    }
    public static boolean tryFillQuadIndices(ByteBuffer target, int[] order, int count, boolean triangles) {
        if (!ENABLED || count < 128 || !target.isDirect() || target.isReadOnly()
                || (long) count * (triangles ? 24 : 16) > target.remaining()
                || (order != null && order.length != count)) return false;
        MethodHandle handle = Holder.handle;
        if (handle == null) return false;
        try {
            handle.invokeExact(target, order, count, triangles);
            return true;
        } catch (LinkageError unavailable) {
            Holder.handle = null;
            return false;
        } catch (RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable impossible) {
            throw new AssertionError(impossible);
        }
    }
}
