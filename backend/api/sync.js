// The sync API's two operations (decision "Sync: our own"), run inside a request's transaction (session.js), so
// row-level security already limits them to the signed-in person.
//
// Wire format: a record with the Room / Postgres column names, times in epoch milliseconds, its numbers as
// { quantity_key: value } and its links as [{ to_id, relation }]; a thing (a row of a catalogue: care_facility,
// care_provider, supplier, medication) with its table as `kind`, its columns by name, times in epoch milliseconds and
// a supplier's supplies as a list of keys:
//   push { changes: [record…], things?: [thing…] } → { accepted: [id…], rejected: [{ id, reason }…] }
//   pull { after, limit? } → { records: [record + change_seq…], things: [thing + change_seq…], next, more }
// Records and things share one change number (app.change_seq), so one cursor covers both; a page holds the
// `limit` oldest changes of either. `things` is optional on push, so a phone from before it still syncs.
// time_set false: the user gave a day but no time; time_utc is 00:00 of that day. Optional on push (true when
// absent: a client from before migration 0002 always had a real time).
//
// Latest edit wins: a change applies when its last moment (recorded or created, edited, deleted) is at least the
// stored one's, so a resent change applies again and an older one is accepted but dropped. A deletion is final: a later
// edit doesn't bring the record back.

export const MAX_CHANGES = 500;
export const MAX_PULL = 500;

/** A malformed request as a whole: the API answers 400 with the message. */
export class BadRequest extends Error {}

const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const isId = (v) => typeof v === 'string' && UUID.test(v);
const isText = (v) => typeof v === 'string' && v !== '';
const isInt = Number.isSafeInteger;
const isOptional = (check) => (v) => v == null || check(v);

const FIELDS = {
  id: isId,
  metric_id: isText,
  shape: isText,
  time_utc: isInt,
  time_set: isOptional((v) => typeof v === 'boolean'),
  end_time_utc: isOptional(isInt),
  zone_offset_s: isOptional(isInt),
  source: isText,
  recorded_at: isInt,
  edited_at: isOptional(isInt),
  deleted_at: isOptional(isInt),
  note: isOptional((v) => typeof v === 'string'),
  schema_version: isInt,
};

// The columns of each thing table, as on the wire, with their check. Every thing has the first block, a Resources
// catalogue the second (0003_resources.sql), a Products catalogue the third (0004_medication.sql).
const text = isOptional((v) => typeof v === 'string');
const time = isOptional(isInt);
const THING = { id: isId, name: isText, note: text, created_at: isInt, edited_at: time, not_used_since: time, deleted_at: time };
const RESOURCE = { type: text, address: text, phone: text, website: text, contact_person: text };
const PRODUCT = { brand: text, reference_code: text, form: text };
const THINGS = {
  care_facility: { ...THING, ...RESOURCE, department: text },
  care_provider: { ...THING, ...RESOURCE, specialty: text, works_at_id: isOptional(isId) },
  supplier: { ...THING, ...RESOURCE, supplies: (v) => Array.isArray(v) && v.every(isText) },
  medication: {
    ...THING, ...PRODUCT, strength: text, route: text, active_ingredient: text, atc_code: text, pill_shape: text,
    pill_color: text, source: isText, looked_up_at: time,
  },
};
const TIMES = new Set(['created_at', 'edited_at', 'not_used_since', 'deleted_at', 'looked_up_at']);

/** Whether `thing` has the wire format of its `kind`; the database checks the rest (supplies keys, links). */
function thingWellFormed(thing) {
  const fields = Object.hasOwn(THINGS, thing?.kind ?? '') ? THINGS[thing.kind] : undefined;
  return fields !== undefined && Object.entries(fields).every(([name, check]) => check(thing[name]));
}

/** Whether `change` has the wire format; the database checks the rest (shape and source names, ranges). */
function wellFormed(change) {
  if (change === null || typeof change !== 'object') return false;
  if (!Object.entries(FIELDS).every(([name, check]) => check(change[name]))) return false;
  const values = change.values ?? {};
  const links = change.links ?? [];
  return typeof values === 'object' && !Array.isArray(values)
    && Object.values(values).every(Number.isFinite)
    && Array.isArray(links)
    && links.every((l) => l !== null && typeof l === 'object' && isId(l.to_id) && isText(l.relation));
}

