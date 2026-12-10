// The sync API on PGlite, through the same request transaction as on Neon (session.js), logged in as lauwell_api.
import { test, beforeEach } from 'node:test';
import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import { PGlite } from '@electric-sql/pglite';
import { migrate } from '../db/migrations.js';
import { inRequest } from '../api/session.js';
import { pull, push } from '../api/sync.js';
import { makeHandler } from '../api/handler.js';

let db;

beforeEach(async () => {
  db = new PGlite();
  await migrate(db);
  await db.exec('SET ROLE lauwell_api');
});

const runAs = (uid, fn) => inRequest(db, uid, fn);
const pushAs = (uid, ...changes) => runAs(uid, (tx) => push(tx, { changes }));
const pushThings = (uid, ...things) => runAs(uid, (tx) => push(tx, { changes: [], things }));
const pullAs = (uid, body = {}) => runAs(uid, (tx) => pull(tx, body));

const T = Date.parse('2026-11-09T13:30:00.123Z');

const mood = (fields = {}) => ({
  id: randomUUID(),
  metric_id: 'mood',
  shape: 'Measurement',
  time_utc: T,
  time_set: true,
  end_time_utc: null,
  zone_offset_s: -18000,
  source: 'manual',
  recorded_at: T + 60_000,
  edited_at: null,
  deleted_at: null,
  note: null,
  schema_version: 1,
  values: { value: 7 },
  links: [],
  detail: null,
  ...fields,
});

test('what one phone pushes, another pulls back unchanged', async () => {
  const encounter = mood({ metric_id: 'encounter_note', values: {} });
  const entry = mood({ note: 'after the walk', links: [{ to_id: encounter.id, relation: 'recorded_during' }] });
  assert.deepEqual(await pushAs('alice', encounter, entry), { accepted: [encounter.id, entry.id], rejected: [] });

  const { records, next, more } = await pullAs('alice');
  assert.deepEqual(records.map(({ change_seq, ...r }) => r), [encounter, entry]);
  assert.equal(next, records[1].change_seq);
  assert.equal(more, false);
  assert.deepEqual(await pullAs('alice', { after: next }), { records: [], things: [], next, more: false });
});

test('an untimed entry keeps time_set false; a change without it counts as timed', async () => {
  const untimed = mood({ time_utc: Date.parse('2026-11-25T05:00:00Z'), time_set: false });
  const { time_set, ...older } = mood();
  await pushAs('alice', untimed, older);
  const { records } = await pullAs('alice');
  assert.deepEqual(records.map((r) => [r.id, r.time_set]), [[untimed.id, false], [older.id, true]]);
  assert.equal(records[0].time_utc, untimed.time_utc);
  assert.equal((await pushAs('alice', mood({ time_set: 'no' }))).rejected[0].reason, 'invalid');
});

test('pull pages through the changes in order', async () => {
  const entries = [mood(), mood(), mood()];
  await pushAs('alice', ...entries);
  const first = await pullAs('alice', { limit: 2 });
  assert.equal(first.more, true);
  const second = await pullAs('alice', { after: first.next, limit: 2 });
  assert.equal(second.more, false);
  assert.deepEqual([...first.records, ...second.records].map((r) => r.id), entries.map((e) => e.id));
});

test('the latest edit wins; an older one is accepted and dropped', async () => {
  const entry = mood();
  await pushAs('alice', entry);
  const later = { ...entry, edited_at: T + 120_000, values: { value: 3 } };
  const earlier = { ...entry, edited_at: T + 90_000, values: { value: 5 } };
  await pushAs('alice', later);
  assert.deepEqual(await pushAs('alice', earlier), { accepted: [entry.id], rejected: [] });

  const [pulled] = (await pullAs('alice')).records;
  assert.deepEqual(pulled.values, { value: 3 });
  assert.equal(pulled.edited_at, later.edited_at);
});

test('the same change sent twice applies once more, with the same result', async () => {
  const entry = mood();
  await pushAs('alice', entry);
  const before = (await pullAs('alice')).records[0];
  await pushAs('alice', entry);
  const after = (await pullAs('alice')).records[0];
  assert.deepEqual({ ...after, change_seq: 0 }, { ...before, change_seq: 0 });
});

test('a deletion is final', async () => {
  const entry = mood();
  await pushAs('alice', entry);
  await pushAs('alice', { ...entry, deleted_at: T + 120_000 });
  await pushAs('alice', { ...entry, edited_at: T + 180_000, note: 'edited elsewhere' });
  const [pulled] = (await pullAs('alice')).records;
  assert.equal(pulled.deleted_at, T + 120_000);
});

