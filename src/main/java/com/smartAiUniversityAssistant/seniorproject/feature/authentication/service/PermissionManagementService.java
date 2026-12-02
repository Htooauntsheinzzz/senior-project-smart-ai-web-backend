package com.smartAiUniversityAssistant.seniorproject.feature.authentication.service;

import com.smartAiUniversityAssistant.seniorproject.feature.authentication.dto.*;
import com.smartAiUniversityAssistant.seniorproject.security.AuthenticatedUser;
import java.util.List;

/** Spec file 63, section 7. */
public interface PermissionManagementService {
    List<AdminPermissionResponse> list(String moduleCode, String search);
    AdminPermissionResponse detail(long id);
    AdminPermissionResponse create(AuthenticatedUser actor, CreatePermissionRequest request);
    AdminPermissionResponse update(AuthenticatedUser actor, long id, UpdatePermissionRequest request);
    void delete(AuthenticatedUser actor, long id);
}
