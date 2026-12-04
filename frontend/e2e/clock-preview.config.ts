import { defineConfig } from 'vite';

// Serves the compiled frontend against the test-classpath backend, on loopback only.
export default defineConfig({
  preview: {
    host: '127.0.0.1', port: 8099, strictPort: true,
    proxy: { '/api': { target: 'http://127.0.0.1:8098', changeOrigin: false } },
  },
});
