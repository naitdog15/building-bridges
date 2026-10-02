#!/bin/bash
# Usage (bash, repo root): src/test/parity/run_parity.sh
# Compiles the REAL core sources + harness with JDK17 + Gson (outside gradle), runs Java twice, runs Python refs, diffs.
set -e
REPO="$(cd "$(dirname "$0")/../../.." && pwd)"
REF="/c/Users/Kuromi/Documents/minecraft/temog-port-/_reference/building-bridges/docs/cac"
PAR="$REF/parity"; JDK="/c/Program Files/Eclipse Adoptium/jdk-17.0.18.8-hotspot"
GSON="$(ls ~/.gradle/caches/forge_gradle/maven_downloader/com/google/code/gson/gson/2.10.1/gson-2.10.1.jar)"
T="$REPO/src/main/java/com/temog/notminelegacy/buildingbridges/client/texture"
mkdir -p "$PAR/classes" "$PAR/java" "$PAR/java2" "$PAR/py"
"$JDK/bin/javac" -d "$PAR/classes" -cp "$GSON" "$T/PaletteTransfer.java" "$T/DragonflyPaletteTransfer.java" "$REPO/src/test/parity/ParityHarness.java"
MODS="C:/Users/Kuromi/Documents/minecraft/temog-port-/_dev-env/mods"
PAL="$REPO/src/main/resources/assets/buildingbridges/critters/dragonfly_palette.json"
for d in java java2; do "$JDK/bin/java" -cp "$(cygpath -m "$PAR/classes");$(cygpath -m "$GSON")" ParityHarness "$MODS" "$PAL" "$PAR/$d"; done
python "$REPO/src/test/parity/parity_ref_and_diff.py"
