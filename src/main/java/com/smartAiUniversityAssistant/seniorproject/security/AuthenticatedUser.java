package com.smartAiUniversityAssistant.seniorproject.security;
import java.util.Set;
/** {@code permissions}: spec file 63, the effective permission codes at the time of this request. */
public record AuthenticatedUser(long userId, String sessionId, String credentialRevision,
        boolean forcePasswordChange, Set<String> roles, Set<String> permissions) {
    public AuthenticatedUser(long userId, String sessionId, String credentialRevision,
            boolean forcePasswordChange, Set<String> roles) {
        this(userId, sessionId, credentialRevision, forcePasswordChange, roles, Set.of());
    }
    public boolean superAdmin() { return roles.contains("SUPER_ADMIN"); }
    @Override public String toString() { return "AuthenticatedUser[REDACTED]"; }
}
