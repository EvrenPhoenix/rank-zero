#!/usr/bin/env bash
# Blocks commits/PRs that contain secrets. Used by the pre-commit hook (staged
# changes) and by CI (whole tree). Usage: check-secrets.sh [--staged]
set -euo pipefail

PATTERNS=(
  'nvapi-[A-Za-z0-9_-]{20,}'                       # NVIDIA API keys
  '-----BEGIN ([A-Z]+ )?PRIVATE KEY-----'          # PEM private keys
  'gh[pousr]_[A-Za-z0-9]{30,}'                     # GitHub tokens
  'github_pat_[A-Za-z0-9_]{30,}'                   # GitHub fine-grained tokens
  'AIza[0-9A-Za-z_-]{35}'                          # Google API keys
)
FORBIDDEN_FILES='\.(jks|keystore|p12|pem)$|(^|/)\.dev\.vars$|(^|/)\.env$|(^|/)secrets/'

fail=0
if [[ "${1:-}" == "--staged" ]]; then
  files=$(git diff --cached --name-only --diff-filter=ACM)
  content_cmd=(git diff --cached -U0 --no-color)
else
  files=$(git ls-files)
  content_cmd=(git grep -I -n -E)
fi

if echo "$files" | grep -E "$FORBIDDEN_FILES" >/dev/null 2>&1; then
  echo "✖ Refusing secret-bearing files:" >&2
  echo "$files" | grep -E "$FORBIDDEN_FILES" >&2
  fail=1
fi

for p in "${PATTERNS[@]}"; do
  if [[ "${1:-}" == "--staged" ]]; then
    if "${content_cmd[@]}" | grep -E '^\+' | grep -E -- "$p" >/dev/null; then
      echo "✖ Staged change matches secret pattern: $p" >&2; fail=1
    fi
  else
    if "${content_cmd[@]}" -- "$p" -- ':!scripts/check-secrets.sh' ':!.gitleaks.toml' >/dev/null; then
      echo "✖ Tracked file matches secret pattern: $p" >&2
      "${content_cmd[@]}" -l -- "$p" -- ':!scripts/check-secrets.sh' ':!.gitleaks.toml' >&2 || true
      fail=1
    fi
  fi
done

if [[ $fail -ne 0 ]]; then
  echo "Secrets must live in .dev.vars / Wrangler secrets / GitHub Actions secrets. See docs/security.md." >&2
  exit 1
fi
echo "✓ No secrets found."
