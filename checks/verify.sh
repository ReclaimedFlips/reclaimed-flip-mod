#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")/.."
jar=build/libs/reclaimedmarketalerts-$(sed -n 's/^version=//p' gradle.properties).jar
test -f "$jar"
gson=$(find "${GRADLE_USER_HOME:-$HOME/.gradle}/caches/modules-2/files-2.1/com.google.code.gson/gson" -name 'gson-[0-9]*.jar' ! -name '*sources*' ! -name '*javadoc*' | sort -Vr | head -1)
temp=$(mktemp -d)
trap 'rm -rf "$temp"' EXIT
javac -cp "$jar:$gson" -d "$temp" checks/HistoryChecks.java checks/RouteChecks.java
java -ea -cp "$jar:$gson:$temp" com.reclaimedmarket.alerts.HistoryChecks "$@"
java -ea -cp "$jar:$gson:$temp" com.reclaimedmarket.alerts.RouteChecks
(cd build/libs && sha256sum "$(basename "$jar")" > SHA256SUMS.txt)
