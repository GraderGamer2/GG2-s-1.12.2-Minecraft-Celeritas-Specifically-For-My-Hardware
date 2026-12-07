#!/usr/bin/env python3
"""Apply every reviewed source transformation or fail without partial writes."""
import argparse
import json
import pathlib
import subprocess

ROOT = pathlib.Path(__file__).resolve().parents[1]


def apply(root, manifest):
    spec = json.loads(manifest.read_text())
    if spec["schema"] != 1 or not spec["patches"]:
        raise ValueError("Missing or unsupported mandatory patch series")
    pending = {}
    report = []
    seen = set()
    for patch in spec["patches"]:
        name = patch["id"]
        if name in seen:
            raise ValueError("Duplicate patch ID: " + name)
        seen.add(name)
        relative = pathlib.PurePosixPath(patch["path"])
        if relative.is_absolute() or ".." in relative.parts:
            raise ValueError("Invalid patch path: " + str(relative))
        path = root.joinpath(*relative.parts)
        if not path.is_file() or not path.resolve().is_relative_to(root):
            raise ValueError("Missing/unsafe patch target: " + str(relative))
        original = pending.get(path, path.read_text(encoding="utf-8"))
        before, after = patch["before"], patch["after"]
        if not before or before == after or original.count(before) != 1 or after in original:
            raise RuntimeError(f"{name}: upstream context changed; review and rebase the mandatory patch")
        pending[path] = original.replace(before, after, 1)
        report.append({"id": name, "path": str(relative), "status": "applied"})
    for path, content in pending.items():
        path.write_text(content, encoding="utf-8")
    return report


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("source", type=pathlib.Path)
    parser.add_argument("--report", type=pathlib.Path, required=True)
    args = parser.parse_args()
    root = args.source.resolve(strict=True)
    if subprocess.check_output(["git", "-C", str(root), "status", "--porcelain"], text=True).strip():
        raise RuntimeError("Source checkout must be clean")
    report = apply(root, ROOT / "patches/series.json")
    subprocess.run(["git", "-C", str(root), "diff", "--check"], check=True)
    args.report.write_text(json.dumps(report, indent=2) + "\n")


if __name__ == "__main__":
    main()
