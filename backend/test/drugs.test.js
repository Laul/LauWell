// The Health Canada drug search: the extract turned into drug_product rows (db/drugs.js), loaded, and searched through
// the API (api/drugs.js) on PGlite, as lauwell_api.
import { test, beforeEach } from 'node:test';
import assert from 'node:assert/strict';
import { PGlite } from '@electric-sql/pglite';
import { migrate } from '../db/migrations.js';
import { buildProducts, dosageFormText, formKey, ingredientName, loadProducts, parseCsv, strengthText } from '../db/drugs.js';
import { inRequest } from '../api/session.js';
import { brandName, searchDrugs } from '../api/drugs.js';
import { makeHandler } from '../api/handler.js';

// A few products in the extract's format (CRLF, quoted, no header). drug.txt: code, category, class, DIN, brand, …
const csv = (...rows) => rows.map((r) => r.map((f) => `"${f}"`).join(',')).join('\r\n') + '\r\n';
const EXTRACT = {
  drug: csv(
    ['1', '', 'Human', '02229453', 'PANTOLOC', '', 'N'],
    ['2', '', 'Human', '02285479', 'TEVA-PANTOPRAZOLE', '', 'N'],
    ['3', '', 'Human', '02291665', 'PMS-PANTOPRAZOLE', '', 'N'],
    ['4', '', 'Human', '02229454', 'PANTOPRAZOLE FOR INJECTION', '', 'N'],
    ['5', '', 'Human', '02238830', 'CLAVULIN', '', 'N'],
    ['6', '', 'Human', '02100001', 'ALDACTONE', '', 'N'],
    ['7', '', 'Disinfectant', '02100002', 'CLEAN-IT', '', 'N'],
    ['8', '', 'Human', '02100003', 'NO INGREDIENT', '', 'N'],
  ),
  // code, ai code, ingredient, supplied, strength, unit, type, dosage value, base, dosage unit, notes
  ingred: csv(
    ['1', '1', 'PANTOPRAZOLE (PANTOPRAZOLE SODIUM)', 'I', '40', 'MG', '', '', 'N', '', ''],
    ['2', '1', 'PANTOPRAZOLE (PANTOPRAZOLE SODIUM)', 'I', '40.0', 'MG', '', '', 'N', '', ''],
    ['3', '1', 'PANTOPRAZOLE (PANTOPRAZOLE SODIUM)', 'I', '40', 'MG', '', '', 'N', '', ''],
    ['4', '1', 'PANTOPRAZOLE (PANTOPRAZOLE SODIUM)', 'I', '40', 'MG', '', '', 'N', 'VIAL', ''],
    ['5', '2', 'CLAVULANIC ACID (POTASSIUM CLAVULANATE)', 'I', '125', 'MG', '', '', 'N', '', ''],
    ['5', '3', 'AMOXICILLIN (AMOXICILLIN TRIHYDRATE)', 'I', '875', 'MG', '', '', 'N', '', ''],
    ['6', '4', 'SPIRONOLACTONE', 'I', '25', 'MG', '', '', 'N', '', ''],
    ['7', '5', 'BENZALKONIUM CHLORIDE', 'I', '0.1', '%', '', '', 'N', 'W/W', ''],
  ),
  form: csv(
    ['1', '17', 'TABLET (ENTERIC-COATED)'],
    ['2', '17', 'TABLET (DELAYED-RELEASE)'],
    ['3', '17', 'TABLET (DELAYED-RELEASE)'],
    ['4', '40', 'POWDER FOR SOLUTION'],
    ['5', '1', 'TABLET'],
    ['6', '1', 'TABLET'],
    ['7', '2', 'LIQUID'],
    ['8', '1', 'TABLET'],
  ),
  route: csv(['1', '56', 'ORAL'], ['2', '56', 'ORAL'], ['3', '56', 'ORAL'], ['4', '1', 'INTRAVENOUS'], ['5', '56', 'ORAL'], ['6', '56', 'ORAL']),
  ther: csv(['1', 'A02BC02', 'PANTOPRAZOLE'], ['2', 'A02BC02', 'PANTOPRAZOLE'], ['5', 'J01CR02', 'AMOXICILLIN AND BETA-LACTAMASE INHIBITOR']),
};

