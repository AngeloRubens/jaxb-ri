# perf-bench-ws

JMH benchmark of a JAX-WS RI (jaxws-rt 4.0.5) client to server SOAP round trip over loopback HTTP,
client and server in one JVM. It measures the end-to-end effect of different jaxb-ri builds
(jaxb-core + jaxb-runtime built by `perf-bench/build-variant.sh` into `variants/NAME/`).

Fixtures: `rows32`, `rows256` (FieldCatalog, 4 typed elements per row) and `catalog32` (Catalog,
attribute + text). Each call sends the graph, the server echoes it back. The setup verifies that
the JAXB runtime comes from the requested variant directory and that the echoed graph is equal.

## Run

    gh workflow run perf-ws-ab.yml --ref master -f candidate=perf/primitive-leaf-properties

Inputs: `baseline`, `candidate` (each a sha, or a branch/tag of the fork or of eclipse-ee4j), `fixtures`, `rounds`, `forks`, `jdk`. Each round runs baseline
then candidate, each in its own JVM; `report.py` compares them within the same round and
averages the deltas over rounds (results in the job summary and the `out/` artifact).

## Limitations

- Loopback only; client and server share the same JVM and the runner's CPUs (the JVM is told 2; threads are not pinned).
- WRAPPED document/literal SOAP 1.1 only; one benchmark thread; server pool of 2 threads.
- Only the JAXB build varies. HTTP, SOAP handling and XML parsing cost may dominate, so deltas
  may be small (a hypothesis until measured). The JDK HTTP server runs with TCP_NODELAY
  (`sun.net.httpserver.nodelay`); check the absolute ops/s of the first run for a latency floor.
- Run-to-run noise on shared runners is large: compare only percentages inside one run.

## Varying jaxws-rt itself

The variant directory goes first on the classpath, so a `jaxws-rt.jar` placed in
`variants/NAME/` shadows the Maven one (jaxws-rt version is printed in the trial setup).
