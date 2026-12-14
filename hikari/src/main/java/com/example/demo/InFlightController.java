package com.example.demo;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import javax.sql.DataSource;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Test-only, off unless demo.inflight-test=true: unauthenticated, and each call holds a connection for N seconds. */
@RestController
@ConditionalOnProperty(name = "demo.inflight-test", havingValue = "true")
public class InFlightController {

    private final DataSource ds;

    public InFlightController(DataSource ds) {
        this.ds = ds;
    }

    /** Borrow a connection, query, hold it in Java for N seconds, query again on the same connection. */
    @GetMapping("/hold")
    public String hold(@RequestParam(defaultValue = "60") int seconds) {
        try (Connection c = ds.getConnection(); Statement s = c.createStatement()) {
            String before = user(s);
            Thread.sleep(seconds * 1000L);
            String after = user(s);
            return "OK before=" + before + " after=" + after;
        } catch (Exception e) {
            return "FAILED " + e.getClass().getSimpleName() + ": " + firstLine(e);
        }
    }

    /** One server-side call that runs for N seconds on a single connection. */
    @GetMapping("/slow")
    public String slow(@RequestParam(defaultValue = "60") int seconds) {
        try (Connection c = ds.getConnection(); Statement s = c.createStatement()) {
            String before = user(s);
            s.execute("begin dbms_session.sleep(" + seconds + "); end;");
            return "OK before=" + before + " after=" + user(s);
        } catch (Exception e) {
            return "FAILED " + e.getClass().getSimpleName() + ": " + firstLine(e);
        }
    }

    private static String user(Statement s) throws Exception {
        try (ResultSet rs = s.executeQuery("select user from dual")) {
            rs.next();
            return rs.getString(1);
        }
    }

    private static String firstLine(Throwable e) {
        String m = String.valueOf(e.getMessage());
        int i = m.indexOf('\n');
        return i < 0 ? m : m.substring(0, i);
    }
}
