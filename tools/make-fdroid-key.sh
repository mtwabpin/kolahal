#!/usr/bin/env bash
# The key of Kolahal's F-Droid repository, https://mtwabpin.github.io/kolahal-fdroid/repo
#
#   tools/make-fdroid-key.sh            makes the repo key, once, in ~/.config/keys: the keystore
#                                       kolahal-fdroid-repo.p12 and its password in
#                                       kolahal-fdroid-repo.password; prints the fingerprint
#   tools/make-fdroid-key.sh --secrets  sets up GitHub for the F-Droid workflow (needs `gh`, logged
#                                       in): the key as secrets of the release environment, which
#                                       only a run on a v* tag can use; a new deploy key that lets the
#                                       workflow push to mtwabpin/kolahal-fdroid, as a secret there
#                                       too; and GitHub Pages there, serving its gh-pages branch
#
# The repo key signs the repository's index, not the APKs: they keep the release key. An F-Droid
# app remembers the key's fingerprint when the repository is added, so a new key means everyone
# removes the repository and adds it again (their installed Kolahal keeps updating as before).
# Back up both files with the release key. docs/release/fdroid.org has the rest.
set -euo pipefail

dir=$HOME/.config/keys
store=$dir/kolahal-fdroid-repo.p12
passfile=$dir/kolahal-fdroid-repo.password
app=mtwabpin/kolahal
pages=mtwabpin/kolahal-fdroid

if [ "${1:-}" = "--secrets" ]; then
    [ -f "$store" ] && [ -f "$passfile" ] || { echo "No repo key: run tools/make-fdroid-key.sh first." >&2; exit 1; }
    command -v gh >/dev/null || { echo "This needs gh, the GitHub command line, logged in." >&2; exit 1; }
    # The release environment, beside the signing keys: only a run on a v* tag, which only the
    # owner can make, may read them.
    base64 -w0 "$store" | gh secret set FDROID_KEYSTORE_BASE64 --env release --repo "$app"
    gh secret set FDROID_KEYSTORE_PASSWORD --env release --repo "$app" < "$passfile"
    # A new deploy key each time, replacing the old one: its private half lives only in the secret.
    tmp=$(mktemp -d)
    trap 'rm -rf "$tmp"' EXIT
    ssh-keygen -q -t ed25519 -N '' -C 'F-Droid workflow' -f "$tmp/deploy"
    for id in $(gh repo deploy-key list --repo "$pages" --json id,title --jq '.[] | select(.title == "F-Droid workflow") | .id'); do
        gh repo deploy-key delete "$id" --repo "$pages"
    done
    gh repo deploy-key add "$tmp/deploy.pub" --repo "$pages" --allow-write --title 'F-Droid workflow' >/dev/null
    gh secret set FDROID_DEPLOY_KEY --env release --repo "$app" < "$tmp/deploy"
    if ! gh api "repos/$pages/pages" >/dev/null 2>&1; then
        gh api -X POST "repos/$pages/pages" -f 'source[branch]=gh-pages' -f 'source[path]=/' >/dev/null
    fi
    echo "Stored three secrets in the release environment, added the deploy key to $pages and"
    echo "turned on its GitHub Pages. The next Release run updates the F-Droid repository."
    exit 0
fi

# keytool comes with every JDK: JAVA_HOME's, the one on the PATH, or the one inside Android Studio.
keytool=
for k in ${JAVA_HOME:+"$JAVA_HOME/bin/keytool"} "$(command -v keytool || true)" \
    "$HOME/.apps/Android/Studio/jbr/bin/keytool" "$HOME/android-studio/jbr/bin/keytool" \
    /opt/android-studio/jbr/bin/keytool /usr/local/android-studio/jbr/bin/keytool \
    "/Applications/Android Studio.app/Contents/jbr/Contents/Home/bin/keytool"; do
    if [ -n "$k" ] && [ -x "$k" ]; then keytool=$k; break; fi
done
if [ -z "$keytool" ]; then
    echo "No keytool found. Set JAVA_HOME to a JDK; Android Studio's jbr folder is one." >&2
    exit 1
fi

mkdir -p "$dir"
chmod 700 "$dir"
for f in "$store" "$passfile"; do
    if [ -e "$f" ]; then echo "$f already exists; not overwriting it." >&2; exit 1; fi
done

# A random password, kept in a file: it never shows on a command line or the screen.
(umask 077; head -c 30 /dev/urandom | base64 | tr -d '/+=\n' > "$passfile")
# As `fdroid init` makes one: RSA 4096, valid for 10,000 days. PKCS12 wants one password for both.
"$keytool" -genkeypair -keystore "$store" -storetype PKCS12 -alias kolahal-fdroid -keyalg RSA \
    -keysize 4096 -sigalg SHA256withRSA -validity 10000 -dname "CN=Kolahal F-Droid repository, O=Kolahal" \
    -storepass:file "$passfile" -keypass:file "$passfile" >/dev/null 2>&1
chmod 600 "$store"

echo "Made $store and $passfile."
"$keytool" -list -v -keystore "$store" -alias kolahal-fdroid -storepass:file "$passfile" |
    sed -n 's/^[[:space:]]*SHA256: //p' | tr -d ':' | sed 's/^/Fingerprint: /'
echo "Back both up with the release key. Then: tools/make-fdroid-key.sh --secrets"