test('a refused change says why, and the others in the batch still apply', async () => {
  const alices = mood();
  await pushAs('alice', alices);

  const missing = randomUUID();
  const ok = mood();
  const result = await pushAs('bob',
    mood({ shape: 'Blob' }),
    { ...alices, edited_at: T + 120_000 },
    mood({ links: [{ to_id: missing, relation: 'about' }] }),
    { id: 'not-an-id' },
    ok);
  assert.deepEqual(result.accepted, [ok.id]);
  assert.deepEqual(result.rejected.map((r) => r.reason), ['invalid', 'not_yours', 'missing_link', 'invalid']);
  assert.equal(result.rejected[3].id, null);

  assert.deepEqual((await pullAs('bob')).records.map((r) => r.id), [ok.id]);
  assert.equal((await pullAs('alice')).records[0].edited_at, null);
});

test('a link refused for a missing record passes once that record is pushed', async () => {
  const encounter = mood({ metric_id: 'encounter_note' });
  const entry = mood({ links: [{ to_id: encounter.id, relation: 'recorded_during' }] });
  assert.equal((await pushAs('alice', entry)).rejected[0].reason, 'missing_link');
  assert.deepEqual((await pushAs('alice', encounter, entry)).rejected, []);
});

test('each person pulls only their own records', async () => {
  await pushAs('alice', mood());
  assert.deepEqual((await pullAs('bob')).records, []);
});

test('malformed requests are refused as a whole', async () => {
  await assert.rejects(pushAs('alice', ...Array(501).fill(mood())), /at most 500/);
  await assert.rejects(runAs('alice', (tx) => push(tx, {})), /changes must be a list/);
  await assert.rejects(pullAs('alice', { after: -1 }), /change number/);
  await assert.rejects(pullAs('alice', { limit: 0 }), /limit/);
});

// HTTP ------------------------------------------------------------------------------------------------------

const handler = makeHandler({
  verifyToken: async (token) => {
    if (!token?.startsWith('valid:')) throw new Error('bad token');
    return { uid: token.slice('valid:'.length) };
  },
  runAs,
});

async function call(path, { method = 'POST', token = 'valid:alice', body = {} } = {}) {
  const res = {
    status(code) { this.code = code; return this; },
    json(payload) { this.body = payload; return this; },
  };
  const headers = token ? { authorization: `Bearer ${token}` } : {};
  await handler({ path, method, headers, body }, res);
  return res;
}

test('the API answers only signed-in POSTs on its two routes', async () => {
  assert.equal((await call('/pull', { token: null })).code, 401);
  assert.equal((await call('/pull', { token: 'forged' })).code, 401);
  assert.equal((await call('/pull', { method: 'GET' })).code, 405);
  assert.equal((await call('/other')).code, 404);
  assert.equal((await call('/push', { body: { changes: 'x' } })).code, 400);

  const entry = mood();
  assert.deepEqual((await call('/push', { body: { changes: [entry] } })).body, { accepted: [entry.id], rejected: [] });
  const pulled = await call('/pull', { body: { after: 0 } });
  assert.equal(pulled.code, 200);
  assert.deepEqual(pulled.body.records.map((r) => r.id), [entry.id]);
  assert.deepEqual((await call('/pull', { token: 'valid:bob' })).body.records, []);
});

// Things (the catalogues) -------------------------------------------------------------------------------------

const thing = (kind, fields = {}) => ({
  kind,
  id: randomUUID(),
  name: 'CHUM',
  note: null,
  created_at: T,
  edited_at: null,
  not_used_since: null,
  deleted_at: null,
  type: 'Hospital',
  address: null,
  phone: null,
  website: null,
  contact_person: null,
  ...{ care_facility: { department: null }, care_provider: { specialty: null, works_at_id: null }, supplier: { supplies: [] } }[kind],
  ...fields,
});

test('things pushed by one phone are pulled back unchanged, with the records, in change order', async () => {
  const chum = thing('care_facility', { department: 'Gastroenterology', phone: '514 890-8000' });
  const doctor = thing('care_provider', { name: 'Dr Tremblay', specialty: 'Gastroenterology', works_at_id: chum.id });
  const pharmacy = thing('supplier', { name: 'Pharmaprix', supplies: ['medication', 'ostomy'], not_used_since: T + 5 });
  const entry = mood();
  assert.deepEqual(
    await runAs('alice', (tx) => push(tx, { changes: [entry], things: [chum, doctor, pharmacy] })),
    { accepted: [chum.id, doctor.id, pharmacy.id, entry.id], rejected: [] },
  );

  const { records, things, next, more } = await pullAs('alice');
  assert.deepEqual(things.map(({ change_seq, ...t }) => t), [chum, doctor, pharmacy]);
  assert.deepEqual(records.map((r) => r.id), [entry.id]);
  assert.equal(next, records[0].change_seq);
  assert.equal(more, false);
});

