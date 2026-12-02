package com.smartAiUniversityAssistant.seniorproject.security;
import java.util.Set;
/** {@code permissions}: spec file 63, the effective permission codes, read with the roles on every request. */
public record AccountSecuritySnapshot(long userId, boolean eligible, String credentialRevision,
        boolean forcePasswordChange, Set<String> roles, Set<String> permissions) {
    public AccountSecuritySnapshot(long userId, boolean eligible, String credentialRevision,
            boolean forcePasswordChange, Set<String> roles) {
        this(userId, eligible, credentialRevision, forcePasswordChange, roles, Set.of());
    }
    @Override public String toString() { return "AccountSecuritySnapshot[REDACTED]"; }
}
