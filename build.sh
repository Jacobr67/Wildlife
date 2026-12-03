#!/bin/sh
# Builds Wildlife 2.0.0 for both game builds: pkg/public/wildlife ("Wildlife (1.11)", game jar be41d0ea...) and
# pkg/beta/wildlife ("Wildlife (1.11d beta)", game jar 4d5b6abb...), plus the shared files in pkg/common/wildlife.
# Required: JDK 17+, Python 3 with numpy and Pillow, ffmpeg with libvorbis; for the animal files also node (tools/node_modules)
# and KTX-Software's 'ktx' (set KTX=/path/to/ktx); they are made once into build-assets/ and reused.
#   GAME_JAR      = a local copy of the regular game jar (never redistribute it)
#   BETA_GAME_JAR = a local copy of the 1.11d beta game jar
#   LOADER_JAR    = EdenModLoader.jar 0.9.5 or newer
# Usage: GAME_JAR=... BETA_GAME_JAR=... LOADER_JAR=... ./build.sh
set -e
cd "$(dirname "$0")"
for v in GAME_JAR BETA_GAME_JAR LOADER_JAR; do eval "f=\$$v"; [ -n "$f" ] && [ -f "$f" ] || { echo "Set $v." >&2; exit 1; }; done
rm -rf pkg build
C=pkg/common/wildlife
mkdir -p "$C/sounds" build/tools build/wav
echo "1/5 animals (CC0 models -> lod*.wm, color*.jpg, normal*.png)"
[ -d build-assets/animals/manta ] || python3 tools/build_assets.py build-assets/glb build-assets/animals
cp -r build-assets/animals "$C/animals"
echo "2/5 sounds"
python3 sound/gen_sounds.py build/wav >/dev/null
for f in build/wav/*.wav; do n=$(basename "$f" .wav); ffmpeg -y -loglevel error -i "$f" -c:a libvorbis -q:a 4 "$C/sounds/$n.ogg"; done
cp wildlife.properties README.md CREDITS-LICENSE.txt "$C/"
LIB=tools/lib
ASM="$LIB/asm-9.7.1.jar:$LIB/asm-commons-9.7.1.jar:$LIB/asm-tree-9.7.1.jar"
javac --release 17 -encoding UTF-8 -cp "$ASM" -d build/tools tools/Unclash.java tools/CheckRefs.java
echo "3/5 compile (regular and beta)"
build_one() { # $1 = public|beta  $2 = game jar  $3 = source dir
  mkdir -p "build/$1/classes" "pkg/$1/wildlife"
  java -cp "build/tools:$ASM" Unclash "$2" "build/$1/game-unclashed.jar" >/dev/null
  javac --release 17 -encoding UTF-8 -Xlint:-options -d "build/$1/classes" -cp "build/$1/game-unclashed.jar:$LOADER_JAR" $(find "$3" -name '*.java')
  java -cp "build/tools:$ASM" Unclash --back "build/$1/classes" >/dev/null
  jar --create --file "pkg/$1/wildlife/wildlife.jar" -C "build/$1/classes" .
  rm -f "build/$1/game-unclashed.jar"
}
build_one public "$GAME_JAR" src
mkdir -p build/src-beta && cp -r src/. build/src-beta/
sed -i 's/net\.osaris\.alchemist\.i\.g\.e(msg)/net.osaris.alchemist.i.h.e(msg)/' build/src-beta/wildlife/GameBridge.java
grep -q 'alchemist.i.h.e(msg)' build/src-beta/wildlife/GameBridge.java || { echo "beta rename failed" >&2; exit 1; }
build_one beta "$BETA_GAME_JAR" build/src-beta
echo "4/5 mod.json"
python3 - <<'P'
import json
base = json.load(open('mod.json'))
for kind, name, h in (('public', 'Wildlife (1.11)', 'be41d0ea44900656b1d3a60fe7a11c987a99dfae6a1a53f04749ef7200669d46'),
                      ('beta', 'Wildlife (1.11d beta)', '4d5b6abbbc2ae7a9a9ae0f150735ffbf01d37e331d906f701e791110d801d976')):
    m = dict(base); m['name'] = name; m['gameBuild'] = [h]
    json.dump(m, open(f'pkg/{kind}/wildlife/mod.json', 'w'), indent=2)
P
echo "5/5 check against the real game jars"
java -cp "build/tools:$ASM" CheckRefs pkg/public/wildlife/wildlife.jar "$GAME_JAR" "$LOADER_JAR" > build/checkrefs-public.log || { cat build/checkrefs-public.log; exit 1; }
java -cp "build/tools:$ASM" CheckRefs pkg/beta/wildlife/wildlife.jar "$BETA_GAME_JAR" "$LOADER_JAR" > build/checkrefs-beta.log || { cat build/checkrefs-beta.log; exit 1; }
tail -1 build/checkrefs-public.log; tail -1 build/checkrefs-beta.log
echo "Built pkg/common/wildlife + pkg/public/wildlife + pkg/beta/wildlife"
