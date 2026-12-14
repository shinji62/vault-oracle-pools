package com.example.demo;

import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/** Test-only: simulates a Vault rotation by swapping between two fixed Oracle users. */
@RestController
@Profile("local")
public class LocalRotateController {

    private final CredentialsApplier applier;
    private boolean onA = true;

    public LocalRotateController(CredentialsApplier applier) {
        this.applier = applier;
    }

    @PostMapping("/test/rotate")
    public synchronized String rotate() {
        onA = !onA;
        applier.apply(onA ? "APP_A" : "APP_B", onA ? "PassA_123" : "PassB_456");
        return "rotated to " + (onA ? "APP_A" : "APP_B");
    }
}
