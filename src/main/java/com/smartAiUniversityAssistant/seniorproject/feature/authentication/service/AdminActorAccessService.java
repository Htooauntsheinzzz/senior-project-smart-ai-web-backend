package com.smartAiUniversityAssistant.seniorproject.feature.authentication.service;

import com.smartAiUniversityAssistant.seniorproject.feature.authentication.entity.AppRole;
import com.smartAiUniversityAssistant.seniorproject.security.AuthenticatedUser;
import java.util.Set;

/**
 * Spec file 63: re-checks, inside the caller's transaction and under the actor's account lock, that the actor may still
 * act (eligible account, same credentials, the permission), and the protection rules of section 5.
 */
public interface AdminActorAccessService {
    record ActorAccess(long userId, boolean superAdmin, Set<String> permissions) {
        public boolean holds(String permission) { return superAdmin || permissions.contains(permission); }
    }

    /** Locks the actor's account; 403 when the actor lost the account, the session's credentials or the permission. */
    ActorAccess require(AuthenticatedUser actor, String permission);

    /** Rule 1 and 4: SUPER_ADMIN only by a Super Admin; a role only if the actor holds all its permissions. */
    void requireAssignable(ActorAccess actor, AppRole role);

    /** Rule 1: an account holding SUPER_ADMIN is changed only by a Super Admin. */
    void requireMayChangeAccount(ActorAccess actor, long targetUserId);

    /** The permission codes a role grants (the whole catalog for SUPER_ADMIN). */
    Set<String> permissionsOfRole(AppRole role);
}
