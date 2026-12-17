package edu.demo.model;

public record Identity(
        User user,
        String csrfToken,
        long expiresAt,
        String tokenHash,
        String rememberHash
) { }
