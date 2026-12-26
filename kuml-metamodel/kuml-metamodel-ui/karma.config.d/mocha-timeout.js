// Mocha's default per-test timeout is 2 s. The hostile-input tests build and sort 100k diagnostics,
// which takes longer than that on a loaded CI runner. Their own time bound stays in the tests.
config.client = config.client || {};
config.client.mocha = config.client.mocha || {};
config.client.mocha.timeout = 60000;
