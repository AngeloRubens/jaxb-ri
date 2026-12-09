#!/bin/bash
# Usage: build-jaxws.sh <github-owner/repo> <ref> <variant-name> <variants-dir>
# Builds the jaxws-rt bundle of <ref> of a metro-jax-ws repository (tests skipped: the test suite
# runs in that repository's own CI) and copies the jar to <variants-dir>/<variant-name>/jaxws-rt.jar,
# where it is first on the class path of the JAX-WS benchmark and shadows the Maven jaxws-rt.
set -euo pipefail
REPO=$1; REF=$2; NAME=$3; OUT=$4
WT=$(mktemp -d)/src
git clone -q --filter=blob:none "https://github.com/$REPO.git" "$WT"
git -C "$WT" checkout -q --detach "$REF" 2>/dev/null || git -C "$WT" checkout -q --detach "origin/$REF"
mvn -B -q -f "$WT/jaxws-ri/pom.xml" package -pl bundles/jaxws-rt -am -Psnapshots \
    -DskipTests -Dgpg.skip=true -DskipSBOM -Dmaven.javadoc.skip=true
# bundles/jaxws-rt unpacks the *-sources jars of rt/policy/rt-fi and compiles them. If those jars are not
# built in this reactor, Maven fetches the published snapshot instead and the bundle silently lacks the
# change under test (that is why -Dmaven.source.skip must not be set). Fail unless the compiled sources
# are byte-identical to the ones of the checked-out ref.
DEP="$WT/jaxws-ri/bundles/jaxws-rt/target/generated-sources/dependencies"
for MOD in rt policy rt-fi; do
  SRC="$WT/jaxws-ri/runtime/$MOD/src/main/java"
  [ -d "$SRC" ] || continue
  while IFS= read -r f; do
    cmp -s "$SRC/$f" "$DEP/$f" || { echo "jaxws-rt bundle does not contain the sources of $REF: $MOD/$f differs" >&2; exit 1; }
  done < <(cd "$SRC" && find . -name '*.java' ! -name 'module-info.java' | sort)
done
mapfile -t JARS < <(find "$WT/jaxws-ri/bundles/jaxws-rt/target" -maxdepth 1 -name 'jaxws-rt-*.jar' ! -name '*-sources.jar' ! -name '*-javadoc.jar')
if [ "${#JARS[@]}" -ne 1 ]; then echo "expected exactly one jaxws-rt jar, found: ${JARS[*]:-none}" >&2; exit 1; fi
mkdir -p "$OUT/$NAME"
cp "${JARS[0]}" "$OUT/$NAME/jaxws-rt.jar"
echo "$REPO $REF $(git -C "$WT" rev-parse HEAD)" > "$OUT/$NAME/WSCOMMIT"
cat "$OUT/$NAME/WSCOMMIT"
