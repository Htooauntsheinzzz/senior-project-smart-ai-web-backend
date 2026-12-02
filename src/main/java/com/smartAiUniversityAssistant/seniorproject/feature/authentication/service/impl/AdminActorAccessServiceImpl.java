package com.smartAiUniversityAssistant.seniorproject.feature.authentication.service.impl;

import com.smartAiUniversityAssistant.seniorproject.feature.authentication.entity.*;
import com.smartAiUniversityAssistant.seniorproject.feature.authentication.exception.RoleManagementFailure;
import com.smartAiUniversityAssistant.seniorproject.feature.authentication.repository.*;
import com.smartAiUniversityAssistant.seniorproject.feature.authentication.service.*;
import com.smartAiUniversityAssistant.seniorproject.security.*;
import java.time.Clock;
import java.util.*;
import java.util.stream.Collectors;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminActorAccessServiceImpl implements AdminActorAccessService {
    private final AppUserRepository users;
    private final AppUserCredentialsRepository credentials;
    private final AppUserRoleRepository userRoles;
    private final AppRolePermissionRepository rolePermissions;
    private final AppPermissionRepository permissions;
    private final EffectivePermissionService effective;
    private final CredentialPolicy credentialPolicy;
    private final PasswordPolicy passwordPolicy;
    private final Clock clock;

    public AdminActorAccessServiceImpl(AppUserRepository users, AppUserCredentialsRepository credentials,
            AppUserRoleRepository userRoles, AppRolePermissionRepository rolePermissions, AppPermissionRepository permissions,
            EffectivePermissionService effective, CredentialPolicy credentialPolicy, PasswordPolicy passwordPolicy, Clock clock) {
        this.users = users;
        this.credentials = credentials;
        this.userRoles = userRoles;
        this.rolePermissions = rolePermissions;
        this.permissions = permissions;
        this.effective = effective;
        this.credentialPolicy = credentialPolicy;
        this.passwordPolicy = passwordPolicy;
        this.clock = clock;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public ActorAccess require(AuthenticatedUser actor, String permission) {
        AppUser actorUser = users.findByIdForUpdate(actor.userId()).orElseThrow(this::denied);
        AppUserCredentials actorCredential = credentials.findByUserIdForUpdate(actor.userId()).orElseThrow(this::denied);
        if (!credentialPolicy.eligible(actorUser, actorCredential, clock.instant())
                || !passwordPolicy.usableHash(actorCredential.getPasswordHash())
                || !actor.credentialRevision().equals(TokenSupport.digest(actorCredential.getPasswordHash())))
            throw denied();
        if (actorCredential.isForcePasswordChange()) throw new PasswordChangeRequiredException();
        Set<String> roleCodes = userRoles.findActiveRoles(actor.userId()).stream().map(r -> r.code())
                .collect(Collectors.toUnmodifiableSet());
        var access = new ActorAccess(actor.userId(), roleCodes.contains(AppRole.SUPER_ADMIN),
                effective.permissionsOf(actor.userId(), roleCodes));
        if (!access.holds(permission)) throw denied();
        return access;
    }

    @Override
    public void requireAssignable(ActorAccess actor, AppRole role) {
        if (actor.superAdmin()) return;
        if (role.isSuperAdmin()) throw RoleManagementFailure.superAdminRequired();
        if (!actor.permissions().containsAll(permissionsOfRole(role))) throw RoleManagementFailure.permissionNotHeld();
    }

    @Override
    public void requireMayChangeAccount(ActorAccess actor, long targetUserId) {
        if (actor.superAdmin()) return;
        boolean targetIsSuperAdmin = userRoles.findByUserId(targetUserId).stream()
                .anyMatch(assignment -> assignment.getRole().isSuperAdmin());
        if (targetIsSuperAdmin) throw RoleManagementFailure.superAdminRequired();
    }

    @Override
    public Set<String> permissionsOfRole(AppRole role) {
        if (role.isSuperAdmin()) return new TreeSet<>(permissions.findAllCodes());
        return rolePermissions.findByRoleIdWithPermission(role.getId()).stream()
                .map(rp -> rp.getPermission().getPermissionCode()).collect(Collectors.toCollection(TreeSet::new));
    }

    private AccessDeniedException denied() {
        return new AccessDeniedException("The required permission is missing.");
    }
}
