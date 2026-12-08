#!/usr/bin/env bash
# One-time setup after cloning: enables the repo's git hooks (secret scan on commit).
set -euo pipefail
git config core.hooksPath scripts/hooks
echo "Git hooks enabled (scripts/hooks)."
