package com.smartAiUniversityAssistant.seniorproject.feature.authentication.dto;

/** Spec file 63, section 7. */
public record AdminPermissionResponse(Long id, String code, String name, String description, String moduleCode,
        boolean system, int sortOrder, long roleCount) {}
