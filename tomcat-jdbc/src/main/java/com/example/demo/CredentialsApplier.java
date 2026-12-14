package com.example.demo;

/** Pushes rotated Vault credentials into whatever connection pool the app uses. */
public interface CredentialsApplier {
    void apply(String username, String password);
}
