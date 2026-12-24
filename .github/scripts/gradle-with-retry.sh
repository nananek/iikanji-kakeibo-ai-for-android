#!/usr/bin/env bash
set -uo pipefail

name="$1"
shift
log_prefix="${RUNNER_TEMP:-/tmp}/$name"
attempts=3

for ((attempt = 1; attempt <= attempts; attempt++)); do
    log="$log_prefix-$attempt.log"
    if ./gradlew "$@" --console=plain 2>&1 | tee "$log"; then
        exit 0
    fi
    if ! grep -Eq 'was not found in any of the following sources|Could not (GET|resolve|resolve all)|Temporary failure in name resolution|Connection (reset|refused|timed out)|PKIX path building failed' "$log"; then
        exit 1
    fi
    echo "Gradle $name hit a network/dependency resolution error (attempt $attempt/$attempts)" >&2
    sleep $((attempt * 5))
done

exit 1
