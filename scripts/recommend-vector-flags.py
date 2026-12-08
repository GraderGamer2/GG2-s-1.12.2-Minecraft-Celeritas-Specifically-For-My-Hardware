#!/usr/bin/env python3
"""Conservative offline SIMD selection from actual packaged kernel benchmarks.
No settings are modified. These are candidate flags, not whole-game tuning.
"""
import argparse
import math
import pathlib
import re
import statistics
import subprocess

def analyze(lines):
    mode = None
    samples = {m: {k: [] for k in ("distance", "parallel", "snapshot")} for m in ("gather", "contiguous")}
    for line in lines.splitlines():
        if line == "Vector gather mode":
            mode = "gather"
        elif line == "Vector contiguous-load/shuffle mode":
            mode = "contiguous"
        elif mode:
            match = re.fullmatch(r"(quads=(\d+)|parallel quads=(\d+)|snapshot cells=(\d+)) scalar=([0-9.]+) ns/(?:quad|cell) vector=([0-9.]+) ns/(?:quad|cell) ratio=([0-9.]+)x", line)
            if match:
                kind = "distance" if match[2] else ("parallel" if match[3] else "snapshot")
                n = int(match[2] or match[3] or match[4])
                if kind == "distance" and n < 128:
                    continue
                scalar, vector = float(match[5]), float(match[6])
                if scalar <= 0 or vector <= 0 or not math.isfinite(scalar/vector):
                    raise ValueError("invalid benchmark ratio")
                samples[mode][kind].append((n, scalar/vector))
    expected = {"distance": {128, 512, 2048, 8192}, "parallel": {128, 512, 2048, 8192}, "snapshot": {1024, 16384, 262144, 1048576}}
    for mode in samples:
        for kind, sizes in expected.items():
            rows = samples[mode][kind]
            if len(rows) != len(sizes) or {n for n, _ in rows} != sizes:
                raise ValueError("missing or duplicate measurements: "+mode+"/"+kind)
    def qualifies(rows):
        ratios=[ratio for _,ratio in rows]
        return min(ratios)>=1.05 and statistics.median(ratios)>=1.15
    options=[]
    distance=[m for m in samples if qualifies(samples[m]["distance"])]
    if distance:
        choice=max(distance,key=lambda m:statistics.median(r for _,r in samples[m]["distance"]))
        options.append("-Dgg2.celeritas.vectorDistances=true")
        if choice=="contiguous":
            options.append("-Dgg2.celeritas.vectorContiguousLoads=true")
    for kind, flag in [("parallel","vectorParallelKeys"),("snapshot","vectorVisibilityFrames")]:
        if all(qualifies(samples[m][kind]) for m in samples):
            options.append("-Dgg2.celeritas."+flag+"=true")
    return options

def self_test():
    def report(slow=False):
        lines=[]
        for mode in ("Vector gather mode", "Vector contiguous-load/shuffle mode"):
            lines.append(mode)
            for prefix,sizes,unit in [("quads=", [32,128,512,2048,8192],"quad"),("parallel quads=", [128,512,2048,8192],"quad"),("snapshot cells=", [1024,16384,262144,1048576],"cell")]:
                for n in sizes:
                    scalar=1.0 if slow else 2.0
                    vector=1.0 if slow or mode=="Vector gather mode" else 0.8
                    lines.append(f"{prefix}{n} scalar={scalar:.3f} ns/{unit} vector={vector:.3f} ns/{unit} ratio={scalar/vector:.3f}x")
        return "\n".join(lines)
    assert analyze(report())==["-Dgg2.celeritas.vectorDistances=true","-Dgg2.celeritas.vectorContiguousLoads=true","-Dgg2.celeritas.vectorParallelKeys=true","-Dgg2.celeritas.vectorVisibilityFrames=true"]
    assert analyze(report(True))==[]
    try:
        analyze(report().rsplit("\n",1)[0])
        raise AssertionError("accepted missing sample")
    except ValueError:
        pass
    print("SIMD recommendation policy tests passed")

def main():
    parser=argparse.ArgumentParser()
    parser.add_argument("jar",nargs="?",type=pathlib.Path)
    parser.add_argument("--report",type=pathlib.Path,help="Read output captured from benchmark-vector.sh")
    parser.add_argument("--self-test",action="store_true")
    args=parser.parse_args()
    if args.self_test:
        self_test()
        return
    if bool(args.jar)==bool(args.report):
        parser.error("Supply exactly one JAR or --report")
    if args.report:
        result=args.report.read_text(encoding="utf-8")
    else:
        root=pathlib.Path(__file__).resolve().parent
        result=subprocess.run(["bash",str(root/"benchmark-vector.sh"),"--jar",str(args.jar.resolve(strict=True))],
            check=True,text=True,stdout=subprocess.PIPE).stdout
        print(result,end="")
    options=analyze(result)
    print("\nConservative candidate flags (kernel-only, not whole-game tuning):")
    if options:
        print("--add-modules=jdk.incubator.vector")
        print("\n".join(options))
    else:
        print("Keep scalar defaults; no candidate met the thresholds.")
    print("Verify the installed game JRE has the vector module and compare actual gameplay before adopting.")
    print("Native indices, worker counts, staging, fences, tint and mesh ownership require separate real-workload tests.")

if __name__=="__main__":
    main()
