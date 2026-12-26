import { defineConfig } from '@playwright/test';

export default defineConfig({
  testDir: '.',
  testMatch: 'editor.spec.mjs',
  outputDir: '/output/playwright-test-results',
  // The server accepts at most four renders at once and answers 503 beyond that.
  workers: 1,
  reporter: [
    ['line'],
    ['html', { outputFolder: '/output/playwright-report', open: 'never' }],
  ],
  use: {
    baseURL: process.env.KUML_WEB_URL ?? 'http://127.0.0.1:8080',
    // Headless Chromium hides scrollbars by default; the scrollbar size test needs real ones.
    launchOptions: { ignoreDefaultArgs: ['--hide-scrollbars'] },
  },
});
