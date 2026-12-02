package com.smartAiUniversityAssistant.seniorproject.feature.authentication.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Entity @Table(name="app_role_permissions", uniqueConstraints=@UniqueConstraint(name="uk_app_role_permissions",
        columnNames={"role_id","permission_id"}))
@Getter @Setter
public class AppRolePermission {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) @Column(name="id") private Long id;
    @ManyToOne(fetch=FetchType.LAZY, optional=false) @JoinColumn(name="role_id", nullable=false) private AppRole role;
    @ManyToOne(fetch=FetchType.LAZY, optional=false) @JoinColumn(name="permission_id", nullable=false) private AppPermission permission;
    @Column(name="granted_at", nullable=false) private LocalDateTime grantedAt;
    @Column(name="granted_by") private Long grantedBy;
}