test('the extract is quoted CSV, doubled quotes included', () => {
  assert.deepEqual(parseCsv('"1","a ""b""",c\r\n\r\n"2","",""\r\n'), [['1', 'a "b"', 'c'], ['2', '', '']]);
});

test('names, strengths and forms read as the add flow shows them', () => {
  assert.equal(ingredientName('PANTOPRAZOLE (PANTOPRAZOLE SODIUM)'), 'Pantoprazole');
  assert.equal(ingredientName('VITAMIN D3'), 'Vitamin D3');
  assert.equal(ingredientName('VITAMIN A'), 'Vitamin A');
  assert.equal(strengthText('40.0', 'MG', '', ''), '40 mg');
  assert.equal(strengthText('250', 'MG', '5', 'ML'), '250 mg/5 mL');
  assert.equal(strengthText('100', 'MCG', '', 'ACT'), '100 µg/dose');
  assert.equal(strengthText('100', 'UNIT', '', 'ML'), '100 units/mL');
  assert.equal(strengthText('1', '%', '', 'W/W'), '1 %');
  assert.equal(dosageFormText('TABLET (DELAYED-RELEASE)'), 'Tablet, delayed release');
  assert.equal(dosageFormText('POWDER FOR SOLUTION'), 'Powder for solution');
});

test("Health Canada's forms map to the add flow's 12, by form and route", () => {
  const cases = [
    ['TABLET (ENTERIC-COATED)', ['ORAL'], 'tablet'],
    ['LOZENGE', ['BUCCAL'], 'tablet'],
    ['CAPSULE (EXTENDED-RELEASE)', ['ORAL'], 'capsule'],
    ['POWDER FOR SOLUTION', ['INTRAVENOUS'], 'injection'],
    ['SOLUTION', ['SUBCUTANEOUS'], 'injection'],
    ['POWDER FOR SUSPENSION', ['ORAL'], 'powder'],
    ['SOLUTION', ['ORAL'], 'liquid'],
    ['SOLUTION', ['OPHTHALMIC'], 'drops'],
    ['DROPS', ['ORAL'], 'drops'],
    ['AEROSOL (METERED-DOSE)', ['INHALATION'], 'inhaler'],
    ['SPRAY (METERED-DOSE)', ['NASAL'], 'spray'],
    ['AEROSOL (FOAM)', ['TOPICAL'], 'cream'],
    ['OINTMENT', ['TOPICAL'], 'cream'],
    ['PATCH (EXTENDED-RELEASE)', ['TRANSDERMAL'], 'patch'],
    ['SUPPOSITORY', ['RECTAL'], 'other'],
  ];
  for (const [form, routes, key] of cases) assert.equal(formKey(form, routes), key, form);
});

test('only human products with an ingredient and a form are kept; a combination reads in name order', () => {
  const products = buildProducts(EXTRACT);
  assert.deepEqual(products.map((p) => p.drug_code), [1, 2, 3, 4, 5, 6]);
  const clavulin = products.find((p) => p.brand === 'CLAVULIN');
  assert.equal(clavulin.ingredients, 'Amoxicillin / Clavulanic acid');
  assert.equal(clavulin.strength, '875 mg / 125 mg');
  assert.equal(clavulin.atc_code, 'J01CR02');
  const injection = products.find((p) => p.drug_code === 4);
  assert.deepEqual([injection.strength, injection.form, injection.route, injection.atc_code], ['40 mg/vial', 'injection', 'intravenous', null]);
});

let db;

beforeEach(async () => {
  db = new PGlite();
  await migrate(db);
  await loadProducts(db, buildProducts(EXTRACT), new Date('2026-12-10T12:00:00Z'));
  await db.exec('SET ROLE lauwell_api');
});

