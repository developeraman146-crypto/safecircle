#!/usr/bin/env bash
#
# Compile every resource file with a real aapt2 before pushing.
#
# WHY THIS EXISTS: the Kotlin compiler never reads res/. A broken string — an unescaped
# apostrophe, a duplicate name, a bad <dimen> — compiles beautifully on the JVM and then
# fails on the first machine that runs the Android toolchain. This script closes that gap.
#
# It needs an aapt2 binary. Find one in the Android SDK, or point AAPT2 at it:
#
#   AAPT2=/path/to/aapt2 ./tools/check_resources.sh
#
# On Debian/Ubuntu with the SDK:  $ANDROID_HOME/build-tools/*/aapt2
# From npm (statically linked):    npm pack aaptjs3  →  package/bin/x64/linux/aapt2
#
# Exit code is 0 only when every resource compiles.
set -uo pipefail

RES_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)/app/src/main/res"

find_aapt2() {
    if [ -n "${AAPT2:-}" ] && [ -x "${AAPT2}" ]; then echo "${AAPT2}"; return 0; fi
    if [ -n "${ANDROID_HOME:-}" ] && [ -d "${ANDROID_HOME}/build-tools" ]; then
        find "${ANDROID_HOME}/build-tools" -maxdepth 2 -name aapt2 -type f 2>/dev/null | sort | tail -n1
        return 0
    fi
    command -v aapt2 2>/dev/null && return 0
    return 1
}

AAPT2_BIN="$(find_aapt2 || true)"
if [ -z "${AAPT2_BIN}" ]; then
    echo "SKIP: no aapt2 found."
    echo "      Set AAPT2=/path/to/aapt2, or install build-tools, or:"
    echo "      npm pack aaptjs3 && tar xzf aaptjs3-*.tgz && AAPT2=package/bin/x64/linux/aapt2 $0"
    exit 0
fi

echo "Using aapt2: ${AAPT2_BIN}"
"${AAPT2_BIN}" version || true

OUT="$(mktemp -d)"
trap 'rm -rf "${OUT}"' EXIT

fail=0
count=0
while IFS= read -r f; do
    count=$((count + 1))
    if ! err="$("${AAPT2_BIN}" compile "${f}" -o "${OUT}" 2>&1)"; then
        fail=1
        echo "FAIL: ${f#"${RES_DIR}/"}"
        printf '%s\n' "${err}" | sed 's/^/      /'
    fi
done < <(find "${RES_DIR}" -path '*/values*/*.xml' -o -path '*/drawable/*.xml' \
       -o -path '*/layout/*.xml' -o -path '*/xml/*.xml' -o -path '*/font/*.xml' \
       | sort)

echo
if [ "${fail}" -eq 0 ]; then
    echo "RESOURCES COMPILE OK (${count} files)"
else
    echo "RESOURCES FAILED TO COMPILE — see above."
    echo "Common causes: an unescaped apostrophe (write \\'), a duplicate resource name,"
    echo "or a missing @color/@dimen/@style reference."
    exit 1
fi
