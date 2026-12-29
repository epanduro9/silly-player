#!/bin/bash
# Convenience wrapper: uses ./gradlew if present, else gradle on PATH.
# Needs JDK 17 + Android SDK 34 (ANDROID_HOME or sdk.dir in
# local.properties) and Gradle 8.7.
set -e
cd "$(dirname "$0")"
if [ -x ./gradlew ]; then
  exec ./gradlew "$@"
else
  exec gradle "$@"
fi
