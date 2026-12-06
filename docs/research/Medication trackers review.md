# Medication Trackers Review for LauWell

*Drafted with Claude, 2026-12-04. Status: draft — feature claims come from each project's README or store page, not from running the apps. Nothing here is a decision yet.*

Compared against LauWell's Medication model (Notion *Data Model [Simplified]*, Treatments → Medication): a **Medication** catalogue entry, **Medication Course** (from/to, amount, times or as-needed, reason), generated **Scheduled Dose**, logged **Taken or Skipped**, pharmacy **Dispense**, manual **Stock Count** and derived **Stock** (days left, reorder date, refills left).

## Scope

Open-source Android medication apps first, then three closed apps as UX references. Code is reusable only where the licence and stack allow it: LauWell is Kotlin and Compose with Room, a sync outbox and Neon.

| App | Licence | Stack | Role for LauWell |
| --- | --- | --- | --- |
| [MedTimer](https://github.com/Futsch1/medTimer) (Futsch1) | MIT | Android, Room, Material 3; needs Android 13+ | Best feature reference |
| [Dose](https://github.com/waseefakhtar/dose-android) (waseefakhtar) | MIT | Kotlin, Compose, Room, Hilt, Firebase; MVVM + Clean Architecture | Closest stack, thin features |
| [MediTrak](https://github.com/AdamGuidarini/MediTrak) (AdamGuidarini) | GPL-2.0 | Java, XML, SQLite, C++ via JNI | Ideas only (see below) |
| [RxDroid](https://github.com/jclehner/rxdroid) (jclehner) | not confirmed ("other") | Java | Pill count and refill warning; bug-fix mode only |
| [PillTime](https://github.com/cliambrown/PillTime) (cliambrown) | GPL-3.0 | Android, Gradle; language not confirmed | As-needed meds with dose limits |
| [MyTherapy](https://apps.apple.com/app/id662170995) | closed | n/a | Meds + measurements + symptom journal in one app |
| [Bearable](https://bearable.app/support/howto/how-to-use-bearable-to-manage-your-medication/) | closed | n/a | Medication vs symptom correlations |
| [Apple Health Medications](https://apps.apple.com/bg/app/medications/id1621166653) | closed | n/a | Reference for adherence view and watch complication |

[Medilog](https://codeberg.org/toz/MediLog) (GPL-3.0, F-Droid) is not in the table: it logs vitals such as blood pressure, weight, glucose and temperature, not medications. It is still a fair reference for the Tracker tab's manual-entry speed and CSV import/export. Round Health is proprietary and iOS-first, so it is not a source of code.

## Findings

| # | Area | LauWell needs | Who does it | Verdict |
| --- | --- | --- | --- | --- |
| 1 | Schedules | Course with times, weekdays, as-needed; generated Scheduled Doses | MedTimer: daily defaults, specific days, breaks, interval reminders within a daily window, extra doses. PillTime: as-needed only | Copy MedTimer's range of schedule shapes into the course model |
| 2 | Reminder reliability | Alarms that survive Doze and silent mode | MedTimer: alarm-type reminders that sound in silent mode, snooze and repeat, location-based snooze | Take the alarm and snooze ideas; needs `SCHEDULE_EXACT_ALARM` handling |
| 3 | Taken / skipped log | Taken or skipped with time and actual amount | MedTimer: confirm or dismiss from the reminder; history as chart, table or calendar | Same flow; keep skipped as its own state |
| 4 | Stock and reorder | Count + dispensed − taken, days left, reorder date | MedTimer: stock, out-of-stock reminder, expiry alert. RxDroid: pill count with refill warning. PillTime: inventory | LauWell goes further (refills left, order vs renew). Reuse the reminder timing only |
| 5 | Dispense and prescription | Pharmacy pick-up, brand substitution, refills left | None found | LauWell-specific; no prior art to copy |
| 6 | As-needed with limits | Logged doses, no scheduled dose behind them | PillTime: custom meds, dose limits, notification when a dose expires | Worth borrowing the minimum-gap and daily-maximum rule for as-needed courses |
| 7 | Effects and symptoms | Link a medication to the symptoms it may cause | MediTrak: adverse-effect notes. Bearable: correlations with symptoms and side effects. MyTherapy: symptom, mood and pain journal | Link Taken doses to Tracker symptoms; Bearable's report is the UX reference. Show correlation, not causation (Bearable warns about this itself) |
| 8 | Several patients | Probably out of scope for a personal hub | MediTrak: multiple patients | Defer; note as a possible later need |
| 9 | Export and backup | Share with a doctor; recover the data | MedTimer: CSV history, JSON backup of the med list. MyTherapy: doctor report | LauWell already syncs to Neon; add a CSV or PDF export for appointments |
| 10 | Organisation | Find meds fast | MedTimer: tags and filters | Probably unnecessary until the list grows |
| 11 | Privacy and sync | Offline-first with sync | All the open apps are local-only; Dose adds Firebase | LauWell's outbox and Postgres sync is a differentiator, not a gap |
| 12 | Architecture | Layered, no UI logic in data code | Dose: MVVM + Clean Architecture, close to LauWell's | Read for structure only; LauWell has no Hilt and no Material3 |

## Reuse and licence

- **MIT (MedTimer, Dose):** code can be read, adapted and credited freely.
- **GPL-2.0 / GPL-3.0 (MediTrak, PillTime, Medilog):** copying code would put LauWell under the GPL. Fine for a private app, a constraint if it is ever distributed under another licence. Read these for ideas only.
- Nothing is a drop-in base: none of them has courses, dispenses, derived stock or sync. The value is the schedule shapes, the reminder behaviour and the as-needed rules.

## Suggested next steps

- [ ] Read MedTimer's reminder and schedule code (MIT) and list the schedule shapes the course model must express
- [ ] Decide as-needed limits: minimum gap and daily maximum on the Medication Course
- [ ] Decide whether Tracker symptoms can link to a Taken dose, and where the effects view lives
- [ ] Check last-release dates of MedTimer and Dose before relying on them; the pages did not show them
