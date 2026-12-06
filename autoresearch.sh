#!/usr/bin/env bash
# Autoresearch benchmark: compiles the plugin sources offline, builds a small deterministic
# Java microbenchmark against the compiled classes, and prints METRIC lines.
#
# Workload: a synthetic shop transaction = 20-query SQL batch (stock / player stock / update /
# audit log, deduplicated in a LinkedHashSet and formatted for a prefixed table) plus four
# gradient chat renders. Fixed fixtures, no network, no clock-dependent input.
set -euo pipefail
cd "$(dirname "$0")"

./gradlew --offline --console=plain -q compileJava

BENCH_OUT="build/autoresearch-bench"
rm -rf "$BENCH_OUT"
mkdir -p "$BENCH_OUT"

CLASSPATH="build/classes/java/main:build/resources/main"
for jar in libs/cp/*.jar libs/api/*.jar; do
   CLASSPATH="$CLASSPATH:$jar"
done

javac -nowarn -Xlint:-options -source 8 -target 8 -cp "$CLASSPATH" -d "$BENCH_OUT" bench/ShopBench.java

java -Xms512m -Xmx512m -XX:+UseSerialGC -Djava.awt.headless=true \
   -cp "$BENCH_OUT:$CLASSPATH" ShopBench | tee "$BENCH_OUT/metrics.txt"

grep -Eq '^METRIC ns_per_txn=[0-9]' "$BENCH_OUT/metrics.txt"
