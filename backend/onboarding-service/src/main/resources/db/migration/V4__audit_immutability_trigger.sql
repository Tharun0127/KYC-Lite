-- ---------------------------------------------------------------------------
-- Append-only enforcement for the regulatory audit journal.
--
-- Application code is not trusted to preserve the audit trail: a mistaken
-- `merge`, a cascade, or a future developer with a "cleanup" script would all
-- silently rewrite history. Pushing the rule into the database means the only
-- way to alter an AUDIT_EVENT row is to drop the trigger, which is itself an
-- auditable DDL event.
--
-- ORA-20010 / ORA-20011 surface to JDBC as SQLException; the onboarding service
-- never catches them, because reaching them at all means a defect.
-- ---------------------------------------------------------------------------

CREATE OR REPLACE TRIGGER TRG_AUDIT_EVENT_IMMUTABLE
    BEFORE UPDATE OR DELETE
    ON AUDIT_EVENT
    FOR EACH ROW
BEGIN
    IF UPDATING THEN
        RAISE_APPLICATION_ERROR(-20010,
            'AUDIT_EVENT is append-only: UPDATE is not permitted (event ' || RAWTOHEX(:OLD.ID) || ')');
    ELSE
        RAISE_APPLICATION_ERROR(-20011,
            'AUDIT_EVENT is append-only: DELETE is not permitted (event ' || RAWTOHEX(:OLD.ID) || ')');
    END IF;
END;
/
