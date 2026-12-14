#!/usr/bin/env bash
# Starts an API 35 emulator on a GitHub Linux runner (they have KVM) and waits until it has booted.
# Used by CI's emulator job (ci.yml) and the baseline profile recording (baseline-profile.yml).
# Adds platform-tools (adb) to the job's PATH for the steps after it.
set -euo pipefail
# GitHub's Linux runners have KVM; let the runner's user open it.
echo 'KERNEL=="kvm", GROUP="kvm", MODE="0666", OPTIONS+="static_node=kvm"' | sudo tee /etc/udev/rules.d/99-kvm4all.rules > /dev/null
sudo udevadm control --reload-rules
sudo udevadm trigger --name-match=kvm
# trigger returns before udev applies the rule; wait for it, and open it by hand if not.
sudo udevadm settle
if [ -e /dev/kvm ] && [ ! -w /dev/kvm ]; then sudo chmod 666 /dev/kvm; fi
ls -l /dev/kvm || true
[ -w /dev/kvm ] || { echo "::error::No KVM on this runner, so no emulator."; exit 1; }
image="system-images;android-35;google_apis;x86_64"
tools="$ANDROID_HOME/cmdline-tools/latest/bin"
(yes || true) | timeout 900 "$tools/sdkmanager" --install emulator platform-tools "$image" > /dev/null
# avdmanager and the emulator look for AVDs in different folders by default: name one for both.
export ANDROID_AVD_HOME="$RUNNER_TEMP/avd"
mkdir -p "$ANDROID_AVD_HOME"
echo no | "$tools/avdmanager" create avd --force -n smoke -k "$image" -d pixel_6 > /dev/null
emu="$ANDROID_HOME/emulator/emulator"
"$emu" -list-avds
"$emu" -accel-check || true
"$emu" -avd smoke -no-window -no-audio -no-boot-anim -no-snapshot \
  -gpu swiftshader_indirect -memory 4096 -cores 2 > "$RUNNER_TEMP/emulator.log" 2>&1 &
pid=$!
echo "$ANDROID_HOME/platform-tools" >> "$GITHUB_PATH"
adb="$ANDROID_HOME/platform-tools/adb"
booted() { [ "$(timeout 10 "$adb" shell getprop sys.boot_completed 2> /dev/null | tr -d '\r')" = 1 ]; }
# Up to 10 minutes; stop at once (with its log) if the emulator quits.
for _ in $(seq 1 120); do
  booted && break
  if ! kill -0 "$pid" 2> /dev/null; then
    echo "::error::The emulator quit while starting."; tail -40 "$RUNNER_TEMP/emulator.log"; exit 1
  fi
  sleep 5
done
booted || { echo "::error::The emulator didn't start in 10 minutes."; tail -40 "$RUNNER_TEMP/emulator.log"; exit 1; }
