-- audit_log is append-only for everyone who connects, the application's owner role included. A
-- statement-level trigger also fires when no row matches, so an attempt fails even on an empty
-- table, and TRUNCATE, which row triggers do not see, is covered too. Getting round it takes
-- ALTER TABLE ... DISABLE TRIGGER, a deliberate schema change by the table's owner.
CREATE FUNCTION reject_audit_log_change() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'audit_log is append-only: % is not allowed', TG_OP
        USING ERRCODE = 'insufficient_privilege';
END;
$$;

CREATE TRIGGER audit_log_append_only
BEFORE UPDATE OR DELETE OR TRUNCATE ON audit_log
FOR EACH STATEMENT EXECUTE FUNCTION reject_audit_log_change();
