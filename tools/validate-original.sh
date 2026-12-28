#!/usr/bin/env bash
# Local-only acceptance harness. Retail assets and the Wine reference prefix are never published.
set -euo pipefail
mode=${1:?start, capture, input, relative, collect-save or stop}; shift
if [[ "$mode" == start ]]; then
    reference=$(realpath "${1:?reference capture directory}")
    dat=$(realpath "${2:?exported DAT}")
    out=$(realpath -m "${3:?evidence directory}")
    test -f "$reference/session/clash95.exe"
    test -d "$reference/wine-prefix"
    for rule in CLASH.DAT PRIOR; do
        test -f "$reference/session/STRATEG/$rule" || {
            printf 'Missing original rule file STRATEG/%s in the test reference.\n' "$rule" >&2
            exit 1
        }
    done
    test -f "${dat%.*}.fac"
    mkdir -p "$out"
    if [[ -n $(find "$out" -mindepth 1 -maxdepth 1 -print -quit) ]]; then
        printf 'Evidence directory must be empty; choose a new directory: %s\n' "$out" >&2
        exit 1
    fi
    scratch=${CLASH_EDITOR_RUNTIME_ROOT:-/tmp}
    [[ "$scratch" == /tmp || "$scratch" == /dev/shm ]] || { echo 'Choose /tmp or /dev/shm' >&2; exit 2; }
    if [[ "$scratch" == /dev/shm ]]; then
        [[ $(stat -f -c %T "$scratch") == tmpfs ]] || exit 1
        df --output=size,avail -B1 "$scratch" | awk 'NR==2 { if ($2 - 1073741824 <= $1 / 10) exit 1 }'
    fi
    native=$(mktemp -d "$scratch/clash-editor-validation.XXXXXXXX")
    printf '%s\n' "$native" > "$out/native-session.txt"
    mkdir -p "$native/game/"{save,output,GFX/CACHE,STRATEG} "$native/"{home,run,tmp}
    chmod 700 "$native/run"
    # Select only the program and startup configuration. A reference can contain links to
    # personal saves, output, cached art or tools. Never copy or follow those links.
    for name in clash95.exe CLASH.CFG options.cfg dxcfg.ini default.rec; do
        if [[ -f "$reference/session/$name" ]]; then cp "$reference/session/$name" "$native/game/"; fi
    done
    for name in DATA AVI; do
        if [[ -d "$reference/session/$name" ]]; then ln -s "$(realpath "$reference/session/$name")" "$native/game/$name"; fi
    done
    # These are the game's rules, separate from the numbered scenario DAT/FAC pairs.
    cp "$reference/session/STRATEG/"{CLASH.DAT,PRIOR} "$native/game/STRATEG/"
    cp -a "$reference/wine-prefix" "$native/prefix"
    cp "$dat" "$native/game/save/0.dat"
    cp "${dat%.*}.fac" "$native/game/save/0.fac"
    sha256sum "$dat" "${dat%.*}.fac" > "$out/editor-export.sha256"
    cp "$dat" "$out/editor-export.dat"
    cp "${dat%.*}.fac" "$out/editor-export.fac"
    if [[ "${4:-}" == --matrix ]]; then
        for slot in 3 6; do
            for ext in dat fac; do
                source_file="$(dirname "$dat")/$slot.$ext"
                cp "$source_file" "$native/game/save/$slot.$ext"
                cp "$source_file" "$out/editor-export-$slot.$ext"
                sha256sum "$source_file" >> "$out/editor-export.sha256"
            done
        done
    fi
    test -L "$native/prefix/drive_c/clash"
    ln -sfnT "$native/game" "$native/prefix/drive_c/clash"
    # The original configuration can also address D:\\CLASH. Keep both paths in this session.
    test -d "$native/prefix/dosdevices" && test ! -L "$native/prefix/dosdevices" || exit 1
    ln -sfnT ../drive_c "$native/prefix/dosdevices/d:"
    test "$(realpath "$native/prefix/dosdevices/d:/clash/save")" = "$native/game/save"
    sha256sum /mnt/c/clash/clash95.exe "$native/game/clash95.exe" > "$out/executable.sha256"
    cmp /mnt/c/clash/clash95.exe "$native/game/clash95.exe"
    # Choose an unused explicit display; -displayfd cannot create sockets reliably on WSLg.
    number=245
    while [[ -e /tmp/.X${number}-lock || -e /tmp/.X11-unix/X$number ]] || DISPLAY=":$number" xdpyinfo >/dev/null 2>&1; do number=$((number + 1)); done
    export HOME="$native/home" TMPDIR="$native/tmp" XDG_RUNTIME_DIR="$native/run" XDG_CACHE_HOME="$native/home/.cache"
    xvfb_args=()
    if [[ "$scratch" == /dev/shm ]]; then xvfb_args+=(-nolock); fi
    Xvfb ":$number" "${xvfb_args[@]}" -screen 0 800x600x24 -nolisten tcp >"$out/xvfb.log" 2>&1 &
    printf '%s\n' "$!" > "$out/xvfb.pid"
    export DISPLAY=":$number"
    for attempt in {1..50}; do xdpyinfo >/dev/null 2>&1 && break; sleep 0.2; done
    xdpyinfo >/dev/null
    kill -0 "$(cat "$out/xvfb.pid")"
    printf '%s\n' "$number" > "$out/display-number"
    export WINEPREFIX="$native/prefix" WINEARCH=win32 WINEDEBUG=-all
    # Audio stays silent and the original game's binary remains unmodified.
    export WINEDLLOVERRIDES='ddraw=b;winepulse.drv,winealsa.drv='
    printf 'export DISPLAY=%q WINEPREFIX=%q WINEARCH=win32 WINEDEBUG=-all WINEDLLOVERRIDES=%q\n' "$DISPLAY" "$WINEPREFIX" "$WINEDLLOVERRIDES" > "$out/environment.sh"
    printf 'export HOME=%q TMPDIR=%q XDG_RUNTIME_DIR=%q XDG_CACHE_HOME=%q\n' "$HOME" "$TMPDIR" "$XDG_RUNTIME_DIR" "$XDG_CACHE_HOME" >> "$out/environment.sh"
    cd "$native/game"
    setsid wine explorer /desktop=ClashOriginal,640x480 'C:\clash\clash95.exe' > "$out/wine.log" 2>&1 < /dev/null &
    printf '%s\n' "$!" > "$out/wine.pid"
    printf 'original_started=%s\nnative_session=%s\ndisplay=%s\n' "$(date -u +%FT%TZ)" "$native" "$DISPLAY"
    exit
