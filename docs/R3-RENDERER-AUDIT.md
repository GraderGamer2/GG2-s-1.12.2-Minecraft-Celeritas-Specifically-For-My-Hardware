# R3 consolidated renderer audit

Source: exact commit 550ab505867ecf8ee2f8bb53e7157dd56eea3c68, published by the December 6 upstream autobuilder and validated by R1/R2 CI. Source mirror used for inspection; CI fetches authoritative upstream. Owner target: Minecraft 1.12.2 Cleanroom, Java 25, Debian 13, Zen 3+ Ryzen 7 7735HS, RDNA2 Radeon 680M RadeonSI. No PGO, graphics quality reduction, private config publication, or Distant Horizons changes.

## Implemented

| Subsystem | Change and invariant |
|---|---|
| Compact and quad-relative encoders | Six 16-bit stores become three 32-bit stores per aligned vertex. Native endianness and low-16-bit truncation preserved; unaligned address uses original two short writes. Layout, precision, material/light/color and shader interpretation unchanged. This reduces write operations, not the number of vertex bytes. Actual native backend throughput unmeasured. |
| Quad-relative geometry | All encoded origins are multiples of 2^18; supported shifts <=7. Translation commutes with rounding over valid quantized coordinate range, and rounding is monotonic. Select shift from maximum translated extent instead of repeating three tests. |
| Normal classification | For finite values and six axial unit directions, dot product equals the corresponding signed component for positive comparisons. Keep POS_X, POS_Y, POS_Z, NEG_X, NEG_Y, NEG_Z order and strict greater-than ties; preserve tolerance and nonfinite return. |
| Cull run plans | Precompute the 128 possible seven-bit masks using the original run packing algorithm. No visibility decision changed. |
| Sorted draw batching | Avoid native writes and offset reads for zero-count facings. Existing batch append ignored zero-count commands logically; nonempty commands and ordering unchanged. Upstream AMD Mesa already chooses indirect multidraw, avoiding redundant custom enablement. |
| Metrics, alpha, GL tracking | Primitive iterator avoids boxed long path, private cached cutoff values avoid repeated values() cloning, buffer deletion uses one handle lookup and indexed scan. No light precision or GL binding policy change. |
| Mapped staging | Skip zero-length transfer and empty wrap prefix; for positive pending bytes, equal endpoints represent full ring, not empty. Flush complete tail/head ranges, avoiding zero-length ranges. Existing R2 consolidation, fences, byte accounting, fallback and GL copy order retained. |
| Scheduling | Optional upstream adaptive controller and bounded per-worker queue target (2–64, default 8); optional automatic worker cap 1–10 default 10, explicit configured thread counts unchanged. Default fixed scheduling preserved. System properties documented. |

## Validation

All prior 14 transformations retained; 18 new exact-context transformations, total 32. Add seven JUnit methods to the six existing methods: 200,000 packed-short byte comparisons in both byte orders, 100,000 random quad-relative shift comparisons plus boundaries, 100,000 random normal comparisons plus nonfinite and tie cases, exhaustive 128 cull plans, metrics ring rollover, 7,001 cutoff comparisons and 4,160 modeled flush intervals. The flush helper is invoked using a recording CommandList proxy, not a real driver. The packing test validates bytes of the packing helper, not native memory stores. Existing mesh boundary test, original common tests and verified packaging remain mandatory. Compilation and tests pending at staging; no measured speedup or physical compatibility claim.

## Areas reviewed, not changed

LWJGL2 positioned memory addresses use a base address, while LWJGL3 derives from MemoryUtil.memAddress(buffer); assumptions about buffer positions must be validated before replacing bulk ByteBuffer copies with raw native pointers. Preserve native allocation ownership and leak recovery, and do not reduce actual mesh precision or copy necessary data away. Smooth lighting already uses cached packed data, aligned-face fast paths and auto-vectorization-friendly blending. Sprite ticker already uses per-region cache and immutable publication across threads. Shader/batch program caching, indirect multidraw on Mesa AMD, conservative culling and index buffer sharing already exist. Do not duplicate them. Explicit SIMD/Vector API requires evidence and compatibility with upstream Java 8 downgrade packaging. Further arena fragmentation, GL synchronization, light invalidation, shader math, dynamic lighting, translucency algorithm and occlusion improvements need physical profiles and targeted regression evidence. No forced scheduler or rendering quality change.

## Physical comparison

Use R2 and R3 with identical world, settings, camera route, modpack and Java 25, same power/thermal state. Measure median/95th/99th frame time, mesh throughput, native allocation, GPU upload stalls, and DH contention. Test optional scheduler and cap separately, not all at once, to isolate regressions. Prior working JAR remains available.
