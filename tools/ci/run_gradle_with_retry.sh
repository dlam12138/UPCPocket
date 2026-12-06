#!/usr/bin/env bash
set -euo pipefail

gradlew_bin="${GRADLEW_BIN:-./gradlew}"
max_attempts="${GRADLE_NETWORK_RETRY_ATTEMPTS:-3}"
delay_seconds="${GRADLE_NETWORK_RETRY_DELAY_SECONDS:-15}"

retry_pattern='Could not (download|GET|HEAD|resolve)|Read timed out|Connection reset|Premature end of|Remote host terminated the handshake|UnknownHostException|SocketTimeoutException|ConnectException|Received status code 50[234]|MavenArtifactFetcher|HttpURLConnection'

log_file="$(mktemp)"
trap 'rm -f "$log_file"' EXIT

attempt=1
while true; do
  set +e
  "$gradlew_bin" "$@" 2>&1 | tee "$log_file"
  status=${PIPESTATUS[0]}
  set -e

  if [ "$status" -eq 0 ]; then
    exit 0
  fi

  if [ "$attempt" -lt "$max_attempts" ] && grep -Eiq "$retry_pattern" "$log_file"; then
    echo "::warning::Gradle command failed due to a transient network/download error (attempt $attempt/$max_attempts). Retrying in ${delay_seconds}s..."
    sleep "$delay_seconds"
    delay_seconds=$((delay_seconds * 2))
    attempt=$((attempt + 1))
    continue
  fi

  exit "$status"
done
