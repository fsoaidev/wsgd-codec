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

# Checks a bundle made for Maven Central (QR-SEC-012): its files, their checksums, their signatures and the POM.
# Needs unzip, gpg, python3 and the usual checksum tools.
#
# Usage: check-bundle.sh <bundle.zip> <version> <public-key.asc> <fingerprint>

set -euo pipefail

bundle="${1:?bundle}" version="${2:?version}" key="${3:?public key}" fingerprint="${4:?fingerprint}"
work="$(mktemp -d)"
trap 'gpgconf --homedir "$work/keys" --kill all; rm -rf "$work"' EXIT

refuse() {
  echo "::error::$1" >&2
  exit 1
}

mkdir -m 700 "$work/keys"
gpg --homedir "$work/keys" --batch --quiet --import "$key"
unzip -q "$bundle" -d "$work/bundle"

folder="$work/bundle/io/github/fsoaidev/wsgd-codec/$version"
name="wsgd-codec-$version"
published=("$name.jar" "$name-sources.jar" "$name-javadoc.jar" "$name.pom")

# Nothing is missing, and nothing else goes out.
for file in "${published[@]}"; do
  printf '%s\n' "$file" "$file.asc" "$file.md5" "$file.sha1" "$file.sha256" "$file.sha512"
done | sort > "$work/expected"
(cd "$work/bundle" && find . -type f) | sed "s|^\./io/github/fsoaidev/wsgd-codec/$version/||" \
  | grep -v -E '\.asc\.(md5|sha1|sha256|sha512)$' | sort > "$work/actual"
diff "$work/expected" "$work/actual" >&2 || refuse "The bundle does not hold the expected files."

for file in "${published[@]}"; do
  for sum in md5 sha1 sha256 sha512; do
    [ "$("${sum}sum" "$folder/$file" | cut -d ' ' -f 1)" = "$(tr -d '[:space:]' < "$folder/$file.$sum")" ] \
      || refuse "The $sum checksum of $file is wrong."
  done
  # The primary key, not only any key of the file: Maven Central accepts no other one.
  gpg --homedir "$work/keys" --batch --status-file "$work/status" --verify "$folder/$file.asc" "$folder/$file" \
    2> "$work/log" || true
  grep -q "^\[GNUPG:\] VALIDSIG $fingerprint " "$work/status" \
    || { cat "$work/log" >&2; refuse "The signature of $file is not the one of the key $fingerprint."; }
done

python3 - "$folder/$name.pom" "$version" <<'PYTHON'
import sys, xml.etree.ElementTree as tree
root = tree.parse(sys.argv[1]).getroot()
def text(path):
    return (root.findtext('/'.join('{http://maven.apache.org/POM/4.0.0}' + one for one in path.split('/'))) or '').strip()
wrong = [path for path, wanted in (
    ('groupId', 'io.github.fsoaidev'), ('artifactId', 'wsgd-codec'), ('version', sys.argv[2])) if text(path) != wanted]
wrong += [path for path in ('name', 'description', 'url', 'licenses/license/name', 'licenses/license/url',
    'developers/developer/id', 'scm/connection', 'scm/developerConnection', 'scm/url') if not text(path)]
if wrong:
    sys.exit('::error::The POM is wrong or incomplete: ' + ', '.join(wrong))
PYTHON

for file in "$folder"/*.jar; do
  unzip -Z1 "$file" > "$work/content"
  for legal in META-INF/LICENSE META-INF/NOTICE; do
    grep -qx "$legal" "$work/content" || [[ "$file" == *-javadoc.jar ]] || refuse "$(basename "$file") has no $legal."
  done
  ! grep -E '(Test|Fuzz)\.(class|java)$|\.(key|pem|asc|env)$' "$work/content" \
    || refuse "$(basename "$file") holds a file that must not be published."
done
unzip -Z1 "$folder/$name-javadoc.jar" > "$work/content"
grep -q '/wsgdcodec/api/WsgdCodec\.html$' "$work/content" || refuse "The Javadoc does not describe the API."
! grep -q '/wsgdcodec/internal/' "$work/content" || refuse "The Javadoc describes internal packages."

echo "The bundle is right: ${published[*]}"
