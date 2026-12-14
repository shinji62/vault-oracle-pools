# Vault setup for Oracle dynamic credentials

Configures Vault's database secrets engine with the Oracle plugin, a dynamic role (`app-role`), a static role (`app-static`, used by the apps), and an app policy and token.

## Prerequisites

- Vault CLI logged in as an admin.
- Vault Enterprise 2.2.0+ whose license allows the `database` secrets engine. A license with only the `pki-only` module fails with `mounts of type "database" are not supported by license`.
- The plugin release zip (`vault-plugin-database-oracle_<version>_linux_amd64.zip`) extracted, unchanged, into `<plugin_directory>/vault-plugin-database-oracle_<version>_linux_amd64/`. Keep `metadata.json` and its `.sig`: Vault verifies the extracted directory, and a lone binary fails with `extracted artifact directory not found`.
- `APP_STATIC` created with `static-user.sql`. It must be a local PDB user: a common user such as `APP_A` fails with `ORA-65066`.
- Oracle Instant Client on a glibc host. The plugin does not run on Alpine.
- An Oracle user `VAULT_ADMIN` that can create/drop users, kill sessions and read `v$session`. Create it inside the PDB.

## Run

```bash
VAULT_ADMIN_PASSWORD=<password> ./setup.sh   # PLUGIN_VERSION=v0.15.1+ent by default
```

It prints an app token. Export it as `VAULT_TOKEN` before starting any project.

## Files

| File | Purpose |
|---|---|
| `setup.sh` | Registers the plugin, enables `database/`, configures the connection and role, writes the policy, creates a token |
| `creation.sql` | Creates the user, grants `CREATE SESSION` and `SELECT` on `APP_SCHEMA.ORDERS` (replace with your tables) |
| `static-user.sql` | Creates the fixed `APP_STATIC` user for the static role (run it before `setup.sh`) |
| `revocation.sql` | Kills open sessions, then drops the user. Plain `DROP USER` fails with `ORA-01940` while the pool is connected |
| `app-policy.hcl` | Read `database/creds/app-role`, renew/revoke leases, renew own token |

## Test values to change for production

- `default_ttl=1m`, `max_ttl=5m` are for testing rotation. Use something like `1h` / `24h`.
- Replace the `TOKEN` auth with AppRole or Kubernetes auth.
- Replace the admin password and connection URL in `setup.sh`.

## Notes

- Vault-created Oracle users are uppercase, hence `UPPER('{{name}}')` in `revocation.sql`.
- `username_template` stays short because Oracle limits user names to 30 characters before 12.2.
- Verified on Vault Enterprise 2.2.2, plugin 0.15.1+ent, Oracle Free 23 (`FREEPDB1`): the role issues users that can log in.
- `VAULT_ADMIN` also needs `SELECT` on `v_$session`, and the role's `creation.sql` needs the target schema to exist.
- Enterprise plugins are registered by version, not `-sha256`. Registering with a SHA is rejected.
