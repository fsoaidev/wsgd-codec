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

# Checks that check-tag.sh refuses what must not be published (QR-SEC-012). Uses a small repository made for the
# trial, and a false "gh": nothing is asked to GitHub. Needs git and python3.
#
# Usage: try-tags.sh

set -euo pipefail

script="$(cd "$(dirname "$0")" && pwd)/check-tag.sh"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT

mkdir "$work/bin" "$work/project"
cat > "$work/bin/gh" <<'GH'
#!/usr/bin/env bash
# Knows one run for each commit, by the name of a file.
for word in "$@"; do
  case "$word" in *head_sha=*) commit="${word#*head_sha=}" ;; esac
done
cat "$RUNS/${commit%%&*}" 2>/dev/null || echo "null null"
GH
chmod +x "$work/bin/gh"
export PATH="$work/bin:$PATH" RUNS="$work/runs" GITHUB_REPOSITORY="trial/trial"
mkdir "$RUNS"

cd "$work/project"
git init --quiet --initial-branch=main .
git config user.name trial
git config user.email trial@example.invalid
git config commit.gpgsign false
git config tag.gpgsign false

# Commits a version, tags it, and notes the result of its release check.
version() {
  printf '<project xmlns="http://maven.apache.org/POM/4.0.0"><version>%s</version></project>' "$1" > pom.xml
  git add pom.xml
  git commit --quiet --allow-empty --message "$1"
  git tag "$2"
  echo "$3" > "$RUNS/$(git rev-parse HEAD)"
}
version 1.0.0 1.0.0 "completed success"
version 1.0.1 1.0.2 "completed success"
version 1.1.0-SNAPSHOT 1.1.0-SNAPSHOT "completed success"
version 1.2.0 1.2.0 "completed failure"
version 1.3.0 1.3.0 "in_progress null"
version 1.4.0 1.4.0 "null null"
version 1.5.0 v1.5.0 "completed success"
git update-ref refs/remotes/origin/main HEAD
git switch --quiet --create other
version 2.0.0 2.0.0 "completed success"

[ "$("$script" 1.0.0)" = "$(git rev-parse '1.0.0^{commit}')" ]
echo "Accepted: 1.0.0"
refused() {
  if "$script" "$1" > "$work/log" 2>&1; then
    echo "::error::The tag $1 is accepted." >&2
    exit 1
  fi
  grep -q "$2" "$work/log" || { cat "$work/log" >&2; exit 1; }
  echo "Refused: $(cut -d : -f 5- "$work/log")"
}
refused 1.0.2 "the POM has version 1.0.1"
refused 1.1.0-SNAPSHOT "is a SNAPSHOT version"
refused 1.2.0 "release-check did not succeed"
refused 1.3.0 "release-check did not succeed"
refused 1.4.0 "release-check did not succeed"
refused 2.0.0 "not on the branch main"
refused 9.9.9 "does not exist"
refused v1.5.0 "is not a version"
refused '1.0.0; id' "is not a version"
