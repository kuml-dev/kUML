// Guard for the browser tests: a green exit code of Playwright is not enough, because skipped tests,
// `test.fixme` or an empty selection also end green.
// Usage: node tests/check-results.mjs <results.json>
import { readFileSync } from 'node:fs';

function fail(message) {
  console.error(`check-results: ${message}`);
  process.exit(1);
}

const path = process.argv[2];
if (!path) fail('usage: node tests/check-results.mjs <results.json>');

let report;
try {
  report = JSON.parse(readFileSync(path, 'utf8'));
} catch (error) {
  fail(`cannot read ${path}: ${error.message}`);
}

const stats = report?.stats;
const counters = ['expected', 'skipped', 'unexpected', 'flaky'];
if (!counters.every((name) => Number.isInteger(stats?.[name]))) fail(`${path} has no usable stats`);
console.log(`check-results: ${counters.map((name) => `${name}=${stats[name]}`).join(' ')}`);

if (stats.expected === 0) fail('no test ran');
for (const name of ['skipped', 'unexpected', 'flaky']) {
  if (stats[name] > 0) fail(`${stats[name]} ${name} test(s)`);
}
if (!Array.isArray(report.errors) || report.errors.length > 0) {
  fail(`the report contains errors: ${JSON.stringify(report.errors)}`);
}
