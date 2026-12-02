-- LauWell Postgres schema, version 2: a record's time of day is optional.
-- Drafted with Claude, 2026-11-28, from docs/architecture/backend/db-schema/schema-tables.md section 3 (the reference).
--
-- Decision "Recording time is optional" (2026-11-28): when the user picks a day but no time, the record is stored
-- at 00:00 of that day (local, in zone_offset_s) with time_set = false, so charts keep a real timestamp and the
-- app shows the date only. Records written before this migration, and every device reading, had a real time.

ALTER TABLE record ADD COLUMN time_set boolean NOT NULL DEFAULT true;
