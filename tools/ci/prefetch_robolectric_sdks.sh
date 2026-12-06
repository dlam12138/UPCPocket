#!/usr/bin/env bash
set -euo pipefail

# Pre-populate ~/.m2/repository with the Robolectric android-all-instrumented
# jars used by unit tests before parallel Gradle test JVMs start.
# This avoids 17 parallel test processes racing on MavenArtifactFetcher's
# unretried HttpURLConnection downloads from Maven Central.

repo_dir="${ROBOLECTRIC_M2_REPO:-${HOME}/.m2/repository}"
base_url="${ROBOLECTRIC_MAVEN_BASE_URL:-https://repo1.maven.org/maven2}"
group_path="org/robolectric/android-all-instrumented"
artifact_id="android-all-instrumented"

# Matches robolectric = "4.14.1" and @Config(sdk = [31 | 34 | 35]) across modules.
versions=(
  "12-robolectric-7732740-i7"
  "14-robolectric-10818077-i7"
  "15-robolectric-12650502-i7"
)

verify_sha512() {
  local file_path="$1"
  local sha_file="$2"
  [ -f "$file_path" ] && [ -f "$sha_file" ] || return 1
  local expected actual
  expected="$(tr -d '[:space:]' < "$sha_file" | tr '[:upper:]' '[:lower:]')"
  actual="$(sha512sum "$file_path" | awk '{print $1}' | tr '[:upper:]' '[:lower:]')"
  [ -n "$expected" ] && [ "$expected" = "$actual" ]
}

download_file() {
  local url="$1"
  local dest="$2"
  local tmp="${dest}.tmp.$$"
  rm -f "$tmp"
  curl --fail --silent --show-error --location \
    --retry 5 --retry-all-errors --retry-delay 5 \
    --connect-timeout 30 --max-time 300 \
    -o "$tmp" "$url"
  mv -f "$tmp" "$dest"
}

prefetch_artifact() {
  local version="$1"
  local ext="$2"
  local target_dir="${repo_dir}/${group_path}/${version}"
  local file_name="${artifact_id}-${version}.${ext}"
  local file_path="${target_dir}/${file_name}"
  local sha_path="${file_path}.sha512"
  local file_url="${base_url}/${group_path}/${version}/${file_name}"
  local sha_url="${file_url}.sha512"

  mkdir -p "$target_dir"

  if verify_sha512 "$file_path" "$sha_path"; then
    echo "Cached Robolectric artifact verified: ${file_name}"
    return 0
  fi

  local attempt
  for attempt in 1 2 3; do
    echo "Prefetching ${file_name} (attempt ${attempt}/3)..."
    if download_file "$sha_url" "$sha_path" && download_file "$file_url" "$file_path"; then
      if verify_sha512 "$file_path" "$sha_path"; then
        echo "Verified ${file_name}"
        return 0
      fi
      echo "::warning::SHA-512 mismatch for ${file_name} (attempt ${attempt}/3); retrying..."
    else
      echo "::warning::Download failed for ${file_name} (attempt ${attempt}/3); retrying..."
    fi
    rm -f "$file_path" "$sha_path"
    sleep $((attempt * 5))
  done

  echo "::error::Failed to prefetch and verify ${file_name} after 3 attempts"
  return 1
}

for version in "${versions[@]}"; do
  prefetch_artifact "$version" "pom"
  prefetch_artifact "$version" "jar"
done
