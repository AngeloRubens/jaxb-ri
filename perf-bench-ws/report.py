#!/usr/bin/env python3
"""Turns JMH JSON results of ws.WsBenchmark into Markdown tables.

Usage: report.py results-*.json ...
Impl labels look like "<variant>-r<N>" (e.g. baseline-r1, candidate-r1). Each label is compared
with the "baseline" of the SAME round. A throughput delta is marked significant only when the two
99.9% confidence intervals reported by JMH do not overlap. A summary gives the mean over rounds.
"""
import json
import re
import sys
from collections import OrderedDict


def split(label):
    m = re.match(r"^(.*)-r(\d+)$", label)
    return (m.group(1), int(m.group(2))) if m else (label, 0)


def pct(a, b):
    return 100.0 * (a / b - 1) if b else float("nan")


def main(paths, baseline="baseline"):
    data = []
    for p in paths:
        data.extend(json.load(open(p)))
    if not data:
        print("no results")
        return
    groups = OrderedDict()
    for r in data:
        p = r["params"]
        m = r["primaryMetric"]
        alloc = r.get("secondaryMetrics", {}).get("gc.alloc.rate.norm", {})
        groups.setdefault(p["fixture"], OrderedDict())[p["impl"]] = {
            "score": m["score"], "err": m["scoreError"],
            "ci": m.get("scoreConfidence", [m["score"] - m["scoreError"], m["score"] + m["scoreError"]]),
            "alloc": alloc.get("score"),
        }
    first = data[0]
    out = ["JMH %s, JDK %s (%s), forks=%s, warmup=%sx%s, measurement=%sx%s\n" % (
        first.get("jmhVersion"), first.get("jdkVersion"), first.get("vmName"), first.get("forks"),
        first.get("warmupIterations"), first.get("warmupTime"),
        first.get("measurementIterations"), first.get("measurementTime"))]
    summary = OrderedDict()
    for fixture, impls in groups.items():
        out.append("### %s\n" % fixture)
        out.append("| impl | ops/s | error | vs baseline | B/op | B/op vs baseline |")
        out.append("|---|---:|---:|---:|---:|---:|")
        ordered = sorted(impls.items(), key=lambda kv: (split(kv[0])[1], split(kv[0])[0] != baseline, kv[0]))
        for label, v in ordered:
            variant, rnd = split(label)
            base = impls.get("%s-r%d" % (baseline, rnd)) if rnd else impls.get(baseline)
            d = da = ""
            if base and variant != baseline:
                dt = pct(v["score"], base["score"])
                d = "%+.1f%%" % dt
                lo, hi = v["ci"]
                blo, bhi = base["ci"]
                d += " (sig.)" if (lo > bhi or hi < blo) else " (n.s.)"
                dal = None
                if v["alloc"] is not None and base["alloc"]:
                    dal = pct(v["alloc"], base["alloc"])
                    da = "%+.1f%%" % dal
                s = summary.setdefault(fixture, OrderedDict()).setdefault(variant, {"t": [], "a": [], "sig": 0})
                s["t"].append(dt)
                if lo > bhi or hi < blo:
                    s["sig"] += 1
                if dal is not None:
                    s["a"].append(dal)
            alloc = "%.1f" % v["alloc"] if v["alloc"] is not None else "-"
            out.append("| %s | %.0f | %.0f | %s | %s | %s |" % (label, v["score"], v["err"], d, alloc, da))
        out.append("")
    out.append("### Summary (mean over rounds of the per-round delta vs baseline)\n")
    out.append("| fixture | variant | rounds | ops/s delta (mean) | min .. max | rounds sig. | B/op delta |")
    out.append("|---|---|---:|---:|---|---:|---:|")
    for fixture, variants in summary.items():
        for variant, s in variants.items():
            t = "%+.1f%%" % (sum(s["t"]) / len(s["t"]))
            a = "%+.1f%%" % (sum(s["a"]) / len(s["a"])) if s["a"] else "-"
            out.append("| %s | %s | %d | %s | %+.1f%% .. %+.1f%% | %d | %s |" % (
                fixture, variant, len(s["t"]), t, min(s["t"]), max(s["t"]), s["sig"], a))
    print("\n".join(out))


if __name__ == "__main__":
    if len(sys.argv) < 2:
        sys.exit(__doc__)
    main(sys.argv[1:])
