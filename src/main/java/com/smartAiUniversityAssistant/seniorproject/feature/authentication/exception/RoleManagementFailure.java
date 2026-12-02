package com.smartAiUniversityAssistant.seniorproject.feature.authentication.exception;

/** Spec file 63: a refused role or permission change, answered with its status and error code. */
public class RoleManagementFailure extends RuntimeException {
    private final int status;
    private final String code;

    public RoleManagementFailure(int status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public int status() { return status; }
    public String code() { return code; }

    public static RoleManagementFailure superAdminRequired() {
        return new RoleManagementFailure(403, "SUPER_ADMIN_REQUIRED", "Only a Super Admin can do this.");
    }

    public static RoleManagementFailure permissionNotHeld() {
        return new RoleManagementFailure(403, "PERMISSION_NOT_HELD",
                "You cannot grant a permission that you do not hold yourself.");
    }
}
