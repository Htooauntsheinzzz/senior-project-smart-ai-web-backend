# 63 - Dynamic roles and permissions (role CRUD, permission CRUD, permission checks)

Decision D91. Changes the fixed role checks of every admin API (spec files 05, 08 and all later admin feature specs)
and the approval rule of spec file 62. The admin web part is admin web spec 47.

## 1. Request

Hsu, 2026-11-17:

- Three roles: **Super Admin** is the system admin. **Admin** has every permission. **Academic Admin** manages
  academics and the student features, may **see** user management data but not change or delete anything there.
- "All the roles and permissions are dynamic": CRUD for roles and for permissions, covering every feature that exists
  now. **Super Admin and Admin** manage roles and permissions.
- A new account from the registration form or Google gets **Academic Admin**; a Super Admin or Admin changes the role
  later (12:02 message). That default is changed by the self-registration thread (D90); this spec relies on it.

## 2. Model

### 2.1 Tables (migration V60)

`app_roles` (V2) gets:

| Column | Type | Meaning |
| --- | --- | --- |
| `is_system` | `BOOLEAN NOT NULL DEFAULT FALSE` | `TRUE` for `SUPER_ADMIN`, `ADMIN`, `ACADEMIC_ADMIN`. A system role cannot be deleted, deactivated or get a new code. |
| `is_deleted` | `BOOLEAN NOT NULL DEFAULT FALSE` | Soft delete of a custom role. |
| `created_by`, `updated_by` | `BIGINT REFERENCES app_users(id)` | Audit. |

Plus a check that `role_code` matches `^[A-Z][A-Z0-9_]{2,49}$` (the three seeded codes match).

New `app_permissions`:

| Column | Type | Meaning |
| --- | --- | --- |
| `id` | identity | |
| `permission_code` | `VARCHAR(60) NOT NULL UNIQUE` | `^[A-Z][A-Z0-9_]{2,59}$`, never changes. |
| `permission_name` | `VARCHAR(100) NOT NULL` | Shown in the admin web. |
| `description` | `VARCHAR(500)` | |
| `module_code` | `VARCHAR(50) NOT NULL` | Groups permissions on screen, for example `ACADEMIC`. |
| `is_system` | `BOOLEAN NOT NULL DEFAULT FALSE` | `TRUE` for the permissions of section 3; the backend checks them. |
| `sort_order` | `INTEGER NOT NULL DEFAULT 0` | |
| `created_at`, `created_by`, `updated_at`, `updated_by` | | Audit. |

New `app_role_permissions`: `id`, `role_id` (FK `app_roles`), `permission_id` (FK `app_permissions`), `granted_at`,
`granted_by` (FK `app_users`), unique `(role_id, permission_id)`. No `ON DELETE CASCADE`: the schema test of the campus
work requires that no foreign key cascades, so deleting a custom permission removes its grants first in the service
(section 7).

V60 marks the three seeded roles `is_system`, inserts the permissions of section 3 and the default grants of section 4.
No applied migration is edited.

### 2.2 Effective permissions

- **Super Admin** always holds every permission, also ones created later. Its row in `app_role_permissions` is not used
  and its permissions cannot be edited.
- Any other account holds the union of the permissions of its roles that are active and not deleted.
- They are read from the database on every request (the role is already read that way), so a change applies on the
  user's next request. No new sign-in is needed. The access token is unchanged.
- Spring authorities: `ROLE_<roleCode>` (as before) plus one authority per permission code, for example `COURSE_VIEW`.

## 3. Permission catalog (system permissions)

`VIEW` lets the holder read (GET). `MANAGE` lets the holder create, update, delete and run the other changing actions,
and also read. Every rule also lets `ROLE_SUPER_ADMIN` through.

