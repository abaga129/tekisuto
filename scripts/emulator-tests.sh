#!/usr/bin/env bash
# Builds Tekisuto and runs every instrumented test, on a dedicated headless emulator or on a
# connected phone.
#
#   scripts/emulator-tests.sh                  # everything, on the test emulator
#   scripts/emulator-tests.sh --class com.abaga129.tekisuto.LookupTest
#   scripts/emulator-tests.sh --keep-emulator  # leave the emulator running afterwards
#   scripts/emulator-tests.sh --window         # show the emulator window while tests run
#   scripts/emulator-tests.sh --device 192.168.1.50:41234   # a phone (USB or wireless adb)
#
# The emulator uses its own AVD ("TekisutoTest", 1080x2400) under ~/.cache/tekisuto-test-avd,
# so it never touches your own virtual devices. Results land in
# app/build/reports/androidTests/connected/debug/index.html.
#
# On a phone, the tests use the debug build (com.abaga129.tekisuto.debug), which has its own
# data; the regular app is not touched. Device settings the run changes (animation speed,
# screen timeout) are put back afterwards, and only Tekisuto's own accessibility service is
# switched on and off. If the debug build is already installed, its data would be wiped, so
# the script stops unless --reset-debug-app is given.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

AVD_NAME="TekisutoTest"
AVD_HOME="${TEKISUTO_AVD_HOME:-$HOME/.cache/tekisuto-test-avd}"
PORT="${TEKISUTO_EMULATOR_PORT:-5580}"
SERIAL="emulator-$PORT"
APP_ID="com.abaga129.tekisuto.debug"
OUR_SERVICE="$APP_ID/com.abaga129.tekisuto.service.AccessibilityOcrService"
# SwiftShader (software GL) crashes recent emulators on some Linux hosts; the host GPU works headless.
GPU="${TEKISUTO_EMULATOR_GPU:-host}"
WIDTH=1080
HEIGHT=2400

KEEP_EMULATOR=false
SHOW_WINDOW=false
TEST_CLASS=""
DEVICE=""
RESET_DEBUG_APP=false

while [[ $# -gt 0 ]]; do
    case "$1" in
        --keep-emulator) KEEP_EMULATOR=true ;;
        --window) SHOW_WINDOW=true ;;
        --class) TEST_CLASS="$2"; shift ;;
        --device) DEVICE="$2"; shift ;;
        --reset-debug-app) RESET_DEBUG_APP=true ;;
        -h|--help) sed -n '2,20p' "$0" | sed 's/^# \{0,1\}//'; exit 0 ;;
        *) echo "Unknown option: $1" >&2; exit 2 ;;
    esac
    shift
done

[[ -n "$DEVICE" ]] && SERIAL="$DEVICE"

log() { printf '\033[1;34m==>\033[0m %s\n' "$*"; }
die() { printf '\033[1;31mError:\033[0m %s\n' "$*" >&2; exit 1; }

# --- Tools -------------------------------------------------------------------------------

SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}"
if [[ -z "$SDK" && -f local.properties ]]; then
    SDK="$(sed -n 's/^sdk\.dir=//p' local.properties)"
fi
[[ -d "$SDK" ]] || die "Android SDK not found. Set ANDROID_SDK_ROOT or sdk.dir in local.properties."
export ANDROID_SDK_ROOT="$SDK" ANDROID_HOME="$SDK" ANDROID_AVD_HOME="$AVD_HOME"

ADB="$SDK/platform-tools/adb"
EMULATOR="$SDK/emulator/emulator"
[[ -x "$ADB" ]] || die "adb not found in $SDK/platform-tools"
[[ -n "$DEVICE" || -x "$EMULATOR" ]] || die "emulator not found in $SDK/emulator"

if [[ -z "${JAVA_HOME:-}" || ! -x "${JAVA_HOME:-}/bin/java" ]]; then
    for candidate in \
        /var/lib/flatpak/app/com.google.AndroidStudio/current/active/files/extra/jbr \
        /opt/android-studio/jbr \
        "$HOME/android-studio/jbr"; do
        if [[ -x "$candidate/bin/java" ]]; then export JAVA_HOME="$candidate"; break; fi
    done
