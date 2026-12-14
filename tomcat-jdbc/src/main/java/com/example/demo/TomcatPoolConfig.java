package com.example.demo;

import org.apache.tomcat.jdbc.pool.DataSource;
import org.apache.tomcat.jdbc.pool.PoolProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

@Configuration
class TomcatPoolConfig {

    @Bean(destroyMethod = "close")
    DataSource dataSource(Environment env) {
        PoolProperties p = new PoolProperties();
        p.setUrl(env.getRequiredProperty("spring.datasource.url"));
        p.setDriverClassName("oracle.jdbc.OracleDriver");
        // injected by Spring Cloud Vault at startup
        p.setUsername(env.getRequiredProperty("spring.datasource.username"));
        p.setPassword(env.getRequiredProperty("spring.datasource.password"));
        p.setMaxActive(10);
        p.setMaxAge(240_000);                 // ms, shorter than the Vault max_ttl
        p.setTestOnBorrow(true);
        p.setValidationQuery("SELECT 1 FROM DUAL");
        return new DataSource(p);
    }

    @Bean
    CredentialsApplier tomcatApplier(DataSource ds) {
        return (user, pass) -> {
            ds.setUsername(user);             // shared with the pool's PoolProperties
            ds.setPassword(pass);
            ds.getPool().purge();             // close idle connections now
            ds.getPool().purgeOnReturn();     // close in-use connections when returned
        };
    }
}
