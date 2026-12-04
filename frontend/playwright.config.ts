import { defineConfig } from '@playwright/test';

const channel = process.env.PLAYWRIGHT_CHANNEL ?? 'msedge';
export default defineConfig({
  testDir: './e2e',
  testIgnore: '**/phase2-finance.spec.ts',
  fullyParallel: false,
  workers: 1,
  use: {
    baseURL: process.env.E2E_BASE_URL ?? 'http://127.0.0.1:8088',
    headless: true,
    ...(channel === 'chromium' ? {} : { channel }),
  },
  reporter: 'list',
});
