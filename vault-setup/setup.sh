#!/usr/bin/env bash
# Usage: VAULT_ADMIN_PASSWORD=<oracle VAULT_ADMIN password> ./setup.sh   (PLUGIN_VERSION defaults to v0.15.1+ent)
# Requires: Vault Enterprise 2.2.0+ with a license that allows the database secrets engine,
# the vault CLI logged in as an admin, Oracle Instant Client on the Vault host (not Alpine),
# and the plugin release zip extracted to
#   <plugin_directory>/vault-plugin-database-oracle_<version without v>_linux_amd64/
# (the zip contents as-is, including metadata.json and its .sig).
set -euo pipefail
cd "$(dirname "$0")"

PLUGIN_VERSION="${PLUGIN_VERSION:-v0.15.1+ent}"
# Enterprise plugins are registered by version only; passing sha256 is rejected.
vault write sys/plugins/catalog/database/vault-plugin-database-oracle \
  command=vault-plugin-database-oracle version="$PLUGIN_VERSION"
vault secrets enable database || true

vault write database/config/myoracle \
  plugin_name=vault-plugin-database-oracle \
  plugin_version="$PLUGIN_VERSION" \
  allowed_roles=app-role,app-static \
  connection_url='{{username}}/{{password}}@//localhost:1521/FREEPDB1' \
  username='VAULT_ADMIN' \
  password="${VAULT_ADMIN_PASSWORD:?set VAULT_ADMIN_PASSWORD (password of the Oracle VAULT_ADMIN user)}" \
  username_template='V_{{random 8 | uppercase}}'

# Short TTLs for testing. In production use something like 1h / 24h.
vault write database/roles/app-role \
  db_name=myoracle \
  creation_statements=@creation.sql \
  revocation_statements=@revocation.sql \
  default_ttl=1m max_ttl=5m

# Static role (default for the apps): Vault rotates the password of APP_STATIC every rotation_period.
# APP_STATIC must be a local PDB user (see static-user.sql), not a common user (ORA-65066).
vault write database/static-roles/app-static \
  db_name=myoracle username=APP_STATIC rotation_period=90s   # production: 24h or more

vault policy write app-policy app-policy.hcl
# Dev only: prints a token (do not paste it into files or commits). Use AppRole/Kubernetes auth in production.
vault token create -policy=app-policy -ttl=1h -field=token
