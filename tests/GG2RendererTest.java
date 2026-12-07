package org.embeddedt.embeddium.impl.render.chunk.vertex.format.impl;

import org.embeddedt.embeddium.impl.gl.arena.staging.MappedStagingBuffer;
import org.embeddedt.embeddium.impl.gl.buffer.GlBuffer;
import org.embeddedt.embeddium.impl.model.quad.properties.ModelQuadFacing;
import org.embeddedt.embeddium.impl.render.chunk.compile.buffers.BakedChunkModelBuilder;
import org.embeddedt.embeddium.impl.render.chunk.compile.sorting.ChunkPrimitiveType;
import org.embeddedt.embeddium.impl.render.chunk.data.BuiltRenderSectionData;
import org.embeddedt.embeddium.impl.render.chunk.lists.VisibleChunkCollector;
import org.embeddedt.embeddium.impl.render.chunk.sorting.SortState;
import org.embeddedt.embeddium.impl.render.chunk.sorting.TranslucentQuadRecorder;
import org.embeddedt.embeddium.impl.render.chunk.terrain.TerrainRenderPass;
import org.embeddedt.embeddium.impl.render.chunk.terrain.material.Material;
import org.embeddedt.embeddium.impl.render.chunk.terrain.material.parameters.AlphaCutoffParameter;
import org.embeddedt.embeddium.impl.render.chunk.vertex.builder.ChunkMeshBufferBuilder;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkVertexEncoder;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

public final class GG2RendererTest {
    @Test
    void boundedHeapMatchesCompleteSort() throws Exception {
        Method select = VisibleChunkCollector.class.getDeclaredMethod("selectSmallest",
                long[].class, int.class, int.class);
        select.setAccessible(true);
        Random rng = new Random(7735);
        for (int trial = 0; trial < 2000; trial++) {
            int count = rng.nextInt(257);
            int k = rng.nextInt(count + 1);
            long[] keys = new long[count + 5];
            for (int i = 0; i < count; i++) {
                keys[i] = trial % 3 == 0 ? rng.nextInt(8) : rng.nextLong();
            }
            Arrays.fill(keys, count, keys.length, Long.MIN_VALUE);
            long[] expected = Arrays.copyOf(keys, count);
            Arrays.sort(expected);
            long[] unreadTail = Arrays.copyOfRange(keys, k, keys.length);
            select.invoke(null, keys, count, k);
            assertArrayEquals(Arrays.copyOf(expected, k), Arrays.copyOf(keys, k));
            assertArrayEquals(unreadTail, Arrays.copyOfRange(keys, k, keys.length));
        }
    }

    private static int originalCorrection(ChunkVertexEncoder.Vertex[] quad) {
        if (quad.length != 4) return 0;
        int bits = 0;
        for (int shift = 0; shift < 32; shift += 8) {
            int sum = ((quad[3].color >> shift) & 255) + ((quad[1].color >> shift) & 255)
                    - ((quad[0].color >> shift) & 255) - ((quad[2].color >> shift) & 255);
            bits |= (Math.round(sum * (127.0f / 510.0f)) & 255) << shift;
        }
        return bits;
    }

    @Test
    void uniformColorAndRandomCorrectionsMatchOriginal() {
        Random rng = new Random(680);
        var quad = ChunkVertexEncoder.Vertex.uninitializedQuad();
        for (int trial = 0; trial < 100_000; trial++) {
            int uniform = rng.nextInt();
            for (var vertex : quad) vertex.color = trial % 2 == 0 ? uniform : rng.nextInt();
            assertEquals(originalCorrection(quad), RdhFactor.encode(quad));
        }
        assertEquals(0, RdhFactor.encode(new ChunkVertexEncoder.Vertex[3]));
    }

    @Test
    void emptyAndPartialTranslucencyDoNotCreateSortState() {
        var recorder = new TranslucentQuadRecorder();
        var quad = ChunkVertexEncoder.Vertex.uninitializedQuad();
        assertSame(SortState.NONE, recorder.getSortState());
        for (int i = 0; i < 3; i++) {
            recorder.capture(quad[i]);
            assertSame(SortState.NONE, recorder.getSortState());
        }
        recorder.capture(quad[3]); // degenerate quad, still NONE
        assertSame(SortState.NONE, recorder.getSortState());
        recorder.clear();
        assertSame(SortState.NONE, recorder.getSortState());
    }

