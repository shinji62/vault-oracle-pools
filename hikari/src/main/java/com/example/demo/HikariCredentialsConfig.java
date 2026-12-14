package com.example.demo;

import com.zaxxer.hikari.HikariConfigMXBean;
import com.zaxxer.hikari.HikariDataSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
class HikariCredentialsConfig {

    @Bean
    CredentialsApplier hikariApplier(HikariDataSource ds) {
        return (user, pass) -> {
            HikariConfigMXBean cfg = ds.getHikariConfigMXBean();
            cfg.setUsername(user);
            cfg.setPassword(pass);
            // Retire existing connections as they are returned; new ones use the new credentials.
            if (ds.getHikariPoolMXBean() != null) {
                ds.getHikariPoolMXBean().softEvictConnections();
            }
        };
    }
}
