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
    -DskipTests -Dgpg.skip=true -DskipSBOM -Dmaven.javadoc.skip=true -Dmaven.source.skip=true
mapfile -t JARS < <(find "$WT/jaxws-ri/bundles/jaxws-rt/target" -maxdepth 1 -name 'jaxws-rt-*.jar' ! -name '*-sources.jar' ! -name '*-javadoc.jar')
if [ "${#JARS[@]}" -ne 1 ]; then echo "expected exactly one jaxws-rt jar, found: ${JARS[*]:-none}" >&2; exit 1; fi
mkdir -p "$OUT/$NAME"
cp "${JARS[0]}" "$OUT/$NAME/jaxws-rt.jar"
echo "$REPO $REF $(git -C "$WT" rev-parse HEAD)" > "$OUT/$NAME/WSCOMMIT"
cat "$OUT/$NAME/WSCOMMIT"
