package com.smartAiUniversityAssistant.seniorproject.feature.authentication;

import com.smartAiUniversityAssistant.seniorproject.IntegrationSupport;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.*;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Spec file 63: role and permission CRUD, the default grants of V60, the protection rules of section 5, and that a
 * change applies on the user's next request. Accounts have emails that start with "rp-"; custom roles and permissions
 * have codes that start with "RP_". Every change is removed again, and the default grants are restored, so other test
 * classes (which delete app_users) never meet a row that points at a user of this class.
 */
@SpringBootTest
@AutoConfigureMockMvc(print = org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint.NONE)
class RolePermissionIntegrationTests extends IntegrationSupport {
    private static final String ROLES = "/api/v1/admin/roles";
    private static final String PERMISSIONS = "/api/v1/admin/permissions";
    private static final String USERS = "/api/v1/admin/users";
    private static final String PASSWORD = "a long passphrase for rsu";
    private static final String ACADEMIC_DEFAULTS = "'USER_VIEW', 'FACULTY_VIEW', 'FACULTY_MANAGE', 'DEPARTMENT_VIEW', 'DEPARTMENT_MANAGE', 'PROGRAM_VIEW', 'PROGRAM_MANAGE', 'SEMESTER_VIEW', 'SEMESTER_MANAGE', 'LECTURER_VIEW', 'LECTURER_MANAGE', 'COURSE_VIEW', 'COURSE_MANAGE', 'COURSE_SECTION_VIEW', 'COURSE_SECTION_MANAGE', 'CURRICULUM_VIEW', 'CURRICULUM_MANAGE', 'ACADEMIC_ACTIVITY_VIEW', 'ACADEMIC_ACTIVITY_MANAGE', 'ACADEMIC_RESULT_VIEW', 'ACADEMIC_RESULT_MANAGE', 'TIMETABLE_VIEW', 'TIMETABLE_MANAGE', 'STUDENT_VIEW', 'STUDENT_MANAGE', 'ENROLLMENT_VIEW', 'ENROLLMENT_MANAGE', 'CAMPUS_VIEW', 'KNOWLEDGE_VIEW', 'KNOWLEDGE_MANAGE', 'ASSISTANT_USE', 'ASSISTANT_HISTORY_VIEW', 'ASSISTANT_FEEDBACK_MANAGE'";
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate db;
    @Autowired StringRedisTemplate redis;
    @Autowired PasswordEncoder encoder;
    private long superAdmin;
    private String superToken;

    @BeforeEach
    void fixture() throws Exception {
        redis.execute((org.springframework.data.redis.core.RedisCallback<Void>) c -> { c.serverCommands().flushDb(); return null; });
        cleanUp();
        superAdmin = account("rp-super@rsu.ac.th", "SUPER_ADMIN");
        superToken = token("rp-super@rsu.ac.th");
    }

    @AfterEach
    void cleanUp() {
        String mine = "(SELECT id FROM app_users WHERE lower(email) LIKE 'rp-%')";
        String custom = "(SELECT id FROM app_roles WHERE role_code LIKE 'RP\\_%')";
        db.update("DELETE FROM app_user_roles WHERE user_id IN " + mine + " OR role_id IN " + custom);
        db.update("DELETE FROM app_role_permissions WHERE role_id IN " + custom
                + " OR permission_id IN (SELECT id FROM app_permissions WHERE permission_code LIKE 'RP\\_%')");
        db.update("DELETE FROM app_roles WHERE role_code LIKE 'RP\\_%'");
        db.update("DELETE FROM app_permissions WHERE permission_code LIKE 'RP\\_%'");
        // Default grants of V60, with no granting user.
        db.update("DELETE FROM app_role_permissions WHERE role_id IN (SELECT id FROM app_roles WHERE role_code IN ('ADMIN','ACADEMIC_ADMIN'))");
        db.update("INSERT INTO app_role_permissions(role_id,permission_id,granted_at) SELECT r.id,p.id,CURRENT_TIMESTAMP "
                + "FROM app_roles r CROSS JOIN app_permissions p WHERE r.role_code='ADMIN' AND p.is_system");
        db.update("INSERT INTO app_role_permissions(role_id,permission_id,granted_at) SELECT r.id,p.id,CURRENT_TIMESTAMP "
                + "FROM app_roles r JOIN app_permissions p ON p.permission_code IN (" + ACADEMIC_DEFAULTS + ") WHERE r.role_code='ACADEMIC_ADMIN'");
        db.update("UPDATE app_roles SET is_active=TRUE, updated_by=NULL WHERE is_system");
        db.update("UPDATE app_permissions SET updated_by=NULL, created_by=NULL WHERE is_system");
        db.update("DELETE FROM appuser_credentials WHERE user_id IN " + mine);
        db.update("UPDATE app_users SET updated_by=NULL WHERE updated_by IN " + mine);
        db.update("DELETE FROM app_users WHERE lower(email) LIKE 'rp-%'");
    }

