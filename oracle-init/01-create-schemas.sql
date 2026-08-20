-- ---------------------------------------------------------------------------
-- Runs once, on first container start, before either service connects.
--
-- The two services get separate Oracle users, which is what makes the service
-- boundary real: onboarding physically cannot read WATCHLIST_ENTRY, so a
-- future shortcut that joins across the boundary fails at the database rather
-- than quietly working and becoming load-bearing.
--
-- The gvenzl image runs this against the pluggable database as SYSDBA.
-- ---------------------------------------------------------------------------

ALTER SESSION SET CONTAINER = XEPDB1;

CREATE USER kyc_onboarding IDENTIFIED BY kyc_onboarding
    DEFAULT TABLESPACE USERS
    QUOTA UNLIMITED ON USERS;

GRANT CREATE SESSION, CREATE TABLE, CREATE SEQUENCE, CREATE VIEW,
      CREATE PROCEDURE, CREATE TRIGGER, CREATE TYPE
    TO kyc_onboarding;

CREATE USER kyc_screening IDENTIFIED BY kyc_screening
    DEFAULT TABLESPACE USERS
    QUOTA UNLIMITED ON USERS;

GRANT CREATE SESSION, CREATE TABLE, CREATE SEQUENCE, CREATE VIEW,
      CREATE PROCEDURE, CREATE TRIGGER, CREATE TYPE
    TO kyc_screening;

-- Both services call Flyway, which reads the data dictionary to work out what
-- it has already applied.
GRANT SELECT ON SYS.V_$DATABASE TO kyc_onboarding;
GRANT SELECT ON SYS.V_$DATABASE TO kyc_screening;
