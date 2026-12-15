#!/usr/bin/env bash
set -euo pipefail

version=${1:?Expected version or version-rc.N}
commit=${2:?Expected source commit}
[[ "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+(-rc\.[1-9][0-9]{0,2})?$ && "$commit" =~ ^[a-f0-9]{40}$ ]]
cd build/release
apk="Music-Assistant-TV-v$version.apk"
sha256sum -c SHA256SUMS
preview="release-preview"
flags=()

if [[ "$version" == *-rc.* ]]; then
  tag=$preview
  if current="$(gh release view "$tag" --json isPrerelease 2>/dev/null)"; then
    jq -e '.isPrerelease' <<<"$current" >/dev/null
    gh release delete "$tag" --cleanup-tag --yes
  fi
  flags=(--prerelease --latest=false)
  gh release create "$tag" --draft "${flags[@]}" --target "$commit" \
    --title "Music Assistant TV $version (preview)" \
    --notes "Preview of the next stable release, built from ${commit:0:8}."
else
  tag="v$version"
fi

gh release view "$tag" --json isDraft | jq -e '.isDraft' >/dev/null || {
  echo "Refusing to overwrite a published release" >&2
  exit 1
}
gh release upload "$tag" --clobber "$apk" SHA256SUMS
release="$(gh release view "$tag" --json isDraft,assets)"
for file in "$apk" SHA256SUMS; do
  checksum="$(sha256sum "$file")"
  jq -e --arg name "$file" --arg digest "sha256:${checksum%% *}" '
    .isDraft and (.assets | length) == 2 and
    any(.assets[]; .name == $name and .state == "uploaded" and .digest == $digest)
  ' <<<"$release" >/dev/null || {
    echo "Upload verification failed for $file" >&2
    exit 1
  }
done
gh release edit "$tag" --draft=false "${flags[@]}"

if [[ "$tag" != "$preview" ]] &&
  gh release view "$preview" --json assets,isPrerelease 2>/dev/null |
    jq -e --arg prefix "Music-Assistant-TV-v$version-rc." '.isPrerelease and any(.assets[]; .name | startswith($prefix))' >/dev/null; then
  gh release delete "$preview" --cleanup-tag --yes
fi