fi
out=$(realpath "${1:?evidence directory}"); shift
source "$out/environment.sh"
case "$mode" in
    capture)
        name=${1:-frame}
        [[ "$name" =~ ^[A-Za-z0-9_-]+$ ]]
        import -window root "$out/$name.png"
        xwininfo -root -tree > "$out/$name.windows.txt"
        printf '%s\n' "$out/$name.png"
        ;;
    input)
        printf '%s input' "$(date -u +%FT%TZ)" >> "$out/input.log"
        printf ' %q' "$@" >> "$out/input.log"
        printf '\n' >> "$out/input.log"
        xdotool "$@"
        ;;
    relative)
        # Original Wine DirectInput consumes relative XTest deltas even when the
        # host cursor is confined. Recentring adds opposite deltas; --sync can
        # wait forever at an edge. Send only the requested relative movement.
        dx=${1:?raw horizontal delta}; dy=${2:?raw vertical delta}
        [[ "$dx" =~ ^-?[0-9]+$ && "$dy" =~ ^-?[0-9]+$ ]]
        (( dx >= -10000 && dx <= 10000 && dy >= -10000 && dy <= 10000 ))
        printf '%s input mousemove_relative -- %d %d sleep 0.15\n' "$(date -u +%FT%TZ)" "$dx" "$dy" >> "$out/input.log"
        xdotool mousemove_relative -- "$dx" "$dy" sleep 0.15
        ;;
    collect-save)
        slot=${1:?physical save slot}; name=${2:?evidence label}
        [[ "$slot" =~ ^[0-9]$ && "$name" =~ ^[A-Za-z0-9_-]+$ ]]
        native=$(cat "$out/native-session.txt")
        [[ "$native" =~ ^/(tmp|dev/shm)/clash-editor-validation\.[a-zA-Z0-9]{8}$ ]]
        test "$(realpath "$native/game/save")" = "$native/game/save"
        cp "$native/game/save/$slot.dat" "$out/$name.dat"
        cp "$native/game/save/$slot.fac" "$out/$name.fac"
        sha256sum "$out/$name.dat" "$out/$name.fac" > "$out/$name.sha256"
        ;;
    stop)
        native=$(cat "$out/native-session.txt")
        [[ "$native" =~ ^/(tmp|dev/shm)/clash-editor-validation\.[a-zA-Z0-9]{8}$ ]]
        pid=$(cat "$out/xvfb.pid")
        number=$(cat "$out/display-number")
        [[ "$pid" =~ ^[1-9][0-9]*$ && "$number" =~ ^[1-9][0-9]*$ ]] || {
            echo 'Invalid recorded Xvfb PID or display; refusing to signal a process.' >&2
            exit 1
        }
        WINEPREFIX="$native/prefix" timeout 10s wineserver -k || true
        xvfb_result=already-stopped
        if [[ -d "/proc/$pid" ]]; then
            executable=$(readlink "/proc/$pid/exe" 2>/dev/null || true)
            xvfb_args=()
            display_matches=false
            if [[ "${executable##*/}" == Xvfb ]] && mapfile -d '' -t xvfb_args < "/proc/$pid/cmdline" 2>/dev/null; then
                for argument in "${xvfb_args[@]}"; do
                    if [[ "$argument" == ":$number" ]]; then display_matches=true; fi
                done
            fi
            if [[ "$display_matches" == true ]]; then
                if kill -- "$pid" 2>/dev/null; then xvfb_result=signal-sent; else xvfb_result=already-stopped; fi
            else
                xvfb_result=ownership-mismatch
                printf 'Recorded PID %s no longer belongs to Xvfb display :%s; left untouched.\n' "$pid" "$number" >&2
            fi
        fi
        # Preserve the original stop checkpoint; subsequent attempts have their own log.
        if [[ ! -e "$out/cleanup.txt" ]]; then
            printf 'stopped=%s\n' "$(date -u +%FT%TZ)" > "$out/cleanup.txt"
        fi
        printf 'attempt=%s xvfb=%s\n' "$(date -u +%FT%TZ)" "$xvfb_result" >> "$out/stop-attempts.log"
        ;;
    *) echo 'Unknown operation' >&2; exit 2;;
esac
