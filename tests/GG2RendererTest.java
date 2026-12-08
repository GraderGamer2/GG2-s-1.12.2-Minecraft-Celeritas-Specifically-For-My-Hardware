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

    @Test
    void allColorFactorsAndPackedLanesMatchOriginal() {
        var quad = ChunkVertexEncoder.Vertex.uninitializedQuad();
        for (int factor = -510; factor <= 510; factor++) {
            int positive = Math.max(0, factor), negative = Math.max(0, -factor);
            for (int channel = 0; channel < 4; channel++) {
                int shift = channel * 8;
                quad[3].color = Math.min(255, positive) << shift;
                quad[1].color = Math.max(0, positive - 255) << shift;
                quad[0].color = Math.min(255, negative) << shift;
                quad[2].color = Math.max(0, negative - 255) << shift;
                assertEquals(originalCorrection(quad), RdhFactor.encode(quad));
            }
        }
    }

    @Test
    void partitionUpperBoundMatchesLinearSearch() throws Exception {
        var method = org.embeddedt.embeddium.impl.render.chunk.sorting.PartitionTree.class
                .getDeclaredMethod("upperBound", float[].class, float.class);
        method.setAccessible(true);
        Random rng = new Random(7735);
        for (int trial = 0; trial < 20000; trial++) {
            float[] planes = new float[rng.nextInt(512)];
            for (int i = 0; i < planes.length; i++) {
                planes[i] = trial % 2 == 0 ? rng.nextInt(65) - 32 : rng.nextFloat() * 64 - 32;
            }
            Arrays.sort(planes);
            float threshold = switch (trial % 8) {
                case 0 -> Float.NaN;
                case 1 -> Float.NEGATIVE_INFINITY;
                case 2 -> Float.POSITIVE_INFINITY;
                case 3 -> -0.0f;
                case 4 -> planes.length == 0 ? 0 : planes[rng.nextInt(planes.length)];
                default -> rng.nextFloat() * 70 - 35;
            };
            int expected = 0;
            while (expected < planes.length && planes[expected] <= threshold) expected++;
            assertEquals(expected, method.invoke(null, planes, threshold));
        }
    }

    @Test
    void visibilityMaskLookupMatchesOriginal() throws Exception {
        var method = org.embeddedt.embeddium.impl.render.chunk.occlusion.VisibilityEncoding.class
                .getDeclaredMethod("createMask", int.class);
        method.setAccessible(true);
        Random rng = new Random(680);
        for (int i = 0; i < 10064; i++) {
            int incoming = i < 64 ? i : rng.nextInt();
            long expanded = 0b0000001_0000001_0000001_0000001_0000001_0000001L
                    * Integer.toUnsignedLong(incoming);
            long expected = (expanded & 0b00000001_00000001_00000001_00000001_00000001_00000001L) * 0xFF;
            assertEquals(expected, method.invoke(null, incoming));
        }
    }

    @Test
    void arenaCompactionPolicyPreservesDefaultAndBounds() throws Exception {
        var method = org.embeddedt.embeddium.impl.gl.arena.GlBufferArena.class
                .getDeclaredMethod("shouldCompact", long.class, int.class, boolean.class);
        method.setAccessible(true);
        for (int cap = 0; cap <= 512; cap++) {
            for (long required = 0; required <= cap + 2; required++) {
                assertEquals(required * 2 <= cap, method.invoke(null, required, cap, false));
                assertEquals(required <= cap, method.invoke(null, required, cap, true));
            }
        }
        assertEquals(false, method.invoke(null, (long)Integer.MAX_VALUE + 1, Integer.MAX_VALUE, true));
    }

    @Test
    void adaptiveGrowthIsBoundedAndShrinksImmediately() throws Exception {
        var method = org.embeddedt.embeddium.impl.render.chunk.compile.executor.ChunkBuilder.class
                .getDeclaredMethod("limitTargetGrowth", int.class, int.class, int.class, int.class);
        method.setAccessible(true);
        for (int workers = 1; workers <= 16; workers++) {
            int floor = workers * 2, cap = workers * 8;
            int previous = floor;
            while (previous < cap) {
                int actual = (int)method.invoke(null, previous, cap, floor, workers);
                assertTrue(actual > previous && actual <= previous + workers && actual <= cap);
                previous = actual;
            }
            assertEquals(floor, method.invoke(null, cap, floor, floor, workers));
        }
    }

    private static byte[] referenceAtlas(int cellsX, int cellsY, int mip, int[] rects) {
        int mask = (1 << mip) - 1;
        int[] owners = new int[cellsX * cellsY];
        Arrays.fill(owners, -1);
        boolean[] fallback = new boolean[owners.length];
        for (int sprite = 0; sprite < rects.length / 4; sprite++) {
            int x=rects[sprite*4], y=rects[sprite*4+1], w=rects[sprite*4+2], h=rects[sprite*4+3];
            if(w<=0 || h<=0) continue;
            boolean aligned=(x&mask)==0 && (y&mask)==0;
            boolean partialX=((x+w)&mask)!=0, partialY=((y+h)&mask)!=0;
            int x0=Math.max(0,x>>mip), y0=Math.max(0,y>>mip);
            int x1=Math.min(cellsX,(x+w+mask)>>mip), y1=Math.min(cellsY,(y+h+mask)>>mip);
            for(int cy=y0;cy<y1;cy++) for(int cx=x0;cx<x1;cx++) {
                int cell=cy*cellsX+cx;
                if(owners[cell]==-1) owners[cell]=sprite; else fallback[cell]=true;
                if(!aligned || (partialX && cx==x1-1) || (partialY && cy==y1-1)) fallback[cell]=true;
            }
        }
        byte[] result=new byte[owners.length];
        int[] dx={-1,1,0,0},dy={0,0,-1,1};
        for(int y=0;y<cellsY;y++) for(int x=0;x<cellsX;x++) {
            int i=y*cellsX+x;
            if(owners[i]==-1 || fallback[i]) {result[i]=16;continue;}
            for(int d=0;d<4;d++) {
                int nx=x+dx[d],ny=y+dy[d];
                if(nx<0||nx>=cellsX||ny<0||ny>=cellsY||owners[ny*cellsX+nx]!=owners[i]||fallback[ny*cellsX+nx])
                    result[i]|=(byte)(1<<d);
            }
        }
        return result;
    }

    @Test
    void atlasSingleOwnerArrayMatchesOriginalFlags() throws Exception {
        var method = org.embeddedt.embeddium.impl.render.chunk.terrain.sampling.AtlasEdgeMask.class
                .getDeclaredMethod("computeCellFlags",int.class,int.class,int.class,int[].class);
        method.setAccessible(true);
        Random rng=new Random(19);
        for(int trial=0;trial<2000;trial++) {
            int x=1+rng.nextInt(24),y=1+rng.nextInt(24),mip=1+rng.nextInt(4);
            int[] rects=new int[rng.nextInt(30)*4];
            for(int i=0;i<rects.length;i+=4) {
                rects[i]=rng.nextInt((x+2)<<mip)-(1<<mip);
                rects[i+1]=rng.nextInt((y+2)<<mip)-(1<<mip);
                rects[i+2]=rng.nextInt(48)-1;
                rects[i+3]=rng.nextInt(48)-1;
                if(trial%2==0) for(int j=0;j<4;j++) rects[i+j]=(rects[i+j]>>mip)<<mip;
            }
            assertArrayEquals(referenceAtlas(x,y,mip,rects),(byte[])method.invoke(null,x,y,mip,rects));
        }
    }

    @Test
    void mappedSlicesRespectOriginalPositionAndLimit() throws Exception {
        var method=MappedStagingBuffer.class.getDeclaredMethod("sliceTransfer",ByteBuffer.class,int.class,int.class);
        method.setAccessible(true);
        ByteBuffer data=ByteBuffer.allocateDirect(128);
        for(int i=0;i<data.capacity();i++) data.put(i,(byte)i);
        for(int pos=0;pos<=64;pos++) {
            data.limit(pos+64).position(pos);
            for(int split=0;split<=64;split++) {
                ByteBuffer a=(ByteBuffer)method.invoke(null,data,0,split);
                ByteBuffer b=(ByteBuffer)method.invoke(null,data,split,64-split);
                for(int i=0;i<split;i++) assertEquals((byte)(pos+i),a.get(i));
                for(int i=0;i<64-split;i++) assertEquals((byte)(pos+split+i),b.get(i));
                assertEquals(pos,data.position());
                assertEquals(pos+64,data.limit());
            }
        }
    }

    @Test
    void earlyCopyCoalescingMatchesOriginalDeferredCoalescing() throws Exception {
        Class<?> type=Class.forName(MappedStagingBuffer.class.getName()+"$CopyCommand");
        var ctor=type.getDeclaredConstructor(GlBuffer.class,long.class,long.class,long.class);
        ctor.setAccessible(true);
        var append=MappedStagingBuffer.class.getDeclaredMethod("appendCopy",List.class,GlBuffer.class,long.class,long.class,long.class);
        append.setAccessible(true);
        var consolidate=MappedStagingBuffer.class.getDeclaredMethod("consolidateCopies",List.class);
        consolidate.setAccessible(true);
        Field[] fields={type.getDeclaredField("readOffset"),type.getDeclaredField("writeOffset"),type.getDeclaredField("bytes")};
        for(var f:fields) f.setAccessible(true);
        Random rng=new Random(4);
        for(int trial=0;trial<2000;trial++) {
            List<Object> original=new ArrayList<>(), actual=new ArrayList<>();
            long r=0,w=0;
            int n=rng.nextInt(128);
            for(int i=0;i<n;i++) {
                if(rng.nextInt(5)==0) r=rng.nextInt(100);
                if(rng.nextInt(5)==0) w=rng.nextInt(100);
                long bytes=1+rng.nextInt(64);
                original.add(ctor.newInstance(null,r,w,bytes));
                append.invoke(null,actual,null,r,w,bytes);
                r+=bytes;w+=bytes;
            }
            int expected=(int)consolidate.invoke(null,original);
            assertEquals(expected,actual.size());
            for(int i=0;i<expected;i++) for(var f:fields) assertEquals(f.getLong(original.get(i)),f.getLong(actual.get(i)));
        }
    }

    @Test
    void cachedIntersectionNeighborsMatchScalarGraph() throws Exception {
        var method=org.embeddedt.embeddium.impl.render.chunk.sorting.PartitionTree.class
                .getDeclaredMethod("decrementNeighbors",long[].class,int.class,int.class,boolean[].class,int[].class);
        method.setAccessible(true);
        Random rng=new Random(680);
        for(int trial=0;trial<1500;trial++) {
            int n=32+rng.nextInt(225), words=(n+63)>>>6;
            long[] edges=new long[n*words];
            boolean[][] original=new boolean[n][n];
            int[] degree=new int[n];
            for(int i=0;i<n;i++) for(int j=i+1;j<n;j++) {
                if(rng.nextInt(8)!=0) continue;
                original[i][j]=original[j][i]=true;
                edges[i*words+(j>>>6)]|=1L<<(j&63);
                edges[j*words+(i>>>6)]|=1L<<(i&63);
                degree[i]++;degree[j]++;
            }
            int[] expected=degree.clone(), actual=degree.clone();
            boolean[] primary=new boolean[n];
            for(int step=0;step<n;step++) {
                int best=-1;
                for(int i=0;i<n;i++) if(expected[i]>0&&(best<0||expected[i]>expected[best])) best=i;
                if(best<0) break;
                primary[best]=true;
                expected[best]=actual[best]=0;
                for(int j=0;j<n;j++) if(!primary[j]&&original[best][j]) expected[j]--;
                method.invoke(null,edges,words,best,primary,actual);
                assertArrayEquals(expected,actual);
            }
        }
    }

    @Test
    void queuePriorityAndShutdownPreserveAcceptedJobs() throws Exception {
        Class<?> queueType=Class.forName("org.embeddedt.embeddium.impl.render.chunk.compile.executor.ChunkJobQueue");
        Class<?> jobType=Class.forName("org.embeddedt.embeddium.impl.render.chunk.compile.executor.ChunkJobTyped");
        var queueCtor=queueType.getDeclaredConstructor();
        var jobCtor=jobType.getDeclaredConstructors()[0];
        queueCtor.setAccessible(true);jobCtor.setAccessible(true);
        var add=queueType.getDeclaredMethod("add",jobType,long.class);
        var poll=queueType.getDeclaredMethod("pollJob");
        var shutdown=queueType.getDeclaredMethod("shutdown");
        for(var m:new Method[]{add,poll,shutdown}) m.setAccessible(true);
        Object queue=queueCtor.newInstance();
        Object a=jobCtor.newInstance(null,null),b=jobCtor.newInstance(null,null),c=jobCtor.newInstance(null,null);
        add.invoke(queue,a,5L);add.invoke(queue,b,Long.MIN_VALUE);add.invoke(queue,c,5L);
        assertSame(b,poll.invoke(queue));assertSame(a,poll.invoke(queue));assertSame(c,poll.invoke(queue));
        assertNull(poll.invoke(queue));
        for(int trial=0;trial<100;trial++) {
            Object q=queueCtor.newInstance();
            var accepted=new ArrayList<Object>();
            var failure=new java.util.concurrent.atomic.AtomicReference<Throwable>();
            var start=new java.util.concurrent.CountDownLatch(1);
            Thread producer=new Thread(()->{
                try {
                    start.await();
                    for(int i=0;i<100;i++) {
                        Object j=jobCtor.newInstance(null,null);
                        try { add.invoke(q,j,0L); accepted.add(j); }
                        catch(java.lang.reflect.InvocationTargetException e) {
                            if(!(e.getCause() instanceof IllegalStateException)) throw e;
                            break;
                        }
                    }
                } catch(Throwable t) { failure.set(t); }
            });
            producer.start();start.countDown();
            var drained=(java.util.Collection<?>)shutdown.invoke(q);
            producer.join();
            assertNull(failure.get());
            assertEquals(accepted,new ArrayList<>(drained));
            assertNull(poll.invoke(q));
        }
    }

    private static void originalMerge(int[] indices,float[] keys,int from,int to,int[] supp) {
        int len=to-from;
        if(len<16) {
            org.embeddedt.embeddium.impl.util.sorting.InsertionSort.insertionSort(indices,from,to,keys);
            return;
        }
        if(supp==null) supp=indices.clone();
        int mid=(from+to)>>>1;
        originalMerge(supp,keys,from,mid,indices);
        originalMerge(supp,keys,mid,to,indices);
        if(keys[supp[mid]]<=keys[supp[mid-1]]) {
            System.arraycopy(supp,from,indices,from,len);
            return;
        }
        int i=from,p=from,q=mid;
        while(i<to) {
            if(q>=to || p<mid && keys[supp[q]]<=keys[supp[p]]) indices[i]=supp[p++];
            else indices[i]=supp[q++];
            i++;
        }
    }

    @Test
    void bulkMergeTailPreservesOriginalIndexOrder() {
        Random rng=new Random(7735);
        for(int trial=0;trial<10000;trial++) {
            int n=rng.nextInt(513);
            float[] keys=new float[n];
            int[] expected=new int[n];
            for(int i=0;i<n;i++) {
                keys[i]=switch(trial%5) {
                    case 0 -> rng.nextInt(8);
                    case 1 -> i;
                    case 2 -> -i;
                    case 3 -> Float.intBitsToFloat(rng.nextInt());
                    default -> rng.nextFloat()*128f-64f;
                };
                expected[i]=i;
            }
            int[] actual=expected.clone();
            originalMerge(expected,keys,0,n,null);
            org.embeddedt.embeddium.impl.util.sorting.MergeSort.mergeSort(actual,keys);
            assertArrayEquals(expected,actual);
        }
    }

    @Test
    void lightmapUnpackingPreservesEveryChannel() throws Exception {
        Class<?> type=Class.forName("org.embeddedt.embeddium.impl.model.light.smooth.AoFaceData");
        var ctor=type.getDeclaredConstructor();ctor.setAccessible(true);
        Object face=ctor.newInstance();
        Field lm=type.getDeclaredField("lm"),bl=type.getDeclaredField("bl"),sl=type.getDeclaredField("sl");
        for(var field:new Field[]{lm,bl,sl}) field.setAccessible(true);
        var unpack=type.getDeclaredMethod("unpackLightData");unpack.setAccessible(true);
        var packed=(int[])lm.get(face);
        var block=(float[])bl.get(face);
        var sky=(float[])sl.get(face);
        Random rng=new Random(680);
        for(int trial=0;trial<16384;trial++){
            for(int i=0;i<4;i++)packed[i]=rng.nextInt();
            unpack.invoke(face);
            for(int i=0;i<4;i++){
                assertEquals((float)(packed[i]&255),block[i]);
                assertEquals((float)((packed[i]>>16)&255),sky[i]);
            }
        }
    }

    @Test
    void earlyVisibilityRejectionMatchesOriginalPredicate() {
        Random rng=new Random(7735);
        float eps=1e-4f, overlap=0.008f;
        for(int trial=0;trial<100000;trial++){
            float[] centers=new float[6],bounds=new float[12],normals=new float[6],dots=new float[2];
            for(int i=0;i<2;i++){
                for(int j=0;j<3;j++){
                    float lo=rng.nextFloat()*32f-16f, hi=lo+rng.nextFloat()*8f;
                    bounds[i*6+j]=lo; bounds[i*6+3+j]=hi;
                    centers[i*3+j]=(lo+hi)*0.5f;
                    normals[i*3+j]=rng.nextFloat()*2f-1f;
                    if(trial%10==0) normals[i*3+j]=Float.intBitsToFloat(rng.nextInt());
                }
                dots[i]=normals[i*3]*centers[i*3]+normals[i*3+1]*centers[i*3+1]+normals[i*3+2]*centers[i*3+2];
            }
            var quads=new org.embeddedt.embeddium.impl.render.chunk.sorting.QuadSet(2,centers,bounds,normals,dots,new byte[2]);
            for(int p=0;p<2;p++){
                int q=1-p;
                float qnx=quads.normalX(q),qny=quads.normalY(q),qnz=quads.normalZ(q);
                float pnx=quads.normalX(p),pny=quads.normalY(p),pnz=quads.normalZ(p);
                float pMin=quads.minDot(p,qnx,qny,qnz),qMax=quads.maxDot(q,pnx,pny,pnz);
                float pTol=quads.maxDot(p,qnx,qny,qnz)-pMin>eps?overlap:eps;
                float qTol=qMax-quads.minDot(q,pnx,pny,pnz)>eps?overlap:eps;
                boolean expected=!quads.isCoplanar(p,q) && pMin<dots[q]-pTol && qMax>dots[p]+qTol;
                assertEquals(expected,quads.isSeenThrough(p,q));
            }
        }
    }

    @Test
    void singleCandidateSelectionDoesNotChangeUnreadTail() throws Exception {
        Method method=VisibleChunkCollector.class.getDeclaredMethod("selectSmallest",long[].class,int.class,int.class);
        method.setAccessible(true);
        Random rng=new Random(7735);
        for(int n=1;n<=1024;n++){
            long[] keys=new long[n+3];
            for(int i=0;i<n;i++)keys[i]=rng.nextLong();
            long min=Arrays.stream(keys,0,n).min().orElseThrow();
            long[] before=keys.clone();
            method.invoke(null,keys,n,1);
            assertEquals(min,keys[0]);
            assertArrayEquals(Arrays.copyOfRange(before,1,before.length),Arrays.copyOfRange(keys,1,keys.length));
        }
    }

    @Test
    void packedRgbMultiplyMatchesOriginal() {
        Random rng=new Random(7735);
        for(int trial=0;trial<100000;trial++){
            int a=rng.nextInt(), b=rng.nextInt(), factor=b&255;
            int expected=a&0xFF000000;
            for(int channel=0;channel<3;channel++){
                int shift=channel*8;
                expected|=((((a>>>shift)&255)*factor+255)>>>8)<<shift;
            }
            assertEquals(expected,org.embeddedt.embeddium.api.util.ColorMixer.mulSingleWithoutAlpha(a,b));
        }
        for(int channel=0;channel<3;channel++) for(int value=0;value<256;value++) for(int b=0;b<256;b++){
            int a=0xAB000000|(value<<(8*channel));
            int expected=0xAB000000|(((value*b+255)>>>8)<<(8*channel));
            assertEquals(expected,org.embeddedt.embeddium.api.util.ColorMixer.mulSingleWithoutAlpha(a,b));
        }
    }

    @Test
    void aoWeightsMatchOriginalAllDirections() throws Exception {
        Class<?> type=Class.forName("org.embeddedt.embeddium.impl.model.light.smooth.AoNeighborInfo");
        Method method=type.getDeclaredMethod("calculateCornerWeights",float.class,float.class,float.class,float[].class);
        method.setAccessible(true);
        Random rng=new Random(680);
        for(Object value:type.getEnumConstants()){
            String name=((Enum<?>)value).name();
            for(int trial=0;trial<10000;trial++){
                float x=rng.nextFloat(),y=rng.nextFloat(),z=rng.nextFloat();
                if(trial%10==0){x=Float.intBitsToFloat(rng.nextInt());y=Float.intBitsToFloat(rng.nextInt());z=Float.intBitsToFloat(rng.nextInt());}
                float u,v;
                switch(name){
                    case "POS_X": u=z;v=1f-y;break;
                    case "POS_Y": u=z;v=x;break;
                    case "POS_Z": u=y;v=1f-x;break;
                    case "NEG_X": u=z;v=y;break;
                    case "NEG_Y": u=z;v=1f-x;break;
                    case "NEG_Z": u=1f-x;v=y;break;
                    default: throw new AssertionError(name);
                }
                float[] expected=name.equals("POS_Z")
                    ?new float[]{u*v,(1f-u)*v,(1f-u)*(1f-v),u*(1f-v)}
                    :new float[]{v*u,v*(1f-u),(1f-v)*(1f-u),(1f-v)*u};
                float[] actual=new float[4];
                method.invoke(value,x,y,z,actual);
                for(int i=0;i<4;i++)assertEquals(Float.floatToIntBits(expected[i]),Float.floatToIntBits(actual[i]));
            }
        }
    }

    @Test
    void aoActiveFaceCacheInvalidationPreservesLifecycle() throws Exception {
        var cache=new org.embeddedt.embeddium.impl.model.light.data.LightDataAccess(){
            @Override protected int compute(int x,int y,int z){return packAO(1f)|packBL(5)|packSL(9);}
        };
        cache.reset(0,0,0);
        var pipe=new org.embeddedt.embeddium.impl.model.light.smooth.SmoothLightPipeline(cache,null,false);
        Class<?> type=pipe.getClass();
        var update=type.getDeclaredMethod("updateCachedData",long.class);
        var get=type.getDeclaredMethod("getCachedFaceData",int.class,int.class,int.class,ModelQuadFacing.class,boolean.class);
        var mask=type.getDeclaredField("activeFaces");
        var faces=type.getDeclaredField("cachedFaceData");
        update.setAccessible(true);get.setAccessible(true);mask.setAccessible(true);faces.setAccessible(true);
        Object[] data=(Object[])faces.get(pipe);
        Method has=data[0].getClass().getDeclaredMethod("hasLightData");
        Method unpack=data[0].getClass().getDeclaredMethod("unpackLightData");
        Method hasUnpacked=data[0].getClass().getDeclaredMethod("hasUnpackedLightData");
        for(var method:new Method[]{has,unpack,hasUnpacked})method.setAccessible(true);
        Random rng=new Random(91);
        for(int trial=0;trial<1000;trial++){
            update.invoke(pipe,(long)trial);
            assertEquals(0,mask.getInt(pipe));
            for(Object face:data){assertEquals(false,has.invoke(face));assertEquals(false,hasUnpacked.invoke(face));}
            int expected=0;
            for(var facing:ModelQuadFacing.values()){
                if(!facing.isDirection())continue;
                for(boolean offset:new boolean[]{true,false}){
                    if(!rng.nextBoolean())continue;
                    int index=facing.ordinal()+(offset?0:6);
                    Object face=get.invoke(pipe,0,0,0,facing,offset);
                    assertSame(data[index],face);
                    assertEquals(true,has.invoke(face));
                    unpack.invoke(face);
                    expected|=1<<index;
                }
            }
            update.invoke(pipe,(long)trial);
            assertEquals(expected,mask.getInt(pipe));
            for(int i=0;i<data.length;i++)assertEquals((expected&(1<<i))!=0,has.invoke(data[i]));
        }
        pipe.reset();
        update.invoke(pipe,1001L);
        assertEquals(0,mask.getInt(pipe));
        for(Object face:data)assertEquals(false,has.invoke(face));
    }

    @Test
    void lazyRenderListPreservesVisibleCategoriesAndOrder() throws Exception {
        var type=org.embeddedt.embeddium.impl.render.chunk.lists.ChunkRenderList.class;
        int size=org.embeddedt.embeddium.impl.render.chunk.region.RenderRegion.REGION_SIZE;
        Field entities=type.getDeclaredField("sectionsWithEntities"),dynamic=type.getDeclaredField("sectionsNeedingDynamicSort");
        entities.setAccessible(true);dynamic.setAccessible(true);
        Random rng=new Random(7735);
        for(int trial=0;trial<300;trial++){
            var list=new org.embeddedt.embeddium.impl.render.chunk.lists.ChunkRenderList(null);
            List<List<Integer>> expected=List.of(new ArrayList<>(),new ArrayList<>(),new ArrayList<>(),new ArrayList<>());
            assertNull(entities.get(list));assertNull(dynamic.get(list));
            for(int i=0;i<size;i++){
                int flags=trial%3==0?rng.nextInt(4):rng.nextInt(16);
                int index=rng.nextInt(size);
                list.add(index,flags);
                for(int bit=0;bit<4;bit++)if((flags&(1<<bit))!=0)expected.get(bit).add(index);
            }
            assertEquals(size,list.size());
            var iterators=new org.embeddedt.embeddium.impl.util.iterator.ByteIterator[]{list.sectionsWithGeometryIterator(),list.sectionsWithSpritesIterator(),list.sectionsWithEntitiesIterator(),list.sectionsNeedingDynamicSortIterator()};
            for(int bit=0;bit<4;bit++){
                var actual=new ArrayList<Integer>();
                var iter=iterators[bit];
                if(iter!=null)while(iter.hasNext())actual.add(iter.nextByteAsInt());
                assertEquals(expected.get(bit),actual);
                assertEquals(expected.get(bit).isEmpty(),iter==null);
            }
            assertEquals(expected.get(2).isEmpty(),entities.get(list)==null);
            assertEquals(expected.get(3).isEmpty(),dynamic.get(list)==null);
            assertThrows(ArrayIndexOutOfBoundsException.class,()->list.add(0,15));
        }
    }

    @Test
    void directLightPackingPreservesOriginalBytes() throws Exception {
        Random rng=new Random(680);
        for(var type:new Class<?>[]{CompactChunkVertex.class,VanillaLikeChunkVertex.class,QuadRelativeChunkVertex.class}){
            var method=type.getDeclaredMethod("encodeLight",int.class);method.setAccessible(true);
            for(int i=0;i<100000;i++){
                int light=rng.nextInt();
                int expected=(light&255)|(((light>>16)&255)<<8);
                assertEquals(expected,method.invoke(null,light));
            }
        }
    }

    @Test
    void cameraIntervalShiftMatchesOriginalFloorDivision() {
        Random rng=new Random(7735);
        for(int trial=0;trial<100000;trial++){
            int camera=rng.nextInt(), minChunk=rng.nextInt(4000000)-2000000, size=1+rng.nextInt(16);
            int maxChunk=minChunk+size-1, lower=Integer.MIN_VALUE,upper=Integer.MAX_VALUE;
            for(int offset=-2;offset<=19;offset+=21){
                int below=Math.floorDiv(camera-offset,16);
                for(int i=0;i<=1;i++){
                    int k=Math.max(minChunk,Math.min(below+i,maxChunk));
                    int threshold=(k<<4)+offset;
                    if(threshold<=camera)lower=Math.max(lower,threshold);
                    else upper=Math.min(upper,threshold);
                }
            }
            long expected=Integer.toUnsignedLong(lower)|((long)upper<<32);
            assertEquals(expected,org.embeddedt.embeddium.impl.render.chunk.multidraw.BatchAssembler.cameraValidityInterval(camera,minChunk,size));
        }
    }

    @Test
    void quadUnionPreservesDegenerateAndNonfiniteBehavior(){
        Random rng=new Random(680);
        for(int trial=0;trial<5000;trial++){
            int n=trial%129;
            float[] bounds=new float[n*6],normals=new float[n*3];
            for(int i=0;i<bounds.length;i++)bounds[i]=trial%7==0?Float.intBitsToFloat(rng.nextInt()):rng.nextFloat()*64f-32f;
            for(int i=0;i<n;i++)if(rng.nextBoolean())normals[i*3]=1f;
            if(n>0&&trial%5==0)normals[0]=Float.NaN;
            var quads=new org.embeddedt.embeddium.impl.render.chunk.sorting.QuadSet(n,new float[n*3],bounds,normals,new float[n],new byte[n]);
            float[] expected={Float.POSITIVE_INFINITY,Float.POSITIVE_INFINITY,Float.POSITIVE_INFINITY,Float.NEGATIVE_INFINITY,Float.NEGATIVE_INFINITY,Float.NEGATIVE_INFINITY};
            for(int i=0;i<n;i++){
                if(quads.isDegenerate(i))continue;
                for(int axis=0;axis<3;axis++){
                    expected[axis]=Math.min(expected[axis],bounds[i*6+axis]);
                    expected[axis+3]=Math.max(expected[axis+3],bounds[i*6+axis+3]);
                }
            }
            var actual=quads.union();
            float[] observed={actual.minX(),actual.minY(),actual.minZ(),actual.maxX(),actual.maxY(),actual.maxZ()};
            for(int axis=0;axis<6;axis++)assertEquals(Float.floatToIntBits(expected[axis]),Float.floatToIntBits(observed[axis]));
        }
    }

    @Test
    void translucentRecorderGrowsAndClearsWithoutLosingOrder(){
        var recorder=new TranslucentQuadRecorder();
        var quad=ChunkVertexEncoder.Vertex.uninitializedQuad();
        for(int pass=0;pass<2;pass++){
            int count=pass==0?2048:71;
            for(int i=0;i<count;i++){
                for(int j=0;j<4;j++){
                    quad[j].x=i;quad[j].y=j&1;quad[j].z=(j>>>1)&1;
                    recorder.capture(quad[j]);
                }
            }
            var set=recorder.toQuadSet();
            assertEquals(count,set.count());
            for(int i=0;i<count;i++){
                assertEquals((float)i,set.centers()[i*3]);
                assertEquals(0.5f,set.centers()[i*3+1]);
                assertEquals(0.5f,set.centers()[i*3+2]);
            }
            recorder.clear();
            assertEquals(0,recorder.toQuadSet().count());
            assertSame(SortState.NONE,recorder.getSortState());
        }
    }

    @Test
    void stealingHeadAndInteriorPreservesQueuePermits() throws Exception {
        Class<?> queueType=Class.forName("org.embeddedt.embeddium.impl.render.chunk.compile.executor.ChunkJobQueue");
        Class<?> jobType=Class.forName("org.embeddedt.embeddium.impl.render.chunk.compile.executor.ChunkJobTyped");
        Class<?> jobInterface=Class.forName("org.embeddedt.embeddium.impl.render.chunk.compile.executor.ChunkJob");
        var queueCtor=queueType.getDeclaredConstructor();
        var jobCtor=jobType.getDeclaredConstructors()[0];
        queueCtor.setAccessible(true);jobCtor.setAccessible(true);
        var add=queueType.getDeclaredMethod("add",jobType,long.class);
        var poll=queueType.getDeclaredMethod("pollJob");
        var steal=queueType.getDeclaredMethod("stealJob",jobInterface);
        var size=queueType.getDeclaredMethod("size");
        for(var method:new Method[]{add,poll,steal,size})method.setAccessible(true);
        Random rng=new Random(7735);
        for(int trial=0;trial<500;trial++){
            Object queue=queueCtor.newInstance();
            var jobs=new ArrayList<Object>();
            var order=new ArrayList<Integer>();
            long[] priorities=new long[64];
            for(int i=0;i<64;i++){
                Object job=jobCtor.newInstance(null,null);
                jobs.add(job);order.add(i);
                priorities[i]=rng.nextInt(8);
                add.invoke(queue,job,priorities[i]);
            }
            order.sort(java.util.Comparator.comparingLong(i->priorities[i]));
            Object head=jobs.get(order.remove(0));
            assertEquals(true,steal.invoke(queue,head));
            Object interior=jobs.get(order.remove(order.size()/2));
            assertEquals(true,steal.invoke(queue,interior));
            assertEquals(false,steal.invoke(queue,head));
            assertEquals(order.size(),size.invoke(queue));
            for(int index:order)assertSame(jobs.get(index),poll.invoke(queue));
            assertEquals(0,size.invoke(queue));
            assertNull(poll.invoke(queue));
        }
    }

    @Test
    void metricsGrowthAndRolloverMatchReferenceWindow() throws Exception {
        var metrics=new org.embeddedt.embeddium.impl.render.chunk.compile.executor.ChunkJobMetricsTracker.MetricsData();
        var storage=metrics.getClass().getDeclaredField("observations");storage.setAccessible(true);
        assertEquals(128,((long[])storage.get(metrics)).length);
        var reference=new java.util.ArrayDeque<Long>();
        Random rng=new Random(680);
        double ema=0;
        for(int i=0;i<23000;i++){
            long value=rng.nextInt(1000000);
            ema=i==0?value:ema+0.05*(value-ema);
            metrics.collect(value);
            reference.addLast(value);
            if(reference.size()>10000)reference.removeFirst();
            if(i<140||i%113==0){
                var expected=reference.stream().mapToLong(Long::longValue).summaryStatistics();
                var stats=metrics.getStats();
                assertEquals(expected.getSum()/expected.getCount(),stats.avg());
                assertEquals(expected.getMin(),stats.min());
                assertEquals(expected.getMax(),stats.max());
                assertEquals(Double.doubleToLongBits(ema),Double.doubleToLongBits(metrics.getAverageNanos(-1)));
            }
        }
        metrics.flipInterval();
        assertEquals(23000,metrics.getObservationsInLastTimeInterval());
        assertEquals(10000,((long[])storage.get(metrics)).length);
    }

    @Test
    void exactTintLookupMatchesLegacyRounding() throws Exception {
        Class<?> holder=Class.forName("org.embeddedt.embeddium.impl.util.ModelQuadUtil$TintProducts");
        Method create=holder.getDeclaredMethod("create");
        create.setAccessible(true);
        byte[] table=(byte[])create.invoke(null);
        assertEquals(65536,table.length);
        for(int a=0;a<256;a++)for(int b=0;b<256;b++){
            int expected=(int)((a/255.0f)*(b/255.0f)*255.0f);
            assertEquals(expected,table[(a<<8)|b]&255);
        }
    }

    @Test
    void nativeWordPairsMatchSeparateStores() {
        Random rng=new Random(7735);
        for(boolean little:new boolean[]{true,false}){
            var order=little?java.nio.ByteOrder.LITTLE_ENDIAN:java.nio.ByteOrder.BIG_ENDIAN;
            var expected=ByteBuffer.allocate(8).order(order);
            var actual=ByteBuffer.allocate(8).order(order);
            for(int i=0;i<100000;i++){
                int a=rng.nextInt(),b=rng.nextInt();
                expected.putInt(0,a).putInt(4,b);
                actual.putLong(0,VanillaLikeChunkVertex.packWords(a,b,little));
                assertArrayEquals(expected.array(),actual.array());
            }
        }
    }

    @Test
    void hybridSegmentEligibilityRetainsContiguousFallback() throws Exception {
        Class<?> buffers = Class.forName("org.embeddedt.embeddium.impl.render.chunk.compile.ChunkBuildBuffers");
        Method policy = buffers.getDeclaredMethod("shouldTakeSegments", int.class, int.class, boolean.class);
        policy.setAccessible(true);
        for (int parts=0; parts<=7; parts++) for (int eligible=0; eligible<=parts+1; eligible++) {
            for (boolean hybrid : new boolean[]{false,true}) {
                boolean expected = parts>1 && eligible>0 && eligible<=parts && (eligible==parts || hybrid);
                assertEquals(expected, policy.invoke(null,eligible,parts,hybrid));
            }
        }
    }

    @Test
    void compactNativeStoresPreserveFullVertexBytes() {
        Random rng = new Random(680);
        for (boolean little : new boolean[]{true,false}) {
            var order = little ? java.nio.ByteOrder.LITTLE_ENDIAN : java.nio.ByteOrder.BIG_ENDIAN;
            var expected = ByteBuffer.allocate(24).order(order);
            var actual = ByteBuffer.allocate(24).order(order);
            for (int i=0; i<100000; i++) {
                int x=rng.nextInt(), y=rng.nextInt(), z=rng.nextInt(), low=rng.nextInt();
                int color=rng.nextInt(), u=rng.nextInt(), v=rng.nextInt(), light=rng.nextInt(), rdh=rng.nextInt();
                expected.putShort(0,(short)x).putShort(2,(short)y).putShort(4,(short)z).putShort(6,(short)low);
                expected.putInt(8,color).putShort(12,(short)u).putShort(14,(short)v).putInt(16,light).putInt(20,rdh);
                int xy=CompactChunkVertex.packShortPair(x,y,little);
                int zl=CompactChunkVertex.packShortPair(z,low,little);
                int uv=CompactChunkVertex.packShortPair(u,v,little);
                actual.putLong(0,CompactChunkVertex.packWords(xy,zl,little));
                actual.putLong(8,CompactChunkVertex.packWords(color,uv,little));
                actual.putLong(16,CompactChunkVertex.packWords(light,rdh,little));
                assertArrayEquals(expected.array(),actual.array());
            }
        }
    }
}
