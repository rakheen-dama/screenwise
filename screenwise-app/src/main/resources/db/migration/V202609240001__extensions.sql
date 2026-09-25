-- The Compose stacks create these at first start (db/init); repeating them here covers a database
-- created any other way. Nobody installs an extension by hand.
CREATE EXTENSION IF NOT EXISTS pg_trgm;
CREATE EXTENSION IF NOT EXISTS vector;
