-- LauWell Postgres schema, version 4: the medication catalogue, the first table of the Products family.
-- Drafted with Claude, 2026-12-06, from docs/architecture/backend/db-schema/schema-tables.md section 4 (the reference)
-- and the task "Medication: catalogue + course".
--
-- The drug itself, a catalogue entry: only facts always true of it. Its family's columns (brand, reference_code =
-- the DIN, form), then its own: strength as written ("40 mg", "875 mg / 125 mg": several active ingredients are not
-- split), route, active ingredient, the WHO ATC code, the look the user described (pill_shape, pill_color: keys of
-- the app's pill glyph), and where its facts came from (source: typed by hand, or filled from Health Canada's Drug
-- Product Database at looked_up_at).
--
-- A course (medication_course) is an act: a record plus a detail table, which comes with the task "Sync the details
-- of acts". Same rules as the Resources catalogues (0003).

CREATE TABLE medication (
  id                uuid PRIMARY KEY,
  user_id           uuid NOT NULL DEFAULT app.current_user_id() REFERENCES users (id),
  name              text NOT NULL CHECK (name <> ''),
  note              text,
  created_at        timestamptz NOT NULL,
  edited_at         timestamptz,
  not_used_since    timestamptz,
  deleted_at        timestamptz,
  brand             text,
  reference_code    text,
  form              text,
  strength          text,
  route             text,
  active_ingredient text,
  atc_code          text,
  pill_shape        text,
  pill_color        text,
  source            text NOT NULL DEFAULT 'manual' CHECK (source IN ('manual', 'lookup')),
  looked_up_at      timestamptz,
  change_seq        bigint NOT NULL,
  UNIQUE (user_id, id)
);

CREATE INDEX medication_by_change ON medication (user_id, change_seq);

CREATE TRIGGER medication_number_change BEFORE INSERT OR UPDATE ON medication
  FOR EACH ROW EXECUTE FUNCTION app.number_change();

-- Row-level security: no DELETE for the API, a medication is tagged or soft-deleted.
ALTER TABLE medication ENABLE ROW LEVEL SECURITY;
CREATE POLICY own ON medication USING (user_id = app.current_user_id()) WITH CHECK (user_id = app.current_user_id());
GRANT SELECT, INSERT, UPDATE ON medication TO lauwell_api;
