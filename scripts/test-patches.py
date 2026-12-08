#!/usr/bin/env python3
"""Fail-closed patch engine tests and actual patched mesh builder boundary probe.

The builder is compiled against a deterministic heap-backed LWJGL test double;
this tests growth, copy offsets and lifecycle, not GPU/native implementation.
"""
import importlib.util
import json
import pathlib
import subprocess
import sys
import tempfile
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
spec = importlib.util.spec_from_file_location("patcher", ROOT / "scripts/apply-patches.py")
patcher = importlib.util.module_from_spec(spec)
spec.loader.exec_module(patcher)


class PatchEngineTest(unittest.TestCase):
    def test_drift_aborts_all_writes(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = pathlib.Path(tmp)
            (root / "a").write_text("old")
            (root / "b").write_text("different")
            manifest = root / "series.json"
            manifest.write_text(json.dumps({"schema": 1, "patches": [
                {"id": "a", "path": "a", "before": "old", "after": "new"},
                {"id": "b", "path": "b", "before": "old", "after": "new"}]}))
            with self.assertRaises(RuntimeError):
                patcher.apply(root, manifest)
            self.assertEqual((root / "a").read_text(), "old")

    def test_exact_context_and_repeat_rejected(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = pathlib.Path(tmp)
            manifest = root / "series.json"
            (root / "a").write_text("old old")
            manifest.write_text(json.dumps({"schema": 1, "patches": [
                {"id": "a", "path": "a", "before": "old", "after": "new"}]}))
            with self.assertRaises(RuntimeError):
                patcher.apply(root, manifest)
            (root / "a").write_text("old")
            self.assertEqual(patcher.apply(root, manifest)[0]["status"], "applied")
            self.assertEqual((root / "a").read_text(), "new")
            with self.assertRaises(RuntimeError):
                patcher.apply(root, manifest)


def mesh_probe(source):
    base = "org.embeddedt.embeddium.impl.render.chunk."
    with tempfile.TemporaryDirectory() as tmp:
        root = pathlib.Path(tmp)
        def write(package, name, body):
            file = root / (package.replace(".", "/") + "/" + name + ".java")
            file.parent.mkdir(parents=True, exist_ok=True)
            file.write_text("package " + package + ";\n" + body)
        write(base + "terrain.material", "Material", "public final class Material {}")
        write(base + "sorting", "SortState", "public final class SortState {}")
        write(base + "sorting", "TranslucentQuadRecorder", """
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkVertexEncoder.Vertex;
public final class TranslucentQuadRecorder {
    public void capture(Vertex v) {}
    public void clear() {}
    public SortState getSortState() { return null; }
}""")
        write("org.jetbrains.annotations", "Nullable", "public @interface Nullable {}")
        write(base + "vertex.format", "ChunkVertexEncoder", """
import org.embeddedt.embeddium.impl.render.chunk.terrain.material.Material;
public interface ChunkVertexEncoder {
    long writePrimitive(long ptr, Material material, Vertex[] vertices, int sectionIndex);
    class Vertex {}
}""")
        write("org.taumc.celeritas.lwjgl", "LWJGLServiceProvider", """
import java.nio.ByteBuffer;
public final class LWJGLServiceProvider {
    public static final Fake LWJGL = new Fake();
    public static final class Fake {
        public int allocations, frees;
        public ByteBuffer current;
        public ByteBuffer memRealloc(ByteBuffer old, int size) {
            allocations++;
            current = ByteBuffer.allocate(size);
            if (old != null) for (int i=0; i<old.capacity(); i++) current.put(i,old.get(i));
            return current;
        }
        public long memAddress(ByteBuffer b, int offset) {
            if (b != current || offset < 0 || offset >= b.capacity()) throw new AssertionError();
            return offset;
        }
        public ByteBuffer memSlice(ByteBuffer b, int offset, int size) {
            return b.slice(offset, size);
        }
        public void memFree(ByteBuffer b) { frees++; current = null; }
    }
}""")
        # Ownership stand-in: capture the exact backing storage, not a copy.
        write("org.embeddedt.embeddium.impl.common.util", "NativeBuffer", """
import java.nio.ByteBuffer;
import static org.taumc.celeritas.lwjgl.LWJGLServiceProvider.LWJGL;
public final class NativeBuffer {
    private final ByteBuffer buffer;
    private boolean freed;
    private NativeBuffer(ByteBuffer buffer) { this.buffer=buffer; }
    public static NativeBuffer adoptExactAllocation(long address,int length) {
        return adoptAllocation(address,length,length);
    }
    public static NativeBuffer adoptAllocation(long address,int length,int capacity) {
        if(address!=0 || LWJGL.current.capacity()!=capacity || length>capacity || length<=0) throw new AssertionError();
        return new NativeBuffer(LWJGL.current.slice(0,length));
    }
    public ByteBuffer getDirectBuffer() {
        if(freed) throw new IllegalStateException();
        return buffer.duplicate();
    }
    public void free() {
        if(freed) throw new IllegalStateException();
        freed=true;
    }
}
""")
        probe = root / "Probe.java"
        probe.write_text("""
import org.embeddedt.embeddium.impl.render.chunk.vertex.builder.ChunkMeshBufferBuilder;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkVertexEncoder.Vertex;
import static org.taumc.celeritas.lwjgl.LWJGLServiceProvider.LWJGL;
public class Probe {
    static void check(boolean b) { if (!b) throw new AssertionError(); }
    public static void main(String[] args) {
        var builder = new ChunkMeshBufferBuilder((ptr, mat, vertices, section) -> {
            LWJGL.current.putInt((int)ptr, section);
            return ptr + 4;
        }, 4, 1, 8, false);
        var vertices = new Vertex[]{new Vertex()};
        builder.start(17);
        builder.push(vertices, null);
        builder.push(vertices, null);
        check(LWJGL.allocations == 1); // exact fit: no realloc
        check(builder.count() == 2 && builder.slice().remaining() == 8);
        builder.push(vertices, null);
        check(LWJGL.allocations == 2 && builder.slice().remaining() == 12);
        for (int i=0; i<12; i+=4) check(builder.slice().getInt(i) == 17);
        builder.start(23);
        check(builder.isEmpty());
        builder.push(vertices, null);
        check(LWJGL.allocations == 2 && builder.slice().getInt(0) == 23);
        builder.destroy();
        check(LWJGL.frees == 1);
        builder.destroy();
        check(LWJGL.frees == 1);
        builder.start(31);
        builder.push(vertices, null);
        check(LWJGL.allocations == 3 && builder.slice().getInt(0) == 31);
        builder.destroy();
        // Separate opt-in trimming scenario: build a 2 KiB scratch buffer,
        // then observe 32 low-usage sections, and lazily reallocate.
        if (Integer.getInteger("gg2.celeritas.maxRetainedScratchKiB", 0) == 1) {
            builder.start(41);
            for (int i=0; i<512; i++) builder.push(vertices, null);
            int before = LWJGL.frees;
            builder.start(42);
            for (int i=0; i<31; i++) builder.start(43+i);
            check(LWJGL.frees == before);
            builder.start(99);
            check(LWJGL.frees == before + 1);
            builder.push(vertices, null);
            check(builder.slice().getInt(0) == 99);
            builder.destroy();
        }
        // Exact transfer must detach storage; mismatched capacity must not.
        builder.start(100);
        builder.push(vertices, null);
        check(builder.takeExactAllocation(4) == null);
        check(builder.takeExactAllocation(8) == null);
        builder.push(vertices, null);
        var transferred = builder.takeExactAllocation(8);
        check(transferred != null && builder.isEmpty());
        check(builder.takeExactAllocation(8) == null);
        int freesBefore = LWJGL.frees;
        builder.destroy();
        check(LWJGL.frees == freesBefore);
        builder.start(101);
        builder.push(vertices, null);
        check(transferred.getDirectBuffer().getInt(0) == 100);
        check(transferred.getDirectBuffer().getInt(4) == 100);
        transferred.free();
        check(builder.slice().getInt(0) == 101);
        builder.destroy();
        builder.start(102);
        builder.push(vertices,null);
        check(builder.takeAllocation(4,3)==null);
        var prefix=builder.takeAllocation(4,4);
        check(prefix!=null && builder.isEmpty());
        check(prefix.getDirectBuffer().capacity()==4 && prefix.getDirectBuffer().getInt(0)==102);
        builder.start(103);
        builder.push(vertices,null);
        builder.push(vertices,null);
        builder.push(vertices,null);
        builder.start(104);
        builder.push(vertices,null);
        check(builder.takeAllocation(4,64)==null); // below 50% utilization
        builder.destroy();
        check(prefix.getDirectBuffer().getInt(0)==102);
        prefix.free();
        builder.start(105);
        builder.push(vertices,null);
        check(builder.takeMergedAllocation(12,64,tail->{throw new AssertionError("ineligible append");})==null);
        try {
            builder.takeMergedAllocation(8,0,tail->{});
            throw new AssertionError("incomplete append accepted");
        } catch(IllegalStateException expected) {}
        check(builder.count()==1 && builder.slice().getInt(0)==105);
        try {
            builder.takeMergedAllocation(8,0,tail->{tail.putInt(106);throw new IllegalArgumentException("injected");});
            throw new AssertionError("append failure swallowed");
        } catch(IllegalArgumentException expected) {}
        check(builder.count()==1 && builder.slice().getInt(0)==105);
        var merged=builder.takeMergedAllocation(8,0,tail->tail.putInt(107));
        check(merged!=null && builder.isEmpty());
        check(merged.getDirectBuffer().getInt(0)==105 && merged.getDirectBuffer().getInt(4)==107);
        builder.start(108);
        builder.push(vertices,null);
        check(builder.getWrittenBytes()==4);
        check(!builder.canTakeAllocation(4,3));
        check(builder.canTakeAllocation(4,4));
        check(builder.count()==1 && builder.slice().getInt(0)==108);
        builder.destroy();
        check(merged.getDirectBuffer().getInt(0)==105 && merged.getDirectBuffer().getInt(4)==107);
        merged.free();
        System.out.println("mesh boundary, bounded ownership and multi-facing prefix reuse probe passed");
    }
}""")
        actual = source / "common/src/main/java" / (base.replace(".", "/") + "vertex/builder/ChunkMeshBufferBuilder.java")
        classes = root / "classes"
        classes.mkdir()
        subprocess.run(["javac", "-d", str(classes), *map(str, root.rglob("*.java")), str(actual)], check=True)
        subprocess.run(["java", "-cp", str(classes), "Probe"], check=True)
        subprocess.run(["java", "-Dgg2.celeritas.maxRetainedScratchKiB=1", "-cp", str(classes), "Probe"], check=True)


if __name__ == "__main__":
    suite = unittest.defaultTestLoader.loadTestsFromTestCase(PatchEngineTest)
    if not unittest.TextTestRunner(verbosity=2).run(suite).wasSuccessful():
        sys.exit(1)
    if len(sys.argv) == 2:
        mesh_probe(pathlib.Path(sys.argv[1]).resolve(strict=True))
