// Replaces drug_product with Health Canada's current Drug Product Database extract (marketed products), as the
// database owner:
//   npm run import:drugs:neon        (the Keychain item "lauwell-neon-migrate", as for the migrations)
//   DATABASE_URL='postgres://…' npm run import:drugs
// Health Canada refreshes the extract monthly; run this when you want newer data. Needs `unzip` (macOS has it).
import { execFileSync } from 'node:child_process';
import { mkdtempSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import pg from 'pg';
import { connectionConfig, isPostgresUrl } from './connect.js';
import { buildProducts, loadProducts } from './drugs.js';

const EXTRACT = 'https://www.canada.ca/content/dam/hc-sc/documents/services/drug-product-database/allfiles.zip';
const FILES = ['drug', 'ingred', 'form', 'route', 'ther'];

const url = process.env.DATABASE_URL;
if (!isPostgresUrl(url)) {
  console.error('DATABASE_URL is not set to a postgresql:// URL');
  process.exit(1);
}

const response = await fetch(EXTRACT);
if (!response.ok) {
  console.error(`download failed: HTTP ${response.status}`);
  process.exit(1);
}
const dir = mkdtempSync(join(tmpdir(), 'dpd-'));
const zip = join(dir, 'allfiles.zip');
writeFileSync(zip, Buffer.from(await response.arrayBuffer()));
const utf8 = new TextDecoder('utf-8', { fatal: true });
const latin1 = new TextDecoder('latin1');
const read = (name) => {
  const bytes = execFileSync('unzip', ['-p', zip, `${name}.txt`], { maxBuffer: 64 * 1024 * 1024 });
  try { return utf8.decode(bytes); } catch { return latin1.decode(bytes); }
};
const products = buildProducts(Object.fromEntries(FILES.map((f) => [f, read(f)])));
rmSync(dir, { recursive: true, force: true });

const client = new pg.Client(connectionConfig(url));
await client.connect();
try {
  await client.query('BEGIN');
  await loadProducts(client, products, new Date());
  await client.query('COMMIT');
  console.log(`drug_product: ${products.length} products`);
} catch (error) {
  await client.query('ROLLBACK').catch(() => {});
  console.error(error.message);
  process.exitCode = 1;
} finally {
  await client.end();
}
