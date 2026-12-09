#!/usr/bin/env bash
# Sets up everything the real PoB bridge needs, inside .pob/ in the repo:
#   .pob/PathOfBuilding-PoE2   PathOfBuilding-PoE2 at a pinned commit
#   .pob/bin/luajit            LuaJIT at the commit PoB2's own runtime uses (PoB2 code needs its "+=" support)
#   .pob/lib/lua-utf8.so       the lua-utf8 native module PoB2 requires
#
# Needs: git, make, a C compiler (gcc or clang). Linux, macOS or WSL.
# Update a pin on purpose, then check the numbers against the PoB2 GUI again (README, phase 1 gate).
set -euo pipefail

POB_REPO=https://github.com/PathOfBuildingCommunity/PathOfBuilding-PoE2.git
POB_COMMIT=${POB_COMMIT:-0ed218c5477844352ee8b1465ae895a64245a6e1}   # PoB2 v0.24.0
LUAJIT_REPO=https://github.com/LuaJIT/LuaJIT.git
LUAJIT_COMMIT=2460b3ff93a1c955de3d62cfc825de7d68dc272e                  # same as PoB2's SimpleGraphic runtime
LUAUTF8_REPO=https://github.com/starwing/luautf8.git
LUAUTF8_COMMIT=1bb70d45208d4033dcc75efee968be70534dd3ab

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
POB_DIR="$ROOT/.pob"
mkdir -p "$POB_DIR/bin" "$POB_DIR/lib" "$POB_DIR/build"

fetch() { # repo commit dir
  local repo=$1 commit=$2 dir=$3
  if [ -d "$dir/.git" ] && [ "$(git -C "$dir" rev-parse HEAD)" = "$commit" ]; then
    echo "  $dir already at ${commit:0:10}"
    return
  fi
  rm -rf "$dir"
  git init -q "$dir"
  git -C "$dir" remote add origin "$repo"
  git -C "$dir" fetch -q --depth 1 origin "$commit"
  git -C "$dir" -c advice.detachedHead=false checkout -q FETCH_HEAD
}

echo "==> PathOfBuilding-PoE2 ${POB_COMMIT:0:10}"
fetch "$POB_REPO" "$POB_COMMIT" "$POB_DIR/PathOfBuilding-PoE2"

echo "==> LuaJIT ${LUAJIT_COMMIT:0:10}"
fetch "$LUAJIT_REPO" "$LUAJIT_COMMIT" "$POB_DIR/build/LuaJIT"
make -s -C "$POB_DIR/build/LuaJIT" -j"$(getconf _NPROCESSORS_ONLN 2>/dev/null || echo 2)" \
  MACOSX_DEPLOYMENT_TARGET="${MACOSX_DEPLOYMENT_TARGET:-11.0}" >/dev/null
cp "$POB_DIR/build/LuaJIT/src/luajit" "$POB_DIR/bin/luajit"

echo "==> lua-utf8 ${LUAUTF8_COMMIT:0:10}"
fetch "$LUAUTF8_REPO" "$LUAUTF8_COMMIT" "$POB_DIR/build/luautf8"
SHARED_FLAGS="-shared -fPIC"
if [ "$(uname)" = "Darwin" ]; then SHARED_FLAGS="-bundle -undefined dynamic_lookup"; fi
${CC:-cc} -O2 $SHARED_FLAGS -I"$POB_DIR/build/LuaJIT/src" \
  "$POB_DIR/build/luautf8/lutf8lib.c" -o "$POB_DIR/lib/lua-utf8.so"

echo "==> Checking that PoB2 starts headless"
ANSWER=$(
  cd "$POB_DIR/PathOfBuilding-PoE2/src"
  printf '{"id":1,"cmd":"ping"}\n{"id":2,"cmd":"quit"}\n' | \
    LUA_PATH="../runtime/lua/?.lua;../runtime/lua/?/init.lua;;" LUA_CPATH="$POB_DIR/lib/?.so;;" \
    "$POB_DIR/bin/luajit" "$ROOT/pob-bridge/bridge.lua" 2>/dev/null || true
)
if ! grep -q '"ready":true' <<<"$ANSWER"; then
  echo "PoB2 did not start. Run this to see why:" >&2
  echo "  cd .pob/PathOfBuilding-PoE2/src && LUA_PATH='../runtime/lua/?.lua;;' LUA_CPATH='$POB_DIR/lib/?.so;;' $POB_DIR/bin/luajit $ROOT/pob-bridge/bridge.lua" >&2
  exit 1
fi
echo "  $(head -1 <<<"$ANSWER")"
echo "Done. Start the app with: mvn spring-boot:run"
