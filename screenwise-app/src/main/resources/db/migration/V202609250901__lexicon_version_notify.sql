-- Every activated data change inserts a lexicon_version row; this tells every instance to reload
-- (channel screenwise_versions, payload the new version). NOTIFY is delivered on commit, so a
-- listener never sees a version whose rows are not yet visible.
CREATE FUNCTION notify_screenwise_version() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    PERFORM pg_notify('screenwise_versions', NEW.version::text);
    RETURN NEW;
END;
$$;

CREATE TRIGGER lexicon_version_notify
AFTER INSERT ON lexicon_version
FOR EACH ROW EXECUTE FUNCTION notify_screenwise_version();
