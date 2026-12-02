package com.smartAiUniversityAssistant.seniorproject.feature.authentication.controller;

import com.smartAiUniversityAssistant.seniorproject.feature.authentication.dto.*;
import com.smartAiUniversityAssistant.seniorproject.feature.authentication.service.RoleManagementService;
import com.smartAiUniversityAssistant.seniorproject.security.AuthenticatedUser;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/** Spec file 63, section 6. */
@RestController
@RequestMapping("/api/v1/admin/roles")
public class AdminRoleController {
    private final RoleManagementService roles;

    public AdminRoleController(RoleManagementService roles) { this.roles = roles; }

    @GetMapping
    public ResponseEntity<List<AdminRoleResponse>> list(@RequestParam(required = false) String search,
            @RequestParam(required = false) Boolean active) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(roles.list(search, active));
    }

    @GetMapping("/{id:\\d+}")
    public ResponseEntity<AdminRoleResponse> detail(@PathVariable long id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(roles.detail(id));
    }

    @PostMapping
    public ResponseEntity<AdminRoleResponse> create(@AuthenticationPrincipal AuthenticatedUser actor,
            @Valid @RequestBody CreateRoleRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore()).body(roles.create(actor, request));
    }

    @PutMapping("/{id:\\d+}")
    public ResponseEntity<AdminRoleResponse> update(@AuthenticationPrincipal AuthenticatedUser actor, @PathVariable long id,
            @Valid @RequestBody UpdateRoleRequest request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(roles.update(actor, id, request));
    }

    @PutMapping("/{id:\\d+}/permissions")
    public ResponseEntity<AdminRoleResponse> permissions(@AuthenticationPrincipal AuthenticatedUser actor,
            @PathVariable long id, @Valid @RequestBody UpdateRolePermissionsRequest request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(roles.replacePermissions(actor, id, request));
    }

    @DeleteMapping("/{id:\\d+}")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal AuthenticatedUser actor, @PathVariable long id) {
        roles.delete(actor, id);
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }
}
