# Spring Cloud Vault + Oracle rotated credentials, one project per connection pool

| Directory     | Pool                  | How rotated credentials are applied                         |
|---------------|-----------------------|-------------------------------------------------------------|
| `hikari`      | HikariCP              | In place: `HikariConfigMXBean` + `softEvictConnections()`   |
| `tomcat-jdbc` | Tomcat JDBC           | In place: `setUsername/Password` + `purge()`                |
| `c3p0`        | c3p0                  | In place: `setUser/Password` + `softResetDefaultUser()`     |
| `dbcp2`       | Commons DBCP2         | Swap: new pool built, old pool closed after a grace period  |
| `ucp`         | Oracle UCP            | Swap: new pool built, old pool closed after a grace period  |

`vault-setup/` has the Oracle plugin registration, role, policy and token steps.

## Run

```bash
cd vault-setup   # create APP_STATIC first with static-user.sql
VAULT_ADMIN_PASSWORD=<pw> ./setup.sh     # prints a token
export VAULT_TOKEN=<token>
cd ../hikari && mvn spring-boot:run                  # or any other directory
while true; do curl -s localhost:8080/whoami; echo; sleep 5; done
```

Expected (default, static role): `/whoami` always returns `APP_STATIC`; every 90s the log shows
`Applied rotated Vault DB password for user APP_STATIC`, no restart, and in-flight queries survive.
For dynamic users switch to `role: app-role` / `static-role: false`: a new `V_XXXXXXXX` user appears at `max_ttl` (5m).

## Observed behavior (measured)

Setup: role `default_ttl=1m`, `max_ttl=5m` (or `2m` where noted); `/whoami` polled every 10s for 4 to 6 minutes per pool.

| Metric | Observed |
|---|---|
| Lease renewals | every ~40s (a 1m lease renewed at about 2/3 of its life), same `V_` user |
| Rotation moment | ~4m50s after start with `max_ttl=5m`; ~1m50s with `max_ttl=2m` (about 10s before `max_ttl`, from `min-renewal`/`expiry-threshold`) |
| Users seen per run | 2 with `max_ttl=5m` (one rotation); 3 with `max_ttl=2m` (two rotations) |
| Failed or empty `/whoami` polls | 0 of ~36 per run (10s resolution, so a gap shorter than 10s would be missed) |
| Restarts | 0 |
| Time from lease-expired log to `Applied rotated Vault DB credentials` | 40 to 80 ms |

Timeline of one rotation (Hikari, `max_ttl=5m`):

```
t+0:00   Oracle user V_A created, lease 1m, pool uses V_A
t+0:40   lease renewed (repeats every ~40s)
t+4:50   lease reaches max_ttl and expires      -> "Vault lease expired ... requesting new credentials"
t+4:50   Vault creates V_B                      -> "Applied rotated Vault DB credentials, new user: V_B"
t+4:50   pool uses V_B (V_A is revoked by Vault at its lease end; not observed in this test)
```

Per pool, the old user's connections are handled differently:

| Pool | At rotation |
|---|---|
| hikari, tomcat-jdbc, c3p0 | same pool, new credentials; connections that were open at rotation are already dead (see below) |
| dbcp2, ucp | new pool built; old pool closed after a 30s grace period, but its connections are already dead (see below) (dbcp2 logs one harmless `pool-closer` warning) |

The `max-lifetime` of 240s is shorter than `max_ttl` so connections are replaced before their user is revoked.

## Verified

Run against Vault Enterprise 2.2.2 (plugin 0.15.1+ent) and Oracle Free 23, one pool at a time, with
`max_ttl` of 5m or 2m. Every pool switched to a new `V_` user at `max_ttl` without a restart.

- **In-flight work does not survive a rotation (tested, all five pools).** A connection held across the switch fails with `ORA-03113: database connection closed by peer` (ucp: `ORA-17009` for a held statement). Start: 100s `/hold` and `/slow` at t+45s, rotation at ~t+110s with `max_ttl=2m`. New requests keep working. Cause: the app only requests new credentials after the lease has expired, by which time Vault has revoked the old user and killed its sessions, so the dbcp2/ucp grace period cannot help. Fix (not implemented): request new credentials before `max_ttl` and keep the old lease until the old connections drain.

## Password-only rotation (static role)

Instead of a new `V_` user, Vault rotates the password of one fixed Oracle user. Open sessions survive, because Oracle checks the password only at login.

```bash
vault write database/static-roles/app-static db_name=myoracle username=APP_STATIC rotation_period=90s
# app: SPRING_CLOUD_VAULT_DATABASE_ROLE=app-static  SPRING_CLOUD_VAULT_DATABASE_STATIC_ROLE=true
```

A static role has no lease, so `StaticCredentialsRefresher` re-reads `database/static-creds/<role>` when its `ttl` runs out and applies the new password. The dynamic-role `VaultCredentialsRefresher` is switched off by `static-role=true`.

| Check (100s `/hold` and `/slow` across rotations, 90s period) | hikari | tomcat-jdbc | c3p0 | dbcp2 | ucp |
|---|---|---|---|---|---|
| In-flight queries survive | yes | yes | yes | yes | yes in 2 of 3 runs |
| New logins after rotation (ORA-01017 count) | 0 | 0 | 0 | 0 | 0 |

- ucp needed a change: the old pool was destroyed after the 30s grace period, killing its borrowed connections. It now waits until they are returned. One run still failed `/slow` with `UCP-29: Failed to get a connection` and I did not find the cause.
- The user must be a local PDB user. A common user such as `APP_A` fails with `ORA-65066`.
- Vault rotation relies on `ALTER USER`; an open session's `v$session` stays on the old password.
- Each app logs a harmless 403 for `secret/application` and `secret/demo` (no KV mount or policy for them).
- Align the Spring Boot and Spring Cloud versions in each `pom.xml` (`3.5.0` / `2025.0.0`) with the Spring Cloud Vault release you use.
- Vault Enterprise needs a license that allows the `database` engine.

## Security notes

- Never commit a Vault license (`*.hclic`, ignored by `.gitignore`), tokens, or real passwords. Keep the license outside the repo and pass it with `VAULT_LICENSE_PATH`; do not `COPY` it into an image (it stays in the layer).
- Passwords in `local-test/` and `static-user.sql` are throwaway test values for a local container. `setup.sh` takes the admin password from `VAULT_ADMIN_PASSWORD`.
- Run a dev Vault (`-dev`, root token) only on `127.0.0.1` (`-p 127.0.0.1:8200:8200`); never on a shared network.
- The `InFlightController` test endpoints are off unless `demo.inflight-test=true`. They are unauthenticated.
- The app token is read from `VAULT_TOKEN`; the sample policy only allows reading the two DB credential paths and renewing leases.
