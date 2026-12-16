import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';
import tailwindcss from '@tailwindcss/vite';

// One UI, two builds: `vite build` for the Windows app (loaded from app://bundle) and
// `vite build --mode web` for the website (served by the worker from ../web/dist).
// A strict CSP goes into both production builds; in dev mode Vite's HMR needs inline scripts
// and websockets, which this policy would block. The Windows UI makes no network calls itself
// (everything goes through the main process); the web UI calls its own origin and Google
// Calendar, which allows calls from web pages. Both show the main Google account's photo from
// Google's image server.
const policy = (web) =>
  [
    "default-src 'self'",
    "style-src 'self' 'unsafe-inline'",
    // The main Google account's photo on the account button (lib/profile.js, docs/decisions.md 2026-12-16).
    "img-src 'self' data: https://*.googleusercontent.com",
    web ? "connect-src 'self' https://www.googleapis.com https://people.googleapis.com" : "connect-src 'self'",
    "object-src 'none'",
    "base-uri 'self'",
    "form-action 'self'",
  ].join('; ');

const htmlPlugin = (web) => ({
  name: 'planner-html',
  apply: 'build',
  transformIndexHtml(html) {
    const head = [`<meta http-equiv="Content-Security-Policy" content="${policy(web)}" />`];
    if (web) {
      head.push('<link rel="icon" href="/favicon.ico" sizes="any" />', '<link rel="icon" href="/favicon.svg" type="image/svg+xml" />', '<link rel="apple-touch-icon" href="/apple-touch-icon.png" />', '<link rel="manifest" href="/manifest.webmanifest" />', '<meta name="theme-color" content="#2D7FF9" />');
    }
    return html.replace('<head>', `<head>\n    ${head.join('\n    ')}`);
  },
});

export default defineConfig(({ mode }) => {
  const web = mode === 'web';
  return {
    plugins: [react(), tailwindcss(), htmlPlugin(web)],
    // Relative base for the Windows bundle; the website lives at the root of its origin.
    base: web ? '/' : './',
    publicDir: web ? '../web/public' : false,
    build: {
      outDir: web ? '../web/dist' : 'dist',
      emptyOutDir: true,
    },
    server: {
      port: 5173,
      strictPort: true,
    },
  };
});
