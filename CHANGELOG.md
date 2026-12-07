# Changelog

## Initial candidate (not yet compiled)

- Added hourly direct-upstream source tracking and exact SHA/policy deduplication.
- Added fail-closed, mandatory automatic patching and read-only build / separate release publication.
- Build only Minecraft 1.12.2 using upstream Gradle, Java 8 and Java 21; Java 25 remains the target runtime.
- Avoid unnecessary native chunk mesh buffer reallocation when a primitive fits exactly (including exact boundary).
- Move fixed-scheduler return before unused clock/EMA calculations when adaptive scheduling is off.
- Added patch context tests, actual mesh builder boundary test with LWJGL test double, upstream common unit tests, runnable JAR identity and license checks.
- Attach full corresponding source, source diff, patch/build reports and SHA-256 checksums. Preserve all previous releases and upstream notices.
- No GPU benchmark or physical Minecraft validation performed. No claim of measured FPS improvement.

## R2 candidate

- Retain the two initial patches; optimize sorted scratch builder creation and mesh merging, empty translucency analysis, uniform-color correction and material hash computation.
- Reuse rebuild candidate array prefix as bounded heap, including zero-limit case; preserve exact selection order.
- Use contiguous ArrayList upload queues with stable removal, sum remaining sizes without streams and reject integer overflow.
- Compact mapped staging command runs in place, preserving destination identity, adjacency checks, command order, flush ranges, byte accounting, fences and queue clearing on GL exception.
- Add six dedicated renderer tests (randomized heap/full-sort and copy-range equivalence, uniform/random correction, empty/partial recorder, sorted builder routing, material hash), retain all earlier tests. Test source included in corresponding source and policy hash. Publication rejects missing or skipped custom tests.
- Inspect owner-supplied mod metadata/config; no settings or third-party binary changes. Initial workflow and release verified; R2 compilation and physical testing pending at staging.

## Drop-in packaging

R2 build and publication succeeded (run 47830571003). Preserve the upstream autobuild asset naming pattern and validate mod name/version against the filename. No change to renderer patches or JAR internals. Prior releases remain available. Physical compatibility still requires gameplay testing.
