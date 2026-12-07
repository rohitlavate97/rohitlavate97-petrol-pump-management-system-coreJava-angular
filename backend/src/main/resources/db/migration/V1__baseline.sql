-- =====================================================================
-- V1 - Baseline
-- Extensions that later migrations rely on. Tables arrive module by
-- module (see docs/DATABASE_DESIGN.md, migration plan).
--
-- Rules for every migration in this folder:
--   * File name: V<version>__<lower_snake_description>.sql, versions 1, 2, 3, ... without gaps.
--   * Never edit a migration that has been applied anywhere; add a new version instead.
--     (Flyway stores a checksum per applied file and refuses to start if one changes.)
-- =====================================================================

-- btree_gist lets an EXCLUDE constraint combine plain equality (employee_id WITH =) with a
-- range overlap (daterange WITH &&). V11 uses it to forbid overlapping leave requests for the
-- same employee at the database level, not just in Java.
CREATE EXTENSION IF NOT EXISTS btree_gist;
