# GG2 Celeritas for Minecraft 1.12.2

Independent hardware-targeted patch distribution of [Celeritas](https://git.taumc.org/embeddedt/celeritas). Upstream authors and credits remain intact. This is not an official upstream build.

Target: Minecraft 1.12.2, Cleanroom, Java 25 runtime, Debian 13 GNOME Wayland, AMD Ryzen 7 7735HS (Zen 3+) and Radeon 680M (RDNA 2, RadeonSI OpenGL). Preserve graphics, gameplay and compatibility with Distant Horizons and Celeritas Dynamic Lights. No PGO, no system modifications, no forced graphics settings.

## Automatic updates

GitHub Actions checks the original upstream Git HEAD at minute 23 of every hour (UTC; schedules may be delayed). It also runs on changes to the patch policy on main or manual dispatch. One workflow at a time. The exact upstream SHA plus a SHA-256 of the tracked workflow, scripts and patch manifest identify a build. Unchanged inputs are skipped; a failed combination is not automatically retried every hour. After diagnosing a failure, use Run workflow with retry_failed=true, or commit a corrected patch. Attempt tags record work attempted, not releases.

The patch engine requires exactly one reviewed context per mandatory patch, checks all contexts before writing, and fails closed on drift (including an upstream fix requiring patch retirement). It never publishes an unpatched fallback. A newer upstream change is evaluated independently. Build failures preserve the preceding release. Build job uses a read-only token; release publication occurs in a separate job and verifies hashes again.

Gradle uses upstream JDK 8/21 toolchains and -Pceleritas_target_versions=1.12.2 :common:test :forge122:packageJar. Java 25 is the intended runtime, not a reason to break upstream build toolchains. No third-party Maven publication credentials or mirror binaries required. CI uses standard ubuntu-latest runners.

## Initial optimization batch

- Mesh buffer exact-fit: avoid doubling native scratch capacity when the next primitive fits exactly.
- Fixed scheduling fast path: do not read the clock or update unused frame-time averages if upstream adaptive scheduling is disabled.

These are small source-level candidates, not measured FPS gains. Both contexts were inspected against upstream commit 550ab505867ecf8ee2f8bb53e7157dd56eea3c68 in the GTNewHorizons mirror. CI fetches the actual upstream source, never the mirror. The first full compilation and real-world compatibility tests are pending.

## Installation

Download only GG2-Celeritas-1.12.2.jar from a published release. Remove the original Celeritas JAR before installing (do not use both). Keep the prior working JAR as rollback. The source archive, patch, reports and SHA256SUMS are also provided; these are not mods. Releases are prerelease candidates, not physical-hardware certifications.

## License

Celeritas is LGPL-3.0; modified Celeritas code in this repository and its patch manifest is distributed under the same terms. See original upstream COPYING and COPYING.LESSER and other notices in each corresponding source archive; no upstream credit or notice removal. Source provenance and checksums are attached to each release. The patch layer is not a claim of upstream endorsement.

See ROADMAP.md, AGENTS.md and CHANGELOG.md for the development process.
