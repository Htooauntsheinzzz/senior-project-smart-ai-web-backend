package com.smartAiUniversityAssistant.seniorproject.feature.authentication.dto;

import java.time.Instant;
import java.util.List;

/** Spec file 63, section 6.1. */
public record AdminRoleResponse(Long id, String code, String name, String description, boolean active, boolean system,
        boolean allPermissions, long userCount, List<PermissionSummaryResponse> permissions,
        Instant createdAt, Instant updatedAt) {}
