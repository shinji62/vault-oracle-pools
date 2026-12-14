# Oracle Universal Connection Pool (UCP)

Rotation **swaps the whole pool**, like the DBCP2 project.

## How it works

- `UcpPoolConfig` builds a UCP `PoolDataSource` per credential generation, wrapped in `RotatingDataSource`.
- On rotation a new pool (`app-pool-<n>`, names must be unique) is created with the new user and switched in. The old pool is destroyed through `UniversalConnectionPoolManagerImpl` after a 30s grace period.

## Key settings

- `setMaxConnectionReuseTime(240)` seconds is shorter than the Vault `max_ttl` (5m).
- `validateConnectionOnBorrow` is on.

## Files

- `UcpPoolConfig.java`: the pool factory and closer.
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

- The UCP artifact name (`ucp11`) and version management vary between Oracle and Boot releases. Check your Boot version.
- The UCP manager may need to be started or the pool created through it. Verify against Oracle's UCP docs.
- Verified against Vault Enterprise 2.2.2 + Oracle Free 23: rotates at `max_ttl` with no restart.

- On rotation the old pool is destroyed only after its borrowed connections are returned (waits up to 10 min). One test run still failed an in-flight query with `UCP-29`; cause not found.
