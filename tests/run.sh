#!/bin/sh
# Checks the logic that needs no phone. Needs a JDK 17 or newer.
set -e
cd "$(dirname "$0")"
BIN=
for d in "$JAVA_HOME" /opt/homebrew/opt/openjdk@17; do [ -x "$d/bin/javac" ] && BIN=$d/bin/ && break; done   # else the one on the PATH
OUT=$(mktemp -d)
S=../app/src/main/java/app/glowhud
"${BIN}javac" -d "$OUT" $S/Geo.java $S/Line.java $S/Turn.java $S/MapsParser.java $S/ArrowReader.java $S/RoadMap.java $S/Levels.java \
  $S/ObdParser.java $S/Polyline.java $S/Fmt.java $S/Links.java $S/Accel.java $S/Version.java $S/Cameras.java app/glowhud/CoreTest.java
"${BIN}java" -Djava.awt.headless=true -cp "$OUT" app.glowhud.CoreTest
