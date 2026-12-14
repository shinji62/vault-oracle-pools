# HikariCP

Spring Boot's default pool. Rotated credentials are applied **in place**, so there is no pool rebuild.

## How it works

- Spring Cloud Vault injects `spring.datasource.username` and `password` at startup. Boot builds the `HikariDataSource`.
- **Default: static role.** Vault rotates the password of one fixed Oracle user (`app-static`, `spring.cloud.vault.database.static-role: true`). `StaticCredentialsRefresher` re-reads `database/static-creds/app-static` when its `ttl` runs out and applies the new password. Open sessions are not affected, since Oracle checks the password only at login.
- Dynamic role (`role: app-role`, `static-role: false`): `VaultCredentialsRefresher` listens for `SecretLeaseCreatedEvent` on `database/creds/app-role`. On `SecretLeaseExpiredEvent` (at `max_ttl`) it calls `requestRotatingSecret`, because the secret is first requested in RENEW mode and Spring Cloud Vault never fetches a new one on its own.
- `HikariCredentialsConfig` applies new credentials with `HikariConfigMXBean.setUsername/setPassword`, then `softEvictConnections()`. Idle connections close and in-use ones close when returned. New connections use the new user.

## Key settings (`application.yml`)

- `hikari.max-lifetime: 240000` is shorter than the Vault `max_ttl` (5m), so connections are replaced before their user is revoked.
- `spring.cloud.vault.config.lifecycle.*` controls lease renewal.

## Files

- `HikariCredentialsConfig.java`: the `CredentialsApplier` for Hikari.
- `VaultCredentialsRefresher.java`: the lease listener (identical in every project).

## Run

```bash
# 1. Configure Vault (see ../vault-setup/README.md) and export the app token
export VAULT_TOKEN=<token printed by setup.sh>

# 2. Start the app (Oracle on localhost:1521/FREEPDB1, Vault on localhost:8200)
mvn spring-boot:run

# 3. Watch the DB user
while true; do curl -s localhost:8080/whoami; echo; sleep 5; done
```

Expected: `/whoami` always returns `APP_STATIC`. Every `rotation_period` (90s in the test setup) the log shows
`Applied rotated Vault DB password for user APP_STATIC`, with no restart and no failed requests.
With the dynamic role you would see a new `V_XXXXXXXX` user at `max_ttl` instead.

## Caveats

- Static role: in-flight queries survive a rotation (tested with 100s queries). Dynamic role: they fail with `ORA-03113`, because Vault revokes the old user and kills its sessions.
- `/hold` and `/slow` (`InFlightController`) are test endpoints; remove them in a real app.
- Verified against Vault Enterprise 2.2.2 + Oracle Free 23: rotates at `max_ttl` with no restart. Align the Boot and Spring Cloud versions in `pom.xml` with yours.
