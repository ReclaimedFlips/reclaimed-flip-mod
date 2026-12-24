#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")/.."
jar=build/libs/reclaimedmarketalerts-$(sed -n 's/^version=//p' gradle.properties).jar
test -f "$jar"
gson=$(find "${GRADLE_USER_HOME:-$HOME/.gradle}/caches/modules-2/files-2.1/com.google.code.gson/gson" -name 'gson-[0-9]*.jar' ! -name '*sources*' ! -name '*javadoc*' | sort -Vr | head -1)
temp=$(mktemp -d)
trap 'rm -rf "$temp"' EXIT
javac -cp "$jar:$gson" -d "$temp" checks/HistoryChecks.java checks/RouteChecks.java checks/OrderChecks.java checks/CoachChecks.java checks/KatChecks.java checks/CollectionChecks.java checks/ProfileChecks.java checks/SkillChecks.java checks/MaddoxChecks.java checks/SellGuideChecks.java checks/PlanChecks.java
java -ea -cp "$jar:$gson:$temp" com.reclaimedmarket.alerts.HistoryChecks "$@"
java -ea -cp "$jar:$gson:$temp" com.reclaimedmarket.alerts.RouteChecks
java -ea -cp "$jar:$gson:$temp" com.reclaimedmarket.alerts.OrderChecks
java -ea -cp "$jar:$gson:$temp" com.reclaimedmarket.alerts.CoachChecks
java -ea -cp "$jar:$gson:$temp" com.reclaimedmarket.alerts.KatChecks
java -ea -cp "$jar:$gson:$temp" com.reclaimedmarket.alerts.CollectionChecks
java -ea -cp "$jar:$gson:$temp" com.reclaimedmarket.alerts.ProfileChecks
java -ea -cp "$jar:$gson:$temp" com.reclaimedmarket.alerts.SkillChecks
java -ea -cp "$jar:$gson:$temp" com.reclaimedmarket.alerts.MaddoxChecks
java -ea -cp "$jar:$gson:$temp" com.reclaimedmarket.alerts.SellGuideChecks
java -ea -cp "$jar:$gson:$temp" com.reclaimedmarket.alerts.PlanChecks
(cd build/libs && sha256sum "$(basename "$jar")" > SHA256SUMS.txt)
