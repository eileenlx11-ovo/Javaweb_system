package edu.demo.model;

/** 仅供认证使用，禁止用作响应对象。 */
public record UserCredential(User user, String passwordHash) {
    @Override public String toString() { return "UserCredential[redacted]"; }
}
