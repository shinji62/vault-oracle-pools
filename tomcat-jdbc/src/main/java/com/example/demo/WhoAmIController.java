package com.example.demo;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class WhoAmIController {

    private final JdbcTemplate jdbc;

    public WhoAmIController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping("/whoami")
    public String whoami() {
        return jdbc.queryForObject("select user from dual", String.class);
    }
}
