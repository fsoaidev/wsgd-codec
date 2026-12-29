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

# Decides whether a tag can be published, on GitHub or on Maven Central (QR-SEC-012, ADR 0027). Needs git, gh and python3, a clone with
# every tag and the branch main, and GITHUB_REPOSITORY. Gives the commit to build, on the standard output.
#
# Usage: check-tag.sh <tag>

set -euo pipefail

tag="${1:?usage: check-tag.sh <tag>}"

refuse() {
  echo "::error::$1" >&2
  exit 1
}

number='(0|[1-9][0-9]*)'
[[ "$tag" =~ ^$number\.$number\.$number(-[0-9A-Za-z.-]+)?$ ]] \
  || refuse "The tag is not a version, such as 1.2.3."
[[ "$tag" != *-SNAPSHOT ]] || refuse "$tag is a SNAPSHOT version."

commit="$(git rev-parse --verify --quiet "refs/tags/$tag^{commit}")" || refuse "The tag $tag does not exist."
git merge-base --is-ancestor "$commit" refs/remotes/origin/main \
  || refuse "The commit of the tag $tag is not on the branch main."

version="$(git show "$commit:pom.xml" | python3 -c '
import sys, xml.etree.ElementTree as tree
print(tree.parse(sys.stdin).getroot().findtext("{http://maven.apache.org/POM/4.0.0}version"))')"
[ "$version" = "$tag" ] || refuse "The tag is $tag, but the POM has version $version."

# The last run counts: a later failure cancels an earlier success.
result="$(gh api "repos/$GITHUB_REPOSITORY/actions/workflows/release-check.yml/runs?head_sha=$commit&per_page=1" \
  --jq '.workflow_runs[0] | "\(.status) \(.conclusion)"')"
[ "$result" = "completed success" ] \
  || refuse "The workflow release-check did not succeed on the commit $commit of the tag $tag."

echo "$commit"