    private static final ChunkPrimitiveType QUAD = new ChunkPrimitiveType() {
        public int getVerticesPerPrimitive() { return 4; }
        public int getIndexBufferElementsPerPrimitive() { return 6; }
        public void generateSimpleIndexBuffer(ByteBuffer buffer, int count) {
            throw new UnsupportedOperationException("Not needed by this test");
        }
        public void generateSortedIndexBuffer(ByteBuffer buffer, int count, SortState state,
                                               float x, float y, float z) {
            throw new UnsupportedOperationException("Not needed by this test");
        }
    };

    private static TerrainRenderPass pass(boolean sorted) {
        return TerrainRenderPass.builder().name("gg2-test")
                .pipelineState(TerrainRenderPass.PipelineState.DEFAULT)
                .fragmentDiscard(true).useTranslucencySorting(sorted)
                .vertexType(new CompactChunkVertex()).primitiveType(QUAD).build();
    }

    @Test
    void sortedBuilderRoutesAllFacingsToOneScratchBuffer() throws Exception {
        Field field = BakedChunkModelBuilder.class.getDeclaredField("vertexBuffers");
        field.setAccessible(true);
        for (boolean sorted : new boolean[]{false, true}) {
            var renderPass = pass(sorted);
            var builder = new BakedChunkModelBuilder(renderPass.vertexType().createEncoder(), renderPass);
            builder.begin(new BuiltRenderSectionData(), 7);
            var buffers = (ChunkMeshBufferBuilder[]) field.get(builder);
            assertEquals(sorted ? 1L : ModelQuadFacing.COUNT,
                    Arrays.stream(buffers).filter(Objects::nonNull).count());
            var unassigned = builder.getVertexBuffer(ModelQuadFacing.UNASSIGNED);
            for (var facing : ModelQuadFacing.VALUES) {
                if (sorted || facing == ModelQuadFacing.UNASSIGNED) {
                    assertSame(unassigned, builder.getVertexBuffer(facing));
                } else {
                    assertNotSame(unassigned, builder.getVertexBuffer(facing));
                }
            }
            assertTrue(builder.isEmpty());
            builder.destroy();
            builder.begin(new BuiltRenderSectionData(), 8);
            assertTrue(builder.isEmpty());
            builder.destroy();
        }
    }

    @Test
    void materialHashRetainsOriginalValue() {
        for (boolean sorted : new boolean[]{false, true}) {
            var renderPass = pass(sorted);
            for (var alpha : AlphaCutoffParameter.values()) {
                for (boolean mipped : new boolean[]{false, true}) {
                    var material = new Material(renderPass, alpha, mipped);
                    assertEquals(Objects.hash(material.pass, material.packed), material.hashCode());
                }
            }
        }
    }

    @Test
    void mappedCopyCompactionPreservesOrderAndExactRanges() throws Exception {
        Class<?> type = Class.forName(MappedStagingBuffer.class.getName() + "$CopyCommand");
        Constructor<?> constructor = type.getDeclaredConstructor(GlBuffer.class, long.class, long.class, long.class);
        constructor.setAccessible(true);
        Method merge = MappedStagingBuffer.class.getDeclaredMethod("consolidateCopies", List.class);
        merge.setAccessible(true);
        Field read = type.getDeclaredField("readOffset"), write = type.getDeclaredField("writeOffset"),
                bytes = type.getDeclaredField("bytes");
        for (var field : new Field[]{read, write, bytes}) field.setAccessible(true);
        Random rng = new Random(19);
        for (int trial = 0; trial < 1500; trial++) {
            var commands = new ArrayList<Object>();
            var expected = new ArrayList<long[]>();
            long r = 0, w = 0;
            int count = rng.nextInt(64);
            for (int i = 0; i < count; i++) {
                // Include contiguous copies, read/write gaps, ring wraps and zero lengths.
                if (rng.nextInt(4) == 0) r = rng.nextInt(64);
                if (rng.nextInt(4) == 0) w = rng.nextInt(64);
                long n = rng.nextInt(64);
                commands.add(constructor.newInstance(null, r, w, n));
                long[] last = expected.isEmpty() ? null : expected.get(expected.size() - 1);
                if (last != null && last[0] + last[2] == r && last[1] + last[2] == w) {
                    last[2] += n;
                } else {
                    expected.add(new long[]{r, w, n});
                }
                r += n; w += n;
            }
            int merged = (int) merge.invoke(null, commands);
            assertEquals(expected.size(), merged);
            for (int i = 0; i < merged; i++) {
                Object command = commands.get(i);
                assertArrayEquals(expected.get(i), new long[]{
                        read.getLong(command), write.getLong(command), bytes.getLong(command)});
            }
        }
    }
}