test('a page holds the oldest changes of records and things together', async () => {
  const a = thing('care_facility');
  await pushThings('alice', a);
  const entry = mood();
  await pushAs('alice', entry);
  const b = thing('supplier');
  await pushThings('alice', b);

  const first = await pullAs('alice', { limit: 2 });
  assert.deepEqual([first.things.map((t) => t.id), first.records.map((r) => r.id), first.more], [[a.id], [entry.id], true]);
  const second = await pullAs('alice', { after: first.next, limit: 2 });
  assert.deepEqual([second.things.map((t) => t.id), second.records, second.more], [[b.id], [], false]);
});

test('for things too, the latest edit wins and a deletion is final', async () => {
  const chum = thing('care_facility');
  await pushThings('alice', chum);
  await pushThings('alice', { ...chum, name: 'CHUM, pavilion D', edited_at: T + 120_000 });
  assert.deepEqual(await pushThings('alice', { ...chum, name: 'Older', edited_at: T + 60_000 }), { accepted: [chum.id], rejected: [] });
  assert.equal((await pullAs('alice')).things[0].name, 'CHUM, pavilion D');

  await pushThings('alice', { ...chum, deleted_at: T + 180_000 });
  await pushThings('alice', { ...chum, edited_at: T + 240_000 });
  assert.equal((await pullAs('alice')).things[0].deleted_at, T + 180_000);
});

test('a refused thing says why; a provider waits for the facility it works at', async () => {
  const alices = thing('supplier');
  await pushThings('alice', alices);
  const chum = thing('care_facility');
  const doctor = thing('care_provider', { works_at_id: chum.id });

  const result = await pushThings('bob',
    thing('supplier', { supplies: ['groceries'] }),
    thing('pharmacy'),
    thing('care_facility', { name: '' }),
    { ...alices, edited_at: T + 1 },
    doctor);
  assert.deepEqual(result.accepted, []);
  assert.deepEqual(result.rejected.map((r) => r.reason), ['invalid', 'invalid', 'invalid', 'not_yours', 'missing_link']);

  assert.deepEqual((await pushThings('bob', chum, doctor)).rejected, []);
  assert.deepEqual((await pullAs('alice')).things.map((t) => t.id), [alices.id]);
});

test('a push counts things and changes together against the limit', async () => {
  await assert.rejects(
    runAs('alice', (tx) => push(tx, { changes: Array(300).fill(mood()), things: Array(201).fill(thing('supplier')) })),
    /at most 500/,
  );
  await assert.rejects(runAs('alice', (tx) => push(tx, { changes: [], things: 'x' })), /things must be a list/);
});

test('a medication travels with its own columns, its look and where its facts came from', async () => {
  const panto = {
    kind: 'medication',
    id: randomUUID(),
    name: 'Pantoprazole',
    note: null,
    created_at: T,
    edited_at: null,
    not_used_since: null,
    deleted_at: null,
    brand: 'Tecta',
    reference_code: '02267233',
    form: 'Tablet, delayed release',
    strength: '40 mg',
    route: 'Oral',
    active_ingredient: 'Pantoprazole magnesium',
    atc_code: 'A02BC02',
    pill_shape: 'oval',
    pill_color: 'yellow',
    source: 'lookup',
    looked_up_at: T + 1,
  };
  const iron = { ...panto, id: randomUUID(), name: 'Iron', brand: null, reference_code: null, atc_code: null, source: 'manual', looked_up_at: null };
  assert.deepEqual(await pushThings('alice', panto, iron), { accepted: [panto.id, iron.id], rejected: [] });
  assert.deepEqual((await pullAs('alice')).things.map(({ change_seq, ...t }) => t), [panto, iron]);

  const refused = await pushThings('alice', { ...panto, id: randomUUID(), source: 'guess' }, { ...panto, id: randomUUID(), source: null });
  assert.deepEqual(refused.rejected.map((r) => r.reason), ['invalid', 'invalid']);
});

// The details of acts (0005): a course and its doses, each a record with its detail row.

const medicationThing = () => ({
  kind: 'medication', id: randomUUID(), name: 'Pantoprazole', note: null, created_at: T, edited_at: null,
  not_used_since: null, deleted_at: null, brand: null, reference_code: null, form: null, strength: '40 mg', route: null,
  active_ingredient: null, atc_code: null, pill_shape: null, pill_color: null, source: 'manual', looked_up_at: null,
});

const course = (medicationId, detail = {}, fields = {}) => mood({
  metric_id: 'medication_course', shape: 'Interval', time_set: false, values: {},
  time_utc: Date.parse('2026-12-01T05:00:00Z'),
  detail: {
    kind: 'medication_course', medication_id: medicationId, repeat: 'daily', days_of_week: null, every_days: null,
    doses: [{ time: '08:00', amount: 1 }, { time: '20:00' }], dose_unit: 'tablet', take_with: 'before_food',
    indication: 'Reflux', reorder_lead_days: 7, max_per_day: null, end_reason: null, ...detail,
  },
  ...fields,
});

