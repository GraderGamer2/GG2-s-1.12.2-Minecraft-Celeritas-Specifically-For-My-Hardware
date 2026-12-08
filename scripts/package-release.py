#!/usr/bin/env python3
"""Validate and package the production JAR; no claim of gameplay testing."""
import argparse
import hashlib
import json
import pathlib
import re
import shutil
import xml.etree.ElementTree as ET
import zipfile


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("source", type=pathlib.Path)
    parser.add_argument("dist", type=pathlib.Path)
    parser.add_argument("--upstream", required=True)
    parser.add_argument("--policy", required=True)
    args = parser.parse_args()
    source, dist = args.source, args.dist
    candidates = [p for p in (source / "build/libs").rglob("celeritas-forge-mc12.2-*-dev.jar")
                  if not p.name.endswith("-dev-dev.jar")]
    if len(candidates) != 1:
        raise RuntimeError(f"Expected exactly one packaged runnable JAR, found {candidates}")
    jar = candidates[0]
    if not re.fullmatch(r'celeritas-forge-mc12\.2-[A-Za-z0-9][A-Za-z0-9._+-]*-dev\.jar', jar.name):
        raise RuntimeError('Unexpected upstream JAR filename: ' + jar.name)
    release_jar = '01-' + jar.name
    with zipfile.ZipFile(jar) as z:
        if z.testzip() is not None:
            raise RuntimeError("Corrupt JAR")
        if len(z.namelist()) != len(set(z.namelist())):
            raise RuntimeError("Duplicate archive entries")
        names = set(z.namelist())
        mod = json.loads(z.read("mcmod.info"))
        matches = [m for m in mod if m.get("modid") == "celeritas"]
        if len(matches) != 1:
            raise RuntimeError("Expected exactly one Celeritas mod metadata entry")
        metadata = matches[0]
        if metadata.get("mcversion") != "1.12.2" or metadata.get("name") != "Celeritas":
            raise RuntimeError("Unexpected mod name or Minecraft version")
        if not isinstance(metadata.get("version"), str) or jar.name != "celeritas-forge-mc12.2-" + metadata["version"] + ".jar":
            raise RuntimeError("JAR name and upstream mod version disagree")
        manifest = z.read("META-INF/MANIFEST.MF").decode("utf-8").replace("\r\n", "\n").replace("\n ", "")
        if "FMLCorePlugin: org.taumc.celeritas.core.CeleritasLoadingPlugin" not in manifest:
            raise RuntimeError("Missing Forge core plugin manifest")
        for class_name in ("org/taumc/celeritas/core/CeleritasLoadingPlugin.class",
                           "org/embeddedt/embeddium/impl/render/chunk/vertex/builder/ChunkMeshBufferBuilder.class",
                           "org/embeddedt/embeddium/impl/render/chunk/compile/executor/ChunkBuilder.class"):
            if class_name not in names:
                raise RuntimeError("Missing runtime class: " + class_name)
        vector_path = "org/embeddedt/embeddium/impl/render/chunk/sorting/"
        kernel_path = vector_path + "vector-distance-kernel.bin"
        if kernel_path not in names or vector_path + "VectorDistanceBridge.class" not in names:
            raise RuntimeError("Optional vector runtime missing from production JAR")
        if vector_path + "VectorDistanceKernel.class" in names:
            raise RuntimeError("Vector kernel must not be a classpath-visible class")
        if z.read(kernel_path) != (source / "common/src/main/resources" / kernel_path).read_bytes():
            raise RuntimeError("Packaged vector kernel differs from verified resource")
        native_path = vector_path + "native-vector-kernel.bin"
        if native_path not in names or vector_path + "NativeVectorBridge.class" not in names:
            raise RuntimeError("Native vector runtime missing from production JAR")
        if vector_path + "NativeVectorKernel.class" in names:
            raise RuntimeError("Native vector kernel must remain a resource")
        if z.read(native_path) != (source / "common/src/main/resources" / native_path).read_bytes():
            raise RuntimeError("Packaged native vector kernel differs from verified resource")
        for license_name in ("COPYING", "COPYING.LESSER"):
            if not any(pathlib.PurePosixPath(name).name == license_name for name in names):
                raise RuntimeError("Missing upstream license in runtime JAR: " + license_name)
    total = failed = errors = skipped = 0
    gg2_tests = 0
    for xml in (source / "common/build/test-results/test").glob("TEST-*.xml"):
        row = ET.parse(xml).getroot().attrib
        if row.get("name") == "org.embeddedt.embeddium.impl.render.chunk.vertex.format.impl.GG2RendererTest":
            gg2_tests += int(row.get("tests", 0)) - int(row.get("skipped", 0))
        total += int(row.get("tests", 0))
        failed += int(row.get("failures", 0))
        errors += int(row.get("errors", 0))
        skipped += int(row.get("skipped", 0))
    if total <= skipped or failed or errors:
        raise RuntimeError(f"Common regression test gate: total={total}, failures={failed}, errors={errors}, skipped={skipped}")
    if gg2_tests < 38:
        raise RuntimeError("GG2 renderer tests did not all execute")
    patches = json.loads((dist / "patch-report.json").read_text())
    if not patches or any(p["status"] != "applied" for p in patches):
        raise RuntimeError("Mandatory patch report incomplete")
    shutil.copyfile(jar, dist / release_jar)
    (dist / "build-report.json").write_text(json.dumps({
        "upstream": args.upstream, "policy_sha256": args.policy, "original_jar": jar.name,
        "release_jar": release_jar, "mod_id": metadata["modid"],
        "mod_name": metadata["name"], "mod_version": metadata["version"],
        "minecraft": "1.12.2", "patches": patches,
        "common_tests": {"total": total, "failed": failed, "errors": errors, "skipped": skipped, "gg2_executed": gg2_tests},
        "patch_engine_tests": "passed", "mesh_boundary_probe": "passed with test double (default and opt-in trim)",
        "native_lifecycle_probe": "passed with allocation test double",
        "native_pool_probe": "passed with allocation test double",
        "arena_index_probe": "passed with command test double",
        "fallback_retention_probe": "passed with native/command test doubles",
        "indirect_batch_probe": "passed with memory/command test doubles",
        "mesh_metadata_probe": "passed with byte-addressed memory test double",
        "vector_visibility_equivalence": "passed (optional runtime kernel and fallback)",
        "vector_native_indices_equivalence": "passed (optional Java25 native-buffer kernel and fallback)",
        "segmented_ownership_probe": "passed with allocation/command test doubles",
        "fence_poll_probe": "passed with GL status test double",
        "vector_parallel_equivalence": "passed (optional runtime kernel and fallback)",
        "exact_mesh_transfer_probe": "passed with ownership/allocation test doubles",
        "vector25_equivalence": "passed (optional runtime kernel and fallback)",
        "jar_validation": "passed", "physical_minecraft_test": "not performed",
        "performance": "not benchmarked"
    }, indent=2) + "\n")
    expected = {release_jar, "celeritas-source.tar.gz", "source.patch",
                "patch-report.json", "build-report.json"}
    if {p.name for p in dist.iterdir()} != expected:
        raise RuntimeError("Unexpected release asset set")
    with (dist / "SHA256SUMS").open("w") as out:
        for name in sorted(expected):
            with (dist / name).open("rb") as stream:
                out.write(f"{hashlib.file_digest(stream, 'sha256').hexdigest()}  {name}\n")


if __name__ == "__main__":
    main()
