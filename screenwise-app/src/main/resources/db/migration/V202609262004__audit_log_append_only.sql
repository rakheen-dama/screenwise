-- audit_log is append-only for everyone who connects, the application's owner role included. A
-- statement-level trigger also fires when no row matches, so an attempt fails even on an empty
-- table, and TRUNCATE, which row triggers do not see, is covered too. This stops the application's
-- own code and an operator's slip; it does not stop a determined owner or superuser, who can drop
-- or disable the trigger (a superuser also by SET session_replication_role = replica). Tamper
-- resistance needs the application to connect as a role that neither owns the table nor is a
-- superuser (docs/runbook/operations.md, Audit log).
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
