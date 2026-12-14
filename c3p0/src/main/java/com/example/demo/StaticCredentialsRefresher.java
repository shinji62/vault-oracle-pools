package com.example.demo;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.vault.core.VaultOperations;
import org.springframework.vault.support.VaultResponse;

/**
 * Static-role mode: the Oracle user never changes, Vault only rotates its password every
 * rotation_period. A static role has no lease, so Spring Cloud Vault never refreshes it; this
 * re-reads database/static-creds/&lt;role&gt; when the reported ttl runs out.
 * Open sessions survive a password change because Oracle checks the password only at login.
 */
@Component
@Profile("!local")
@ConditionalOnProperty(name = "spring.cloud.vault.database.static-role", havingValue = "true")
public class StaticCredentialsRefresher {

    private static final Logger log = LoggerFactory.getLogger(StaticCredentialsRefresher.class);

    private final VaultOperations vault;
    private final CredentialsApplier applier;
    private final String path;
    private volatile String currentPassword;
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "static-creds-refresher");
        t.setDaemon(true);
        return t;
    });

    public StaticCredentialsRefresher(VaultOperations vault,
                                      CredentialsApplier applier,
                                      @Value("${spring.datasource.password}") String initialPassword,
                                      @Value("${spring.cloud.vault.database.backend:database}") String backend,
                                      @Value("${spring.cloud.vault.database.role}") String role) {
        this.vault = vault;
        this.applier = applier;
        this.currentPassword = initialPassword;
        this.path = backend + "/static-creds/" + role;
    }

    @PostConstruct
    void start() {
        scheduler.schedule(this::refresh, 1, TimeUnit.SECONDS);
    }

    @PreDestroy
    void stop() {
        scheduler.shutdownNow();
    }

    private void refresh() {
        long nextSeconds = 5;
        try {
            VaultResponse response = vault.read(path);
            Map<String, Object> data = response == null ? null : response.getData();
            if (data != null) {
                String user = (String) data.get("username");
                String pass = (String) data.get("password");
                long ttl = ((Number) data.get("ttl")).longValue();
                if (user != null && pass != null && !pass.equals(currentPassword)) {
                    applier.apply(user, pass);
                    currentPassword = pass;
                    log.info("Applied rotated Vault DB password for user {}", user);
                }
                // Read again just after the next rotation; if Vault has not rotated yet the
                // password is unchanged and we retry shortly.
                nextSeconds = Math.max(1, ttl + 1);
            }
        } catch (RuntimeException e) {
            log.warn("Could not read {}: {}", path, e.getMessage());
        }
        scheduler.schedule(this::refresh, nextSeconds, TimeUnit.SECONDS);
    }
}
