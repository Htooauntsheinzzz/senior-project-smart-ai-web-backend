package com.smartAiUniversityAssistant.seniorproject.feature.authentication.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/** Spec file 63: one permission of the catalog. System permissions are the ones the backend checks. */
@Entity @Table(name="app_permissions") @Getter @Setter
public class AppPermission {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) @Column(name="id") private Long id;
    @Column(name="permission_code", nullable=false, unique=true, length=60) private String permissionCode;
    @Column(name="permission_name", nullable=false, length=100) private String permissionName;
    @Column(name="description", length=500) private String description;
    @Column(name="module_code", nullable=false, length=50) private String moduleCode;
    @Column(name="is_system", nullable=false) private boolean system;
    @Column(name="sort_order", nullable=false) private int sortOrder;
    @Column(name="created_at", nullable=false) private LocalDateTime createdAt;
    @Column(name="created_by") private Long createdBy;
    @Column(name="updated_at") private LocalDateTime updatedAt;
    @Column(name="updated_by") private Long updatedBy;
}
