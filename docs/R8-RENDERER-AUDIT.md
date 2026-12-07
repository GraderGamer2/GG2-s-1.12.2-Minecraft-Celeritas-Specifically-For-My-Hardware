# R8 core renderer audit

Baseline pinned upstream 550ab505867ecf8ee2f8bb53e7157dd56eea3c68; R7 CI passed run 47858690624. R8 adds 15 exact-context transformations to 129 (144 total), 27 dedicated JUnit tests, all earlier release gates plus fallback retention probe. Target Cleanroom 1.12.2 / Java25 / Ryzen 7 7735HS / Radeon 680M / Debian13. No PGO or new dependencies.

## Changes
- Multi-facing mesh reuse: only terminal Forge finalizer when transferExactMesh and mergeIntoScratch are true. Preserve first facing bytes, append following nonempty facings in original order only when total fits physical capacity, slack <= configured bound and utilization >=50%. Expose logical size only. No ownership transfer on failed append or incomplete write. Existing separate scratch buffers still owned by worker and normal cleanup; other facings are copied, not universal zero-copy. Preserve repeatable-copy public method.
- Arena relocation: plan copy ranges with original offsets, preallocate free head, submit GPU copies before relinking live segment metadata. On allocation or copy submission RuntimeException/Error, delete new destination, preserve original arena, offsets and free index; cleanup failure suppressed on original exception. Does not guarantee recovery from context loss, silent GL errors or exceptions deleting old source. Extra relink pass trades small CPU work for failure correctness, not a proven throughput gain.
- Fallback retention: optional release of oversized native CPU staging scratch after 120 idle flip calls, only with no pending commands or scratch bytes. Active uploads reset idle counter. Mapped path forwards flip; mapped storage and fence behavior unchanged. Default disabled.
- Translucency: defer secondary maximum projection until first comparison succeeds; identical IEEE comparison and tolerance semantics.
- Rebuild candidates: k=1 scan avoids heap operations, same signed long minimum, no modification of unread tail.

## Validation
Every new exact context verified against pinned source plus prior patches. Extend mesh test double for append not called on ineligible transfer, incomplete and throwing append, correct prefix/suffix and detached lifetime; extend real arena/segment test double with injected allocate/copy exceptions and original metadata/bytes/index validation, both modes. Dedicated 27th JUnit test checks 1024 sizes of single-candidate selection and preserved tail; prior 200,000 visibility comparisons retained. Compile actual fallback staging class against native/command doubles: pending uploads prevent trim, verify bytes, 119/120 flip boundary, lazy reallocation and cleanup, default and opt-in modes. All are CI gates, not yet executed at staging. Actual GPU/native behavior and performance unverified.

## Deferred
Dynamic Lights add-on optimization explicitly deferred per owner; DH also separate and deferred. Broad SIMD for geometry/lighting, GPU ISA specialization, full scatter/gather zero-copy, automatic tuning and further fence changes need physical evidence. Keep existing default config, original identity and previous release. 