// Postgres error codes → why a change was refused. `missing_link` may pass later, once the linked record is pushed;
// the others never will.
const REASONS = {
  '42501': 'not_yours', // row-level security: the id belongs to someone else
  '23503': 'missing_link', // foreign key: a link to a record the server doesn't have (yet)
};
const reasonOf = (error) => REASONS[error.code] ?? (error.code?.startsWith('2') ? 'invalid' : null);

const toTime = (n) => `to_timestamp($${n}::float8 / 1000)`;

const UPSERT = `
  INSERT INTO record AS r (id, metric_id, shape, time_utc, end_time_utc, zone_offset_s, source, recorded_at,
                           edited_at, deleted_at, note, schema_version, time_set)
  VALUES ($1, $2, $3, ${toTime(4)}, ${toTime(5)}, $6, $7, ${toTime(8)},
          ${toTime(9)}, ${toTime(10)}, $11, $12, $13)
  ON CONFLICT (id) DO UPDATE SET
    metric_id = excluded.metric_id, shape = excluded.shape, time_utc = excluded.time_utc, time_set = excluded.time_set,
    end_time_utc = excluded.end_time_utc, zone_offset_s = excluded.zone_offset_s, source = excluded.source,
    recorded_at = excluded.recorded_at, edited_at = excluded.edited_at,
    deleted_at = coalesce(r.deleted_at, excluded.deleted_at), note = excluded.note,
    schema_version = excluded.schema_version
  WHERE greatest(excluded.recorded_at, excluded.edited_at, excluded.deleted_at)
     >= greatest(r.recorded_at, r.edited_at, r.deleted_at)
  RETURNING id`;

/** Applies one change: the record, then its values and links replaced as a whole. False when an older edit. */
async function apply(tx, c) {
  const { rows } = await tx.query(UPSERT, [
    c.id, c.metric_id, c.shape, c.time_utc, c.end_time_utc ?? null, c.zone_offset_s ?? null, c.source,
    c.recorded_at, c.edited_at ?? null, c.deleted_at ?? null, c.note ?? null, c.schema_version, c.time_set ?? true,
  ]);
  if (rows.length === 0) return false;
  await tx.query('DELETE FROM record_value WHERE record_id = $1', [c.id]);
  for (const [key, value] of Object.entries(c.values ?? {})) {
    await tx.query('INSERT INTO record_value (record_id, quantity_key, value) VALUES ($1, $2, $3)', [c.id, key, value]);
  }
  await tx.query('DELETE FROM record_link WHERE from_id = $1', [c.id]);
  for (const link of c.links ?? []) {
    await tx.query('INSERT INTO record_link (from_id, to_id, relation) VALUES ($1, $2, $3)', [c.id, link.to_id, link.relation]);
  }
  return true;
}

/** The upsert of one thing table: latest edit wins and a deletion is final, as for records. */
function thingUpsert(kind) {
  const columns = Object.keys(THINGS[kind]);
  const values = columns.map((c, i) => (TIMES.has(c) ? toTime(i + 1) : c === 'supplies' ? `$${i + 1}::text[]` : `$${i + 1}`));
  const updates = columns.filter((c) => c !== 'id')
    .map((c) => (c === 'deleted_at' ? 'deleted_at = coalesce(t.deleted_at, excluded.deleted_at)' : `${c} = excluded.${c}`));
  return `
    INSERT INTO ${kind} AS t (${columns.join(', ')}) VALUES (${values.join(', ')})
    ON CONFLICT (id) DO UPDATE SET ${updates.join(', ')}
    WHERE greatest(excluded.created_at, excluded.edited_at, excluded.deleted_at)
       >= greatest(t.created_at, t.edited_at, t.deleted_at)
    RETURNING id`;
}
const THING_UPSERTS = Object.fromEntries(Object.keys(THINGS).map((kind) => [kind, thingUpsert(kind)]));

async function applyThing(tx, thing) {
  const params = Object.keys(THINGS[thing.kind]).map((c) => thing[c] ?? (c === 'supplies' ? [] : null));
  await tx.query(THING_UPSERTS[thing.kind], params);
}

/**
 * Applies each thing, then each change, on its own (a savepoint each), so one refused doesn't hold back the
 * others. Things first: an act may point at a thing sent in the same push.
 */
