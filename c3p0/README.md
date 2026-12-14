# c3p0

Rotated credentials are applied **in place** on the live pool.

## How it works

- `C3p0PoolConfig` builds a `ComboPooledDataSource` from the Vault-injected properties. HikariCP is excluded in `pom.xml`.
- On rotation, the applier calls `setUser/setPassword` then `softResetDefaultUser()`. Existing connections close when they are checked in, and new ones use the new user.

## Key settings

- `setMaxConnectionAge(240)` seconds is shorter than the Vault `max_ttl` (5m).
- `testConnectionOnCheckout` with `SELECT 1 FROM DUAL`.

## Files

- `C3p0PoolConfig.java`: the pool bean and the `CredentialsApplier`.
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

- The c3p0 version in `pom.xml` (`0.10.1`) is pinned by hand. Check the current release.
- Verified against Vault Enterprise 2.2.2 + Oracle Free 23: rotates at `max_ttl` with no restart.
