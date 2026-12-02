package com.smartAiUniversityAssistant.seniorproject.feature.authentication.dto;

import jakarta.validation.constraints.*;
import java.util.List;

public record CreateRoleRequest(
        @NotNull @Pattern(regexp = "^[A-Z][A-Z0-9_]{2,49}$") String code,
        @NotBlank @Size(min = 2, max = 100) String name,
        @Size(max = 500) String description,
        Boolean active,
        @NotNull List<@NotNull @Positive Long> permissionIds) {}
