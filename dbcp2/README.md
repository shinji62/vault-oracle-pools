# Apache Commons DBCP2

DBCP2 doesn't reliably accept new credentials once initialized, so rotation **swaps the whole pool**.

## How it works

- `RotatingDataSource` holds the current `BasicDataSource` and implements `CredentialsApplier`.
- On rotation it builds a new pool with the new user, switches new `getConnection()` calls to it, and closes the old pool after a 30s grace period so in-flight queries can finish.
- It is an `AbstractDataSource`, so `JdbcTemplate` and JPA use it unchanged.

## Key settings

- `setMaxConnLifetimeMillis(240_000)` is shorter than the Vault `max_ttl` (5m).
- Grace period (`30`) is the last argument in `Dbcp2PoolConfig`. Keep it shorter than the time Vault takes to revoke the old user.

## Files

- `Dbcp2PoolConfig.java`: the pool factory and closer.
- `RotatingDataSource.java`: the swapping wrapper.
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

- Between the swap and revocation, both pools hold connections, so size pools with that in mind.
- Verified against Vault Enterprise 2.2.2 + Oracle Free 23: rotates at `max_ttl` with no restart.
