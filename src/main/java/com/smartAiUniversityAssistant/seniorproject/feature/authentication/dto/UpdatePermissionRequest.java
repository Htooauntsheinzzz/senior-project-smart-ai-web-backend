package com.smartAiUniversityAssistant.seniorproject.feature.authentication.dto;

import jakarta.validation.constraints.*;

public record UpdatePermissionRequest(
        @NotBlank @Size(min = 2, max = 100) String name,
        @Size(max = 500) String description,
        @NotNull @Pattern(regexp = "^[A-Z][A-Z0-9_]{1,49}$") String moduleCode) {}
