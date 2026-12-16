#!/usr/bin/env bash
# Opens every tile on TJLauncher's Settings page with the D-pad and screenshots the result.
# Before each OK press it checks that TJLauncher is in front with the expected tile focused,
# and aborts otherwise, so it never sends input to another app.
#
#   tools/settings-tile-test.sh <device-ip:port> [outdir]
#   ONLY="2 5 10" tools/settings-tile-test.sh ...   # test just these tile indexes
#   FROM=4 tools/settings-tile-test.sh ...          # resume from this tile index
#
# Home order and Clock are toggled and then toggled back; Default launcher and
# Rebuild Home are opened and dismissed with Back (nothing is changed).
set -u
DEV="${1:?usage: $0 <device-ip:port> [outdir]}"
OUT="${2:-build/tile-test}"
mkdir -p "$OUT"
S="adb -s $DEV"
names=("Default launcher" "Home order" "Clock" "Usage access" "Rebuild Home"
       "All settings" "Network & Internet" "Remotes & Accessories" "Apps" "Power & Sleep" "Date & Time" "Language"
       "Security & Restrictions" "Developer options" "About")
NLUM=5  # tiles in the TJLauncher section, which comes first (the rest are Device tiles)

key() { $S shell input keyevent "$@"; }
top() { $S shell dumpsys window | grep -m1 mCurrentFocus | grep -oE '[a-zA-Z0-9.]+/[A-Za-z0-9.$]+' | head -1; }
focused_desc() {
  $S shell uiautomator dump /sdcard/tjlauncher-ui.xml >/dev/null 2>&1
  $S shell cat /sdcard/tjlauncher-ui.xml | python3 -c '
import sys, re, html
x = sys.stdin.read()
for m in re.finditer(r"<node [^>]*>", x):
    n = m.group(0)
    if "focused=\"true\"" in n:
        d = re.search(r"content-desc=\"([^\"]*)\"", n)
        print(html.unescape(d.group(1)) if d else "")
        break'
}

for k in "${!names[@]}"; do
  [[ -n "${ONLY:-}" && " $ONLY " != *" $k "* ]] && continue
  (( k < ${FROM:-0} )) && continue
  $S shell am force-stop com.android.tv.settings
  $S shell am start -S -n io.github.techytj.tjlauncher/.HomeActivity --es io.github.techytj.tjlauncher.OPEN settings >/dev/null 2>&1
  # Wait (up to ~8 s) for TJLauncher Settings to be in front; windows can be mid-transition.
  t=""
  for ((w = 0; w < 16; w++)); do
    sleep 0.5; t=$(top)
    [[ "$t" == io.github.techytj.tjlauncher/io.github.techytj.tjlauncher.SettingsActivity ]] && break
  done
  sleep 0.8
  if [[ "$t" != io.github.techytj.tjlauncher/io.github.techytj.tjlauncher.SettingsActivity ]]; then
    echo "ABORT at $k: TJLauncher Settings didn't open (front window: $t); no keys sent"
    exit 1
  fi
  # TJLauncher tiles fill rows of 4; the Device section starts on a new row.
  if ((k < NLUM)); then r=$((k / 4)); c=$((k % 4))
  else j=$((k - NLUM)); r=$(((NLUM + 3) / 4 + j / 4)); c=$((j % 4)); fi
  for ((i = 0; i < r; i++)); do key DPAD_DOWN; sleep 0.35; done
  for ((i = 0; i < c; i++)); do key DPAD_RIGHT; sleep 0.35; done
  t=$(top); f=$(focused_desc)
  if [[ "$t" != io.github.techytj.tjlauncher/io.github.techytj.tjlauncher.SettingsActivity || "$f" != "${names[$k]}" ]]; then
    echo "ABORT at $k: expected '${names[$k]}' focused in TJLauncher, got '$f' in $t"
    exit 1
  fi
  $S logcat -c
  key DPAD_CENTER; sleep 2.4
  $S exec-out screencap -p > "$OUT/$(printf %02d "$k").png"
  crash=$($S logcat -d | grep -cE 'FATAL EXCEPTION|Unable to instantiate|Force finishing')
  printf "%02d %-26s %-6s now=%s\n" "$k" "${names[$k]}" "$([ "$crash" -gt 0 ] && echo CRASH || echo ok)" "$(top)"
  case "${names[$k]}" in
    "Home order" | "Clock")
      if [[ "$(top)" == io.github.techytj.tjlauncher/* && "$(focused_desc)" == "${names[$k]}" ]]; then
        key DPAD_CENTER; sleep 0.6
      else
        echo "  !! could not toggle ${names[$k]} back"
      fi ;;
    "Default launcher" | "Rebuild Home")
      [[ "$(top)" == io.github.techytj.tjlauncher/* ]] && { key BACK; sleep 0.6; } ;;
  esac
done
$S shell am force-stop com.android.tv.settings
echo "DONE — screenshots in $OUT"