const dose = (courseRecord, detail = {}) => mood({
  metric_id: 'medication_dose_taken', shape: 'Event', values: {},
  detail: {
    kind: 'dose_taken', course_id: courseRecord.id, medication_id: courseRecord.detail.medication_id,
    taken_or_skipped: 'taken', scheduled_for: '2026-12-06T08:00', amount: null, unit: null, end_reason: null, ...detail,
  },
});

test('a course and its doses travel with their detail rows, and come back unchanged', async () => {
  const panto = medicationThing();
  const daily = course(panto.id);
  const taken = dose(daily);
  const skipped = dose(daily, { taken_or_skipped: 'skipped', scheduled_for: '2026-12-06T20:00' });
  const asNeeded = dose(daily, { scheduled_for: null, amount: 0.5, unit: 'tablet' });
  assert.deepEqual(
    (await runAs('alice', (tx) => push(tx, { changes: [daily, taken, skipped, asNeeded], things: [panto] }))).rejected, []);

  const { records } = await pullAs('alice');
  assert.deepEqual(records.map(({ change_seq, ...r }) => r), [daily, taken, skipped, asNeeded]);
});

test('an edit replaces the detail row; a record sent without one keeps it; an older edit changes neither', async () => {
  const panto = medicationThing();
  const daily = course(panto.id);
  await runAs('alice', (tx) => push(tx, { changes: [daily], things: [panto] }));
  const { next } = await pullAs('alice');

  const ended = { ...daily, end_time_utc: Date.parse('2026-12-08T05:00:00Z'), edited_at: T + 120_000,
    detail: { ...daily.detail, end_reason: 'finished' } };
  await pushAs('alice', ended);
  const after = await pullAs('alice', { after: next });
  assert.deepEqual(after.records.map((r) => r.detail.end_reason), ['finished']);

  await pushAs('alice', { ...ended, edited_at: T + 180_000, note: 'from an older phone', detail: undefined });
  await pushAs('alice', { ...daily, edited_at: T + 90_000, detail: { ...daily.detail, repeat: 'as_needed', doses: [] } });
  const [last] = (await pullAs('alice')).records;
  assert.equal(last.note, 'from an older phone');
  assert.deepEqual(last.detail, ended.detail);
});

test('a detail row is refused when malformed, of another metric, or against the allowed keys', async () => {
  const panto = medicationThing();
  await pushThings('alice', panto);
  const daily = course(panto.id);
  const result = await pushAs('alice',
    course(panto.id, { doses: [{ time: '8h' }] }),
    course(panto.id, { kind: 'dose_taken' }),
    course(panto.id, { kind: 'stock_count' }),
    { ...dose(daily), metric_id: 'mood' },
    dose(daily, { scheduled_for: '2026-12-06 08:00' }),
    course(panto.id, { repeat: 'hourly' }),
    course(panto.id, { repeat: 'days', days_of_week: null }),
    course(panto.id, { take_with: 'with_wine' }),
    course(panto.id, { repeat: 'days', days_of_week: '1,4', doses: [{ time: '08:00', day: 8 }] }),
  );
  assert.deepEqual(result.accepted, []);
  assert.deepEqual(result.rejected.map((r) => r.reason), Array(9).fill('invalid'));
});

test('"On each…" takes carry their weekday and come back with it', async () => {
  const panto = medicationThing();
  await pushThings('alice', panto);
  const doses = [{ time: '08:00', amount: 1, day: 1 }, { time: '20:00', amount: 2, day: 4 }];
  const onDays = course(panto.id, { repeat: 'days', days_of_week: '1,4', doses });
  assert.deepEqual((await pushAs('alice', onDays)).rejected, []);
  const back = (await pullAs('alice')).records.find((r) => r.id === onDays.id);
  assert.deepEqual(back.detail.doses, doses);
});

test('a dose waits for its course and its medication; neither can be someone else\'s', async () => {
  const panto = medicationThing();
  const daily = course(panto.id);
  const taken = dose(daily);
  assert.deepEqual((await pushAs('alice', daily, taken)).rejected.map((r) => r.reason), ['missing_link', 'missing_link']);
  await pushThings('alice', panto);
  assert.deepEqual((await pushAs('alice', daily, taken)).rejected, []);

  const bobs = medicationThing();
  await pushThings('bob', bobs);
  assert.deepEqual((await pushAs('bob', dose(daily), course(panto.id))).rejected.map((r) => r.reason),
    ['missing_link', 'missing_link']);
  assert.deepEqual((await pullAs('bob')).records, []);
});
