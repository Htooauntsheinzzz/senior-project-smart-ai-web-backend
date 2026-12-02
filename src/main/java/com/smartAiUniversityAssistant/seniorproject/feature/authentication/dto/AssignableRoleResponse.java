package com.smartAiUniversityAssistant.seniorproject.feature.authentication.dto;

/** Spec file 63, section 8.2: a role the user form can offer. */
public record AssignableRoleResponse(Long id, String code, String name, String description, boolean system) {}
