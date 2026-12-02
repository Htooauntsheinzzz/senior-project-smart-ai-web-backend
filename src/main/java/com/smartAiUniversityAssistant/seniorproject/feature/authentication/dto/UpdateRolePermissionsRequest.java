package com.smartAiUniversityAssistant.seniorproject.feature.authentication.dto;

import jakarta.validation.constraints.*;
import java.util.List;

public record UpdateRolePermissionsRequest(@NotNull List<@NotNull @Positive Long> permissionIds) {}
