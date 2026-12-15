#!/usr/bin/env bats

setup() {
  root="$BATS_TEST_DIRNAME/.."
  cd "$BATS_TEST_TMPDIR" || return 1
  export ANDROID_HOME="$PWD/sdk" RUNNER_TEMP="$PWD/temp"
  tools="$ANDROID_HOME/build-tools/36.0.0"
  mkdir -p "$tools" "$RUNNER_TEMP"
  export PATH="$tools:$PATH"
  export TV_SIGNING_KEYSTORE=Zml4dHVyZQ== TV_SIGNING_PASSWORD=fixture
  export SIGNER=5750d6c7970c889c0a5350391e9e93d588ff3333616880860aac4873aa1a815f
  export VERSION=0.1.1 CODE=101000
  export COMMIT=1234567890abcdef1234567890abcdef12345678
  export LOG="$PWD/calls"
  printf 'fixture\n' > unsigned.apk
  cat > "$tools/aapt2" <<'TOOL'
#!/usr/bin/env bash
echo "package: name='${PACKAGE:-com.garulf.musicassistanttv}' versionCode='$CODE' versionName='$VERSION' targetSdkVersion='35'"
echo "${FLAGS:-}"
TOOL
  cat > "$tools/apksigner" <<'TOOL'
#!/usr/bin/env bash
if [[ "$1" == sign ]]; then
  test -s "$3" || exit 1
  cp "${@: -1}" "${@: -2:1}"
else
  echo "Signer #1 certificate SHA-256 digest: $SIGNER"
  if [[ -n "${SECOND_SIGNER:-}" ]]; then echo "Signer #2 certificate SHA-256 digest: $SIGNER"; fi
fi
TOOL
  cat > "$tools/gh" <<'TOOL'
#!/usr/bin/env bash
set -eu
echo "$*" >> "$LOG"
case "$*" in
  "release view release-preview --json isPrerelease")
    echo '{"isPrerelease":true}' ;;
  "release view release-preview --json assets,isPrerelease")
    echo '{"isPrerelease":true,"assets":[{"name":"Music-Assistant-TV-v0.1.1-rc.3.apk"}]}' ;;
  "release view "*" --json isDraft")
    printf '{"isDraft":%s}\n' "${DRAFT:-true}" ;;
  "release view "*" --json isDraft,assets")
    apk=Music-Assistant-TV-v$VERSION.apk
    binary="$(sha256sum "$apk")"
    sums="$(sha256sum SHA256SUMS)"
    jq -n --arg apk "$apk" --arg bin "${binary%% *}" --arg sums "${BAD_SUM:-${sums%% *}}" \
      '{isDraft:true,assets:[{name:$apk,state:"uploaded",digest:("sha256:"+$bin)},{name:"SHA256SUMS",state:"uploaded",digest:("sha256:"+$sums)}]}' ;;
  "release upload "*|"release edit "*|"release create "*|"release delete "*) ;;
  *) exit 1 ;;
esac
TOOL
  ln -s /bin/true "$tools/zipalign"
  chmod +x "$tools/"{aapt2,apksigner,gh}
}

sign() {
  "$root/sign.sh" "$VERSION" unsigned.apk
}

publish() {
  "$root/publish.sh" "$VERSION" "$COMMIT"
}

@test "the first patch preview and stable build use increasing version codes" {
  VERSION=0.1.1-rc.1 CODE=100001 sign
  sign
  (cd build/release && sha256sum -c SHA256SUMS)
  [ -f build/release/Music-Assistant-TV-v0.1.1-rc.1.apk ]
  [ -f build/release/Music-Assistant-TV-v0.1.1.apk ]
  [ -z "$(ls -A "$RUNNER_TEMP")" ]
}

@test "invalid versions and APK metadata fail before signing" {
  run "$root/sign.sh" '0.1.1-rc.1000' unsigned.apk
  [ "$status" -ne 0 ]
  run "$root/sign.sh" 0.2.0 unsigned.apk
  [ "$status" -ne 0 ]
  CODE=1000 run sign
  [ "$status" -ne 0 ]
  PACKAGE=other.app run sign
  [ "$status" -ne 0 ]
  FLAGS=application-debuggable run sign
  [ "$status" -ne 0 ]
  [ ! -d build/release ]
}

@test "reject an unexpected or additional signing certificate" {
  SIGNER=untrusted run sign
  [ "$status" -ne 0 ]
  SECOND_SIGNER=1 run sign
  [ "$status" -ne 0 ]
  [ -z "$(ls -A "$RUNNER_TEMP")" ]
  [ ! -e build/release/SHA256SUMS ]
}

@test "publish a verified stable draft and retire its preview" {
  sign
  publish
  grep -q 'upload v0.1.1 --clobber Music-Assistant-TV-v0.1.1.apk SHA256SUMS' "$LOG"
  grep -q 'edit v0.1.1 --draft=false' "$LOG"
  grep -q 'delete release-preview --cleanup-tag --yes' "$LOG"
}

@test "the preview is a prerelease and leaves latest unchanged" {
  export VERSION=0.2.0-rc.2 CODE=199002
  sign
  publish
  grep -q "create release-preview --draft --prerelease --latest=false --target $COMMIT" "$LOG"
  grep -q 'edit release-preview --draft=false --prerelease --latest=false' "$LOG"
}

@test "leave a draft unpublished if remote checksums differ" {
  sign
  BAD_SUM=wrong run publish
  [ "$status" -ne 0 ]
  run grep -q 'release edit' "$LOG"
  [ "$status" -eq 1 ]
}

@test "a manual retry cannot overwrite a published release" {
  sign
  DRAFT=false run publish
  [ "$status" -ne 0 ]
  run grep -q 'release upload' "$LOG"
  [ "$status" -eq 1 ]
}
