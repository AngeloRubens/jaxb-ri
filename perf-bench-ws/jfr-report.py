#!/usr/bin/env python3
"""Summarises JFR execution samples of ws.WsBenchmark (run with the workflow input profile=true).

Usage: jfr-report.py <jfr-binary> <label>=<file.jfr> ...
Reports, per recording and separately for the client (JMH worker) and the server threads:
the share of samples whose stack contains a category (inclusive, so categories overlap),
the top self frames, and the top inclusive methods of the libraries of interest.
Profiling perturbs throughput: use these shares, not the ops/s of a profiled run.
"""
import re
import subprocess
import sys
from collections import Counter

CATEGORIES = [
    ("JAXB runtime", ("org.glassfish.jaxb.",)),
    ("  of which unmarshal", ("org.glassfish.jaxb.runtime.v2.runtime.unmarshaller.",)),
    ("  of which marshal", ("org.glassfish.jaxb.runtime.v2.runtime.XMLSerializer", "org.glassfish.jaxb.runtime.v2.runtime.MarshallerImpl")),
    ("JAX-WS RI", ("com.sun.xml.ws.",)),
    ("Woodstox / StAX", ("com.ctc.wstx.", "org.codehaus.stax2.")),
    ("SAAJ / streambuffer / FastInfoset", ("com.sun.xml.messaging.saaj.", "com.sun.xml.stream.buffer.", "com.sun.xml.fastinfoset.")),
    ("JDK HTTP server", ("sun.net.httpserver.", "com.sun.net.httpserver.")),
    ("HTTP client (URLConnection)", ("sun.net.www.", "java.net.HttpURLConnection")),
    ("Sockets / NIO", ("sun.nio.ch.", "java.net.Socket", "sun.nio.cs.", "jdk.internal.misc.Blocker")),
]
INTEREST = ("org.glassfish.jaxb.", "com.sun.xml.ws.", "com.ctc.wstx.", "com.sun.xml.messaging.saaj.",
            "com.sun.xml.stream.buffer.", "sun.net.httpserver.", "sun.net.www.")


def samples(jfr, path):
    out = subprocess.run([jfr, "print", "--events", "jdk.ExecutionSample", "--stack-depth", "128", path],
                         capture_output=True, text=True, check=True).stdout
    for block in out.split("jdk.ExecutionSample {")[1:]:
        t = re.search(r'sampledThread = "([^"]*)"', block)
        st = block.split("stackTrace = [", 1)
        if len(st) < 2:
            continue
        frames = []
        for line in st[1].split("]", 1)[0].splitlines():
            line = line.strip()
            if not line or line == "...":
                continue
            m = re.match(r"([\w.$<>/]+)\(", line)
            if m:
                frames.append(m.group(1))
        if frames:
            yield (t.group(1) if t else "?"), frames


def report(jfr, label, path):
    side = {"client": [], "server": []}
    for thread, frames in samples(jfr, path):
        key = "server" if "ws-bench-server" in thread or "HTTP-Dispatcher" in thread else "client"
        side[key].append(frames)
    print("## %s\n" % label)
    for name, rows in side.items():
        n = len(rows)
        print("### %s threads: %d samples\n" % (name, n))
        if not n:
            continue
        leaf = Counter()
        for f in rows:
            for fr in f:  # innermost frame first: the first category found owns the sample
                hit = next((c for c, pre in CATEGORIES if not c.startswith(" ") and fr.startswith(pre)), None)
                if hit:
                    leaf[hit] += 1
                    break
            else:
                leaf["JDK / other"] += 1
        print("| category (innermost, sums to 100%) | share |\n|---|---:|")
        for c, k in leaf.most_common():
            print("| %s | %.1f%% |" % (c, 100.0 * k / n))
        print()
        print("| category (inclusive, overlapping) | share |\n|---|---:|")
        for cat, prefixes in CATEGORIES:
            c = sum(1 for f in rows if any(fr.startswith(prefixes) for fr in f))
            print("| %s | %.1f%% |" % (cat, 100.0 * c / n))
        self_ = Counter(f[0] for f in rows)
        print("\n| top self frames | share |\n|---|---:|")
        for m, c in self_.most_common(20):
            print("| `%s` | %.1f%% |" % (m, 100.0 * c / n))
        incl = Counter()
        for f in rows:
            for m in set(fr for fr in f if fr.startswith(INTEREST)):
                incl[m] += 1
        print("\n| top inclusive methods (libraries of interest) | share |\n|---|---:|")
        for m, c in incl.most_common(25):
            print("| `%s` | %.1f%% |" % (m, 100.0 * c / n))
        print()


if __name__ == "__main__":
    if len(sys.argv) < 3:
        sys.exit(__doc__)
    for arg in sys.argv[2:]:
        label, _, path = arg.partition("=")
        report(sys.argv[1], label, path)
