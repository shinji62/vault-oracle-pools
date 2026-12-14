package com.example.demo;

import org.apache.commons.dbcp2.BasicDataSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

@Configuration
class Dbcp2PoolConfig {

    @Bean(destroyMethod = "close")
    RotatingDataSource dataSource(Environment env) throws Exception {
        String url = env.getRequiredProperty("spring.datasource.url");
        // injected by Spring Cloud Vault at startup
        String user = env.getRequiredProperty("spring.datasource.username");
        String pass = env.getRequiredProperty("spring.datasource.password");

        return new RotatingDataSource(
                (u, p, gen) -> {
                    BasicDataSource ds = new BasicDataSource();
                    ds.setDriverClassName("oracle.jdbc.OracleDriver");
                    ds.setUrl(url);
                    ds.setUsername(u);
                    ds.setPassword(p);
                    ds.setMaxTotal(10);
                    ds.setMaxConnLifetimeMillis(240_000);   // shorter than the Vault max_ttl
                    ds.setTestOnBorrow(true);
                    ds.setValidationQuery("SELECT 1 FROM DUAL");
                    return ds;
                },
                ds -> ((BasicDataSource) ds).close(),
                30,                            // seconds before the old pool is closed
                user, pass);
    }
}
