package com.example.demo;

import com.mchange.v2.c3p0.ComboPooledDataSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

@Configuration
class C3p0PoolConfig {

    @Bean(destroyMethod = "close")
    ComboPooledDataSource dataSource(Environment env) throws Exception {
        ComboPooledDataSource ds = new ComboPooledDataSource();
        ds.setDriverClass("oracle.jdbc.OracleDriver");
        ds.setJdbcUrl(env.getRequiredProperty("spring.datasource.url"));
        // injected by Spring Cloud Vault at startup
        ds.setUser(env.getRequiredProperty("spring.datasource.username"));
        ds.setPassword(env.getRequiredProperty("spring.datasource.password"));
        ds.setMaxPoolSize(10);
        ds.setMaxConnectionAge(240);          // seconds, shorter than the Vault max_ttl
        ds.setPreferredTestQuery("SELECT 1 FROM DUAL");
        ds.setTestConnectionOnCheckout(true);
        return ds;
    }

    @Bean
    CredentialsApplier c3p0Applier(ComboPooledDataSource ds) {
        return (user, pass) -> {
            try {
                ds.setUser(user);
                ds.setPassword(pass);
                ds.softResetDefaultUser();    // existing connections close when checked in
            } catch (Exception e) {
                throw new IllegalStateException("Could not apply rotated Vault credentials", e);
            }
        };
    }
}
