// POST /drugs/search { q } → { results }: the add flow's Health Canada search, on our copy of the Drug Product
// Database (drug_product, db/drugs.js). Products are grouped as the design's step 1 lists them: one result per
// ingredients + strength + dosage form + route; those whose ingredients start with the first word come first, then the
// most common. Each word must start a word of the brand or an ingredient ("iron" doesn't find spironolactone); a brand
// name ("pantoloc") finds its ingredient's groups.
import { BadRequest } from './sync.js';

const LIMIT = 20;
const escapeRegex = (s) => s.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
const escapeLike = (s) => s.replace(/[\\%_]/g, '\\$&');

export async function searchDrugs(tx, body) {
  const q = typeof body?.q === 'string' ? body.q.trim().toLowerCase() : null;
  if (q === null) throw new BadRequest('q must be text');
  const words = q.split(/\s+/).filter(Boolean).slice(0, 4);
  if (words.join('').length < 3) return { results: [] };
  const params = words.map((w) => `\\m${escapeRegex(w)}`);
  const where = params.map((_, i) => `search ~ $${i + 1}`).join(' AND ');
  const first = `${escapeLike(words[0])}%`;
  const { rows } = await tx.query(
    `SELECT ingredients, strength, dosage_form, form, route, min(atc_code) AS atc_code,
            count(*)::int AS products, min(din) AS din, max(din) AS last_din
       FROM drug_product
      WHERE ${where}
      GROUP BY ingredients, strength, dosage_form, form, route
      ORDER BY bool_or(lower(ingredients) LIKE $${params.length + 1}) DESC, count(*) DESC, ingredients, strength
      LIMIT ${LIMIT}`,
    [...params, first],
  );
  // The DIN only when the group is one product: several brands share a group.
  return {
    results: rows.map(({ din, last_din, ...r }) => ({ ...r, din: din === last_din ? din : null })),
  };
}
