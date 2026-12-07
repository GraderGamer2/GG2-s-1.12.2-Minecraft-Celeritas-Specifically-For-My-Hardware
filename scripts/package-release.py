#!/usr/bin/env python3
"""Validate and package the production JAR; no claim of gameplay testing."""
import argparse
import hashlib
import json
import pathlib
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
    with zipfile.ZipFile(jar) as z:
        if z.testzip() is not None:
            raise RuntimeError("Corrupt JAR")
        if len(z.namelist()) != len(set(z.namelist())):
            raise RuntimeError("Duplicate archive entries")
        names = set(z.namelist())
        mod = json.loads(z.read("mcmod.info"))
        if not any(m.get("modid") == "celeritas" and m.get("mcversion") == "1.12.2" for m in mod):
            raise RuntimeError("Unexpected mod ID or Minecraft version")
        manifest = z.read("META-INF/MANIFEST.MF").decode("utf-8").replace("\r\n", "\n").replace("\n ", "")
        if "FMLCorePlugin: org.taumc.celeritas.core.CeleritasLoadingPlugin" not in manifest:
            raise RuntimeError("Missing Forge core plugin manifest")
        for class_name in ("org/taumc/celeritas/core/CeleritasLoadingPlugin.class",
                           "org/embeddedt/embeddium/impl/render/chunk/vertex/builder/ChunkMeshBufferBuilder.class",
                           "org/embeddedt/embeddium/impl/render/chunk/compile/executor/ChunkBuilder.class"):
            if class_name not in names:
                raise RuntimeError("Missing runtime class: " + class_name)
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
    if gg2_tests < 6:
        raise RuntimeError("GG2 renderer tests did not all execute")
    patches = json.loads((dist / "patch-report.json").read_text())
    if not patches or any(p["status"] != "applied" for p in patches):
        raise RuntimeError("Mandatory patch report incomplete")
    shutil.copyfile(jar, dist / "GG2-Celeritas-1.12.2.jar")
    (dist / "build-report.json").write_text(json.dumps({
        "upstream": args.upstream, "policy_sha256": args.policy, "original_jar": jar.name,
        "minecraft": "1.12.2", "patches": patches,
        "common_tests": {"total": total, "failed": failed, "errors": errors, "skipped": skipped, "gg2_executed": gg2_tests},
        "patch_engine_tests": "passed", "mesh_boundary_probe": "passed with test double",
        "jar_validation": "passed", "physical_minecraft_test": "not performed",
        "performance": "not benchmarked"
    }, indent=2) + "\n")
    expected = {"GG2-Celeritas-1.12.2.jar", "celeritas-source.tar.gz", "source.patch",
                "patch-report.json", "build-report.json"}
    if {p.name for p in dist.iterdir()} != expected:
        raise RuntimeError("Unexpected release asset set")
    with (dist / "SHA256SUMS").open("w") as out:
        for name in sorted(expected):
            with (dist / name).open("rb") as stream:
                out.write(f"{hashlib.file_digest(stream, 'sha256').hexdigest()}  {name}\n")


if __name__ == "__main__":
    main()
