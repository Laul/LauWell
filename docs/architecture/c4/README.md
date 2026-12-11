# LauWell C4 diagrams (levels 1 to 3)

*Drafted with Claude, 2026-10-30, from the code at commit `f374a25`, the Notion Home page and its subpages,
`PLAN.md` and the Notion Planning and Decisions databases. Updated with Claude, 2026-11-06, for the storage
decisions of 2026-11-04 (Postgres on Neon as the single source of truth, Firestore removed from the app on 2026-11-11; see the
Notion page *Long-term data store*). Status: draft for review against the vision.
Level 4 stays in the Notion sequence diagrams.*

Solid = built. Dashed = planned (a Notion Planning row exists, nothing built). Amber = built and being removed (M9).
Sources are Mermaid, so they diff in git. The two HTML pages are the same diagrams rendered, with the text around
them; they are rebuilt from the `.mmd` files, so change the `.mmd` first.

| Level | File | Shows |
|---|---|---|
| 1 Context | `c4-1-context.mmd` | The patient, LauWell and what it touches, incl. the planned Postgres store |
| 2 Containers | `c4-2-containers.mmd` | App, Room, DataStore, Health Connect, Firebase, Neon Postgres and the sync API |
| 3 Components, app | `c4-3-components-app-data.mmd` | How data reaches a screen (sync, read path, entries) and the planned sync to Postgres |
| 3 Components, app | table below | Which screen calls which service |
| 3 Components, Firebase | `c4-3-components-firebase.mmd` | Auth, the sync API (Cloud Function, Secret Manager), Storage (planned), the old Firestore data kept as a backup |
| 3 Components, Postgres | `c4-3-components-postgres.mmd` | Sync API (push, pull, drug search), user mapping, tables, row-level security, the Health Canada drug import; planned: readings, backup |

Rendered page: `lauwell-c4.html`.

## Which screen calls which service (level 3, app)

Catalog, Record model and the UI kit are used by every component and are left out.

| Screen | Summaries | HealthSync | BackgroundSync | HealthDataSource | SummaryStore | RecordRepository | AuthRepository | Preferences | ToggleRepository | Chart layer | EntrySync |
|---|---|---|---|---|---|---|---|---|---|---|---|
| Sign-in | | | | | | | x | | | | |
| Today | x | x | | | | | | x | x | | |
| Tracker list | x | x | | | | | | x | x | | |
| Metric detail | x (DayHistory) | x | | x | x | x | | | | x | |
| Log entry sheet | | | | | | x | | | | | |
| Settings | | | | x | x | | x | x | x | | x |
| Health Connect grant | | | x | x | | | | x | x | | |
| Nav host | | | | | | | | x (onboarding) | | | |

`BackgroundSync` itself calls `HealthSync`, `HealthDataSource`, `ToggleRepository` and the auth session. Settings reads
`EntrySync`'s status (waiting, refused, last sync) and clears the local entries on sign-out.

The log entry sheet draws its inputs with the form engine (`core.entry`, M10, 2026-11-18): each loggable metric
names an entry template in the registry (severity 0–10, faces, number fields), and the planned Add records screen will
draw one card per metric with the same engine. It adds no service, so the table keeps one row for logging.

In M9 `RecordRepository` gets a Room-backed implementation; the outbox and its sync job to Postgres (`EntrySync`,
`EntrySyncWorker`, requested by `LauWellApplication` at each foreground) are built. Its callers do not change, so this
table does not either. Since 2026-12-05 the same sync carries the catalogues of things (`thing_outbox`, sent before the
entries); `ResourceRepository`'s callers do not change either. Since 2026-12-06 it also carries `medication`, the first
Products catalogue; `MedicationRepository` (drug and course, *Medication: catalogue + course*) has no screen yet, so it
gets a box in level 3 but no column here until Care > Medications uses it. Since 2026-12-07 a course's and a dose's
detail rows travel with their record (*Sync the details of acts*, Postgres `0005_medication_details.sql`): a field of
the entries' sync, not a new box. Since 2026-12-10 the add flow searches Health Canada's drugs (*Medication: drug
lookup*): `DrugLookup` is the same API client (`HttpSyncApi`) on `POST /drugs/search`, reading `drug_product`
(Postgres `0006_drug_product.sql`), our copy of the Drug Product Database, filled by hand with `npm run import:drugs:neon`.

A record's time of day is optional (M10, 2026-11-28, decision *Recording time is optional*): `record.time_set` false
means a day without a time, stored at its 00:00 (Room version 6, Postgres migration `0002_record_time_set.sql`, the
`time_set` field of push and pull). It is a column on the entries store, not a new box, so the diagrams don't change.
