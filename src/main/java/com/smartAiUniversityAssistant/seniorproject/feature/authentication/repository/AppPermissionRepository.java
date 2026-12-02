package com.smartAiUniversityAssistant.seniorproject.feature.authentication.repository;

import com.smartAiUniversityAssistant.seniorproject.feature.authentication.entity.AppPermission;
import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

public interface AppPermissionRepository extends JpaRepository<AppPermission, Long> {
    @Query("select p from AppPermission p order by p.moduleCode, p.sortOrder, p.permissionCode")
    List<AppPermission> findAllOrdered();
    @Query("select p.permissionCode from AppPermission p")
    List<String> findAllCodes();
    boolean existsByPermissionCode(String code);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "5000"))
    @Query("select p from AppPermission p where p.id = :id")
    Optional<AppPermission> findByIdForUpdate(@Param("id") Long id);
}
