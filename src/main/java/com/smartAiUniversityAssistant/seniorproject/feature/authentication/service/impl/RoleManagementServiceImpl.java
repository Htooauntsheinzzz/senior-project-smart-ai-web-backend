package com.smartAiUniversityAssistant.seniorproject.feature.authentication.service.impl;

import com.smartAiUniversityAssistant.seniorproject.feature.authentication.dto.*;
import com.smartAiUniversityAssistant.seniorproject.feature.authentication.entity.*;
import com.smartAiUniversityAssistant.seniorproject.feature.authentication.exception.RoleManagementFailure;
import com.smartAiUniversityAssistant.seniorproject.feature.authentication.repository.*;
import com.smartAiUniversityAssistant.seniorproject.feature.authentication.service.*;
import com.smartAiUniversityAssistant.seniorproject.security.AuthenticatedUser;
import java.time.*;
import java.util.*;
import java.util.stream.Collectors;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Spec file 63, section 6: role CRUD with the protection rules of section 5. */
@Service
public class RoleManagementServiceImpl implements RoleManagementService {
    private static final String VIEW = "hasAnyAuthority('ROLE_SUPER_ADMIN','ROLE_VIEW','ROLE_MANAGE')";
    private static final String MANAGE = "hasAnyAuthority('ROLE_SUPER_ADMIN','ROLE_MANAGE')";
    private final AppRoleRepository roles;
    private final AppPermissionRepository permissions;
    private final AppRolePermissionRepository rolePermissions;
    private final AppUserRoleRepository userRoles;
    private final AdminActorAccessService access;
    private final Clock clock;

    public RoleManagementServiceImpl(AppRoleRepository roles, AppPermissionRepository permissions,
            AppRolePermissionRepository rolePermissions, AppUserRoleRepository userRoles, AdminActorAccessService access,
            Clock clock) {
        this.roles = roles;
        this.permissions = permissions;
        this.rolePermissions = rolePermissions;
        this.userRoles = userRoles;
        this.access = access;
        this.clock = clock;
    }

    @Override
    @PreAuthorize(VIEW)
    @Transactional(readOnly = true, timeout = 15)
    public List<AdminRoleResponse> list(String search, Boolean active) {
        String needle = search == null || search.isBlank() ? null : search.trim().toLowerCase(Locale.ROOT);
        List<AppRole> found = roles.findAllNotDeleted().stream()
                .filter(r -> active == null || r.isActive() == active)
                .filter(r -> needle == null || r.getRoleCode().toLowerCase(Locale.ROOT).contains(needle)
                        || r.getRoleName().toLowerCase(Locale.ROOT).contains(needle))
                .toList();
        return responses(found);
    }

    @Override
    @PreAuthorize(VIEW)
    @Transactional(readOnly = true, timeout = 15)
    public AdminRoleResponse detail(long id) {
        return responses(List.of(notDeleted(roles.findById(id)))).get(0);
    }

    @Override
    @PreAuthorize(MANAGE)
    @Transactional(timeout = 15)
    public AdminRoleResponse create(AuthenticatedUser actor, CreateRoleRequest request) {
        var actorAccess = access.require(actor, "ROLE_MANAGE");
        String name = request.name().trim();
        if (name.length() < 2) throw validation();
        if (roles.existsByRoleCode(request.code()))
            throw new RoleManagementFailure(409, "ROLE_CODE_EXISTS", "A role with this code already exists.");
        if (roles.existsByRoleName(name))
            throw new RoleManagementFailure(409, "ROLE_NAME_EXISTS", "A role with this name already exists.");
        List<AppPermission> granted = loadPermissions(request.permissionIds());
        requireHeld(actorAccess, granted);
        LocalDateTime now = now();
        var role = new AppRole();
        role.setRoleCode(request.code());
        role.setRoleName(name);
        role.setDescription(blankToNull(request.description()));
        role.setActive(request.active() == null || request.active());
        role.setSystem(false);
        role.setDeleted(false);
        role.setCreatedAt(now);
        role.setCreatedBy(actor.userId());
        try {
            role = roles.saveAndFlush(role);
        } catch (DataIntegrityViolationException exception) {
            throw translate(exception);
        }
        for (AppPermission permission : granted) grant(role, permission, actor.userId(), now);
        rolePermissions.flush();
        return responses(List.of(role)).get(0);
    }

