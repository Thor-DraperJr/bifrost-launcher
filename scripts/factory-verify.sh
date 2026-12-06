#!/usr/bin/env bash
# Deterministic software-factory verification gate for Bifrost Launcher (Kvaesitso fork).
# Usage: ./scripts/factory-verify.sh [--release] [--skip-tests] [--allow-dirty]
set -euo pipefail

BUILD_RELEASE=0
SKIP_TESTS=0
ALLOW_DIRTY=0

while [[ $# -gt 0 ]]; do
  case "$1" in
    --release) BUILD_RELEASE=1; shift ;;
    --skip-tests) SKIP_TESTS=1; shift ;;
    --allow-dirty) ALLOW_DIRTY=1; shift ;;
    -h|--help)
      echo "Usage: $0 [--release] [--skip-tests] [--allow-dirty]"
      exit 0
      ;;
    *) echo "Unknown arg: $1" >&2; exit 2 ;;
  esac
done

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$REPO_ROOT"

if [[ -z "${ANDROID_HOME:-}" ]]; then
  if [[ -d "$HOME/Android/Sdk" ]]; then
    export ANDROID_HOME="$HOME/Android/Sdk"
  elif [[ -d "/srv/thornet/hermes/tools/android-sdk" ]]; then
    export ANDROID_HOME="/srv/thornet/hermes/tools/android-sdk"
  fi
fi
export ANDROID_SDK_ROOT="${ANDROID_HOME:-}"

if [[ "$ALLOW_DIRTY" -eq 0 && -n "$(git status --porcelain=v1)" ]]; then
  echo "[factory] Working tree is dirty. Re-run with --allow-dirty or use a clean worktree." >&2
  exit 1
fi

if [[ "$SKIP_TESTS" -eq 0 ]]; then
  echo "[factory] 1/2 Gradle unit tests (:app:app:testDefaultDebugUnitTest)"
  ./gradlew :app:app:testDefaultDebugUnitTest --max-workers=4
else
  echo "[factory] 1/2 Gradle unit tests (skipped)"
fi

if [[ "$BUILD_RELEASE" -eq 1 ]]; then
  echo "[factory] 2/2 Gradle release APK (:app:app:assembleDefaultRelease)"
  ./gradlew :app:app:assembleDefaultRelease --max-workers=4
  ls -lh app/app/build/outputs/apk/default/release/*.apk
else
  echo "[factory] 2/2 Gradle debug APK (:app:app:assembleDefaultDebug)"
  ./gradlew :app:app:assembleDefaultDebug --max-workers=4
  ls -lh app/app/build/outputs/apk/default/debug/*.apk
fi

echo "[factory] PASS"
