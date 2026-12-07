-- =====================================================================
-- V4 - Permissions for identity and administration, and the role mapping
--
-- The Java enum Permission and the mapping in RolePermissions are the
-- source of truth checked on every request; these rows mirror them for
-- reporting and administration screens. RolePermissionsMigrationSyncTest
-- reads every migration and fails if code and SQL disagree.
--
-- Convention for later modules (the sync test relies on it):
--   INSERT INTO permissions (code, description) VALUES ('CODE', '...'), ...;
--   INSERT INTO role_permissions (role_id, permission_id) SELECT ... FROM (VALUES ('ROLE', 'CODE'), ...) ...;
-- =====================================================================

INSERT INTO permissions (code, description) VALUES
    ('USER_READ',              'View user accounts and their roles'),
    ('USER_MANAGE',            'Lock, unlock, disable users and change their non-privileged roles'),
    ('PRIVILEGED_ROLE_ASSIGN', 'Grant or revoke the ADMIN and SUPER_ADMIN roles'),
    ('AUDIT_READ',             'Read the audit log');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
  FROM (VALUES
            ('SUPER_ADMIN', 'USER_READ'),
            ('SUPER_ADMIN', 'USER_MANAGE'),
            ('SUPER_ADMIN', 'PRIVILEGED_ROLE_ASSIGN'),
            ('SUPER_ADMIN', 'AUDIT_READ'),
            ('ADMIN',       'USER_READ'),
            ('ADMIN',       'USER_MANAGE'),
            ('ADMIN',       'AUDIT_READ'),
            ('MANAGER',     'USER_READ')
       ) AS mapping (role_code, permission_code)
  JOIN roles r       ON r.code = mapping.role_code
  JOIN permissions p ON p.code = mapping.permission_code;