    @Override
    @PreAuthorize(MANAGE)
    @Transactional(timeout = 15)
    public AdminRoleResponse update(AuthenticatedUser actor, long id, UpdateRoleRequest request) {
        var actorAccess = access.require(actor, "ROLE_MANAGE");
        AppRole role = notDeleted(roles.findByIdForUpdate(id));
        if (role.isSuperAdmin()) throw systemRoleLocked();
        String name = request.name().trim();
        if (name.length() < 2) throw validation();
        boolean deactivate = role.isActive() && !request.active();
        if (deactivate && role.isSystem()) throw systemRoleLocked();
        if (deactivate && holdsRole(actorAccess, role)) throw ownRole();
        if (roles.existsByRoleNameAndIdNot(name, id))
            throw new RoleManagementFailure(409, "ROLE_NAME_EXISTS", "A role with this name already exists.");
        boolean changed = !role.getRoleName().equals(name)
                || !Objects.equals(role.getDescription(), blankToNull(request.description()))
                || role.isActive() != request.active();
        if (changed) {
            role.setRoleName(name);
            role.setDescription(blankToNull(request.description()));
            role.setActive(request.active());
            touch(role, actor.userId());
            try {
                roles.flush();
            } catch (DataIntegrityViolationException exception) {
                throw translate(exception);
            }
        }
        return responses(List.of(role)).get(0);
    }

    @Override
    @PreAuthorize(MANAGE)
    @Transactional(timeout = 15)
    public AdminRoleResponse replacePermissions(AuthenticatedUser actor, long id, UpdateRolePermissionsRequest request) {
        var actorAccess = access.require(actor, "ROLE_MANAGE");
        AppRole role = notDeleted(roles.findByIdForUpdate(id));
        if (role.isSuperAdmin()) throw systemRoleLocked();
        if (holdsRole(actorAccess, role)) throw ownRole();
        List<AppPermission> wanted = loadPermissions(request.permissionIds());
        Map<Long, AppRolePermission> current = rolePermissions.findByRoleIdWithPermission(id).stream()
                .collect(Collectors.toMap(rp -> rp.getPermission().getId(), rp -> rp));
        Set<Long> wantedIds = wanted.stream().map(AppPermission::getId).collect(Collectors.toSet());
        List<AppPermission> added = wanted.stream().filter(p -> !current.containsKey(p.getId())).toList();
        List<AppRolePermission> removed = current.values().stream()
                .filter(rp -> !wantedIds.contains(rp.getPermission().getId())).toList();
        requireHeld(actorAccess, added);
        if (!added.isEmpty() || !removed.isEmpty()) {
            LocalDateTime now = now();
            rolePermissions.deleteAll(removed);
            rolePermissions.flush();
            for (AppPermission permission : added) grant(role, permission, actor.userId(), now);
            touch(role, actor.userId());
            rolePermissions.flush();
        }
        return responses(List.of(role)).get(0);
    }

    @Override
    @PreAuthorize(MANAGE)
    @Transactional(timeout = 15)
    public void delete(AuthenticatedUser actor, long id) {
        access.require(actor, "ROLE_MANAGE");
        AppRole role = notDeleted(roles.findByIdForUpdate(id));
        if (role.isSystem() || role.isSuperAdmin()) throw systemRoleLocked();
        long users = userRoles.countActiveUsersByRoleId(id);
        if (users > 0) throw new RoleManagementFailure(409, "ROLE_IN_USE",
                "This role is assigned to " + users + (users == 1 ? " user." : " users."));
        role.setDeleted(true);
        role.setActive(false);
        touch(role, actor.userId());
        roles.flush();
    }

    @Override
    @PreAuthorize("hasAnyAuthority('ROLE_SUPER_ADMIN','USER_VIEW','USER_MANAGE','USER_APPROVE')")
    @Transactional(readOnly = true, timeout = 15)
    public List<AssignableRoleResponse> assignable() {
        return roles.findAllAssignable().stream()
                .map(r -> new AssignableRoleResponse(r.getId(), r.getRoleCode(), r.getRoleName(), r.getDescription(), r.isSystem()))
                .toList();
    }