| Module | Code | API paths under `/api/v1/admin` |
| --- | --- | --- |
| `USER_MANAGEMENT` | `USER_VIEW` | GET `/users`, `/users/{id}`, `/users/roles` |
| | `USER_MANAGE` | POST `/users`, PUT `/users/{id}`, PATCH `/users/{id}/status`, PUT `/users/{id}/role`, DELETE `/users/{id}` |
| | `USER_APPROVE` | POST `/users/{id}/approve`, `/users/{id}/reject` |
| `ROLE_MANAGEMENT` | `ROLE_VIEW` | GET `/roles/**`, `/permissions/**` |
| | `ROLE_MANAGE` | changes on `/roles/**`, `/permissions/**` |
| `ACADEMIC` | `FACULTY_VIEW`, `FACULTY_MANAGE` | `/faculties/**` |
| | `DEPARTMENT_VIEW`, `DEPARTMENT_MANAGE` | `/departments/**` |
| | `PROGRAM_VIEW`, `PROGRAM_MANAGE` | `/programs/**` |
| | `SEMESTER_VIEW`, `SEMESTER_MANAGE` | `/semesters/**` |
| | `LECTURER_VIEW`, `LECTURER_MANAGE` | `/lectures/**` |
| | `COURSE_VIEW`, `COURSE_MANAGE` | `/courses/**` |
| | `COURSE_SECTION_VIEW`, `COURSE_SECTION_MANAGE` | `/course-sections/**` (also its meetings) |
| | `CURRICULUM_VIEW`, `CURRICULUM_MANAGE` | `/curriculums/**` |
| | `ACADEMIC_ACTIVITY_VIEW`, `ACADEMIC_ACTIVITY_MANAGE` | `/assignments/**`, `/exams/**` |
| | `ACADEMIC_RESULT_VIEW`, `ACADEMIC_RESULT_MANAGE` | `/academic/**` (course results) |
| | `TIMETABLE_VIEW`, `TIMETABLE_MANAGE` | `/academic-terms/**`, `/timetable/**`; POST `/timetable/conflicts/check` needs only `VIEW` |
| `STUDENT` | `STUDENT_VIEW`, `STUDENT_MANAGE` | `/students/**` |
| | `ENROLLMENT_VIEW`, `ENROLLMENT_MANAGE` | `/enrollments/**` |
| `CAMPUS` | `CAMPUS_VIEW` | GET `/campus/**` |
| | `CAMPUS_MANAGE` | changes on buildings, rooms, places, categories, facilities |
| | `CAMPUS_INFRASTRUCTURE_MANAGE` | changes on `/campus/sites/**`, `/campus/navigation/**` |
| `AI` | `KNOWLEDGE_VIEW`, `KNOWLEDGE_MANAGE` | `/knowledge/**`; POST `/knowledge/search` needs only `VIEW` |
| | `ASSISTANT_USE` | POST `/assistant/chat`, `/assistant/knowledge-test` |
| | `ASSISTANT_HISTORY_VIEW` | GET `/assistant/conversations/**`, `/assistant/feedback/**` |
| | `ASSISTANT_FEEDBACK_MANAGE` | PATCH `/assistant/feedback/{id}/review` (also the reads of `ASSISTANT_HISTORY_VIEW`) |

39 permissions. `CAMPUS_*_MANAGE` and every `*_MANAGE` include the matching read. Any `/campus` GET is allowed with
`CAMPUS_VIEW`, `CAMPUS_MANAGE` or `CAMPUS_INFRASTRUCTURE_MANAGE`.

Any other method on `/assistant/**` has no endpoint; it needs one of the three `AI` assistant permissions and then
answers `404` or `405`, as before.

`/auth/**` (login, `/me`, logout, change password, registration) needs no permission, as before. An `/api/v1/admin`
path that is not in the table stays closed (`403`), as before.

## 4. Default grants (V60)

| Role | Permissions |
| --- | --- |
| `SUPER_ADMIN` | All (implicit, section 2.2). |
| `ADMIN` | All 39. |
| `ACADEMIC_ADMIN` | `USER_VIEW`; every `ACADEMIC` and `STUDENT` permission; `CAMPUS_VIEW`; `KNOWLEDGE_VIEW`, `KNOWLEDGE_MANAGE`, `ASSISTANT_USE`, `ASSISTANT_HISTORY_VIEW`, `ASSISTANT_FEEDBACK_MANAGE`. No `USER_MANAGE`, `USER_APPROVE`, `ROLE_*`, `CAMPUS_MANAGE`, `CAMPUS_INFRASTRUCTURE_MANAGE`. |

Changes from today's fixed rules (flagged in D91):

| Area | Before | Now |
| --- | --- | --- |
| Admin Users, approve/reject | Super Admin only | `USER_*` permissions: Admin by default; Academic Admin may read only |
| Course results (`/academic/**`) | Super Admin, Academic Admin | also Admin |
| Campus sites and navigation changes | Super Admin only | also Admin (`CAMPUS_INFRASTRUCTURE_MANAGE`) |
| Everything else | as now | same people as now |

## 5. Protection rules

These hold whatever the permissions say.

