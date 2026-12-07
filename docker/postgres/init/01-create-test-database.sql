-- Runs once when the PostgreSQL volume is first initialised (docker-entrypoint-initdb.d).
-- A separate database for integration tests, so running tests never touches development data.
CREATE DATABASE ppms_test OWNER ppms;
