// POST /drugs/search { q } → { results }: the add flow's Health Canada search, on our copy of the Drug Product
// Database (drug_product, db/drugs.js). One result per ingredients + strength + dosage form + route + brand, so nearly
// always one product with its DIN ("Pantoprazole 40 mg [Pantoloc]"); those whose ingredients start with the first word
// come first, then the most common ingredient + strength + form, then by brand. Each word must start a word of the brand or an ingredient ("iron" doesn't find spironolactone); a brand
// name ("pantoloc") finds its ingredient's groups. Digits alone search the DIN instead: one result per product, those
// whose DIN starts with them, or the DIN typed without its leading zeros ("2229453" finds 02229453).
import { BadRequest } from './sync.js';

const LIMIT = 50;
const escapeRegex = (s) => s.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
const escapeLike = (s) => s.replace(/[\\%_]/g, '\\$&');

export async function searchDrugs(tx, body) {
  const q = typeof body?.q === 'string' ? body.q.trim().toLowerCase() : null;
  if (q === null) throw new BadRequest('q must be text');
  if (/^\d+$/.test(q)) return searchDin(tx, q);
  const words = q.split(/\s+/).filter(Boolean).slice(0, 4);
  if (words.join('').length < 3) return { results: [] };
  const params = words.map((w) => `\\m${escapeRegex(w)}`);
  const where = params.map((_, i) => `search ~ $${i + 1}`).join(' AND ');
  const first = `${escapeLike(words[0])}%`;
  const { rows } = await tx.query(
    `SELECT ingredients, strength, dosage_form, form, route, brand, min(atc_code) AS atc_code,
            count(*)::int AS products, min(din) AS din, max(din) AS last_din
       FROM drug_product
      WHERE ${where}
      GROUP BY ingredients, strength, dosage_form, form, route, brand
      ORDER BY bool_or(lower(ingredients) LIKE $${params.length + 1}) DESC,
               sum(count(*)) OVER (PARTITION BY ingredients, strength, dosage_form, form, route) DESC,
               ingredients, strength, dosage_form, route, brand
      LIMIT ${LIMIT}`,
    [...params, first],
  );
  // The DIN only when the group is one product (a brand may come in a few packagings, each with its DIN).
  return {
    results: rows.map(({ din, last_din, brand, ...r }) => ({ ...r, brand: brandName(brand), din: din === last_din ? din : null })),
  };
}

async function searchDin(tx, digits) {
  if (digits.length < 3) return { results: [] };
  const { rows } = await tx.query(
    `SELECT ingredients, strength, dosage_form, form, route, brand, atc_code, 1 AS products, din
       FROM drug_product
      WHERE din LIKE $1 OR din = lpad($2, 8, '0')
      ORDER BY din = lpad($2, 8, '0') DESC, din, drug_code
      LIMIT ${LIMIT}`,
    [`${digits}%`, digits.slice(0, 8)],
  );
  return { results: rows.map((r) => ({ ...r, brand: brandName(r.brand) })) };
}

/** Health Canada writes brands in capitals: "TEVA-PANTOPRAZOLE" reads "Teva-Pantoprazole". */
export function brandName(brand) {
  if (!brand) return null;
  return brand.toLowerCase().replace(/(^|[\s\-/(.])(\p{L})/gu, (_, sep, letter) => sep + letter.toUpperCase());
}
