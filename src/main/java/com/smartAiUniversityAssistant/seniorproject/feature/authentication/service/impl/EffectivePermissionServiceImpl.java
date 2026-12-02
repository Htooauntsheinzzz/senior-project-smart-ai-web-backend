package com.smartAiUniversityAssistant.seniorproject.feature.authentication.service.impl;

import com.smartAiUniversityAssistant.seniorproject.feature.authentication.entity.AppRole;
import com.smartAiUniversityAssistant.seniorproject.feature.authentication.repository.*;
import com.smartAiUniversityAssistant.seniorproject.feature.authentication.service.EffectivePermissionService;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EffectivePermissionServiceImpl implements EffectivePermissionService {
    private final AppPermissionRepository permissions;
    private final AppRolePermissionRepository rolePermissions;
    private final AppUserRoleRepository userRoles;

    public EffectivePermissionServiceImpl(AppPermissionRepository permissions, AppRolePermissionRepository rolePermissions,
            AppUserRoleRepository userRoles) {
        this.permissions = permissions;
        this.rolePermissions = rolePermissions;
        this.userRoles = userRoles;
    }

    @Override
    @Transactional(readOnly = true)
    public Set<String> permissionsOf(long userId, Collection<String> activeRoleCodes) {
        if (activeRoleCodes.contains(AppRole.SUPER_ADMIN))
            return Collections.unmodifiableSortedSet(new TreeSet<>(permissions.findAllCodes()));
        if (activeRoleCodes.isEmpty()) return Collections.emptySortedSet();
        return Collections.unmodifiableSortedSet(new TreeSet<>(rolePermissions.findPermissionCodesByUserId(userId)));
    }

    @Override
    @Transactional(readOnly = true)
    public Set<String> permissionsOf(long userId) {
        return permissionsOf(userId, userRoles.findActiveRoles(userId).stream().map(r -> r.code()).toList());
    }
}
