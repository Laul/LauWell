-- LauWell Postgres schema, version 3: the Resources catalogues (who and where care comes from).
-- Drafted with Claude, 2026-12-01, from docs/architecture/backend/db-schema/schema-tables.md section 4 (the reference)
-- and docs/architecture/backend/shared-foundation.md (things: two families, one table per kind).
--
-- Three thing tables of the Resources family: care_facility (clinic, hospital, lab...), care_provider (a clinician,
-- who may work at a facility) and supplier (pharmacy, ostomy store). Each starts with the columns every thing has,
-- then the family's, then its own. Things are never deleted once an act points at them: they get the
-- "Not used anymore" tag (not_used_since); deleted_at is only for one created by mistake.
--
-- Same rules as the acts (0001): user_id from the signed-in person, row-level security, a change number per change
-- for the sync, links between rows through (user_id, id) so a foreign key never reaches another person's row.

-- Facilities first: a provider points at the one they work at.
CREATE TABLE care_facility (
  id             uuid PRIMARY KEY,
  user_id        uuid NOT NULL DEFAULT app.current_user_id() REFERENCES users (id),
  name           text NOT NULL CHECK (name <> ''),
  note           text,
  created_at     timestamptz NOT NULL,
  edited_at      timestamptz,
  not_used_since timestamptz,
  deleted_at     timestamptz,
  type           text,
  address        text,
  phone          text,
  website        text,
  contact_person text,
  department     text,
  change_seq     bigint NOT NULL,
  UNIQUE (user_id, id)
);

CREATE TABLE care_provider (
  id             uuid PRIMARY KEY,
  user_id        uuid NOT NULL DEFAULT app.current_user_id() REFERENCES users (id),
  name           text NOT NULL CHECK (name <> ''),
  note           text,
  created_at     timestamptz NOT NULL,
  edited_at      timestamptz,
  not_used_since timestamptz,
  deleted_at     timestamptz,
  type           text,
  address        text,
  phone          text,
  website        text,
  contact_person text,
  specialty      text,
  works_at_id    uuid,
  change_seq     bigint NOT NULL,
  UNIQUE (user_id, id),
  FOREIGN KEY (user_id, works_at_id) REFERENCES care_facility (user_id, id)
);

-- supplies: what it supplies, any of medication, ostomy, device; empty when not said.
CREATE TABLE supplier (
  id             uuid PRIMARY KEY,
  user_id        uuid NOT NULL DEFAULT app.current_user_id() REFERENCES users (id),
  name           text NOT NULL CHECK (name <> ''),
  note           text,
  created_at     timestamptz NOT NULL,
  edited_at      timestamptz,
  not_used_since timestamptz,
  deleted_at     timestamptz,
  type           text,
  address        text,
  phone          text,
  website        text,
  contact_person text,
  supplies       text[] NOT NULL DEFAULT '{}' CHECK (supplies <@ ARRAY['medication', 'ostomy', 'device']),
  change_seq     bigint NOT NULL,
  UNIQUE (user_id, id)
);

CREATE INDEX care_facility_by_change ON care_facility (user_id, change_seq);
CREATE INDEX care_provider_by_change ON care_provider (user_id, change_seq);
CREATE INDEX supplier_by_change ON supplier (user_id, change_seq);

CREATE TRIGGER care_facility_number_change BEFORE INSERT OR UPDATE ON care_facility
  FOR EACH ROW EXECUTE FUNCTION app.number_change();
CREATE TRIGGER care_provider_number_change BEFORE INSERT OR UPDATE ON care_provider
  FOR EACH ROW EXECUTE FUNCTION app.number_change();
CREATE TRIGGER supplier_number_change BEFORE INSERT OR UPDATE ON supplier
  FOR EACH ROW EXECUTE FUNCTION app.number_change();

-- Row-level security: no DELETE for the API, things are tagged or soft-deleted.
ALTER TABLE care_facility ENABLE ROW LEVEL SECURITY;
CREATE POLICY own ON care_facility USING (user_id = app.current_user_id()) WITH CHECK (user_id = app.current_user_id());
GRANT SELECT, INSERT, UPDATE ON care_facility TO lauwell_api;

ALTER TABLE care_provider ENABLE ROW LEVEL SECURITY;
CREATE POLICY own ON care_provider USING (user_id = app.current_user_id()) WITH CHECK (user_id = app.current_user_id());
GRANT SELECT, INSERT, UPDATE ON care_provider TO lauwell_api;

ALTER TABLE supplier ENABLE ROW LEVEL SECURITY;
CREATE POLICY own ON supplier USING (user_id = app.current_user_id()) WITH CHECK (user_id = app.current_user_id());
GRANT SELECT, INSERT, UPDATE ON supplier TO lauwell_api;
