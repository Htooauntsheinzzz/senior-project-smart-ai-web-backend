package com.smartAiUniversityAssistant.seniorproject.feature.authentication.service;

import com.smartAiUniversityAssistant.seniorproject.feature.authentication.dto.*;
import com.smartAiUniversityAssistant.seniorproject.security.AuthenticatedUser;
import java.util.List;

/** Spec file 63, section 6. */
public interface RoleManagementService {
    List<AdminRoleResponse> list(String search, Boolean active);
    AdminRoleResponse detail(long id);
    AdminRoleResponse create(AuthenticatedUser actor, CreateRoleRequest request);
    AdminRoleResponse update(AuthenticatedUser actor, long id, UpdateRoleRequest request);
    AdminRoleResponse replacePermissions(AuthenticatedUser actor, long id, UpdateRolePermissionsRequest request);
    void delete(AuthenticatedUser actor, long id);
    /** Section 8.2: active, non-deleted roles for the user form. */
    List<AssignableRoleResponse> assignable();
}
