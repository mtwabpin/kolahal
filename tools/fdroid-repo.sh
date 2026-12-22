#!/usr/bin/env bash
# Builds Kolahal's F-Droid repository from the full APKs of the last three releases.
#
#   tools/fdroid-repo.sh <folder>
#
# <folder> must hold keystore.p12, the repo key (tools/make-fdroid-key.sh), and
# FDROID_KEYSTORE_PASSWORD must be its password. When it is done, <folder>/repo is the repository,
# ready to publish. The F-Droid workflow (.github/workflows/fdroid.yml) runs it after each release.
# It needs fdroidserver, jq, apksigner (or APKSIGNER, its path), rsvg-convert, git with the release tags,
# and gh, logged in or with GH_TOKEN. RELEASE_CERT_SHA256 is the release key's fingerprint.
# docs/release/fdroid.org has the rest.
set -euo pipefail

root=$(cd "$(dirname "$0")/.." && pwd)
out=$(cd "${1:?Usage: tools/fdroid-repo.sh <folder>}" && pwd)
app=com.mtwabpin.kolahal
github=mtwabpin/kolahal
keep=3
apksigner=${APKSIGNER:-apksigner}
# keytool prints AB:CD…, apksigner abcd…: compare without colons, in lower case.
expected=$(printf %s "${RELEASE_CERT_SHA256:?Set RELEASE_CERT_SHA256 to the fingerprint of the release key.}" | tr -d ':' | tr 'A-F' 'a-f')
: "${FDROID_KEYSTORE_PASSWORD:?Set FDROID_KEYSTORE_PASSWORD to the password of the repo key.}"
[ -f "$out/keystore.p12" ] || { echo "No $out/keystore.p12: the repo key goes there." >&2; exit 1; }

rm -rf "$out/repo" "$out/metadata" "$out/tmp" "$out/config.yml" "$out/icon.png"
listing=$out/metadata/$app/en-US
mkdir -p "$out/repo/icons" "$listing/changelogs" "$listing/images/phoneScreenshots"

# The settings, and Kolahal's icon as on Google Play (tools/play-graphics.sh makes the same picture
# from the same file), for the repository and for the app: fdroid can't take it from the APK,
# which has only an adaptive icon.
cp "$root/fdroid/config.yml" "$out/config.yml"
chmod 600 "$out/config.yml"
rsvg-convert -w 512 -h 512 "$root/docs/release/graphics/icon.svg" -o "$out/icon.png"
cp "$out/icon.png" "$out/repo/icons/icon.png"
cp "$out/icon.png" "$listing/images/icon.png"

# The listing: the app's details, what the full build adds, then the Play listing's full
# description. The screenshots are the website's: Play's are made by tools/play-graphics.sh,
# outside git.
cp "$root/fdroid/$app.yml" "$out/metadata/$app.yml"
awk '/^Full description:/ { f = 1; next }
     f && /^#\+begin_example/ { p = 1; next }
     p && /^#\+end_example/ { exit }
     p' "$root/docs/release/google-play.org" > "$out/play.txt"
if ! grep -q '^Kolahal is' "$out/play.txt"; then
    echo "No full description found in docs/release/google-play.org." >&2
    exit 1
fi
# fdroid cuts a description at 4000 characters without a word, and Play's fills them. These lines of
# Play's make room for the full build's part: the contact picker is the Play build's way, F-Droid
# shows the links itself, and the other three are details.
play=$(grep -v -e '^• Call and text people by name: pick them once' -e '^The guide: ' -e '^The source code: ' \
    -e '^• Off by default: a word in a notification' \
    -e '^• Each widget has its size' -e '^• Settings that show your home screen' "$out/play.txt")
rm "$out/play.txt"
{ cat "$root/fdroid/full-build.txt"; printf '\n%s\n' "$play"; } > "$listing/full_description.txt"
length=$(jq -Rrs length "$listing/full_description.txt")
if [ "$length" -gt 4000 ]; then
    echo "The F-Droid description has $length characters, and fdroid keeps 4000. Shorten" >&2
    echo "fdroid/full-build.txt, or leave out more of Play's lines in tools/fdroid-repo.sh." >&2
    exit 1
fi
n=1
for shot in hero/pond-dark typing/home selector/slide log/answers widget-options/arrange-pages \
    access/switches shaders/candle tty/home; do
    cp "$root/site/src/assets/shots/$shot.png" "$listing/images/phoneScreenshots/$n.png"
    n=$((n + 1))
done

# The APKs: each release's full build, checked against the release key, dated when its release
# came out (fdroid update --use-date-from-apk takes the file's date), with its Play notes as its
# "What's new".
gh release list --repo "$github" --exclude-drafts --exclude-pre-releases --limit "$keep" \
    --json tagName,publishedAt --jq '.[] | "\(.tagName) \(.publishedAt)"' > "$out/releases.txt"
[ -s "$out/releases.txt" ] || { echo "No releases found on $github." >&2; exit 1; }
newest=
# The list comes in on its own descriptor, so no command in the loop can read it.
while read -r tag published <&3; do
    version=${tag#v}
    apk=$out/repo/kolahal-$version.apk
    gh release download "$tag" --repo "$github" --pattern "kolahal-$version.apk" --dir "$out/repo"
    certs=$("$apksigner" verify --print-certs "$apk")
    digest=$(printf %s "$certs" | sed -n 's/^.*[Ss]igner.* certificate SHA-256 digest: //p' | head -1)
    if [ "$digest" != "$expected" ]; then
        echo "$apk is signed with '$digest', not the release key $expected." >&2
        exit 1
    fi
    touch -d "$published" "$apk"
    code=$(git -C "$root" show "$tag:app/build.gradle.kts" | sed -n 's/^ *versionCode = \([0-9]*\).*/\1/p')
    notes=$root/docs/release/notes/$version-play.txt
    [ -n "$code" ] || { echo "No versionCode in $tag's app/build.gradle.kts." >&2; exit 1; }
    if [ -f "$notes" ]; then cp "$notes" "$listing/changelogs/$code.txt"; fi
    # The list is newest first. fdroid takes "What's new" only for the current version, and puts it
    # in the newer index (index-v2) only for a version with a build entry: one names its tag.
    if [ -z "$newest" ]; then
        newest=$version
        printf 'CurrentVersion: %s\nCurrentVersionCode: %s\nBuilds:\n  - versionName: %s\n    versionCode: %s\n    commit: %s\n' \
            "$version" "$code" "$version" "$code" "$tag" >> "$out/metadata/$app.yml"
    fi
    echo "$tag: versionCode $code, published $published"
done 3< "$out/releases.txt"
rm "$out/releases.txt"

cd "$out"
fdroid update --use-date-from-apk
# fdroid's notes on the run (tool paths, timings): F-Droid apps don't read them, so they aren't published.
rm -rf repo/status

# The index must list each APK that was downloaded.
listed=$(jq -r --arg app "$app" '.packages[$app].versions[].manifest.versionName' repo/index-v2.json | sort -V | tr '\n' ' ')
apks=$(find repo -maxdepth 1 -name 'kolahal-*.apk' | wc -l)
if [ "$(wc -w <<< "$listed")" != "$apks" ]; then
    echo "The index lists $listed but the repository has $apks APKs." >&2
    exit 1
fi
echo "The repository lists $listed"
