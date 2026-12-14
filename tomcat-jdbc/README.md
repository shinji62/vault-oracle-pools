# Tomcat JDBC pool

Rotated credentials are applied **in place** on the live pool.

## How it works

- `TomcatPoolConfig` builds the `org.apache.tomcat.jdbc.pool.DataSource` from the Vault-injected properties. HikariCP is excluded in `pom.xml` so Boot doesn't pick it.
- On rotation, the applier calls `setUsername/setPassword`, then `getPool().purge()` (closes idle connections) and `purgeOnReturn()` (closes in-use ones when returned).

## Key settings

- `setMaxAge(240_000)` ms is shorter than the Vault `max_ttl` (5m).
- `testOnBorrow` with `SELECT 1 FROM DUAL` discards dead connections on checkout.

## Files

- `TomcatPoolConfig.java`: the pool bean and the `CredentialsApplier`.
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

- Pool options are set in code. `spring.datasource.tomcat.*` properties don't apply to a bean you define yourself.
- Check that `purgeOnReturn()` behaves as you expect on your Tomcat JDBC version.
- Verified against Vault Enterprise 2.2.2 + Oracle Free 23: rotates at `max_ttl` with no restart.
