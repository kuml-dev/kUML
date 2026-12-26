import { defineConfig } from '@playwright/test';

// The Docker setup mounts /output; CI and scripts/ci/run-web-browser-tests.sh set KUML_WEB_TEST_OUTPUT.
const outputRoot = process.env.KUML_WEB_TEST_OUTPUT ?? '/output';

export default defineConfig({
  testDir: '.',
  testMatch: 'editor.spec.mjs',
  outputDir: `${outputRoot}/playwright-test-results`,
  forbidOnly: !!process.env.CI,
  retries: 0,
  // The server has a render budget of 30 s of its own.
  timeout: 60_000,
  // The server accepts at most four renders at once and answers 503 beyond that.
  workers: 1,
  reporter: [
    ['line'],
    ['html', { outputFolder: `${outputRoot}/playwright-report`, open: 'never' }],
    ['json', { outputFile: `${outputRoot}/results.json` }],
  ],
  use: {
    baseURL: process.env.KUML_WEB_URL ?? 'http://127.0.0.1:8080',
    // Headless Chromium hides scrollbars by default; the scrollbar size test needs real ones.
    launchOptions: { ignoreDefaultArgs: ['--hide-scrollbars'] },
    trace: 'retain-on-failure',
  },
});
