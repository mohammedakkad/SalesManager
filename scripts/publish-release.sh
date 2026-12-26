#!/usr/bin/env bash
# publish-release.sh TITLE NOTES [option of gh release...]
# Publishes the files of this workflow run (the artifact "release") under the tag that started it. The release often
# exists already, because it was made on the website together with its tag.
set -euo pipefail
title=$1 notes=$2
shift 2

files=$(mktemp -d)
gh run download "$GITHUB_RUN_ID" --name release --dir "$files"
if gh release view "$GITHUB_REF_NAME" > /dev/null 2>&1; then
  gh release edit "$GITHUB_REF_NAME" --title "$title" --notes "$notes" --draft=false "$@"
else
  gh release create "$GITHUB_REF_NAME" --verify-tag --title "$title" --notes "$notes" "$@"
fi
gh release upload "$GITHUB_REF_NAME" "$files"/* --clobber
