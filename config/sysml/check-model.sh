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

# Checks docs/architecture/*.sysml with the SysML v2 pilot implementation (ADR 0025).
# Needs Linux, JDK 25, curl, unzip and zstd. Downloads the tool once, about 120 MB, to the folder given
# by SYSML_HOME, or target/sysml by default.

set -euo pipefail
cd "$(dirname "$0")/../.."

version=0.64.0
file="jupyter-sysml-kernel-${version}-pyhd8ed1ab_0.conda"
# From the index of conda-forge. A new version needs a new checksum.
checksum=fd77326f125b48d8698cb5c1a56cf21680878f36d1246304836d4e85979c6e03

# An absolute path: with a relative one, the tool does not find the folders whose name has a space.
home="$(realpath --canonicalize-missing "${SYSML_HOME:-target/sysml}")"
tool="$home/share/jupyter/kernels/sysml"
jar="$tool/jupyter-sysml-kernel-${version}-all.jar"

# Each file comes after those it uses.
names=(interfaces structure context use-cases behavior requirements allocation)
files=()
for name in "${names[@]}"; do
  files+=("docs/architecture/$name.sysml")
done
if ! diff <(printf '%s\n' "${files[@]}" | sort) <(ls docs/architecture/*.sysml | sort); then
  echo "The list of this script differs from the files of docs/architecture." >&2
  exit 1
fi

if [ ! -f "$jar" ]; then
  mkdir -p "$home"
  curl --fail --silent --show-error --location --retry 3 --output "$home/$file" \
    "https://conda.anaconda.org/conda-forge/noarch/$file"
  echo "$checksum  $home/$file" | sha256sum --check
  unzip -p "$home/$file" 'pkg-*.tar.zst' | zstd --decompress | tar --extract --directory "$home"
  rm "$home/$file"
fi

java -cp "$jar" config/sysml/CheckModel.java "$tool/sysml.library" "${files[@]}" | grep -v '^Reading '
