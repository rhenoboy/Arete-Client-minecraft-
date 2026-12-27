#!/usr/bin/env bash
# Publishes the version in Cargo.toml as a GitHub release, with the installer that the "Windows build"
# workflow already made and tested. Meant for .github/workflows/release.yml.
# If the release is already there without an installer, only the installer is added.
set -euo pipefail
cd "$(dirname "$0")/.."

asset=Arete-Client-Setup.exe # the website looks for exactly this name
stop() { echo "::error::$1"; exit 1; }

version=$(sed -n '/^\[workspace\.package\]/,/^\[/s/^version = "\(.*\)"$/\1/p' Cargo.toml)
[[ $version =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]] || stop "No version found in Cargo.toml."
tag=v$version
notes=docs/releases/$version.md

# Lists instead of asking for the tag, so that a network error is not taken for "no release yet"
releases=$(gh release list --limit 100 --json tagName --jq '.[].tagName')
exists=
if grep -qxF "$tag" <<<"$releases"; then
  exists=yes
  assets=$(gh release view "$tag" --json assets --jq '.assets[].name')
  if grep -qxF "$asset" <<<"$assets"; then
    stop "$version is already out. Raise the version in Cargo.toml first."
  fi
fi
[[ -n $exists || -s $notes ]] || stop "Write what is new in $notes first."

read -r run commit < <(gh run list --workflow windows.yml --branch main --status success --limit 1 \
  --json databaseId,headSha --jq '.[] | "\(.databaseId) \(.headSha)"') || stop "There is no finished Windows build."
git diff --quiet "$commit" HEAD -- packages distribution Cargo.toml Cargo.lock \
  || stop "The newest Windows build does not have the latest changes yet. Wait until it is finished and try again."

folder=$(mktemp -d)
gh run download "$run" --name Arete-Client-Windows --dir "$folder" \
  || stop "The installer of build $run is gone. Run the Windows build again first."
[[ -f $folder/arete-client_${version}_x64-setup.exe ]] || stop "Build $run has no installer of $version."
mv "$folder/arete-client_${version}_x64-setup.exe" "$folder/$asset"
sha256sum "$folder/$asset"

if [[ -n $exists ]]; then
  gh release upload "$tag" "$folder/$asset"
else
  gh release create "$tag" "$folder/$asset" --target "$(git rev-parse HEAD)" \
    --title "Arete Client $version" --notes-file "$notes" --latest
fi
echo "Arete Client $version is out, from build $run." | tee -a "${GITHUB_STEP_SUMMARY:-/dev/null}"
