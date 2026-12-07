-- =====================================================================
-- V3 - Temporary login lock-out
-- After repeated failed logins an account is locked until locked_until.
-- Temporary on purpose: a permanent lock would let anyone lock a victim
-- out just by guessing wrong (denial of service). NULL or a past time
-- means not locked. (Administrative locks use users.status = 'LOCKED'.)
-- =====================================================================

ALTER TABLE users ADD COLUMN locked_until TIMESTAMPTZ;

COMMENT ON COLUMN users.locked_until IS
    'Temporary lock-out after repeated failed logins; NULL or in the past means not locked';
