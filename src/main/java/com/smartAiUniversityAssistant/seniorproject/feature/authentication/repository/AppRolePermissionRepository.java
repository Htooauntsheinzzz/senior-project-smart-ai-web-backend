package com.smartAiUniversityAssistant.seniorproject.feature.authentication.repository;

import com.smartAiUniversityAssistant.seniorproject.feature.authentication.entity.AppRolePermission;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

public interface AppRolePermissionRepository extends JpaRepository<AppRolePermission, Long> {
    /** Spec file 63, section 2.2: the permissions of a user's active, non-deleted roles (Super Admin handled by the caller). */
    @Query("select distinct p.permissionCode from AppUserRole ur, AppRolePermission rp join rp.permission p "
            + "where ur.role = rp.role and ur.user.id = :userId and ur.role.active = true and ur.role.deleted = false")
    List<String> findPermissionCodesByUserId(@Param("userId") Long userId);

    @Query("select rp from AppRolePermission rp join fetch rp.permission where rp.role.id = :roleId")
    List<AppRolePermission> findByRoleIdWithPermission(@Param("roleId") Long roleId);

    @Query("select rp from AppRolePermission rp join fetch rp.permission where rp.role.id in :roleIds")
    List<AppRolePermission> findByRoleIdInWithPermission(@Param("roleIds") Collection<Long> roleIds);

    @Modifying
    @Query("delete from AppRolePermission rp where rp.permission.id = :permissionId")
    int deleteByPermissionId(@Param("permissionId") Long permissionId);

    @Query("select rp.permission.id, count(rp) from AppRolePermission rp where rp.role.deleted = false group by rp.permission.id")
    List<Object[]> countRolesByPermission();

    @Query("select count(rp) from AppRolePermission rp where rp.permission.id = :permissionId and rp.role.deleted = false")
    long countRolesByPermissionId(@Param("permissionId") Long permissionId);
}
