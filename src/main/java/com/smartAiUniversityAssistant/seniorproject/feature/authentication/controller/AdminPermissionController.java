package com.smartAiUniversityAssistant.seniorproject.feature.authentication.controller;

import com.smartAiUniversityAssistant.seniorproject.feature.authentication.dto.*;
import com.smartAiUniversityAssistant.seniorproject.feature.authentication.service.PermissionManagementService;
import com.smartAiUniversityAssistant.seniorproject.security.AuthenticatedUser;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/** Spec file 63, section 7. */
@RestController
@RequestMapping("/api/v1/admin/permissions")
public class AdminPermissionController {
    private final PermissionManagementService permissions;

    public AdminPermissionController(PermissionManagementService permissions) { this.permissions = permissions; }

    @GetMapping
    public ResponseEntity<List<AdminPermissionResponse>> list(@RequestParam(required = false) String moduleCode,
            @RequestParam(required = false) String search) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(permissions.list(moduleCode, search));
    }

    @GetMapping("/{id:\\d+}")
    public ResponseEntity<AdminPermissionResponse> detail(@PathVariable long id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(permissions.detail(id));
    }

    @PostMapping
    public ResponseEntity<AdminPermissionResponse> create(@AuthenticationPrincipal AuthenticatedUser actor,
            @Valid @RequestBody CreatePermissionRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
                .body(permissions.create(actor, request));
    }

    @PutMapping("/{id:\\d+}")
    public ResponseEntity<AdminPermissionResponse> update(@AuthenticationPrincipal AuthenticatedUser actor,
            @PathVariable long id, @Valid @RequestBody UpdatePermissionRequest request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(permissions.update(actor, id, request));
    }

    @DeleteMapping("/{id:\\d+}")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal AuthenticatedUser actor, @PathVariable long id) {
        permissions.delete(actor, id);
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }
}
