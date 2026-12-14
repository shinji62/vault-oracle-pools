package com.example.demo;

import oracle.ucp.admin.UniversalConnectionPoolManagerImpl;
import oracle.ucp.jdbc.PoolDataSource;
import oracle.ucp.jdbc.PoolDataSourceFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

@Configuration
class UcpPoolConfig {

    @Bean(destroyMethod = "close")
    RotatingDataSource dataSource(Environment env) throws Exception {
        String url = env.getRequiredProperty("spring.datasource.url");
        // injected by Spring Cloud Vault at startup
        String user = env.getRequiredProperty("spring.datasource.username");
        String pass = env.getRequiredProperty("spring.datasource.password");

        return new RotatingDataSource(
                (u, p, gen) -> {
                    PoolDataSource ds = PoolDataSourceFactory.getPoolDataSource();
                    ds.setConnectionFactoryClassName("oracle.jdbc.pool.OracleDataSource");
                    ds.setURL(url);
                    ds.setUser(u);
                    ds.setPassword(p);
                    ds.setConnectionPoolName("app-pool-" + gen);   // must be unique per pool
                    ds.setMaxPoolSize(10);
                    ds.setMaxConnectionReuseTime(240);             // seconds, shorter than the Vault max_ttl
                    ds.setValidateConnectionOnBorrow(true);
                    return ds;
                },
                ds -> {
                    PoolDataSource old = (PoolDataSource) ds;
                    // destroyConnectionPool also closes borrowed connections, so wait (max 10 min)
                    // until in-flight work on the old pool has finished.
                    for (int i = 0; i < 600 && old.getBorrowedConnectionsCount() > 0; i++) {
                        Thread.sleep(1000);
                    }
                    UniversalConnectionPoolManagerImpl.getUniversalConnectionPoolManager()
                            .destroyConnectionPool(old.getConnectionPoolName());
                },
                30,                                                // seconds before the old pool is closed
                user, pass);
    }
}
