#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ENV_FILE="$ROOT_DIR/.env.deploy"
USERS_FILE="$ROOT_DIR/deploy/authelia/users_database.yml"
SECRETS_DIR="$ROOT_DIR/deploy/secrets"
API_USERNAME="${1:-}"
DB_USERNAME="${2:-}"
DB_PASSWORD="${3:-}"

if [[ "$#" -ne 3 || -z "$API_USERNAME" || -z "$DB_USERNAME" || -z "$DB_PASSWORD" ]]; then
    echo "Usage: $0 <api-username> <postgres-username> <postgres-password>" >&2
    exit 1
fi
if [[ ! "$API_USERNAME" =~ ^[a-zA-Z0-9._-]+$ ]]; then
    echo "API username may contain only letters, digits, dots, underscores and hyphens." >&2
    exit 1
fi
if [[ ! "$DB_USERNAME" =~ ^[a-zA-Z_][a-zA-Z0-9_-]{0,62}$ ]]; then
    echo "PostgreSQL username may contain at most 63 letters, digits, underscores and hyphens." >&2
    exit 1
fi
if [[ "$DB_PASSWORD" == *$'\n'* || "$DB_PASSWORD" == *$'\r'* ]]; then
    echo "PostgreSQL password must not contain newlines." >&2
    exit 1
fi
if [[ -e "$ENV_FILE" || -e "$USERS_FILE" || -e "$SECRETS_DIR" ]]; then
    echo "Deployment configuration already exists; refusing to overwrite it." >&2
    exit 1
fi
for command in docker openssl; do
    command -v "$command" >/dev/null 2>&1 || { echo "Required command not found: $command" >&2; exit 1; }
done

API_PASSWORD="$(openssl rand -hex 24)"
API_DB_PASSWORD="$(openssl rand -hex 32)"
HASH_OUTPUT="$(docker run --rm authelia/authelia:4.39.28 authelia crypto hash generate argon2 --password "$API_PASSWORD")"
API_PASSWORD_HASH="${HASH_OUTPUT#Digest: }"
[[ "$API_PASSWORD_HASH" == '$argon2id$'* ]] || { echo "Could not generate an Argon2id password hash." >&2; exit 1; }

umask 077
mkdir -p "$SECRETS_DIR"
cat > "$ENV_FILE" <<EOF
HTTP_BIND=127.0.0.1
HTTP_PORT=8080
API_IMAGE=nevis-search-api:local
DB_PASSWORD=$API_DB_PASSWORD
AUTHELIA_DB_USERNAME=$DB_USERNAME
JAVA_TOOL_OPTIONS=-Xms256m -Xmx2g
EOF
cat > "$USERS_FILE" <<EOF
users:
  $API_USERNAME:
    disabled: false
    displayname: '$API_USERNAME'
    password: '$API_PASSWORD_HASH'
    email: '$API_USERNAME@localhost'
    groups:
      - 'nevis-users'
EOF
openssl rand -hex 64 > "$SECRETS_DIR/AUTHELIA_STORAGE_ENCRYPTION_KEY"
printf '%s' "$DB_PASSWORD" > "$SECRETS_DIR/AUTHELIA_STORAGE_POSTGRES_PASSWORD"

printf 'API username: %s\nAPI password: %s\n' "$API_USERNAME" "$API_PASSWORD"
printf 'Environment files are ready. Start the stack with Docker Compose.\n'
