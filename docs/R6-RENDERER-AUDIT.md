# R6 hardware-oriented renderer audit

Baseline: upstream 550ab505867ecf8ee2f8bb53e7157dd56eea3c68, matching mirror inspected and authoritative CI fetch. R5 corrected run 47841614490 passed. Target remains Minecraft 1.12.2 Cleanroom, custom Java 25, Ryzen 7 7735HS / Radeon 680M RadeonSI, Debian 13. No production dependency, PGO or configuration change.

## Implemented

| Area | Implementation and invariant |
|---|---|
| SIMD | Opt-in 256-bit FloatVector distance kernel for >=128 dynamic translucent quads. Interleaved gathers, ordered multiply/add matching scalar, scalar tail, no FMA or reassociation. Java21 kernel compiled separately as non-.class resource; Java8-compatible bridge loads only on opt-in and falls back on module/linkage failure. Java25 CI tests actual packaged bridge/resource. The custom JRE must include vector module to use explicit module flag. Requested 256-bit species does not prove AVX2 machine-code selection. |
| Zero-copy | Forge 1.12.2 terminal meshing after vanilla conversion can consume single-facing exact-capacity scratch only when opted in. Other paths copy, public repeatable createMesh/group API remains unchanged by default. Both LWJGL services use their respective compatible realloc/free allocator; position zero and exact logical/physical lengths required. Adopted native owner gets its own phantom tracking key and counted bytes; scratch detaches, never frees transferred address. Existing sort state captured first. No new renderer layout or pool accounting semantics. |
| Failure handling | Release completed vertex/index/group results if later construction/visibility encoding throws. |
| GPU synchronization | Optional pressure-only FIFO poll of previously fenced regions, no forced waits or new fence creation, no unfenced byte reclamation; fallback retained if not enough space. Same default flip logic. Actual GL status query cost unknown. |
| Sorting | Merge tails copied by arraycopy once one side is exhausted; original comparator, tie behavior and NaN behavior retained. |
| Light data | Unpack block/sky from each same packed lightmap word in one pass. No lighting math change. |
| Shader | Built-in compact, vanilla-like and quad-relative pulled formats fetch corner input once for both color and light. External formats without macro retain independent accessors. Same texture lookups and arithmetic; driver may already eliminate redundant loads. No claim of lower VGPR count or RDNA2 ISA specialization. |

## Validation

106 exact-context transformations (89 previous + 17 new), two staged runtime source files. Mandatory previous probes retained; mesh builder test double exercises exact transfer, failed fit, detachment, reallocation, owner independence. Real NativeBuffer Java class against fake allocator verifies adoption/accounting/release and pooling. Add two JUnit methods: 10,000 randomized merge-index comparisons against original recursive merge, 16,384 packed lightmap tests; 25 total. Java 25 actual production JAR bridge/kernel tested with missing module, disabled property and active module, 10,000 seeded distance comparisons including nonfinite values. Local equivalent Java21 bridge/kernel smoke check passed, but no local Java25 JDK, actual GPU or full Minecraft environment. CI fetches exact upstream and does full build; kernel resource bytes checked against packaged JAR, no modern kernel exposed as ordinary .class. No test gates bypassed.

Reference: OpenJDK JEP 508 https://openjdk.org/jeps/508 and Java 25 FloatVector API https://docs.oracle.com/en/java/javase/25/docs/api/jdk.incubator.vector/jdk/incubator/vector/FloatVector.html. Vector module is incubating, not a permanent Java runtime dependency.

## Remaining limitations

Exact-fit terminal transfer does not eliminate all mesh copies; multi-facing and non-exact require layout/lifetime redesign. Test doubles do not validate actual native pointer lifetimes or GPU synchronization. No hardware measurements, actual AVX2 disassembly, shader driver ISA/register-pressure measurement or actual game integration established. The vector kernel's AoS gathers may be slower than C2 scalar code; benchmark, don't assume. Physical validation and individual A/B options required. Ambient occlusion/dynamic lighting/occlusion geometry and actual shader precision remain unchanged. No arbitrary aggressive culling, shader quality loss or speculative default worker policy. 
