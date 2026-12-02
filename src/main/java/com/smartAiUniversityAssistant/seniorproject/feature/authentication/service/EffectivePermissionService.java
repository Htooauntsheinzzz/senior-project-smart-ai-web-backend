package com.smartAiUniversityAssistant.seniorproject.feature.authentication.service;

import java.util.Collection;
import java.util.Set;

/** Spec file 63, section 2.2: the permissions a user holds now, read from the database. */
public interface EffectivePermissionService {
    /** Sorted permission codes; every code of the catalog for a Super Admin. */
    Set<String> permissionsOf(long userId, Collection<String> activeRoleCodes);
    Set<String> permissionsOf(long userId);
}