fi
[[ -x "${JAVA_HOME:-}/bin/java" ]] || die "No JDK found. Set JAVA_HOME (JDK 17 or newer)."

adb() { "$ADB" -s "$SERIAL" "$@"; }

# --- AVD -----------------------------------------------------------------------------------

# Picks the newest x86_64 Google APIs image (API 33+). Plain google_apis images trust the
# host's adb key; Play Store images ask once, which ensure_authorized handles.
find_system_image() {
    local best="" api tag dir
    for dir in "$SDK"/system-images/android-*/*/x86_64; do
        [[ -f "$dir/system.img" ]] || continue
        api="$(basename "$(dirname "$(dirname "$dir")")")"; api="${api#android-}"
        tag="$(basename "$(dirname "$dir")")"
        [[ "$api" =~ ^[0-9]+$ && "$api" -ge 33 ]] || continue
        [[ "$tag" == google_apis || "$tag" == google_apis_playstore ]] || continue
        local bonus=0
        [[ "$tag" == google_apis ]] && bonus=1
        local rank=$((api * 10 + bonus))
        if [[ -z "$best" || "$rank" -gt "${best%%:*}" ]]; then best="$rank:${dir#"$SDK"/}"; fi
    done
    [[ -n "$best" ]] && echo "${best#*:}"
}

create_avd() {
    local image tag api
    image="$(find_system_image)" || true
    [[ -n "$image" ]] || die "No x86_64 Google APIs system image (API 33+) installed. Add one in Android Studio's SDK Manager."
    tag="$(basename "$(dirname "$image")")"
    api="$(basename "$(dirname "$(dirname "$image")")")"
    log "Creating test AVD $AVD_NAME from $image"
    mkdir -p "$AVD_HOME/$AVD_NAME.avd"
    cat > "$AVD_HOME/$AVD_NAME.ini" <<EOF
avd.ini.encoding=UTF-8
path=$AVD_HOME/$AVD_NAME.avd
path.rel=avd/$AVD_NAME.avd
target=$api
EOF
    cat > "$AVD_HOME/$AVD_NAME.avd/config.ini" <<EOF
AvdId=$AVD_NAME
avd.ini.displayname=Tekisuto Test
abi.type=x86_64
hw.cpu.arch=x86_64
hw.cpu.ncore=4
hw.ramSize=3072
vm.heapSize=512
disk.dataPartition.size=6G
hw.lcd.width=$WIDTH
hw.lcd.height=$HEIGHT
hw.lcd.density=420
hw.keyboard=yes
hw.mainKeys=no
hw.gpu.enabled=yes
hw.camera.back=emulated
hw.camera.front=none
hw.audioInput=no
hw.sdCard=no
PlayStore.enabled=$([[ "$tag" == google_apis_playstore ]] && echo true || echo false)
image.sysdir.1=$image/
tag.id=$tag
showDeviceFrame=no
EOF
}

# --- Emulator ------------------------------------------------------------------------------

EMULATOR_PID=""

# Settings changed on the device, as "namespace key original-value" lines, restored on exit.
SAVED_SETTINGS=()

setting() { adb shell settings get "$1" "$2" 2>/dev/null | tr -d '\r'; }

# Records a setting's current value so cleanup can put it back, then sets it (if a value is given).
save_setting() {
    local namespace=$1 key=$2 original
    original="$(setting "$namespace" "$key")"
    SAVED_SETTINGS+=("$namespace $key ${original:-null}")
    if [[ $# -ge 3 ]]; then adb shell settings put "$namespace" "$key" "$3"; fi
}

restore_settings() {
    local entry namespace key original
    for entry in "${SAVED_SETTINGS[@]}"; do
        read -r namespace key original <<<"$entry"
        if [[ "$original" == null ]]; then
            adb shell settings delete "$namespace" "$key" >/dev/null 2>&1 || true
        else
            adb shell settings put "$namespace" "$key" "$original" >/dev/null 2>&1 || true
        fi
    done
    SAVED_SETTINGS=()
}

# Takes Tekisuto's service out of the enabled list (after an interrupted run), keeping the rest.
remove_our_service() {
    local services remaining
    services="$(setting secure enabled_accessibility_services)"
    [[ ":$services:" == *":$OUR_SERVICE:"* ]] || return 0
    remaining="$(tr ':' '\n' <<<"$services" | grep -vxF "$OUR_SERVICE" | paste -sd: - || true)"
    if [[ -z "$remaining" ]]; then
        adb shell settings delete secure enabled_accessibility_services >/dev/null
    else
        adb shell settings put secure enabled_accessibility_services "$remaining"
    fi
}

cleanup() {
    if [[ ${#SAVED_SETTINGS[@]} -gt 0 ]]; then
        log "Restoring device settings"
        remove_our_service || true
        restore_settings
    fi
    if [[ -n "$EMULATOR_PID" && "$KEEP_EMULATOR" == false ]]; then
        log "Shutting down the emulator"
        adb emu kill >/dev/null 2>&1 || true
        wait "$EMULATOR_PID" 2>/dev/null || true
    fi
}
trap cleanup EXIT

# Sends one command to the emulator console (telnet protocol on $PORT).
console() {
    local token
    token="$(cat "$HOME/.emulator_console_auth_token" 2>/dev/null || true)"
    exec 3<>"/dev/tcp/127.0.0.1/$PORT"
    sleep 0.5
    printf 'auth %s\n%s\nquit\n' "$token" "$1" >&3
    timeout 5 cat <&3 >/dev/null || true
    exec 3>&-
}

# Taps the screen through the console, which works before adb is authorized.
console_tap() {
    local x=$(( $1 * 32767 / WIDTH )) y=$(( $2 * 32767 / HEIGHT ))
    console "event send EV_ABS:ABS_MT_TRACKING_ID:7 EV_ABS:ABS_MT_POSITION_X:$x EV_ABS:ABS_MT_POSITION_Y:$y EV_ABS:ABS_MT_PRESSURE:50 EV_KEY:BTN_TOUCH:1 EV_SYN:0:0"
    console "event send EV_ABS:ABS_MT_TRACKING_ID:-1 EV_KEY:BTN_TOUCH:0 EV_SYN:0:0"
}

# Play Store images ignore the key the emulator passes in and show "Allow USB debugging?".
# Ticks "Always allow" and taps Allow (positions for the 1080x2400 test AVD). The approval is
# stored in the AVD's data, so this only happens on its first boot.
ensure_authorized() {
    local state
    for _ in $(seq 1 60); do
        state="$("$ADB" devices | awk -v s="$SERIAL" '$1 == s { print $2 }')"
        case "$state" in
            device) return 0 ;;
            unauthorized)
                log "Approving this computer's adb key on the test emulator"
                console_tap 148 1233
                sleep 1
                console_tap 893 1398
                sleep 3 ;;
            *) sleep 3 ;;
        esac
    done
    die "The emulator never accepted adb (state: ${state:-missing}). Run with --window and tap Allow."
}

start_emulator() {
    if "$ADB" devices | grep -q "^$SERIAL[[:space:]]"; then
        log "Reusing the emulator already running as $SERIAL"
        return
    fi
    [[ -f "$AVD_HOME/$AVD_NAME.avd/config.ini" ]] || create_avd

    local args=(-avd "$AVD_NAME" -port "$PORT" -gpu "$GPU" -no-audio -no-boot-anim -no-snapshot)
    [[ "$SHOW_WINDOW" == true ]] || args+=(-no-window)
    mkdir -p app/build/outputs
    log "Booting $AVD_NAME (gpu=$GPU)"
    "$EMULATOR" "${args[@]}" > app/build/outputs/emulator.log 2>&1 &
    EMULATOR_PID=$!

    for _ in $(seq 1 60); do
        kill -0 "$EMULATOR_PID" 2>/dev/null || die "The emulator exited during boot; see app/build/outputs/emulator.log"
        "$ADB" devices | grep -q "^$SERIAL[[:space:]]" && break
        sleep 2
    done
    ensure_authorized

    log "Waiting for Android to finish booting"
    for _ in $(seq 1 150); do
        [[ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" == 1 ]] && return
        kill -0 "$EMULATOR_PID" 2>/dev/null || die "The emulator exited during boot; see app/build/outputs/emulator.log"
        sleep 2
    done
    die "Timed out waiting for the emulator to boot"
}

use_connected_device() {
    local state
    state="$("$ADB" -s "$SERIAL" get-state 2>/dev/null || true)"
    if [[ "$state" != device && "$SERIAL" == *:* ]]; then
        log "Connecting to $SERIAL"
        "$ADB" connect "$SERIAL" >/dev/null || true
        state="$("$ADB" -s "$SERIAL" get-state 2>/dev/null || true)"
    fi
    [[ "$state" == device ]] || die "$SERIAL isn't connected (state: ${state:-missing}). Pair it with 'adb pair' first."
    log "Using $(adb shell getprop ro.product.manufacturer | tr -d '\r') $(adb shell getprop ro.product.model | tr -d '\r') (Android $(adb shell getprop ro.build.version.release | tr -d '\r'))"

    if adb shell pm path "$APP_ID" >/dev/null 2>&1 && [[ "$RESET_DEBUG_APP" == false ]]; then
        die "The debug build ($APP_ID) is installed on this device. The tests wipe its data and uninstall it afterwards. Rerun with --reset-debug-app if that's fine. (The regular app is never touched.)"
    fi
}

# Waits until the screen is on and unlocked; a secure lock screen needs the owner.
ensure_unlocked() {
    local focus
    adb shell input keyevent KEYCODE_WAKEUP
    adb shell wm dismiss-keyguard >/dev/null 2>&1 || true
    for i in $(seq 1 60); do
        focus="$(adb shell dumpsys window 2>/dev/null | grep -m1 'mCurrentFocus' || true)"
        if ! grep -qiE 'NotificationShade|Keyguard|Bouncer' <<<"$focus"; then return 0; fi
        [[ $i -eq 1 ]] && log "Please unlock the device to continue"
        sleep 2
    done
    die "The device stayed locked"
}

prepare_device() {
    log "Preparing the device (no animations, screen stays on); these settings are restored afterwards"
    save_setting global window_animation_scale 0
    save_setting global transition_animation_scale 0
    save_setting global animator_duration_scale 0
    save_setting system screen_off_timeout 1800000
    save_setting global stay_on_while_plugged_in 7
    # Recorded only: the tests turn accessibility on for Tekisuto's service and back off.
    save_setting secure accessibility_enabled
    remove_our_service
    ensure_unlocked
}

# --- Run -----------------------------------------------------------------------------------

if [[ -n "$DEVICE" ]]; then
    use_connected_device
else
    start_emulator
fi
prepare_device

gradle_args=(:app:connectedDebugAndroidTest)
[[ -n "$TEST_CLASS" ]] && gradle_args+=("-Pandroid.testInstrumentationRunnerArguments.class=$TEST_CLASS")

log "Building and running the instrumented tests"
# Remember where the log starts rather than clearing the device's log.
log_start="$(adb shell "date '+%m-%d %H:%M:%S.000'" | tr -d '\r')"
adb shell rm -rf /data/local/tmp/tekisuto-test-failures || true
rm -rf app/build/outputs/test-failures
status=0
ANDROID_SERIAL="$SERIAL" ./gradlew "${gradle_args[@]}" || status=$?
mkdir -p app/build/outputs
adb logcat -d -T "$log_start" > app/build/outputs/test-logcat.txt 2>/dev/null || true
if adb shell ls /data/local/tmp/tekisuto-test-failures >/dev/null 2>&1; then
    adb pull /data/local/tmp/tekisuto-test-failures app/build/outputs/test-failures >/dev/null 2>&1 || true
fi
adb shell rm -rf /data/local/tmp/tekisuto-test-failures >/dev/null 2>&1 || true

report="app/build/reports/androidTests/connected/debug/index.html"
if [[ $status -eq 0 ]]; then
    log "All instrumented tests passed. Report: $report"
else
    printf '\033[1;31m==>\033[0m Some tests failed. Report: %s\n    Screenshots: app/build/outputs/test-failures/  Logcat: app/build/outputs/test-logcat.txt\n' "$report"
fi
exit $status