1. Only a Super Admin may assign the `SUPER_ADMIN` role, or change, change the status or role of, approve, reject or
   delete an account that holds it: otherwise `403 SUPER_ADMIN_REQUIRED`.
2. The `SUPER_ADMIN` role cannot be changed or deleted by anybody: `409 SYSTEM_ROLE_LOCKED`.
3. A system role cannot be deleted or deactivated, and no role code changes: `409 SYSTEM_ROLE_LOCKED`.
4. A user who is not a Super Admin cannot:
   - change the permissions of a role they hold, or deactivate it: `409 OWN_ROLE_CHANGE_NOT_ALLOWED` (so nobody locks
     themselves out or raises their own rights). Its name and description can still be edited;
   - grant a permission they do not hold, or create or assign a role holding one: `403 PERMISSION_NOT_HELD`.
5. A role that a non-deleted account holds cannot be deleted: `409 ROLE_IN_USE`.
6. The existing rules stay: nobody changes their own status or role or deletes themselves
   (`409 SELF_ACCOUNT_CHANGE_NOT_ALLOWED`).
7. A system permission cannot be deleted and its code and module cannot change: `409 SYSTEM_PERMISSION_LOCKED`. Its name
   and description can be edited.

## 6. Role API

Base `/api/v1/admin/roles`. Read: `ROLE_VIEW` or `ROLE_MANAGE`. Change: `ROLE_MANAGE`. `Cache-Control: no-store`.

### 6.1 Response

```json
{
  "id": 3,
  "code": "ACADEMIC_ADMIN",
  "name": "Academic Admin",
  "description": "Administrative access to academic management features.",
  "active": true,
  "system": true,
  "allPermissions": false,
  "userCount": 4,
  "permissions": [ { "id": 1, "code": "USER_VIEW", "name": "View admin users", "moduleCode": "USER_MANAGEMENT" } ],
  "createdAt": "2026-11-17T12:00:00Z",
  "updatedAt": null
}
```

`allPermissions` is `true` only for `SUPER_ADMIN`; its `permissions` then lists the whole catalog. `userCount` counts
non-deleted accounts.

### 6.2 Endpoints

| Method | Path | Body | Answer |
| --- | --- | --- | --- |
| GET | `/roles` | query `search`, `active` (`true`/`false`) | `200` list (not paged; few roles), system roles first, then by name |
| GET | `/roles/{id}` | | `200` role, `404 ROLE_NOT_FOUND` |
| POST | `/roles` | `{ code, name, description?, active?, permissionIds[] }` | `201` role |
| PUT | `/roles/{id}` | `{ name, description?, active }` | `200` role |
| PUT | `/roles/{id}/permissions` | `{ permissionIds[] }` (replaces the set) | `200` role |
| DELETE | `/roles/{id}` | | `204` (soft delete) |

Validation (`400 VALIDATION_ERROR` "The request is invalid.", without a field list, like the other APIs): `code` `^[A-Z][A-Z0-9_]{2,49}$`, `name` 2-100
characters after trimming, `description` up to 500, `permissionIds` not null, each positive. Unknown permission id:
`400 PERMISSION_NOT_FOUND`. Duplicate code: `409 ROLE_CODE_EXISTS`; duplicate name: `409 ROLE_NAME_EXISTS` (deleted
roles keep their code and name). Plus section 5.

## 7. Permission API

Base `/api/v1/admin/permissions`. Same rights as section 6.

```json
{ "id": 5, "code": "COURSE_VIEW", "name": "View courses", "description": "...", "moduleCode": "ACADEMIC",
  "system": true, "sortOrder": 50, "roleCount": 2 }
```

| Method | Path | Body | Answer |
| --- | --- | --- | --- |
| GET | `/permissions` | query `moduleCode`, `search` | `200` list by `moduleCode`, `sortOrder`, `code` |
| GET | `/permissions/{id}` | | `200`, `404 PERMISSION_NOT_FOUND` |
| POST | `/permissions` | `{ code, name, description?, moduleCode }` | `201` (custom permission) |
| PUT | `/permissions/{id}` | `{ name, description?, moduleCode }` | `200`; for a system permission `moduleCode` must stay the same |
| DELETE | `/permissions/{id}` | | `204`; removed from every role; system: `409 SYSTEM_PERMISSION_LOCKED` |

`moduleCode` `^[A-Z][A-Z0-9_]{1,49}$`. Duplicate code `409 PERMISSION_CODE_EXISTS`.

