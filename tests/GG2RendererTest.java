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

    @Test
    void packedShortPairsRetainNativeBytes() {
        Random rng = new Random(25);
        for (var order : new java.nio.ByteOrder[]{java.nio.ByteOrder.LITTLE_ENDIAN, java.nio.ByteOrder.BIG_ENDIAN}) {
            ByteBuffer original = ByteBuffer.allocate(4).order(order);
            ByteBuffer actual = ByteBuffer.allocate(4).order(order);
            for (int i = 0; i < 100_000; i++) {
                int a = rng.nextInt(), b = rng.nextInt();
                original.putShort(0, (short) a).putShort(2, (short) b);
                actual.putInt(0, CompactChunkVertex.packShortPair(a, b, order == java.nio.ByteOrder.LITTLE_ENDIAN));
                assertArrayEquals(original.array(), actual.array());
            }
        }
    }

    private static int originalRound(int value, int shift) {
        return shift == 0 ? value : (value + (1 << (shift - 1))) >> shift;
    }

    private static int originalShift(int x, int y, int z, int ox, int oy, int oz) {
        for (int shift = 0; shift < 7; shift++) {
            if (originalRound(x, shift) - (((ox - 32) << 18) >> shift) <= (1 << 21) - 1
                    && originalRound(y, shift) - (((oy - 32) << 18) >> shift) <= (1 << 21) - 1
                    && originalRound(z, shift) - (((oz - 32) << 18) >> shift) <= (1 << 21) - 1) {
                return shift;
            }
        }
        return 7;
    }

    @Test
    void quadRelativeShiftMatchesOriginal() {
        Random rng = new Random(88);
        int lo = -8 << 20, hi = 24 << 20;
        for (int i = 0; i < 100_000; i++) {
            int x = lo + rng.nextInt(hi - lo + 1);
            int y = lo + rng.nextInt(hi - lo + 1);
            int z = lo + rng.nextInt(hi - lo + 1);
            int ox = rng.nextInt(128), oy = rng.nextInt(128), oz = rng.nextInt(128);
            assertEquals(originalShift(x,y,z,ox,oy,oz), QuadRelativeChunkVertex.chooseShift(x,y,z,ox,oy,oz));
        }
        for (int shift = 0; shift < 5; shift++) {
            int boundary = (((1 << 21) - 1) << shift) - (shift == 0 ? 0 : 1 << (shift - 1));
            for (int offset = -2; offset <= 2; offset++) {
                int x = boundary + offset;
                assertEquals(originalShift(x,0,0,32,32,32), QuadRelativeChunkVertex.chooseShift(x,0,0,32,32,32));
            }
        }
    }

    private static ModelQuadFacing originalFace(float x, float y, float z) {
        if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(z)) return ModelQuadFacing.UNASSIGNED;
        float max = 0;
        ModelQuadFacing closest = null;
        for (var face : ModelQuadFacing.DIRECTIONS) {
            float dot = x * face.getStepX() + y * face.getStepY() + z * face.getStepZ();
            if (dot > max) {
                max = dot;
                closest = face;
            }
        }
        return closest != null && Math.abs(max - 1.0f) < 1.0E-5F ? closest : ModelQuadFacing.UNASSIGNED;
    }

    @Test
    void axialNormalClassificationMatchesOriginal() {
        Random rng = new Random(680);
        for (int i = 0; i < 100_000; i++) {
            float x = Float.intBitsToFloat(rng.nextInt());
            float y = Float.intBitsToFloat(rng.nextInt());
            float z = Float.intBitsToFloat(rng.nextInt());
            assertSame(originalFace(x,y,z), org.embeddedt.embeddium.impl.util.QuadUtil.findNormalFace(x,y,z));
        }
        float[] edge = {0.0f, -0.0f, 1f, -1f, 0.999991f, -0.999991f, 1.00001f,
                Float.NaN, Float.NEGATIVE_INFINITY, Float.POSITIVE_INFINITY, Float.MIN_VALUE};
        for (float x : edge) for (float y : edge) for (float z : edge) {
            assertSame(originalFace(x,y,z), org.embeddedt.embeddium.impl.util.QuadUtil.findNormalFace(x,y,z));
        }
    }

    @Test
    void cullRunPlansRepresentEveryMaskExactly() throws Exception {
        var method = org.embeddedt.embeddium.impl.render.chunk.multidraw.BatchAssembler.class
                .getDeclaredMethod("packRuns", int.class);
        method.setAccessible(true);
        for (int mask = 0; mask < (1 << ModelQuadFacing.COUNT); mask++) {
            long actual = (long) method.invoke(null, mask);
            long expected = 0;
            int count = 0;
            for (int i = 0; i < ModelQuadFacing.COUNT; i++) {
                if ((mask & (1 << i)) == 0) continue;
                int first = i;
                while (i + 1 < ModelQuadFacing.COUNT && (mask & (1 << (i + 1))) != 0) i++;
                expected |= ((long) first << (8 * count)) | ((long) i << (8 * count + 4));
                count++;
            }
            expected |= (long) count << 32;
            assertEquals(expected, actual, "mask=" + mask);
        }
    }

    @Test
    void metricRingPreservesStatistics() {
        var metrics = new org.embeddedt.embeddium.impl.render.chunk.compile.executor.ChunkJobMetricsTracker.MetricsData();
        assertEquals(0, metrics.getStats().avg());
        long sum = 0;
        for (int i = 0; i < 12000; i++) {
            metrics.collect(i);
            if (i >= 2000) sum += i;
        }
        var stats = metrics.getStats();
        assertEquals(sum / 10000, stats.avg());
        assertEquals(2000, stats.min());
        assertEquals(11999, stats.max());
        metrics.flipInterval();
        assertEquals(12000, metrics.getObservationsInLastTimeInterval());
    }

    @Test
    void cutoffLookupMatchesOriginal() {
        for (int i = -1000; i <= 6000; i++) {
            float f = i / 10000f;
            AlphaCutoffParameter expected = null;
            for (var value : AlphaCutoffParameter.values()) {
                if (Math.abs(value.cutoff() - f) < 0.001f) {
                    expected = value;
                    break;
                }
            }
            if (expected == null) {
                assertThrows(IllegalArgumentException.class, () -> AlphaCutoffParameter.valueOf(f));
            } else {
                assertSame(expected, AlphaCutoffParameter.valueOf(f));
            }
        }
    }

    @Test
    void mappedFlushCoversEveryWrittenByteIncludingFullRing() throws Exception {
        Class<?> commandType = org.embeddedt.embeddium.impl.gl.device.CommandList.class;
        Class<?> mappingType = org.embeddedt.embeddium.impl.gl.buffer.GlBufferMapping.class;
        var flush = MappedStagingBuffer.class.getDeclaredMethod("flushPendingRanges",
                commandType, mappingType, int.class, int.class, int.class);
        flush.setAccessible(true);
        int capacity = 64;
        int[] coverage = new int[capacity];
        var commands = java.lang.reflect.Proxy.newProxyInstance(commandType.getClassLoader(),
                new Class<?>[]{commandType}, (proxy, method, args) -> {
                    assertEquals("flushMappedRange", method.getName());
                    int start = (int) args[1], size = (int) args[2];
                    assertTrue(start >= 0 && size > 0 && start + size <= capacity);
                    for (int j = start; j < start + size; j++) coverage[j]++;
                    return null;
                });
        for (int start = 0; start <= capacity; start++) {
            for (int length = 1; length <= capacity; length++) {
                Arrays.fill(coverage, 0);
                int pos = start + length;
                if (pos > capacity) pos -= capacity;
                flush.invoke(null, commands, null, start, pos, capacity);
                int[] expected = new int[capacity];
                for (int j = 0; j < length; j++) expected[(start + j) % capacity]++;
                assertArrayEquals(expected, coverage, "start=" + start + " length=" + length);
            }
        }
    }
}
