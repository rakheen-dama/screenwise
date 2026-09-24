-- Runs once when the Postgres volume is first created (docker-entrypoint-initdb.d).
-- The first Flyway migration repeats these statements with IF NOT EXISTS so a database
-- created any other way is also covered. Nothing is installed by hand.
CREATE EXTENSION IF NOT EXISTS pg_trgm;
CREATE EXTENSION IF NOT EXISTS vector;