    @Test
    void v60SeedsTheCatalogAndTheDefaultGrants() throws Exception {
        assertThat(db.queryForObject("SELECT count(*) FROM app_permissions WHERE is_system", Integer.class)).isEqualTo(39);
        assertThat(db.queryForList("SELECT role_code FROM app_roles WHERE is_system ORDER BY role_code", String.class))
                .containsExactly("ACADEMIC_ADMIN", "ADMIN", "SUPER_ADMIN");
        var roles = read(call(superToken, get(ROLES)).andExpect(status().isOk()));
        Map<String, JsonNode> byCode = new HashMap<>();
        roles.forEach(role -> byCode.put(role.get("code").asText(), role));
        assertThat(byCode.get("SUPER_ADMIN").get("allPermissions").asBoolean()).isTrue();
        assertThat(byCode.get("SUPER_ADMIN").get("permissions").size()).isEqualTo(39);
        assertThat(byCode.get("ADMIN").get("permissions").size()).isEqualTo(39);
        Set<String> academic = new HashSet<>();
        byCode.get("ACADEMIC_ADMIN").get("permissions").forEach(p -> academic.add(p.get("code").asText()));
        assertThat(academic).hasSize(33).contains("USER_VIEW", "STUDENT_MANAGE", "ACADEMIC_RESULT_MANAGE", "CAMPUS_VIEW")
                .doesNotContain("USER_MANAGE", "USER_APPROVE", "ROLE_VIEW", "ROLE_MANAGE", "CAMPUS_MANAGE");
        call(superToken, get(PERMISSIONS)).andExpect(status().isOk()).andExpect(jsonPath("length()").value(39))
                .andExpect(jsonPath("[0].system").value(true));

        // The current user's permissions come with /me.
        account("rp-academic@rsu.ac.th", "ACADEMIC_ADMIN");
        String academicToken = token("rp-academic@rsu.ac.th");
        var me = json.readTree(call(academicToken, get("/api/v1/admin/auth/me")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
        assertThat(me.get("permissions").size()).isEqualTo(33);
        call(academicToken, get(USERS)).andExpect(status().isOk());
        call(academicToken, get(ROLES)).andExpect(status().isForbidden());
        call(academicToken, post(USERS + "/1/approve")).andExpect(status().isForbidden());
        call(academicToken, get("/api/v1/admin/academic/course-results"))
                .andExpect(result -> assertThat(result.getResponse().getStatus()).isNotEqualTo(403));
        call(superToken, get("/api/v1/admin/auth/me")).andExpect(jsonPath("permissions.length()").value(39));
    }

    @Test
    void aCustomRoleOpensExactlyItsPermissionsAndAChangeAppliesOnTheNextRequest() throws Exception {
        long courseView = permissionId("COURSE_VIEW");
        long courseManage = permissionId("COURSE_MANAGE");
        var created = read(call(superToken, post(ROLES), Map.of("code", "RP_VIEWER", "name", " Course viewer ",
                "description", "Reads courses", "permissionIds", List.of(courseView)))
                .andExpect(status().isCreated()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("code").value("RP_VIEWER")).andExpect(jsonPath("name").value("Course viewer"))
                .andExpect(jsonPath("active").value(true)).andExpect(jsonPath("system").value(false))
                .andExpect(jsonPath("userCount").value(0)).andExpect(jsonPath("permissions[0].code").value("COURSE_VIEW")));
        long roleId = created.get("id").asLong();
        assertThat(db.queryForObject("SELECT created_by FROM app_roles WHERE id=?", Long.class, roleId)).isEqualTo(superAdmin);

        long viewer = account("rp-viewer@rsu.ac.th", "RP_VIEWER");
        String viewerToken = token("rp-viewer@rsu.ac.th");
        call(viewerToken, get("/api/v1/admin/courses")).andExpect(status().isOk());
        call(viewerToken, post("/api/v1/admin/courses"), Map.of()).andExpect(status().isForbidden());
        call(viewerToken, get("/api/v1/admin/faculties")).andExpect(status().isForbidden());
        call(viewerToken, get(USERS)).andExpect(status().isForbidden());

        // The grant applies on the next request, with the same token.
        call(superToken, put(ROLES + "/" + roleId + "/permissions"), Map.of("permissionIds", List.of(courseView, courseManage)))
                .andExpect(status().isOk()).andExpect(jsonPath("permissions.length()").value(2));
        call(viewerToken, post("/api/v1/admin/courses"), Map.of()).andExpect(status().isBadRequest());
        call(viewerToken, get("/api/v1/admin/auth/me")).andExpect(jsonPath("permissions[0]").value("COURSE_MANAGE"))
                .andExpect(jsonPath("permissions.length()").value(2));

        // An inactive role grants nothing.
        call(superToken, put(ROLES + "/" + roleId), Map.of("name", "Course viewer", "active", false)).andExpect(status().isOk())
                .andExpect(jsonPath("active").value(false));
        call(viewerToken, get("/api/v1/admin/courses")).andExpect(status().isForbidden());
        call(superToken, put(ROLES + "/" + roleId), Map.of("name", "Course reader", "description", "", "active", true))
                .andExpect(status().isOk()).andExpect(jsonPath("name").value("Course reader"))
                .andExpect(jsonPath("description").doesNotExist());

        // Lists, detail, duplicates and validation.
        // Other test classes leave roles such as "Course test reader" behind, so the search names this role exactly.
        call(superToken, get(ROLES).param("search", "course reader")).andExpect(jsonPath("length()").value(1))
                .andExpect(jsonPath("[0].userCount").value(1));
        call(superToken, get(ROLES + "/" + roleId)).andExpect(status().isOk()).andExpect(jsonPath("code").value("RP_VIEWER"));
        call(superToken, post(ROLES), Map.of("code", "RP_VIEWER", "name", "Other", "permissionIds", List.of()))
                .andExpect(status().isConflict()).andExpect(jsonPath("code").value("ROLE_CODE_EXISTS"));
        call(superToken, post(ROLES), Map.of("code", "RP_OTHER", "name", "Admin", "permissionIds", List.of()))
                .andExpect(status().isConflict()).andExpect(jsonPath("code").value("ROLE_NAME_EXISTS"));
        call(superToken, post(ROLES), Map.of("code", "rp_lower", "name", "Lower", "permissionIds", List.of()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("code").value("VALIDATION_ERROR"));
        call(superToken, post(ROLES), Map.of("code", "RP_MISSING", "name", "Missing", "permissionIds", List.of(999999)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("code").value("PERMISSION_NOT_FOUND"));

        // A role in use cannot be deleted; once free it is soft-deleted and gone from the lists.
        call(superToken, delete(ROLES + "/" + roleId)).andExpect(status().isConflict()).andExpect(jsonPath("code").value("ROLE_IN_USE"));
        db.update("DELETE FROM app_user_roles WHERE user_id=?", viewer);
        call(superToken, delete(ROLES + "/" + roleId)).andExpect(status().isNoContent());
        call(superToken, get(ROLES + "/" + roleId)).andExpect(status().isNotFound()).andExpect(jsonPath("code").value("ROLE_NOT_FOUND"));
        assertThat(db.queryForObject("SELECT is_deleted FROM app_roles WHERE id=?", Boolean.class, roleId)).isTrue();
        call(superToken, get(USERS + "/roles")).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.code=='RP_VIEWER')]").isEmpty())
                .andExpect(jsonPath("$[?(@.code=='ACADEMIC_ADMIN')]").isNotEmpty());
    }

    @Test
    void theProtectionRulesHoldWhateverThePermissionsSay() throws Exception {
        long superRole = roleId("SUPER_ADMIN");
        long adminRole = roleId("ADMIN");
        long academicRole = roleId("ACADEMIC_ADMIN");
        call(superToken, put(ROLES + "/" + superRole), Map.of("name", "Super Admin", "active", true))
                .andExpect(status().isConflict()).andExpect(jsonPath("code").value("SYSTEM_ROLE_LOCKED"));
        call(superToken, put(ROLES + "/" + superRole + "/permissions"), Map.of("permissionIds", List.of()))
                .andExpect(status().isConflict()).andExpect(jsonPath("code").value("SYSTEM_ROLE_LOCKED"));
        call(superToken, delete(ROLES + "/" + adminRole)).andExpect(status().isConflict()).andExpect(jsonPath("code").value("SYSTEM_ROLE_LOCKED"));
        call(superToken, put(ROLES + "/" + academicRole), Map.of("name", "Academic Admin", "active", false))
                .andExpect(status().isConflict()).andExpect(jsonPath("code").value("SYSTEM_ROLE_LOCKED"));
        // A Super Admin may edit the permissions of a system role other than SUPER_ADMIN.
        call(superToken, put(ROLES + "/" + academicRole + "/permissions"), Map.of("permissionIds", List.of(permissionId("USER_VIEW"))))
                .andExpect(status().isOk()).andExpect(jsonPath("permissions.length()").value(1));

        long admin = account("rp-admin@rsu.ac.th", "ADMIN");
        String adminToken = token("rp-admin@rsu.ac.th");
        long other = account("rp-other@rsu.ac.th", "ACADEMIC_ADMIN");
        // An Admin manages roles, but not the permissions of its own role.
        call(adminToken, put(ROLES + "/" + adminRole + "/permissions"), Map.of("permissionIds", List.of()))
                .andExpect(status().isConflict()).andExpect(jsonPath("code").value("OWN_ROLE_CHANGE_NOT_ALLOWED"));
        call(adminToken, put(ROLES + "/" + academicRole + "/permissions"), Map.of("permissionIds", List.of(permissionId("COURSE_VIEW"))))
                .andExpect(status().isOk());
        // SUPER_ADMIN is given, and a Super Admin account is changed, only by a Super Admin.
        call(adminToken, put(USERS + "/" + other + "/role"), Map.of("roleId", superRole))
                .andExpect(status().isForbidden()).andExpect(jsonPath("code").value("SUPER_ADMIN_REQUIRED"));
        call(adminToken, patch(USERS + "/" + superAdmin + "/status"), Map.of("accountStatus", "INACTIVE"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("code").value("SUPER_ADMIN_REQUIRED"));
        call(adminToken, delete(USERS + "/" + superAdmin)).andExpect(status().isForbidden())
                .andExpect(jsonPath("code").value("SUPER_ADMIN_REQUIRED"));
        call(adminToken, put(USERS + "/" + other + "/role"), Map.of("roleId", adminRole)).andExpect(status().isOk());
        call(adminToken, get(USERS + "/roles")).andExpect(status().isOk());

        // Nobody grants a permission they do not hold.
        db.update("DELETE FROM app_role_permissions WHERE role_id=? AND permission_id=?", adminRole, permissionId("COURSE_MANAGE"));
        call(adminToken, post(ROLES), Map.of("code", "RP_MORE", "name", "More", "permissionIds", List.of(permissionId("COURSE_MANAGE"))))
                .andExpect(status().isForbidden()).andExpect(jsonPath("code").value("PERMISSION_NOT_HELD"));
        call(adminToken, put(ROLES + "/" + academicRole + "/permissions"), Map.of("permissionIds", List.of(permissionId("COURSE_MANAGE"))))
                .andExpect(status().isForbidden()).andExpect(jsonPath("code").value("PERMISSION_NOT_HELD"));
        call(superToken, post(ROLES), Map.of("code", "RP_MORE", "name", "More", "permissionIds", List.of(permissionId("COURSE_MANAGE"))))
                .andExpect(status().isCreated());
        call(adminToken, put(USERS + "/" + other + "/role"), Map.of("roleId", roleId("RP_MORE")))
                .andExpect(status().isForbidden()).andExpect(jsonPath("code").value("PERMISSION_NOT_HELD"));
        assertThat(admin).isPositive();
    }

    @Test
    void permissionCrudProtectsTheSystemPermissions() throws Exception {
        var created = read(call(superToken, post(PERMISSIONS), Map.of("code", "RP_REPORT_VIEW", "name", "View reports",
                "moduleCode", "REPORTS")).andExpect(status().isCreated()).andExpect(jsonPath("system").value(false))
                .andExpect(jsonPath("roleCount").value(0)));
        long custom = created.get("id").asLong();
        call(superToken, post(PERMISSIONS), Map.of("code", "RP_REPORT_VIEW", "name", "Again", "moduleCode", "REPORTS"))
                .andExpect(status().isConflict()).andExpect(jsonPath("code").value("PERMISSION_CODE_EXISTS"));
        call(superToken, put(PERMISSIONS + "/" + custom), Map.of("name", "Read reports", "moduleCode", "ANALYTICS"))
                .andExpect(status().isOk()).andExpect(jsonPath("moduleCode").value("ANALYTICS"));
        call(superToken, get(PERMISSIONS).param("moduleCode", "ANALYTICS")).andExpect(jsonPath("length()").value(1));

        long system = permissionId("COURSE_VIEW");
        call(superToken, put(PERMISSIONS + "/" + system), Map.of("name", "View courses", "moduleCode", "OTHER"))
                .andExpect(status().isConflict()).andExpect(jsonPath("code").value("SYSTEM_PERMISSION_LOCKED"));
        call(superToken, put(PERMISSIONS + "/" + system), Map.of("name", "See courses", "moduleCode", "ACADEMIC"))
                .andExpect(status().isOk()).andExpect(jsonPath("name").value("See courses")).andExpect(jsonPath("roleCount").value(2));
        call(superToken, put(PERMISSIONS + "/" + system), Map.of("name", "View courses", "moduleCode", "ACADEMIC")).andExpect(status().isOk());
        call(superToken, delete(PERMISSIONS + "/" + system)).andExpect(status().isConflict())
                .andExpect(jsonPath("code").value("SYSTEM_PERMISSION_LOCKED"));

        // A custom permission can be granted; deleting it removes the grant.
        call(superToken, post(ROLES), Map.of("code", "RP_REPORTER", "name", "Reporter", "permissionIds", List.of(custom)))
                .andExpect(status().isCreated());
        call(superToken, get(PERMISSIONS + "/" + custom)).andExpect(jsonPath("roleCount").value(1));
        call(superToken, delete(PERMISSIONS + "/" + custom)).andExpect(status().isNoContent());
        call(superToken, get(PERMISSIONS + "/" + custom)).andExpect(status().isNotFound());
        call(superToken, get(ROLES + "/" + roleId("RP_REPORTER"))).andExpect(jsonPath("permissions.length()").value(0));

        // Read needs ROLE_VIEW or ROLE_MANAGE; a change needs ROLE_MANAGE.
        account("rp-academic@rsu.ac.th", "ACADEMIC_ADMIN");
        String academicToken = token("rp-academic@rsu.ac.th");
        call(academicToken, get(PERMISSIONS)).andExpect(status().isForbidden());
        db.update("INSERT INTO app_role_permissions(role_id,permission_id,granted_at) SELECT r.id,p.id,CURRENT_TIMESTAMP "
                + "FROM app_roles r, app_permissions p WHERE r.role_code='ACADEMIC_ADMIN' AND p.permission_code='ROLE_VIEW'");
        call(academicToken, get(PERMISSIONS)).andExpect(status().isOk());
        call(academicToken, post(PERMISSIONS), Map.of("code", "RP_X", "name", "X", "moduleCode", "X1"))
                .andExpect(status().isForbidden());
    }

    // ---------------------------------------------------------------- helpers

    private long account(String email, String role) {
        long id = db.queryForObject("INSERT INTO app_users(first_name,last_name,email,account_status) VALUES ('Test','User',?,'ACTIVE') RETURNING id",
                Long.class, email);
        db.update("UPDATE app_users SET employee_id=? WHERE id=?", "RP-" + id, id);
        db.update("INSERT INTO appuser_credentials(user_id,password_hash,force_password_change) VALUES (?,?,FALSE)", id, encoder.encode(PASSWORD));
        db.update("INSERT INTO app_user_roles(user_id,role_id) SELECT ?,id FROM app_roles WHERE role_code=?", id, role);
        return id;
    }

    private long roleId(String code) {
        return db.queryForObject("SELECT id FROM app_roles WHERE role_code=?", Long.class, code);
    }

    private long permissionId(String code) {
        return db.queryForObject("SELECT id FROM app_permissions WHERE permission_code=?", Long.class, code);
    }

    private String token(String email) throws Exception {
        var response = mvc.perform(post("/api/v1/admin/auth/login").contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("email", email, "password", PASSWORD))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return json.readTree(response).get("accessToken").asText();
    }

    private ResultActions call(String token, MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.header("Authorization", "Bearer " + token));
    }

    private ResultActions call(String token, MockHttpServletRequestBuilder request, Object body) throws Exception {
        return mvc.perform(request.header("Authorization", "Bearer " + token).contentType("application/json")
                .content(json.writeValueAsBytes(body)));
    }

    private JsonNode read(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString());
    }
}
