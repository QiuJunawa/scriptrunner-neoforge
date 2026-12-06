#!/usr/bin/env bash
# Build the NeoForge 1.21.1 mod without ModDevGradle, mirroring the other
# workspaces' manual javac + jar flow. Requires a JDK 21 on JAVA_HOME (or the
# bundled portable JDK under ~/.local/share/tools).
set -euo pipefail
cd "$(dirname "$0")"

: "${JAVA_HOME:?set JAVA_HOME to a JDK 21}"
JAVAC="$JAVA_HOME/bin/javac"
JAR="$JAVA_HOME/bin/jar"

# Workspace that holds the official-mapped MC 1.21.1 compile classpath and the
# NeoForge production jars.
OLD=/home/user/Doubao/chats/38455574273978370/neoforge-port/litematica-printer-neoforge
MC_CP="$(cat "$OLD/mc_cp.txt")"
NEO_CP="$OLD/libs/neoforge-universal.jar:$OLD/libs/loader-4.0.41.jar:$OLD/libs/bus-8.0.5.jar:$OLD/libs/annotations.jar"
LUAJ="libs/luaj-jse-3.0.1.jar"

MOD_VERSION="2.0.0"
OUT="build/libs/scriptrunner-1.21.1-${MOD_VERSION}-neoforge.jar"

CP="$MC_CP:$NEO_CP:$LUAJ"

rm -rf build/classes build/resources build/libs
mkdir -p build/classes build/resources/META-INF build/libs

find src/main/java -name '*.java' | sort > build/sources.txt
"$JAVAC" -proc:none -encoding UTF-8 -source 21 -target 21 \
  -d build/classes -cp "$CP" @build/sources.txt

# Bundle LuaJ classes straight into the mod jar (Jar-in-Jar metadata is not
# used, LuaJ 3.0.1 ships no module name).
( cd build/classes && "$JAR" -xf "../../$LUAJ" )
rm -rf build/classes/META-INF/*.SF build/classes/META-INF/*.DSA build/classes/META-INF/*.RSA build/classes/META-INF/MANIFEST.MF

# Resources + expanded mod metadata.
cp -r src/main/resources/* build/resources/
mkdir -p build/resources/META-INF
sed -e 's/${loader_version_range}/[4,)/' \
    -e 's/${mod_license}/MIT/' \
    -e 's/${mod_id}/scriptrunner/' \
    -e 's/${mod_version}/'"$MOD_VERSION"'/' \
    -e 's/${mod_name}/Script Runner/' \
    -e 's/${mod_authors}/QiuJunawa/' \
    -e 's|${mod_description}|Client-side Lua scripting: run .lua scripts that drive commands, look at blocks/entities, click slots and buttons, switch hotbar slots, hold keys and wait.|' \
    -e 's/${neo_version_range}/[21.1,)/' \
    -e 's/${minecraft_version_range}/[1.21,1.21.2)/' \
    src/main/templates/META-INF/neoforge.mods.toml > build/resources/META-INF/neoforge.mods.toml

ROOT="$PWD"
rm -f "$OUT"
( cd build/classes && "$JAR" --create --file "$ROOT/$OUT" . )
"$JAR" --update --file "$OUT" -C build/resources .

echo "built $OUT"
