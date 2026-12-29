#!/bin/bash
# Sync the public repo tree from the canonical (household) projects.
# Same codebase, no fork: code files are copied verbatim; only
# personal files (local config, keystores, deploy scripts, history
# READMEs, update manifests) are excluded, and the public READMEs /
# docs already in this tree are preserved.
#
# Usage: scripts/sync-from-canonical.sh [workspace-dir]
#   Canonical projects are expected as siblings of this repo:
#   ../navidrome-player  ../navidrome-web-player  ../navidrome-sync-relay
# After syncing, ALWAYS scrub-grep the tree for personal names,
# domains, IPs and emails before publishing. (The GitHub account
# name inside release URLs is the one known, intentional exception.)
set -euo pipefail
cd "$(dirname "$0")/.."
WS="${1:-..}"
for d in navidrome-player navidrome-web-player navidrome-sync-relay; do
  [ -d "$WS/$d" ] || { echo "Missing canonical project: $WS/$d" >&2; exit 1; }
done

rsync -a --delete \
  --exclude 'build/' --exclude '.gradle/' --exclude '.kotlin/' \
  --exclude 'debug.keystore' --exclude 'local.properties' \
  --exclude 'keystore.properties' --exclude 'publish-update.sh' \
  --exclude 'updates/' --exclude 'README.md' --exclude 'build.sh' \
  --exclude '*.apk' --exclude '*.jks' --exclude '*.keystore' \
  --exclude '.env*' --exclude 'google-services.json' \
  "$WS/navidrome-player/" android/

rsync -a --delete \
  --exclude 'README.md' --exclude '.env*' --exclude '*.keystore' \
  --exclude '*.jks' --exclude 'google-services.json' \
  "$WS/navidrome-web-player/" web/

rsync -a --delete \
  --exclude 'node_modules/' --exclude 'data/' --exclude '.env*' \
  --exclude '*.keystore' --exclude '*.jks' --exclude 'google-services.json' \
  --exclude 'README.md' \
  "$WS/navidrome-sync-relay/" relay/

# Failing scrub gate: personal names/domains/IPs/emails must not ship.
# Patterns are split so this script does not match itself; the GitHub
# account name in release URLs is the one intentional exception and is
# filtered out line-wise.
PAT="ed""win|jel""ly|duck""dns|10\.0\.0\.|100\.[0-9]+\.[0-9]+\.[0-9]+|@gma""il\.com|6126 S May"
HITS="$(grep -RInE "$PAT" android web relay docs README.md 2>/dev/null \
  | grep -v 'github.com/epanduro9' || true)"
if [ -n "$HITS" ]; then
  echo "SCRUB GATE FAILED — personal data in public tree:" >&2
  echo "$HITS" >&2
  exit 1
fi
echo "Synced. Scrub gate passed (only intentional GitHub URLs remain)."