    private List<AdminRoleResponse> responses(List<AppRole> found) {
        if (found.isEmpty()) return List.of();
        List<AppPermission> catalog = permissions.findAllOrdered();
        Map<Long, Integer> order = new HashMap<>();
        for (int i = 0; i < catalog.size(); i++) order.put(catalog.get(i).getId(), i);
        Map<Long, List<AppPermission>> byRole = new HashMap<>();
        for (AppRolePermission rp : rolePermissions.findByRoleIdInWithPermission(found.stream().map(AppRole::getId).toList()))
            byRole.computeIfAbsent(rp.getRole().getId(), key -> new ArrayList<>()).add(rp.getPermission());
        Map<Long, Long> counts = new HashMap<>();
        for (Object[] row : userRoles.countActiveUsersByRole()) counts.put((Long) row[0], (Long) row[1]);
        return found.stream().map(role -> {
            List<AppPermission> held = role.isSuperAdmin() ? catalog : byRole.getOrDefault(role.getId(), List.of()).stream()
                    .sorted(Comparator.comparing(p -> order.getOrDefault(p.getId(), Integer.MAX_VALUE))).toList();
            return new AdminRoleResponse(role.getId(), role.getRoleCode(), role.getRoleName(), role.getDescription(),
                    role.isActive(), role.isSystem(), role.isSuperAdmin(), counts.getOrDefault(role.getId(), 0L),
                    held.stream().map(p -> new PermissionSummaryResponse(p.getId(), p.getPermissionCode(),
                            p.getPermissionName(), p.getModuleCode())).toList(),
                    instant(role.getCreatedAt()), instant(role.getUpdatedAt()));
        }).toList();
    }

    private List<AppPermission> loadPermissions(List<Long> ids) {
        Set<Long> distinct = new LinkedHashSet<>(ids);
        List<AppPermission> found = permissions.findAllById(distinct);
        if (found.size() != distinct.size())
            throw new RoleManagementFailure(400, "PERMISSION_NOT_FOUND", "A selected permission does not exist.");
        return found;
    }

    private void requireHeld(AdminActorAccessService.ActorAccess actor, Collection<AppPermission> granted) {
        if (actor.superAdmin()) return;
        if (granted.stream().anyMatch(p -> !actor.permissions().contains(p.getPermissionCode())))
            throw RoleManagementFailure.permissionNotHeld();
    }

    private boolean holdsRole(AdminActorAccessService.ActorAccess actor, AppRole role) {
        return !actor.superAdmin() && userRoles.findRoleIdsByUserId(actor.userId()).contains(role.getId());
    }

    private void grant(AppRole role, AppPermission permission, long actorId, LocalDateTime now) {
        var row = new AppRolePermission();
        row.setRole(role);
        row.setPermission(permission);
        row.setGrantedAt(now);
        row.setGrantedBy(actorId);
        rolePermissions.save(row);
    }

    private void touch(AppRole role, long actorId) {
        role.setUpdatedAt(now());
        role.setUpdatedBy(actorId);
    }

    private AppRole notDeleted(Optional<AppRole> role) {
        return role.filter(r -> !r.isDeleted())
                .orElseThrow(() -> new RoleManagementFailure(404, "ROLE_NOT_FOUND", "The requested role does not exist."));
    }

    private RuntimeException translate(DataIntegrityViolationException exception) {
        Throwable cause = exception;
        while (cause != null) {
            if (cause instanceof org.hibernate.exception.ConstraintViolationException violation) {
                if ("uk_app_roles_role_code".equals(violation.getConstraintName()))
                    return new RoleManagementFailure(409, "ROLE_CODE_EXISTS", "A role with this code already exists.");
                if ("uk_app_roles_role_name".equals(violation.getConstraintName()))
                    return new RoleManagementFailure(409, "ROLE_NAME_EXISTS", "A role with this name already exists.");
                break;
            }
            cause = cause.getCause();
        }
        return exception;
    }

    private static RoleManagementFailure systemRoleLocked() {
        return new RoleManagementFailure(409, "SYSTEM_ROLE_LOCKED", "This system role cannot be changed this way.");
    }

    private static RoleManagementFailure ownRole() {
        return new RoleManagementFailure(409, "OWN_ROLE_CHANGE_NOT_ALLOWED",
                "You cannot change the permissions or the status of a role that you hold.");
    }

    private static RoleManagementFailure validation() {
        return new RoleManagementFailure(400, "VALIDATION_ERROR", "The request is invalid.");
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private LocalDateTime now() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }

    private static Instant instant(LocalDateTime value) {
        return value == null ? null : value.toInstant(ZoneOffset.UTC);
    }
}
