\set ON_ERROR_STOP on
REVOKE ALL ON DATABASE postgres, template1, template0 FROM PUBLIC;
\getenv app_password DEV_PASSWORD
\getenv migration_password DEV_MIGRATION_PASSWORD
CREATE ROLE studytracker_app LOGIN NOINHERIT PASSWORD :'app_password';
CREATE ROLE studytracker_migration LOGIN NOINHERIT PASSWORD :'migration_password';
CREATE DATABASE studytracker;
REVOKE ALL ON DATABASE studytracker FROM PUBLIC;
GRANT CONNECT ON DATABASE studytracker TO studytracker_app, studytracker_migration;
\connect studytracker
REVOKE ALL ON SCHEMA public FROM PUBLIC;
CREATE SCHEMA study AUTHORIZATION studytracker_migration;
GRANT USAGE ON SCHEMA study TO studytracker_app;
ALTER DATABASE studytracker SET search_path TO study;

\getenv app_password TEST_PASSWORD
\getenv migration_password TEST_MIGRATION_PASSWORD
CREATE ROLE studytracker_test_app LOGIN NOINHERIT PASSWORD :'app_password';
CREATE ROLE studytracker_test_migration LOGIN NOINHERIT PASSWORD :'migration_password';
CREATE DATABASE studytracker_test;
REVOKE ALL ON DATABASE studytracker_test FROM PUBLIC;
GRANT CONNECT ON DATABASE studytracker_test TO studytracker_test_app, studytracker_test_migration;
\connect studytracker_test
REVOKE ALL ON SCHEMA public FROM PUBLIC;
CREATE SCHEMA study AUTHORIZATION studytracker_test_migration;
GRANT USAGE ON SCHEMA study TO studytracker_test_app;
ALTER DATABASE studytracker_test SET search_path TO study;
