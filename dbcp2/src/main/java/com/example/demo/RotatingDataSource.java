package com.example.demo;

import org.springframework.jdbc.datasource.AbstractDataSource;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Holds the current pool. On rotation it builds a new pool with the new credentials,
 * swaps it in, and closes the old pool after a grace period.
 */
public class RotatingDataSource extends AbstractDataSource implements CredentialsApplier, AutoCloseable {

    public interface PoolFactory { DataSource create(String user, String pass, int generation) throws Exception; }
    public interface PoolCloser  { void close(DataSource ds) throws Exception; }

    private final PoolFactory factory;
    private final PoolCloser closer;
    private final long graceSeconds;
    private final AtomicReference<DataSource> current = new AtomicReference<>();
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "pool-closer");
        t.setDaemon(true);
        return t;
    });
    private int generation = 0;

    public RotatingDataSource(PoolFactory factory, PoolCloser closer, long graceSeconds,
                              String initialUser, String initialPass) throws Exception {
        this.factory = factory;
        this.closer = closer;
        this.graceSeconds = graceSeconds;
        current.set(factory.create(initialUser, initialPass, generation));
    }

    @Override public Connection getConnection() throws SQLException { return current.get().getConnection(); }
    @Override public Connection getConnection(String u, String p) throws SQLException { return current.get().getConnection(u, p); }

    @Override
    public synchronized void apply(String user, String pass) {
        try {
            DataSource next = factory.create(user, pass, ++generation);
            DataSource old = current.getAndSet(next);
            scheduler.schedule(() -> {
                try { closer.close(old); } catch (Exception ignored) { }
            }, graceSeconds, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new IllegalStateException("Could not build pool with rotated Vault credentials", e);
        }
    }

    @Override
    public void close() throws Exception {
        scheduler.shutdownNow();
        closer.close(current.get());
    }
}
