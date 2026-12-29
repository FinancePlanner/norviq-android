#!/usr/bin/env bash
# Links scripts/pre-commit into this clone's git hooks. Run it once per clone.
set -euo pipefail

cd "$(git rev-parse --show-toplevel)"

hook="$(git rev-parse --git-path hooks)/pre-commit"
if [ -e "$hook" ] && [ ! -L "$hook" ]; then
    echo "install-hooks: $hook exists and is not a link; move it away first." >&2
    exit 1
fi

mkdir -p "$(dirname "$hook")"
ln -sf "$PWD/scripts/pre-commit" "$hook"
echo "Installed $hook"