export async function push(tx, body) {
  const changes = body?.changes;
  const things = body?.things ?? [];
  if (!Array.isArray(changes)) throw new BadRequest('changes must be a list');
  if (!Array.isArray(things)) throw new BadRequest('things must be a list');
  if (changes.length + things.length > MAX_CHANGES) throw new BadRequest(`at most ${MAX_CHANGES} changes per push`);

  const accepted = [];
  const rejected = [];
  const each = async (items, isWellFormed, applyOne) => {
    for (const item of items) {
      if (!isWellFormed(item)) {
        rejected.push({ id: isId(item?.id) ? item.id : null, reason: 'invalid' });
        continue;
      }
      await tx.query('SAVEPOINT change');
      try {
        await applyOne(tx, item);
        await tx.query('RELEASE SAVEPOINT change');
        accepted.push(item.id);
      } catch (error) {
        const reason = reasonOf(error);
        if (!reason) throw error;
        await tx.query('ROLLBACK TO SAVEPOINT change');
        rejected.push({ id: item.id, reason });
      }
    }
  };
  await each(things, thingWellFormed, applyThing);
  await each(changes, wellFormed, apply);
  return { accepted, rejected };
}

const ms = (column) => `(extract(epoch FROM ${column}) * 1000)::bigint AS ${column}`;

const PULL_RECORDS = `
  SELECT id, metric_id, shape, ${ms('time_utc')}, time_set, ${ms('end_time_utc')}, zone_offset_s, source, ${ms('recorded_at')},
         ${ms('edited_at')}, ${ms('deleted_at')}, note, schema_version, change_seq
  FROM record WHERE change_seq > $1 ORDER BY change_seq LIMIT $2`;

const num = (v) => (v == null ? null : Number(v));

const THING_PULLS = Object.fromEntries(Object.entries(THINGS).map(([kind, fields]) => {
  const columns = Object.keys(fields).map((c) => (TIMES.has(c) ? ms(c) : c));
  return [kind, `SELECT ${columns.join(', ')}, change_seq FROM ${kind} WHERE change_seq > $1 ORDER BY change_seq LIMIT $2`];
}));

/**
 * The records and things changed after change number `after`, oldest change first: the `limit` oldest changes
 * of every table together. Records come with their values and links.
 */
export async function pull(tx, body) {
  const after = body?.after ?? 0;
  const limit = body?.limit ?? MAX_PULL;
  if (!isInt(after) || after < 0) throw new BadRequest('after must be a change number');
  if (!isInt(limit) || limit < 1 || limit > MAX_PULL) throw new BadRequest(`limit must be 1 to ${MAX_PULL}`);

  const { rows } = await tx.query(PULL_RECORDS, [after, limit]);
  const thingRows = [];
  for (const [kind, sql] of Object.entries(THING_PULLS)) {
    thingRows.push(...(await tx.query(sql, [after, limit])).rows.map((t) => ({ kind, ...t })));
  }
  const seqs = [...rows, ...thingRows].map((r) => num(r.change_seq)).sort((a, b) => a - b).slice(0, limit);
  const last = seqs.at(-1) ?? after;
  const inPage = (r) => num(r.change_seq) <= last;

  const things = thingRows.filter(inPage).sort((a, b) => num(a.change_seq) - num(b.change_seq)).map((t) => {
    const thing = { ...t, change_seq: num(t.change_seq) };
    for (const c of Object.keys(THINGS[t.kind])) if (TIMES.has(c)) thing[c] = num(t[c]);
    return thing;
  });
  const records = rows.filter(inPage).map((r) => ({
    ...r,
    time_utc: num(r.time_utc),
    end_time_utc: num(r.end_time_utc),
    recorded_at: num(r.recorded_at),
    edited_at: num(r.edited_at),
    deleted_at: num(r.deleted_at),
    change_seq: num(r.change_seq),
    values: {},
    links: [],
  }));
  if (records.length > 0) {
    const byId = new Map(records.map((r) => [r.id, r]));
    const ids = [...byId.keys()];
    const values = await tx.query('SELECT record_id, quantity_key, value FROM record_value WHERE record_id = ANY($1::uuid[])', [ids]);
    for (const v of values.rows) byId.get(v.record_id).values[v.quantity_key] = v.value;
    const links = await tx.query(
      'SELECT from_id, to_id, relation FROM record_link WHERE from_id = ANY($1::uuid[]) ORDER BY to_id, relation', [ids]);
    for (const l of links.rows) byId.get(l.from_id).links.push({ to_id: l.to_id, relation: l.relation });
  }
  return { records, things, next: last, more: seqs.length === limit };
}