A custom permission can be granted to roles and is returned to the admin web, but **no backend API checks it** until a
later feature spec names it. Only the permissions of section 3 open APIs. (Deviation note in D91.)

## 8. Changes to existing APIs

### 8.1 Current user

`CurrentUserResponse` (login, refresh, Google sign-in, `GET /auth/me`) gets `permissions`: a sorted list of the
effective permission codes (section 2.2). Super Admin gets the whole catalog.

### 8.2 Admin users (spec file 08, 62)

- Rights per section 3 instead of Super Admin only. The service re-checks the actor's permission under the same
  account lock as today (`validateActor` becomes the shared `AdminActorAccessService.require(actor, permission)`).
- A user can get **any active, non-deleted role**, not only the three codes, plus section 5 rules 1 and 4. Create
  (`POST /users`): a missing or deleted role `404 ROLE_NOT_FOUND`, an inactive one `400 ROLE_INACTIVE`. Update and
  `PUT /users/{id}/role`: a missing, deleted or inactive role `400 INVALID_ROLE`, as before. `ROLE_NOT_ASSIGNABLE` is
  no longer returned (it meant "not one of the three codes").
- New `GET /api/v1/admin/users/roles` (`USER_VIEW`, `USER_MANAGE` or `USER_APPROVE`): the active, non-deleted roles
  `[{ id, code, name, description, system }]` for the user form and the role filter, so the admin web stops hard-coding
  role ids.

### 8.3 Self-registration (spec files 61, 62)

The default role is a configuration value (`ADMIN_REGISTRATION_DEFAULT_ROLE`, now `ACADEMIC_ADMIN`, D90). Approval and
rejection need `USER_APPROVE` instead of Super Admin. The waiting accounts still cannot sign in.

## 9. Enforcement

- `JwtAuthenticationConverter` adds the permission authorities (section 2.2).
- `SecurityConfig` replaces the role rules for `/api/v1/admin/**` with the rules of section 3 (one table of path,
  method and permissions).
- Every `@PreAuthorize("hasAnyRole(...)")` in `feature/*/service/impl` becomes
  `hasAnyAuthority('ROLE_SUPER_ADMIN', '<X>_VIEW', '<X>_MANAGE')` at class level, and the method level rules that are
  stricter today (campus changes, user management) name the `MANAGE` (or `APPROVE`) permission. The URL rules decide
  read versus change for the other services, as they decide role differences today.
- Two services are called by another feature's service, so their rule also names that feature's permissions:
  `KnowledgeSearchService.adminSearch` also allows `ASSISTANT_USE` (the admin assistant searches the knowledge base),
  and the `*ForSection` methods of `TimetableService` also allow `COURSE_SECTION_VIEW` / `COURSE_SECTION_MANAGE` (the
  course section meetings API uses them).
- Role and permission services live in `feature/authentication` (where `AppRole` already is), with controllers
  `AdminRoleController` and `AdminPermissionController`. Effective permissions come from `EffectivePermissionService`;
  the actor checks and section 5 rules 1 and 4 from `AdminActorAccessService`.
- A refusal answers `403` with the code used before: `ACCESS_DENIED` under `/api/v1/admin/users`, `FORBIDDEN` on every
  other path (including `/roles` and `/permissions`). Section 5 answers its own codes.

## 10. Tests

- New `RolePermissionIntegrationTests`: V60 seeds 39 permissions, three system roles, ADMIN holds all, ACADEMIC_ADMIN
  holds the section 4 set; a custom role with only `COURSE_VIEW` can GET `/courses` and gets `403` on POST, and after a
  grant of `COURSE_MANAGE` the next request succeeds without signing in again; every rule of section 5; permission CRUD
  and the locked system permissions.
- Existing tests that expected the old Super-Admin-only rules are updated to section 4 and listed in D91: Academic
  Admin reads `/users` but gets `403` on changes, approve and `/roles`; Admin manages users, approves, and changes
  campus sites and navigation (and gets `403` once `CAMPUS_INFRASTRUCTURE_MANAGE` is taken from its role).
- Test cleanup puts the V60 default grants back, because other classes delete `app_users` rows.

## 11. Out of scope

- Per-record rights (for example one faculty only).
- Several roles per account in the admin web (the database allows it; the user API keeps one role per account).
- Hiding every write button in every admin web page: admin web spec 47 covers the menu, page access, user management
  and roles; other pages show the backend's `403`.
