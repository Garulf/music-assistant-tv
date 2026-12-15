#!/usr/bin/env bash
set -euo pipefail

fail() {
  echo "Signing failed: $*" >&2
  exit 1
}

version=${1:?Expected version or version-rc.N}
unsigned=${2:?Expected unsigned APK}
tools="$ANDROID_HOME/build-tools/36.0.0"
signer=5750d6c7970c889c0a5350391e9e93d588ff3333616880860aac4873aa1a815f

[[ "$version" =~ ^([0-9]{1,3})\.([0-9]{1,2})\.([0-9]{1,2})(-rc\.([1-9][0-9]{0,2}))?$ ]] ||
  fail "invalid version $version"
code=$(( (10#${BASH_REMATCH[1]} * 10000 + 10#${BASH_REMATCH[2]} * 100 + 10#${BASH_REMATCH[3]}) * 1000 ))
preview=${BASH_REMATCH[5]:-}
if [[ "$version" == "0.1.0" ]]; then code=1000; fi
if [[ -n "$preview" ]]; then code=$((code - 1000 + preview)); fi

badging="$("$tools/aapt2" dump badging "$unsigned")"
[[ "$badging" == "package: name='com.garulf.musicassistanttv' versionCode='$code' versionName='$version' "* ]] ||
  fail "unexpected package or version, expected Music Assistant TV $version ($code)"
[[ "$badging" != *"application-debuggable"* ]] || fail "refusing to sign a debug APK"
"$tools/zipalign" -c -P 16 4 "$unsigned"

umask 077
key="$(mktemp "$RUNNER_TEMP/music-assistant-tv.XXXXXXXX.p12")"
trap 'rm -f "$key"' EXIT
printf '%s' "${TV_SIGNING_KEYSTORE:?Missing TV_SIGNING_KEYSTORE}" | base64 --decode >"$key"
unset TV_SIGNING_KEYSTORE
: "${TV_SIGNING_PASSWORD:?Missing TV_SIGNING_PASSWORD}"
name="Music-Assistant-TV-v$version.apk"
mkdir -p build/release
"$tools/apksigner" sign --ks "$key" --ks-type PKCS12 --ks-key-alias music-assistant-tv \
  --ks-pass env:TV_SIGNING_PASSWORD --v4-signing-enabled false --out "build/release/$name" "$unsigned"
unset TV_SIGNING_PASSWORD
cd build/release
digest="$("$tools/apksigner" verify --print-certs "$name" | awk '/certificate SHA-256 digest:/ { print $NF }')"
[[ "${digest,,}" == "$signer" ]] || fail "expected a single signer matching the original release key"
sha256sum "$name" >SHA256SUMS
