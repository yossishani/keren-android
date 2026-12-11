#!/usr/bin/env bash
# =========================================
# DIRECTION: LOCAL  →→→  PRODUCTION   (the Keren API → https://kerenarbel.com/api/v1/)
# =========================================
#   ./deploy-api.sh          dry run: lists what would change (reads the server, writes nothing)
#   ./deploy-api.sh --run    ships it, then checks the live API answers
#
# Same SiteGround account and key as the yossishani site (it lives in kerenarbel's public_html/yossishani).
# Never shipped: config.local.php (secrets, per machine) and cache/ contents. The first --run creates the server's
# own config.local.php, which only points at WordPress's wp-config.php (the DB login and the write token's AUTH_KEY
# come from there) - nothing secret is copied. An existing one is never touched.
set -euo pipefail

SSH_KEY="$HOME/.ssh/siteground_kerenarbel"
SSH_PORT="18765"
REMOTE="u119-5pdrb7sp3nrd@ssh.kerenarbel.com"
DOCROOT="/home/u119-5pdrb7sp3nrd/www/kerenarbel.com/public_html"
DEST="$DOCROOT/api/v1"
SRC="$(cd "$(dirname "$0")" && pwd)/api"
SSH_CMD="ssh -p $SSH_PORT -i $SSH_KEY -o ControlMaster=auto -o ControlPath=$HOME/.ssh/cm-%r@%h:%p -o ControlPersist=120"

MODE="DRY RUN"; DRY="-n"
[[ "${1:-}" == "--run" ]] && { MODE="LIVE RUN"; DRY=""; }

echo "========================================"
echo "Keren API deploy : $MODE"
echo "  $SRC/"
echo "  -> $REMOTE:$DEST/"
echo "========================================"

# The tests first: a broken API is not shipped (needs the local stack: docker compose up -d).
if [[ -z "${SKIP_TESTS:-}" ]]; then
    echo; echo "Local tests:"
    python3 -I "$(dirname "$0")/tools/api-test.py" | tail -1 | grep -q 'ALL PASSED' \
      || { echo "  tests FAILED - run python3 tools/api-test.py (SKIP_TESTS=1 to override)"; exit 1; }
    echo "  passed"
fi

RSYNC_FILTER=(--exclude='config.local.php' --exclude='.gitignore' --include='cache/' --include='cache/.htaccess' --exclude='cache/*')

echo; echo "Files:"
if ! $SSH_CMD "$REMOTE" "test -d '$DEST'"; then
    # First deploy: the folder does not exist yet. A dry run lists what would go; --run creates it.
    if [[ -n "$DRY" ]]; then
        echo "  $DEST does not exist yet - --run creates it and uploads:"
        rsync -a --dry-run --out-format='    %n' "${RSYNC_FILTER[@]}" "$SRC/" /tmp/keren-api-dry-$$/ ; rm -rf /tmp/keren-api-dry-$$
    else
        $SSH_CMD "$REMOTE" "mkdir -p '$DEST'"
    fi
fi
if $SSH_CMD "$REMOTE" "test -d '$DEST'"; then
    # -i: why each file moves (>f.st = content/size/time). .htaccess files ship: the API's own (routing, denies).
    rsync -avz -i --checksum --no-perms --no-owner --no-group $DRY "${RSYNC_FILTER[@]}" \
      -e "$SSH_CMD" "$SRC/" "$REMOTE:$DEST/"
fi

echo; echo "Server config:"
if $SSH_CMD "$REMOTE" "test -f '$DEST/config.local.php'"; then
    echo "  config.local.php exists on the server - left as it is"
elif [[ -n "$DRY" ]]; then
    echo "  config.local.php missing - --run will create it (points at $DOCROOT/wp-config.php)"
else
    $SSH_CMD "$REMOTE" "cat > '$DEST/config.local.php' && chmod 600 '$DEST/config.local.php'" <<'EOF'
<?php
// The server's own settings (created by deploy-api.sh; never overwritten by it). The DB login and the MCP's write
// token come from WordPress's wp-config.php, two folders up. Add 'admin_token' => '<long random>' here only if
// another client (not the yossishani.com MCP) needs to write.
return [
    'wp_config' => dirname(__DIR__, 2) . '/wp-config.php',
];
EOF
    echo "  config.local.php created"
fi

if [[ -z "$DRY" ]]; then
    echo; echo "Live check:"
    for path in settings "events?limit=1" "articles?limit=1" "podcasts"; do
        code=$(curl -s -o /dev/null -w '%{http_code}' "https://kerenarbel.com/api/v1/$path")
        printf '  %-20s %s\n' "$path" "$code"
    done
fi

echo; echo "========================================"
echo "Done ($MODE)"
echo "========================================"
