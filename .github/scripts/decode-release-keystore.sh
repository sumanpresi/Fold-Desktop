#!/usr/bin/env bash
# Decodes the private release keystore from the protected "release" environment secrets into $RUNNER_TEMP.
# Used only by the release and signed-qa jobs. Never prints secret values.
# Inputs (env): KEYSTORE_B64, KS_PASS, KEY_ALIAS, KEY_PASS. Outputs: signed=true|false, path=<keystore>.
set -euo pipefail
if [ -n "${KEYSTORE_B64:-}" ] && [ -n "${KS_PASS:-}" ] && [ -n "${KEY_ALIAS:-}" ] && [ -n "${KEY_PASS:-}" ]; then
  umask 077
  printf '%s' "$KEYSTORE_B64" | base64 --decode > "${RUNNER_TEMP}/folddesk-release.jks"
  echo "path=${RUNNER_TEMP}/folddesk-release.jks" >> "$GITHUB_OUTPUT"
  echo "signed=true" >> "$GITHUB_OUTPUT"
else
  echo "signed=false" >> "$GITHUB_OUTPUT"
  echo "::warning title=No signing key::The 'release' environment has no signing secrets (FOLDDESK_KEYSTORE_BASE64, FOLDDESK_KEYSTORE_PASSWORD, FOLDDESK_KEY_ALIAS, FOLDDESK_KEY_PASSWORD). Nothing signed was produced."
  echo "### Nothing signed: the 'release' environment has no signing secrets." >> "$GITHUB_STEP_SUMMARY"
fi
