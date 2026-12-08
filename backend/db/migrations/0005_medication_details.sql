-- LauWell Postgres schema, version 5: the first detail tables of acts, a medication course and a dose taken or skipped.
-- Drafted with Claude, 2026-12-07, from docs/architecture/backend/db-schema/schema-tables.md section 5 (the reference)
-- and the task "Sync the details of acts".
--
-- A detail table holds an act's own fields: one row per record, record_id its primary key. It travels with its record
-- (backend/api/sync.js: a record's `detail`), so like values and links, any change to it renumbers the record. The
-- record carries the act's time (a course: 00:00 of its first day to 00:00 of the day after its last; a dose: the
-- take's time), source, note and soft deletion; the detail row is never deleted on its own.
--
-- Named links point through (user_id, …), as record_value does, so a foreign key never reaches another person's rows.

-- What I take now: the schedule (decision of 2026-11-08, Timing-style), how, why, and why it stopped.
CREATE TABLE medication_course (
  user_id           uuid NOT NULL DEFAULT app.current_user_id(),
  record_id         uuid PRIMARY KEY,
  medication_id     uuid NOT NULL,
  repeat            text NOT NULL CHECK (repeat IN ('daily', 'days', 'every', 'as_needed')),
  days_of_week      text CHECK (days_of_week ~ '^[1-7](,[1-7])*$'),       -- ISO day numbers, Monday 1: "1,3,5"
  every_days        int CHECK (every_days >= 2),
  doses             jsonb NOT NULL CHECK (jsonb_typeof(doses) = 'array'),  -- [{"time":"08:00","amount":1}], [] as needed
  dose_unit         text,
  take_with         text NOT NULL CHECK (take_with IN ('any_time', 'with_food', 'before_food', 'after_food', 'before_bed')),
  indication        text,
  reorder_lead_days int CHECK (reorder_lead_days >= 0),
  max_per_day       int CHECK (max_per_day > 0),
  end_reason        text CHECK (end_reason IN ('finished', 'doctor_stopped', 'side_effects', 'dose_changed', 'other')),
  CHECK (repeat <> 'days' OR days_of_week IS NOT NULL),
  CHECK (repeat <> 'every' OR every_days IS NOT NULL),
  FOREIGN KEY (user_id, record_id) REFERENCES record (user_id, id) ON DELETE CASCADE,
  FOREIGN KEY (user_id, medication_id) REFERENCES medication (user_id, id)
);
CREATE INDEX medication_course_by_medication ON medication_course (user_id, medication_id);

-- A dose taken or skipped. scheduled_for is the scheduled dose it answers, a local date and time (no zone: 08:00 is
-- 08:00 wherever you are); null for an as-needed take. One recording per scheduled dose is the app's rule, not a
-- constraint here: an undone recording stays as a deleted record, and a new one may follow it.
CREATE TABLE dose_taken (
  user_id          uuid NOT NULL DEFAULT app.current_user_id(),
  record_id        uuid PRIMARY KEY,
  course_id        uuid NOT NULL,
  medication_id    uuid NOT NULL,
  taken_or_skipped text NOT NULL CHECK (taken_or_skipped IN ('taken', 'skipped')),
  scheduled_for    timestamp,
  amount           double precision CHECK (amount > 0 AND amount <> 'Infinity'),
  unit             text,
  end_reason       text,                                                  -- why it was skipped; not asked yet
  CHECK (taken_or_skipped = 'taken' OR scheduled_for IS NOT NULL),       -- only a scheduled dose can be skipped
  FOREIGN KEY (user_id, record_id) REFERENCES record (user_id, id) ON DELETE CASCADE,
  FOREIGN KEY (user_id, course_id) REFERENCES record (user_id, id) ON DELETE CASCADE,
  FOREIGN KEY (user_id, medication_id) REFERENCES medication (user_id, id)
);
CREATE INDEX dose_taken_by_course ON dose_taken (user_id, course_id, scheduled_for);
CREATE INDEX dose_taken_by_medication ON dose_taken (user_id, medication_id);

-- A detail row travels with its record: a change to it renumbers the record (0001's app.renumber_record).
CREATE TRIGGER medication_course_renumber AFTER INSERT OR UPDATE OR DELETE ON medication_course
  FOR EACH ROW EXECUTE FUNCTION app.renumber_record('record_id');
CREATE TRIGGER dose_taken_renumber AFTER INSERT OR UPDATE OR DELETE ON dose_taken
  FOR EACH ROW EXECUTE FUNCTION app.renumber_record('record_id');

-- Row-level security: no DELETE for the API, the record is soft-deleted and its detail row kept.
ALTER TABLE medication_course ENABLE ROW LEVEL SECURITY;
CREATE POLICY own ON medication_course USING (user_id = app.current_user_id()) WITH CHECK (user_id = app.current_user_id());
GRANT SELECT, INSERT, UPDATE ON medication_course TO lauwell_api;

ALTER TABLE dose_taken ENABLE ROW LEVEL SECURITY;
CREATE POLICY own ON dose_taken USING (user_id = app.current_user_id()) WITH CHECK (user_id = app.current_user_id());
GRANT SELECT, INSERT, UPDATE ON dose_taken TO lauwell_api;
