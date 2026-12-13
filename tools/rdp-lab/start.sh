#!/usr/bin/env bash
set -euo pipefail

export DISPLAY=:99
Xvfb "$DISPLAY" -screen 0 "${RDP_GEOMETRY:-1280x720}x24" -nolisten tcp &
screen=$!
trap 'kill "$screen" 2>/dev/null || true' EXIT
for attempt in {1..50}; do
    if [[ -S /tmp/.X11-unix/X99 ]]; then
        break
    fi
    sleep 0.1
done

case "${1:-scene}" in
    scene) python3 /opt/rdp-lab/scene.py & ;;
    game) xgalaga -window -nosound & ;;
    *) echo 'Use scene or game.' >&2; exit 2 ;;
esac

# This lab has no user accounts. Publish its port only on host loopback.
freerdp-shadow-cli3 /port:3389 /bind-address:0.0.0.0 /sec:tls -auth
