package com.smartAiUniversityAssistant.seniorproject.feature.authentication.service.impl;

import com.smartAiUniversityAssistant.seniorproject.feature.authentication.dto.*;
import com.smartAiUniversityAssistant.seniorproject.feature.authentication.entity.AppPermission;
import com.smartAiUniversityAssistant.seniorproject.feature.authentication.exception.RoleManagementFailure;
import com.smartAiUniversityAssistant.seniorproject.feature.authentication.repository.*;
import com.smartAiUniversityAssistant.seniorproject.feature.authentication.service.*;
import com.smartAiUniversityAssistant.seniorproject.security.AuthenticatedUser;
import java.time.*;
import java.util.*;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Spec file 63, section 7. System permissions (the ones the backend checks) keep their code and module and cannot be
 * deleted. A custom permission opens no API until a later feature spec names it.
 */
@Service
public class PermissionManagementServiceImpl implements PermissionManagementService {
    private static final String VIEW = "hasAnyAuthority('ROLE_SUPER_ADMIN','ROLE_VIEW','ROLE_MANAGE')";
    private static final String MANAGE = "hasAnyAuthority('ROLE_SUPER_ADMIN','ROLE_MANAGE')";
    private final AppPermissionRepository permissions;
    private final AppRolePermissionRepository rolePermissions;
    private final AdminActorAccessService access;
    private final Clock clock;

    public PermissionManagementServiceImpl(AppPermissionRepository permissions, AppRolePermissionRepository rolePermissions,
            AdminActorAccessService access, Clock clock) {
        this.permissions = permissions;
        this.rolePermissions = rolePermissions;
        this.access = access;
        this.clock = clock;
    }

    @Override
    @PreAuthorize(VIEW)
    @Transactional(readOnly = true, timeout = 15)
    public List<AdminPermissionResponse> list(String moduleCode, String search) {
        String needle = search == null || search.isBlank() ? null : search.trim().toLowerCase(Locale.ROOT);
        Map<Long, Long> counts = counts();
        return permissions.findAllOrdered().stream()
                .filter(p -> moduleCode == null || moduleCode.isBlank() || p.getModuleCode().equals(moduleCode.trim()))
                .filter(p -> needle == null || p.getPermissionCode().toLowerCase(Locale.ROOT).contains(needle)
                        || p.getPermissionName().toLowerCase(Locale.ROOT).contains(needle))
                .map(p -> response(p, counts.getOrDefault(p.getId(), 0L))).toList();
    }

    @Override
    @PreAuthorize(VIEW)
    @Transactional(readOnly = true, timeout = 15)
    public AdminPermissionResponse detail(long id) {
        AppPermission permission = permissions.findById(id).orElseThrow(PermissionManagementServiceImpl::notFound);
        return response(permission, rolePermissions.countRolesByPermissionId(id));
    }

    @Override
    @PreAuthorize(MANAGE)
    @Transactional(timeout = 15)
    public AdminPermissionResponse create(AuthenticatedUser actor, CreatePermissionRequest request) {
        access.require(actor, "ROLE_MANAGE");
        String name = trimmedName(request.name());
        if (permissions.existsByPermissionCode(request.code())) throw codeExists();
        var permission = new AppPermission();
        permission.setPermissionCode(request.code());
        permission.setPermissionName(name);
        permission.setDescription(blankToNull(request.description()));
        permission.setModuleCode(request.moduleCode());
        permission.setSystem(false);
        permission.setSortOrder(permissions.findAllOrdered().stream().mapToInt(AppPermission::getSortOrder).max().orElse(0) + 10);
        permission.setCreatedAt(now());
        permission.setCreatedBy(actor.userId());
        try {
            permission = permissions.saveAndFlush(permission);
        } catch (DataIntegrityViolationException exception) {
            throw codeExists();
        }
        return response(permission, 0);
    }

    @Override
    @PreAuthorize(MANAGE)
    @Transactional(timeout = 15)
    public AdminPermissionResponse update(AuthenticatedUser actor, long id, UpdatePermissionRequest request) {
        access.require(actor, "ROLE_MANAGE");
        AppPermission permission = permissions.findByIdForUpdate(id).orElseThrow(PermissionManagementServiceImpl::notFound);
        if (permission.isSystem() && !permission.getModuleCode().equals(request.moduleCode())) throw locked();
        String name = trimmedName(request.name());
        boolean changed = !permission.getPermissionName().equals(name)
                || !Objects.equals(permission.getDescription(), blankToNull(request.description()))
                || !permission.getModuleCode().equals(request.moduleCode());
        if (changed) {
            permission.setPermissionName(name);
            permission.setDescription(blankToNull(request.description()));
            permission.setModuleCode(request.moduleCode());
            permission.setUpdatedAt(now());
            permission.setUpdatedBy(actor.userId());
            permissions.flush();
        }
        return response(permission, rolePermissions.countRolesByPermissionId(id));
    }

    @Override
    @PreAuthorize(MANAGE)
    @Transactional(timeout = 15)
    public void delete(AuthenticatedUser actor, long id) {
        access.require(actor, "ROLE_MANAGE");
        AppPermission permission = permissions.findByIdForUpdate(id).orElseThrow(PermissionManagementServiceImpl::notFound);
        if (permission.isSystem()) throw locked();
        rolePermissions.deleteByPermissionId(id);
        permissions.delete(permission);
        permissions.flush();
    }

    private Map<Long, Long> counts() {
        Map<Long, Long> counts = new HashMap<>();
        for (Object[] row : rolePermissions.countRolesByPermission()) counts.put((Long) row[0], (Long) row[1]);
        return counts;
    }

    private static AdminPermissionResponse response(AppPermission p, long roleCount) {
        return new AdminPermissionResponse(p.getId(), p.getPermissionCode(), p.getPermissionName(), p.getDescription(),
                p.getModuleCode(), p.isSystem(), p.getSortOrder(), roleCount);
    }

    private static String trimmedName(String name) {
        String trimmed = name.trim();
        if (trimmed.length() < 2) throw new RoleManagementFailure(400, "VALIDATION_ERROR", "The request is invalid.");
        return trimmed;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private LocalDateTime now() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }

    private static RoleManagementFailure notFound() {
        return new RoleManagementFailure(404, "PERMISSION_NOT_FOUND", "The requested permission does not exist.");
    }

    private static RoleManagementFailure codeExists() {
        return new RoleManagementFailure(409, "PERMISSION_CODE_EXISTS", "A permission with this code already exists.");
    }

    private static RoleManagementFailure locked() {
        return new RoleManagementFailure(409, "SYSTEM_PERMISSION_LOCKED",
                "A system permission cannot be deleted, and its code and module cannot change.");
    }
}
