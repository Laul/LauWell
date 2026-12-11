-- LauWell Postgres schema, version 6: our copy of Health Canada's Drug Product Database (DPD), for the add flow's
-- search. Drafted with Claude, 2026-12-10, from the decision "Health Canada drug lookup: our own copy of the DPD in
-- Neon" and the task "Medication: drug lookup".
--
-- Reference data, not personal: one row per marketed human drug product (a DIN), filled by db/import-drugs.js from
-- Health Canada's monthly extract (allfiles.zip), which replaces the whole table in one transaction. No user_id, no
-- row-level security; lauwell_api can only read it. Columns are display-ready (db/drugs.js): the search groups them
-- by ingredients + strength + dosage form + route.

CREATE TABLE drug_product (
  drug_code     integer PRIMARY KEY,              -- Health Canada's id of the product
  din           text NOT NULL,                     -- drug identification number, 8 digits
  brand         text NOT NULL,                     -- "PANTOLOC", as Health Canada writes it
  ingredients   text NOT NULL,                     -- "Pantoprazole", "Amoxicillin / Clavulanic acid"
  strength      text NOT NULL,                     -- "40 mg", "875 mg / 125 mg", "250 mg / 5 mL"
  dosage_form   text NOT NULL,                     -- Health Canada's form, shown only: "Tablet, delayed release"
  form          text NOT NULL,                     -- one of the add flow's 12 forms (the app's pill_shape keys)
  route         text NOT NULL,                     -- "oral", "intravenous, intramuscular"
  atc_code      text,                              -- WHO ATC code, e.g. A02BC02
  search        text NOT NULL,                     -- lower-case brand and ingredient names, for LIKE
  imported_at   timestamptz NOT NULL
);

GRANT SELECT ON drug_product TO lauwell_api;
