// Health Canada's Drug Product Database extract (allfiles.zip: drug.txt, ingred.txt, form.txt, route.txt, ther.txt;
// quoted CSV, no header, joined by drug_code) turned into drug_product rows, and their load. Shared by the import
// script (Neon) and the tests (PGlite). Columns: the DPD "read me" (Data Extract), as of 2026-12.

/** Parses quoted CSV ("a","b ""c""",d), one array of fields per non-empty line. */
export function parseCsv(text) {
  const rows = [];
  let row = [];
  let field = '';
  let quoted = false;
  for (let i = 0; i < text.length; i++) {
    const c = text[i];
    if (quoted) {
      if (c === '"' && text[i + 1] === '"') { field += '"'; i++; }
      else if (c === '"') quoted = false;
      else field += c;
    } else if (c === '"') quoted = true;
    else if (c === ',') { row.push(field); field = ''; }
    else if (c === '\n' || c === '\r') {
      if (c === '\r' && text[i + 1] === '\n') i++;
      row.push(field); field = '';
      if (row.length > 1 || row[0] !== '') rows.push(row);
      row = [];
    } else field += c;
  }
  if (field !== '' || row.length) { row.push(field); rows.push(row); }
  return rows;
}

/** "PANTOPRAZOLE (PANTOPRAZOLE SODIUM)" → "Pantoprazole"; "VITAMIN D3" → "Vitamin D3", "VITAMIN A" → "Vitamin A". */
export function ingredientName(raw) {
  const base = raw.replace(/\s*\(.*\)\s*$/, '').trim().toLowerCase();
  const words = base.split(/\s+/).map((w, i) => (i > 0 && /^[a-z]\d*$/.test(w) ? w.toUpperCase() : w));
  const text = words.join(' ');
  return text.charAt(0).toUpperCase() + text.slice(1);
}

const UNITS = { MG: 'mg', MCG: 'µg', G: 'g', ML: 'mL', L: 'L', '%': '%', UNIT: 'units', KG: 'kg', MEQ: 'mEq', MMOL: 'mmol' };
const PER = { ACT: 'dose', VIAL: 'vial', SACHET: 'sachet', TAB: 'tablet', CAP: 'capsule', DROP: 'drop', SPRAY: 'spray' };
const CONCENTRATION = new Set(['W/W', 'W/V', 'V/V', '%']);

const number = (s) => (s === '' ? '' : String(Number(s)) === 'NaN' ? s : String(Number(s)));
const unit = (u) => UNITS[u.toUpperCase()] ?? u;

/** "40" "MG" → "40 mg"; per 5 mL → "250 mg/5 mL"; per mL → "5 mg/mL" (" / " is kept between ingredients). */
export function strengthText(value, strengthUnit, dosageValue, dosageUnit) {
  const amount = [number(value), unit(strengthUnit)].filter(Boolean).join(' ');
  const per = dosageUnit.toUpperCase();
  if (!per || CONCENTRATION.has(per)) return amount;
  const perUnit = PER[per] ?? unit(dosageUnit);
  return `${amount}/${[number(dosageValue), perUnit].filter(Boolean).join(' ')}`;
}

/** "TABLET (DELAYED-RELEASE)" → "Tablet, delayed release". */
export function dosageFormText(raw) {
  const text = raw.toLowerCase().replace(/\s*\(\s*/, ', ').replace(/\)/g, '').replace(/-/g, ' ').replace(/\s+/g, ' ').trim();
  return text.charAt(0).toUpperCase() + text.slice(1);
}

const INJECTED = /^(INTRAVENOUS|SUBCUTANEOUS|INTRAMUSCULAR|INTRADERMAL|EPIDURAL|INTRATHECAL|INTRAVITREAL|INTRA-|INTRACAVERNOSAL|BLOCK)/;

/**
 * One of the add flow's 12 forms (the app's MedicationForm keys) from Health Canada's form and routes
 * (decision 2026-12-09: their wording is not stored on the medication).
 */
