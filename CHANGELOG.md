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
