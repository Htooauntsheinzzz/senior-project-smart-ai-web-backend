package com.smartAiUniversityAssistant.seniorproject.feature.user.service.impl;

import com.smartAiUniversityAssistant.seniorproject.feature.authentication.dto.AssignableRoleResponse;
import com.smartAiUniversityAssistant.seniorproject.feature.authentication.service.*;
import com.smartAiUniversityAssistant.seniorproject.feature.user.dto.AdminUserResponse;
import com.smartAiUniversityAssistant.seniorproject.feature.user.dto.CreateAdminUserRequest;
import com.smartAiUniversityAssistant.seniorproject.feature.user.dto.request.*;
import com.smartAiUniversityAssistant.seniorproject.feature.user.dto.response.*;
import com.smartAiUniversityAssistant.seniorproject.feature.user.exception.AdminUserQueryValidationException;
import com.smartAiUniversityAssistant.seniorproject.feature.user.mapper.AdminUserMapper;
import com.smartAiUniversityAssistant.seniorproject.feature.user.service.AdminUserService;
import com.smartAiUniversityAssistant.seniorproject.security.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;

@Service
public class AdminUserServiceImpl implements AdminUserService {
    private final AdminAccountProvisioningService provisioning;
    private final AdminAccountManagementService management;
    private final AdminUserMapper mapper;
    private final AdminMailService mail;
    private final RoleManagementService roles;

    public AdminUserServiceImpl(AdminAccountProvisioningService provisioning,
            AdminAccountManagementService management, AdminUserMapper mapper, AdminMailService mail,
            RoleManagementService roles) {
        this.provisioning = provisioning;
        this.management = management;
        this.mapper = mapper;
        this.mail = mail;
        this.roles = roles;
    }

    @Override
    @PreAuthorize("hasAnyAuthority('ROLE_SUPER_ADMIN','USER_MANAGE')")
    public AdminUserResponse create(AuthenticatedUser actor, CreateAdminUserRequest request) {
        requireFullSession(actor);
        var command = new AdminAccountProvisioningCommand(request.employeeId(), request.phoneNumber(),
                request.firstName(), request.lastName(), request.email(), request.departmentId(),
                request.accountStatus(), request.roleId(), request.temporaryPassword(),
                request.forcePasswordChange());
        return mapper.response(provisioning.provision(actor, command));
    }

    @Override
    @PreAuthorize("hasAnyAuthority('ROLE_SUPER_ADMIN','USER_VIEW','USER_MANAGE','USER_APPROVE')")
    public AdminUserPageResponse list(AuthenticatedUser actor, AdminUserListQuery query) {
        requireFullSession(actor);
        AdminAccountListQuery parsed = query.parse();
        return mapper.page(management.page(parsed), parsed);
    }

    @Override
    @PreAuthorize("hasAnyAuthority('ROLE_SUPER_ADMIN','USER_VIEW','USER_MANAGE','USER_APPROVE')")
    public AdminUserDetailResponse detail(AuthenticatedUser actor, long id) {
        requireFullSession(actor);
        requirePositiveId(id);
        return mapper.detail(management.detail(id));
    }

    @Override
    @PreAuthorize("hasAnyAuthority('ROLE_SUPER_ADMIN','USER_MANAGE')")
    public AdminUserDetailResponse update(AuthenticatedUser actor, long id, UpdateAdminUserRequest request) {
        requireFullSession(actor);
        requirePositiveId(id);
        var command = new UpdateAdminAccountCommand(request.employeeId(), request.phoneNumber(),
                request.firstName(), request.lastName(), request.email(), request.departmentId(),
                request.accountStatus(), request.roleId());
        return mapper.detail(management.update(actor, id, command));
    }

    @Override
    @PreAuthorize("hasAnyAuthority('ROLE_SUPER_ADMIN','USER_MANAGE')")
    public AdminUserDetailResponse updateStatus(AuthenticatedUser actor, long id,
            UpdateAdminUserStatusRequest request) {
        requireFullSession(actor);
        requirePositiveId(id);
        return mapper.detail(management.updateStatus(actor, id, request.accountStatus()));
    }

    @Override
    @PreAuthorize("hasAnyAuthority('ROLE_SUPER_ADMIN','USER_MANAGE')")
    public AdminUserDetailResponse updateRole(AuthenticatedUser actor, long id, UpdateAdminUserRoleRequest request) {
        requireFullSession(actor);
        requirePositiveId(id);
        return mapper.detail(management.updateRole(actor, id, request.roleId()));
    }

    @Override
    @PreAuthorize("hasAnyAuthority('ROLE_SUPER_ADMIN','USER_MANAGE')")
    public void delete(AuthenticatedUser actor, long id) {
        requireFullSession(actor);
        requirePositiveId(id);
        management.delete(actor, id);
    }

    // Spec file 62. No transaction here: the decision is committed first, then the mail is sent, so a mail server
    // problem never undoes a decision and no row lock is held while a mail is sent.
    @Override
    @PreAuthorize("hasAnyAuthority('ROLE_SUPER_ADMIN','USER_APPROVE')")
    public AdminUserDetailResponse approveRegistration(AuthenticatedUser actor, long id) {
        requireFullSession(actor);
        requirePositiveId(id);
        AdminAccountData approved = management.approveRegistration(actor, id);
        mail.sendApproved(approved.email(), approved.firstName());
        return mapper.detail(approved);
    }

    @Override
    @PreAuthorize("hasAnyAuthority('ROLE_SUPER_ADMIN','USER_APPROVE')")
    public void rejectRegistration(AuthenticatedUser actor, long id) {
        requireFullSession(actor);
        requirePositiveId(id);
        var rejected = management.rejectRegistration(actor, id);
        // Nobody proved an unverified address, so no mail goes to it.
        if (rejected.emailProven()) mail.sendRejected(rejected.email(), rejected.firstName());
    }

    // Spec file 63, section 8.2: the roles the user form and the role filter offer.
    @Override
    @PreAuthorize("hasAnyAuthority('ROLE_SUPER_ADMIN','USER_VIEW','USER_MANAGE','USER_APPROVE')")
    public java.util.List<AssignableRoleResponse> assignableRoles(AuthenticatedUser actor) {
        requireFullSession(actor);
        return roles.assignable();
    }

    private void requireFullSession(AuthenticatedUser actor) {
        if (actor.forcePasswordChange()) throw new PasswordChangeRequiredException();
    }

    private void requirePositiveId(long id) {
        if (id <= 0) throw new AdminUserQueryValidationException("The user ID must be a positive integer.");
    }
}