export function formKey(form, routes) {
  const f = form.toUpperCase();
  const injected = routes.some((r) => INJECTED.test(r.toUpperCase()));
  const has = (r) => routes.some((x) => x.toUpperCase() === r);
  if (has('INHALATION')) return 'inhaler';
  if (injected && !/^(TABLET|CAPSULE)/.test(f)) return 'injection';
  if (/^(VAGINAL )?TABLET|^LOZENGE/.test(f)) return 'tablet';
  if (/^(VAGINAL )?CAPSULE/.test(f)) return 'capsule';
  if (/^PATCH/.test(f)) return 'patch';
  if (/^(POWDER|GRANULES)/.test(f)) return 'powder';
  if (f === 'DROPS' || ((has('OPHTHALMIC') || has('OTIC')) && /^(SOLUTION|SUSPENSION|LIQUID)/.test(f))) return 'drops';
  if (/^(SPRAY|AEROSOL(?! \(FOAM)|METERED-DOSE PUMP)/.test(f)) return 'spray';
  if (/^(CREAM|LOTION|OINTMENT|GEL|PASTE|FOAM|JELLY|AEROSOL \(FOAM)/.test(f)) return 'cream';
  if (/^(SOLUTION|LIQUID|SYRUP|SUSPENSION|ELIXIR|EMULSION|MOUTHWASH|TINCTURE|OIL|DISPERSION)/.test(f)) return 'liquid';
  return 'other';
}

const byCode = (rows) => {
  const map = new Map();
  for (const r of rows) {
    const list = map.get(r[0]) ?? [];
    list.push(r);
    map.set(r[0], list);
  }
  return map;
};

/**
 * drug_product rows from the extract's files (their text). Human products only (not disinfectants, veterinary or
 * radiopharmaceutical ones), each with at least one active ingredient and a form.
 */
export function buildProducts({ drug, ingred, form, route, ther }) {
  const ingredients = byCode(parseCsv(ingred));
  const forms = byCode(parseCsv(form));
  const routes = byCode(parseCsv(route));
  const classes = byCode(parseCsv(ther));
  const products = [];
  for (const d of parseCsv(drug)) {
    const [code, , kind, din, brand] = d;
    if (kind !== 'Human') continue;
    // Sorted by name, so a combination reads the same in every product ("Hydrochlorothiazide / Spironolactone").
    const ais = (ingredients.get(code) ?? []).toSorted((a, b) => ingredientName(a[2]).localeCompare(ingredientName(b[2])));
    const pharmForm = forms.get(code)?.[0]?.[2];
    if (!ais.length || !pharmForm) continue;
    const routeNames = (routes.get(code) ?? []).map((r) => r[2]);
    products.push({
      drug_code: Number(code),
      din,
      brand: brand.trim(),
      ingredients: ais.map((a) => ingredientName(a[2])).join(' / '),
      strength: ais.map((a) => strengthText(a[4], a[5], a[7], a[9])).join(' / '),
      dosage_form: dosageFormText(pharmForm),
      form: formKey(pharmForm, routeNames),
      route: routeNames.map((r) => r.toLowerCase()).join(', '),
      atc_code: classes.get(code)?.[0]?.[1] || null,
      search: [brand, ...ais.map((a) => a[2])].join(' ').toLowerCase(),
    });
  }
  return products;
}

const COLUMNS = ['drug_code', 'din', 'brand', 'ingredients', 'strength', 'dosage_form', 'form', 'route', 'atc_code', 'search'];
const TYPES = ['integer', 'text', 'text', 'text', 'text', 'text', 'text', 'text', 'text', 'text'];

/** Replaces the whole table with `products`, stamped `importedAt`, in the caller's transaction. */
export async function loadProducts(db, products, importedAt) {
  await db.query('DELETE FROM drug_product');
  const arrays = COLUMNS.map((c) => products.map((p) => p[c]));
  const unnest = COLUMNS.map((c, i) => `$${i + 1}::${TYPES[i]}[]`).join(', ');
  await db.query(
    `INSERT INTO drug_product (${COLUMNS.join(', ')}, imported_at)
     SELECT *, $${COLUMNS.length + 1}::timestamptz FROM unnest(${unnest})`,
    [...arrays, importedAt.toISOString()],
  );
}