const search = (q) => inRequest(db, 'alice', (tx) => searchDrugs(tx, { q }));

test('one result per brand, the most common ingredient + strength + form first', async () => {
  const { results } = await search('pantoprazole');
  const tablet = { ingredients: 'Pantoprazole', strength: '40 mg', form: 'tablet', route: 'oral', atc_code: 'A02BC02', products: 1 };
  assert.deepEqual(results, [
    { ...tablet, dosage_form: 'Tablet, delayed release', brand: 'Pms-Pantoprazole', din: '02291665', atc_code: null },
    { ...tablet, dosage_form: 'Tablet, delayed release', brand: 'Teva-Pantoprazole', din: '02285479' },
    { ...tablet, dosage_form: 'Tablet, enteric coated', brand: 'Pantoloc', din: '02229453' },
    { ingredients: 'Pantoprazole', strength: '40 mg/vial', dosage_form: 'Powder for solution', form: 'injection', route: 'intravenous', atc_code: null, products: 1, brand: 'Pantoprazole For Injection', din: '02229454' },
  ]);
});

test('brands read in normal case', () => {
  assert.equal(brandName('TEVA-PANTOPRAZOLE'), 'Teva-Pantoprazole');
  assert.equal(brandName('GRAVOL'), 'Gravol');
  assert.equal(brandName('APO-AMOXI CLAV'), 'Apo-Amoxi Clav');
  assert.equal(brandName(null), null);
});

test('a brand finds its ingredient; words must start a word; too short finds nothing', async () => {
  assert.deepEqual((await search('Pantoloc')).results.map((r) => r.din), ['02229453']);
  assert.deepEqual((await search('clav amox')).results.map((r) => r.ingredients), ['Amoxicillin / Clavulanic acid']);
  assert.deepEqual((await search('lactone')).results, []);
  assert.deepEqual((await search('pa')).results, []);
  assert.deepEqual((await search('a.*')).results, [], 'regex characters are taken as text');
  assert.deepEqual((await search('clean')).results, [], 'disinfectants are left out');
});

test('digits search the DIN, one result per product', async () => {
  assert.deepEqual((await search('02229453')).results, [
    { ingredients: 'Pantoprazole', strength: '40 mg', dosage_form: 'Tablet, enteric coated', form: 'tablet', route: 'oral', brand: 'Pantoloc', atc_code: 'A02BC02', products: 1, din: '02229453' },
  ]);
  assert.deepEqual((await search('2229453')).results.map((r) => r.din), ['02229453'], 'leading zeros may be left out');
  assert.deepEqual((await search('022294')).results.map((r) => r.din), ['02229453', '02229454'], 'a DIN prefix finds each product');
  assert.deepEqual((await search('02')).results, [], 'too short finds nothing');
  assert.deepEqual((await search('99999999')).results, []);
});

test('lauwell_api can read the catalogue but not change it', async () => {
  await assert.rejects(db.query('DELETE FROM drug_product'), /permission denied/);
  await assert.rejects(db.query("UPDATE drug_product SET brand = 'X'"), /permission denied/);
});

test('POST /drugs/search needs a signed-in user and text', async () => {
  const handler = makeHandler({
    verifyToken: async (token) => { if (token !== 'ok') throw new Error('bad'); return { uid: 'alice' }; },
    runAs: (uid, fn) => inRequest(db, uid, fn),
  });
  const call = async (headers, body) => {
    const res = { code: 0, body: null, status(c) { this.code = c; return this; }, json(b) { this.body = b; return this; } };
    await handler({ path: '/drugs/search', method: 'POST', headers, body }, res);
    return res;
  };
  assert.equal((await call({}, { q: 'pantoloc' })).code, 401);
  assert.equal((await call({ authorization: 'Bearer ok' }, { q: 3 })).code, 400);
  const ok = await call({ authorization: 'Bearer ok' }, { q: 'pantoloc' });
  assert.equal(ok.code, 200);
  assert.equal(ok.body.results[0].ingredients, 'Pantoprazole');
});
