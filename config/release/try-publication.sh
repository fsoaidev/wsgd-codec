#!/usr/bin/env bash
#
# Copyright 2026 fsoaidev
#
# Licensed under the Apache License, Version 2.0 (the "License");
# you may not use this file except in compliance with the License.
# You may obtain a copy of the License at
#
#     https://www.apache.org/licenses/LICENSE-2.0
#
# Unless required by applicable law or agreed to in writing, software
# distributed under the License is distributed on an "AS IS" BASIS,
# WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
# See the License for the specific language governing permissions and
# limitations under the License.
#

# Rehearses a publication without sending anything (QR-SEC-012, QR-MNT-002). Makes a key for this trial only, builds
# the bundle as the workflow "publish" does, checks it, then builds the archives again elsewhere and compares them.
# Needs Linux, JDK 25, gpg, unzip and python3. Works on a copy: a SNAPSHOT version loses its suffix there.
#
# Usage: JAVA_HOME=<JDK 25> try-publication.sh

set -euo pipefail

cd "$(dirname "$0")/../.."
work="$(mktemp -d)"
trap 'gpgconf --homedir "$work/keys" --kill all; rm -rf "$work"' EXIT

copy() {
  mkdir -p "$1"
  git ls-files -z --cached --others --exclude-standard | tar --create --null --files-from=- | tar --extract -C "$1"
  sed -i '0,/-SNAPSHOT<\/version>/s//<\/version>/' "$1/pom.xml"
}

copy "$work/first"
copy "$work/another/place"
version="$(python3 -c '
import sys, xml.etree.ElementTree as tree
print(tree.parse(sys.argv[1]).getroot().findtext("{http://maven.apache.org/POM/4.0.0}version"))' "$work/first/pom.xml")"

echo "== Key for this trial"
mkdir -m 700 "$work/keys"
passphrase="$(head -c 24 /dev/urandom | base64)"
keys=(gpg --homedir "$work/keys" --batch --quiet --pinentry-mode loopback --passphrase "$passphrase")
"${keys[@]}" --quick-generate-key "trial <trial@example.invalid>" rsa4096 sign 1d
fingerprint="$("${keys[@]}" --list-keys --with-colons | awk -F: '/^fpr/ { print $10; exit }')"
"${keys[@]}" --armor --output "$work/public.asc" --export "$fingerprint"

echo "== Bundle of version $version"
MAVEN_GPG_KEY="$("${keys[@]}" --armor --export-secret-keys "$fingerprint")" MAVEN_GPG_PASSPHRASE="$passphrase" \
  "$work/first/mvnw" -f "$work/first/pom.xml" -B -ntp clean deploy -P publish -DskipUpload=true
config/release/check-bundle.sh "$work/first/target/central-publishing/central-bundle.zip" "$version" \
  "$work/public.asc" "$fingerprint"

echo "== Bundles that must be refused"
folder="io/github/fsoaidev/wsgd-codec/$version"
# Used by the changes below.
export name="wsgd-codec-$version"
# Signs a changed file again, to reach the checks that follow the signature.
resign() {
  rm "$1.asc"
  "${keys[@]}" --armor --detach-sign "$1"
}
# Changes a copy of the bundle, then expects a refusal. The first word is a part of the reason.
# shellcheck disable=SC2016 # The changes are expanded later, by eval.
refused() {
  local reason="$1" change="$2" wanted="${3:-$fingerprint}"
  rm -rf "$work/changed" "$work/changed.zip"
  unzip -q "$work/first/target/central-publishing/central-bundle.zip" -d "$work/changed"
  (cd "$work/changed/$folder" && eval "$change")
  (cd "$work/changed" && "$JAVA_HOME/bin/jar" --create --no-manifest --file "$work/changed.zip" .)
  if config/release/check-bundle.sh "$work/changed.zip" "$version" "$work/public.asc" "$wanted" > "$work/log" 2>&1; then
    echo "::error::Accepted, although: $change" >&2
    exit 1
  fi
  grep -q "$reason" "$work/log" || { cat "$work/log" >&2; exit 1; }
  echo "Refused: $(grep '::error::' "$work/log" | cut -d : -f 5-)"
}
sums='for sum in md5 sha1 sha256 sha512; do "${sum}sum" "$file" | cut -d " " -f 1 | tr -d "\n" > "$file.$sum"; done'
refused "expected files" 'rm "$name-sources.jar"*'
refused "expected files" 'touch key.txt'
refused "checksum" 'echo x >> "$name.jar"'
refused "signature" 'file="$name.jar"; echo x >> "$file"; '"$sums"
refused "signature" 'true' "0000000000000000000000000000000000000000"
refused "POM" 'file="$name.pom"; sed -i "s/<scm>/<scn>/;s/<\/scm>/<\/scn>/" "$file"; '"$sums"'; resign "$file"'

echo "== Same archives, without any key, from another folder"
"$work/another/place/mvnw" -f "$work/another/place/pom.xml" -B -ntp -q clean package -P publish
for file in "" -sources -javadoc; do
  cmp "$work/first/target/wsgd-codec-$version$file.jar" "$work/another/place/target/wsgd-codec-$version$file.jar"
done
echo "The three archives are the same. Another compression library could give other bytes (ADR 0027)."
