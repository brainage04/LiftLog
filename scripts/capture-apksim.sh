#!/usr/bin/env bash
# Screenshots of the release APK in a headless apksim container (podman --remote).
#
#   scripts/capture-apksim.sh APK OUT_DIR DEMO_DIR
#
# DEMO_DIR holds liftlog.json, written by `./gradlew :shared:writeDemoData -Pliftlog.demoOut=DEMO_DIR`. A copy is mounted over the
# app's files directory, so the app starts on session 5 with ADD WEIGHT history. The container is stopped on exit.
# Taps are pixels on the 411x914@2.625 device (1078x2399): the nav bar is at y 2250, LOG SET at y 2000.
set -euo pipefail

apk=$(realpath "${1:?APK}")
out=$(realpath -m "${2:?OUT_DIR}")
demo=$(realpath "${3:?DEMO_DIR}")
image=ghcr.io/aglose/apksim:0.99.0
name=liftlog-apksim
port=7400
files_dir=/opt/apksim/work/cache/data/com.brainage04.liftlog/default/files

[ -f "$demo/liftlog.json" ] || { echo "capture-apksim: $demo/liftlog.json is missing" >&2; exit 1; }
mkdir -p "$out/shots"
cp "$apk" "$out/app.apk"
head -c 24 /dev/urandom | base64 | tr -d '/+=' > "$out/control-token"
files=$(mktemp -d -p "$out" files.XXXXXX)
cp "$demo/liftlog.json" "$files/"
trap 'podman --remote stop "$name" >/dev/null 2>&1 || true; rm -rf -- "$files"' EXIT

podman --remote run -d --rm --name "$name" -v "$out:/work:z" -v "$files:$files_dir:z" -p "127.0.0.1:$port:$port" "$image" \
  --headless --device 411x914@2.625 --control "$port" --control-bind 0.0.0.0 --control-token-file /work/control-token /work/app.apk >/dev/null

# drive 'cmd' ...   One command per argument. `wait MS` sleeps.
drive() {
  local cmd reply
  exec 3<>"/dev/tcp/127.0.0.1/$port"
  echo "auth $(cat "$out/control-token")" >&3
  read -r -t 10 reply <&3
  [ "$reply" = ok ] || { echo "capture-apksim: the control channel refused the token: $reply" >&2; exit 1; }
  for cmd in "$@"; do
    if [[ $cmd == "wait "* ]]; then sleep "$(awk "BEGIN{print ${cmd#wait } / 1000}")"; continue; fi
    echo "$cmd" >&3
    read -r -t 30 reply <&3
    [ "$reply" = ok ] || { echo "capture-apksim: '$cmd' answered '$reply'" >&2; exit 1; }
  done
  exec 3>&-
}

# The published port accepts connections before the app listens, so wait for a real answer to `auth`.
ready() {
  exec 3<>"/dev/tcp/127.0.0.1/$port" || return 1
  echo "auth $(cat "$out/control-token")" >&3
  local reply
  read -r -t 2 reply <&3 && [ "$reply" = ok ]
}
for _ in $(seq 100); do (ready) 2>/dev/null && break; sleep 0.3; done
drive 'wait 1500' 'shot /work/shots/01-up-next.png'
drive 'tap 539 1123' 'wait 700' 'shot /work/shots/02-active-workout.png'
drive 'tap 539 2000' 'wait 300' 'tap 539 2000' 'wait 700' 'shot /work/shots/03-superset-rest-timer.png'
# Finish the rest of Pair A and the first push-up, so the chin-up is in focus with its negatives row.
drive 'tap 539 2000' 'wait 300' 'tap 539 2000' 'wait 300' 'tap 539 2000' 'wait 300' 'tap 539 2000' 'wait 300' 'tap 539 2000' 'wait 700' \
  'shot /work/shots/04-banded-negatives.png'
drive 'tap 400 2250' 'wait 700' 'shot /work/shots/05-history.png'
drive 'tap 675 2250' 'wait 700' 'shot /work/shots/06-plan.png'
drive 'tap 950 2250' 'wait 700' 'shot /work/shots/07-body.png'
echo "screenshots in $out/shots"
