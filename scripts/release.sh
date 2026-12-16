#!/usr/bin/env bash
# Publish a Finnish release on GitHub so the in-app updater (v0.18.0+) can find it.
#
#   scripts/release.sh <version> <path/to/app.apk> [notes.md]
#   scripts/release.sh 0.19.0 out/finnish-v0.19.0.apk docs/notes-0.19.0.md
#
# Creates release "vX.Y.Z" (tag on the current main HEAD unless the tag already exists) with the notes (a file, or
# the commit subject when none is given), then uploads the APK as the asset "finnish-vX.Y.Z.apk".
#
# Auth: no secrets live in this script. If GITHUB_TOKEN is set it is sent as a Bearer token. Without it the request
# goes out unauthenticated, which works in the Hark sandbox because its proxy adds the GitHub auth header for
# github.com hosts. Repo: FINNISH_REPO (default creepyzzzz/Finnish).
#
# The APK must be the release build signed with the Finnish key (cert SHA-256 f26e157d...), or phones will refuse it:
# the app installs an update only when its signing certificate matches the installed app.
set -euo pipefail

VERSION="${1:-}"
APK="${2:-}"
NOTES_FILE="${3:-}"
REPO="${FINNISH_REPO:-creepyzzzz/Finnish}"
API="https://api.github.com"
UPLOADS="https://uploads.github.com"

if [[ -z "$VERSION" || -z "$APK" ]]; then
  echo "usage: $0 <version, e.g. 0.19.0> <apk path> [notes.md]" >&2
  exit 2
fi
VERSION="${VERSION#v}"
if ! [[ "$VERSION" =~ ^[0-9]+\.[0-9]+\.[0-9]+(-[0-9A-Za-z.-]+)?$ ]]; then
  echo "version must look like 1.2.3 (got $VERSION)" >&2
  exit 2
fi
[[ -f "$APK" ]] || { echo "no such APK: $APK" >&2; exit 2; }
command -v jq >/dev/null || { echo "jq is required" >&2; exit 2; }

TAG="v$VERSION"
ASSET="finnish-$TAG.apk"

AUTH=()
if [[ -n "${GITHUB_TOKEN:-}" ]]; then AUTH=(-H "Authorization: Bearer $GITHUB_TOKEN"); fi
HDR=(-H "Accept: application/vnd.github+json" -H "X-GitHub-Api-Version: 2022-11-28" -H "User-Agent: finnish-release-script")

gh() { curl -sS "${HDR[@]}" "${AUTH[@]}" "$@"; }

# Optional sanity check of the signature (needs apksigner on PATH).
if command -v apksigner >/dev/null; then
  if ! apksigner verify --print-certs "$APK" | grep -qi "SHA-256 digest: f26e157d"; then
    echo "warning: $APK is not signed with the Finnish key (f26e157d...). Phones will refuse it." >&2
  fi
fi

if [[ -n "$NOTES_FILE" ]]; then
  [[ -f "$NOTES_FILE" ]] || { echo "no such notes file: $NOTES_FILE" >&2; exit 2; }
  NOTES="$(cat "$NOTES_FILE")"
else
  NOTES="$(git log -1 --pretty=%s 2>/dev/null || echo "Finnish $TAG")"
fi
TARGET="$(git rev-parse HEAD 2>/dev/null || echo main)"

echo "Release $TAG on $REPO"

# Reuse an existing release for this tag (e.g. a re-run after a failed upload), else create it.
EXISTING="$(gh -w '\n%{http_code}' "$API/repos/$REPO/releases/tags/$TAG")"
CODE="${EXISTING##*$'\n'}"
BODY="${EXISTING%$'\n'*}"
if [[ "$CODE" == "200" ]]; then
  RELEASE_ID="$(jq -r .id <<<"$BODY")"
  echo "Release exists (id $RELEASE_ID); uploading the asset again."
else
  PAYLOAD="$(jq -n --arg tag "$TAG" --arg target "$TARGET" --arg name "Finnish $VERSION" --arg body "$NOTES" \
    '{tag_name: $tag, target_commitish: $target, name: $name, body: $body, draft: false, prerelease: false}')"
  RESP="$(gh -w '\n%{http_code}' -X POST "$API/repos/$REPO/releases" -d "$PAYLOAD")"
  CODE="${RESP##*$'\n'}"
  BODY="${RESP%$'\n'*}"
  if [[ "$CODE" != "201" ]]; then
    echo "create release failed (HTTP $CODE): $(jq -r '.message // .' <<<"$BODY" 2>/dev/null || echo "$BODY")" >&2
    exit 1
  fi
  RELEASE_ID="$(jq -r .id <<<"$BODY")"
  echo "Created release id $RELEASE_ID"
fi

# Replace an asset of the same name, if any.
OLD_ASSET="$(gh "$API/repos/$REPO/releases/$RELEASE_ID/assets" | jq -r --arg n "$ASSET" '.[]? | select(.name == $n) | .id')"
if [[ -n "$OLD_ASSET" ]]; then
  gh -X DELETE "$API/repos/$REPO/releases/assets/$OLD_ASSET" >/dev/null
  echo "Removed old asset $OLD_ASSET"
fi

RESP="$(curl -sS "${HDR[@]}" "${AUTH[@]}" -w '\n%{http_code}' -X POST \
  -H "Content-Type: application/vnd.android.package-archive" \
  --data-binary @"$APK" \
  "$UPLOADS/repos/$REPO/releases/$RELEASE_ID/assets?name=$ASSET")"
CODE="${RESP##*$'\n'}"
BODY="${RESP%$'\n'*}"
if [[ "$CODE" != "201" ]]; then
  echo "upload failed (HTTP $CODE): $(jq -r '.message // .' <<<"$BODY" 2>/dev/null || echo "$BODY")" >&2
  exit 1
fi
echo "Uploaded $ASSET ($(jq -r .size <<<"$BODY") bytes)"
echo "$(jq -r .browser_download_url <<<"$BODY")"
