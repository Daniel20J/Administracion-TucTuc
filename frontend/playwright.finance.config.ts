import { defineConfig } from '@playwright/test';
import base from './playwright.config';

// Financial time travel uses a test-classpath Spring server, never the normal app.
export default defineConfig({ ...base, testIgnore: [], testMatch: '**/phase2-finance.spec.ts' });
