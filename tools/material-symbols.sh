#!/usr/bin/env bash
# Makes the Material Symbols font the DEBUG build draws widget icons with (widgets/MaterialSymbols.kt):
#   app/src/debug/assets/material-symbols/outline.ttf    FILL 0, GRAD 0, opsz 24, wght 400
#   app/src/debug/assets/material-symbols/filled.ttf     FILL 1, GRAD 0, opsz 24, wght 400
#   app/src/debug/assets/material-symbols/codepoints.txt "name hex" per line, Google's own
# Source: Google's Material Symbols Rounded variable font and its codepoints, from
# https://github.com/google/material-design-icons (variablefont/), Apache License 2.0
# (app/src/debug/assets/licenses/material-symbols-NOTICE.txt). The files in git were made on
# 30 Nov 2026 from the repository's master: 4,004 icons, 4,304 names counting aliases.
# Each style is cut from the variable font with fontTools' instancer: the axes are pinned, so the
# app needs no variable-font support and draws the same weight as the built-in icons (wi_*.xml).
# Only the debug source set gets them: the release and Play builds have no font and no names.
# Needs curl and nix (fontTools comes from nixpkgs).
set -euo pipefail

BASE='https://raw.githubusercontent.com/google/material-design-icons/master/variablefont'
# The brackets in the file names, URL-encoded: MaterialSymbolsRounded[FILL,GRAD,opsz,wght]
NAME='MaterialSymbolsRounded%5BFILL%2CGRAD%2Copsz%2Cwght%5D'
OUT="$(cd "$(dirname "$0")/.." && pwd)/app/src/debug/assets/material-symbols"

work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

curl -fsSL -o "$work/variable.ttf" "$BASE/$NAME.ttf"
curl -fsSL -o "$work/codepoints.txt" "$BASE/$NAME.codepoints"

instance() { # fill, file
    nix shell nixpkgs#python3Packages.fonttools -c fonttools varLib.instancer \
        "$work/variable.ttf" FILL="$1" GRAD=0 opsz=24 wght=400 -o "$work/$2"
}
instance 0 outline.ttf
instance 1 filled.ttf

mkdir -p "$OUT"
cp "$work/outline.ttf" "$work/filled.ttf" "$work/codepoints.txt" "$OUT/"
echo "$(wc -l < "$OUT/codepoints.txt") names; $(du -h "$OUT/outline.ttf" | cut -f1) + $(du -h "$OUT/filled.ttf" | cut -f1) in $OUT"
