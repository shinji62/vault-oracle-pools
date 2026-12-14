package com.example.demo;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.vault.core.lease.SecretLeaseContainer;
import org.springframework.vault.core.lease.event.SecretLeaseCreatedEvent;
import org.springframework.vault.core.lease.event.SecretLeaseExpiredEvent;

@Component
@ConditionalOnProperty(name = "spring.cloud.vault.database.static-role", havingValue = "false", matchIfMissing = true)
@Profile("!local")
public class VaultCredentialsRefresher {

    private static final Logger log = LoggerFactory.getLogger(VaultCredentialsRefresher.class);

    private final SecretLeaseContainer leaseContainer;
    private final CredentialsApplier applier;
    private final String secretPath;
    private volatile String currentUser;

    public VaultCredentialsRefresher(SecretLeaseContainer leaseContainer,
                                     CredentialsApplier applier,
                                     @Value("${spring.datasource.username}") String initialUser,
                                     @Value("${spring.cloud.vault.database.backend:database}") String backend,
                                     @Value("${spring.cloud.vault.database.role}") String role) {
        this.leaseContainer = leaseContainer;
        this.applier = applier;
        this.currentUser = initialUser;
        this.secretPath = backend + "/creds/" + role;
    }

    @PostConstruct
    void register() {
        leaseContainer.addLeaseListener(event -> {
            if (!secretPath.equals(event.getSource().getPath())) {
                return;
            }
            if (event instanceof SecretLeaseCreatedEvent created) {
                // Fires for the initial secret and for each rotation after max_ttl.
                String user = (String) created.getSecrets().get("username");
                String pass = (String) created.getSecrets().get("password");
                if (user == null || pass == null || user.equals(currentUser)) {
                    return;
                }
                applier.apply(user, pass);
                currentUser = user;
                log.info("Applied rotated Vault DB credentials, new user: {}", user);
            } else if (event instanceof SecretLeaseExpiredEvent) {
                // The DB secret is requested in RENEW mode, which never fetches new credentials after
                // max_ttl. Request a rotating secret: Vault issues a new user and a
                // SecretLeaseCreatedEvent follows, handled above.
                log.warn("Vault lease expired for {}, requesting new credentials", secretPath);
                leaseContainer.requestRotatingSecret(secretPath);
            }
        });
    }
}
