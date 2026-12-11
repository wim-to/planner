// The PC tools of the AI testers (docs/testing.md, "AI testers"): the Planner UI (windows/dist,
// the same UI as the website) in Chrome, with made-up accounts and data (demo-api.js), driven by
// an AI agent one command at a time. No dependency: Chrome is driven over the Chrome DevTools
// Protocol with Node's built-in fetch and WebSocket (Node 22 or newer).
//
//   node testers/desktop/desktop.mjs start <persona.json>   starts the server and Chrome (stays running)
//   node testers/desktop/desktop.mjs screen <dir> <NN>       screenshot <dir>/<NN>.png + what is on screen
//   node testers/desktop/desktop.mjs click X Y | dblclick X Y | rightclick X Y | hover X Y
//   node testers/desktop/desktop.mjs drag X1 Y1 X2 Y2
//   node testers/desktop/desktop.mjs scroll X Y down|up [amount]
//   node testers/desktop/desktop.mjs type "text"              types into the focused field
//   node testers/desktop/desktop.mjs key Enter | Escape | Tab | ctrl+k | shift+Tab | ArrowLeft ...
//   node testers/desktop/desktop.mjs reload | stop
import { spawn } from 'node:child_process';
import { createServer } from 'node:http';
import { existsSync, mkdirSync, mkdtempSync, readFileSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { extname, join, normalize, resolve } from 'node:path';
import { describeScreen, keyEvent, parseKey } from './desktop-lib.mjs';

const HERE = import.meta.dirname;
const ROOT = resolve(HERE, '..', '..');
const DIST = resolve(process.env.PLANNER_DIST || join(ROOT, 'windows', 'dist'));
const PORT = Number(process.env.DEMO_PORT || 8765);
const CDP_PORT = Number(process.env.CDP_PORT || 9333);
const STATE = join(tmpdir(), 'planner-desktop-tester.json');
const sleep = (ms) => new Promise((done) => setTimeout(done, ms));

const TYPES = { '.html': 'text/html', '.js': 'text/javascript', '.css': 'text/css', '.svg': 'image/svg+xml', '.png': 'image/png', '.ico': 'image/x-icon', '.woff2': 'font/woff2', '.json': 'application/json' };

/** The static server: windows/dist, with the demo scripts added to index.html before the app. */
function serve(persona) {
  const demoOptions = `window.__plannerDemo = ${JSON.stringify({ theme: persona.theme || 'light', lang: persona.lang || 'nl', view: persona.view || 'week', empty: persona.empty === true })};
window.__plannerErrors = [];
const keep = (kind) => (...args) => window.__plannerErrors.push(kind + ': ' + args.map((a) => (a && a.stack) || String(a)).join(' ').slice(0, 300));
const realError = console.error.bind(console);
console.error = (...args) => { keep('console.error')(...args); realError(...args); };
window.addEventListener('error', (e) => keep('error')(e.message));
window.addEventListener('unhandledrejection', (e) => keep('unhandled')(e.reason));
`;
  const server = createServer((req, res) => {
    const path = decodeURIComponent(new URL(req.url, 'http://x').pathname);
    if (path === '/demo-options.js') return res.writeHead(200, { 'content-type': 'text/javascript' }).end(demoOptions);
    if (path === '/demo-api.js') return res.writeHead(200, { 'content-type': 'text/javascript' }).end(readFileSync(join(HERE, 'demo-api.js')));
    const file = normalize(join(DIST, path === '/' ? 'index.html' : path));
    if (!file.startsWith(DIST) || !existsSync(file)) return res.writeHead(404).end();
    let body = readFileSync(file);
    if (file.endsWith('index.html')) body = String(body).replace('<script type="module"', '<script src="./demo-options.js"></script><script src="./demo-api.js"></script>\n    <script type="module"');
    res.writeHead(200, { 'content-type': TYPES[extname(file)] || 'application/octet-stream' }).end(body);
  });
  server.listen(PORT, '127.0.0.1');
  return server;
}

function chromePath() {
  const candidates = [process.env.CHROME, '/usr/bin/google-chrome', '/usr/bin/chromium', '/usr/bin/chromium-browser', '/opt/pw-browsers/chromium/chrome-linux/chrome'];
  const found = candidates.find((p) => p && existsSync(p));
  if (!found) throw new Error('No Chrome found: set CHROME to its path');
  return found;
}

// ---- Chrome DevTools Protocol ----

class Cdp {
  constructor(socket) {
    this.socket = socket;
    this.next = 1;
    this.pending = new Map();
    socket.addEventListener('message', (message) => {
      const data = JSON.parse(String(message.data));
      if (data.id && this.pending.has(data.id)) {
        const { done, reject } = this.pending.get(data.id);
        this.pending.delete(data.id);
        if (data.error) reject(new Error(data.error.message));
        else done(data.result);
      }
    });
  }
  static async page(tries = 50) {
    for (let i = 0; i < tries; i++) {
      try {
        const list = await (await fetch(`http://127.0.0.1:${CDP_PORT}/json/list`)).json();
        const target = list.find((t) => t.type === 'page' && t.url.startsWith(`http://127.0.0.1:${PORT}`)) || list.find((t) => t.type === 'page');
        if (target) {
          const socket = new WebSocket(target.webSocketDebuggerUrl);
          await new Promise((done, reject) => {
            socket.addEventListener('open', done);
            socket.addEventListener('error', () => reject(new Error('Could not connect to Chrome')));
          });
          return new Cdp(socket);
        }
      } catch {
        // Chrome is not up yet.
      }
      await sleep(300);
    }
    throw new Error('Chrome is not running: run `start` first');
  }
  send(method, params = {}) {
    const id = this.next++;
    return new Promise((done, reject) => {
      this.pending.set(id, { done, reject });
      this.socket.send(JSON.stringify({ id, method, params }));
    });
  }
  close() {
    this.socket.close();
  }
}

async function evaluate(cdp, expression) {
  const r = await cdp.send('Runtime.evaluate', { expression, awaitPromise: true, returnByValue: true });
  if (r.exceptionDetails) throw new Error(r.exceptionDetails.exception?.description || r.exceptionDetails.text);
  return r.result.value;
}

// Runs in the page: every visible element a person can act on, with its centre.
const COLLECT = `(() => {
  const out = [];
  const seen = new Set();
  const sel = 'button, a[href], input, textarea, select, [role=button], [role=tab], [role=menuitem], [role=option], [role=checkbox], [role=switch], [role=radio], [role=link], [role=gridcell], [tabindex]:not([tabindex="-1"]), [draggable=true], [aria-label], h1, h2, h3, [role=dialog], [role=alert], [role=status]';
  for (const el of document.querySelectorAll(sel)) {
    const r = el.getBoundingClientRect();
    if (r.width < 2 || r.height < 2 || r.bottom < 0 || r.right < 0 || r.top > innerHeight || r.left > innerWidth) continue;
    const cs = getComputedStyle(el);
    if (cs.visibility === 'hidden' || cs.display === 'none' || Number(cs.opacity) === 0) continue;
    const cx = Math.round(r.left + r.width / 2), cy = Math.round(r.top + r.height / 2);
    const top = document.elementFromPoint(Math.min(Math.max(cx, 0), innerWidth - 1), Math.min(Math.max(cy, 0), innerHeight - 1));
    const covered = top && !el.contains(top) && !top.contains(el);
    const key = cx + ',' + cy + el.tagName;
    if (seen.has(key)) continue;
    seen.add(key);
    out.push({
      tag: el.tagName.toLowerCase(), role: el.getAttribute('role') || '', type: el.getAttribute('type') || '',
      label: el.getAttribute('aria-label') || '', title: el.getAttribute('title') || '',
      text: (el.innerText || el.value || el.placeholder || '').replace(/\\s+/g, ' ').trim().slice(0, 80),
      value: el.tagName === 'SELECT' ? (el.options[el.selectedIndex] || {}).text || '' : (el.tagName === 'INPUT' || el.tagName === 'TEXTAREA') ? el.value.slice(0, 60) : '',
      options: el.tagName === 'SELECT' ? [...el.options].map((o) => o.text).slice(0, 12) : [],
      checked: el.getAttribute('aria-checked') || el.getAttribute('aria-pressed') || el.getAttribute('aria-selected') || (el.type === 'checkbox' ? String(el.checked) : ''),
      disabled: !!(el.disabled || el.getAttribute('aria-disabled') === 'true'),
      x: cx, y: cy, w: Math.round(r.width), h: Math.round(r.height), covered: !!covered,
    });
  }
  const errors = (window.__plannerErrors || []).splice(0);
  const focused = document.activeElement && document.activeElement !== document.body ? (document.activeElement.getAttribute('aria-label') || document.activeElement.tagName.toLowerCase()) : '';
  return { items: out, errors, focused, scrollWidth: document.documentElement.scrollWidth, width: innerWidth, height: innerHeight };
})()`;

async function screen(dir, nn) {
  const cdp = await Cdp.page();
  try {
    mkdirSync(dir, { recursive: true });
    await sleep(400);
    const shot = await cdp.send('Page.captureScreenshot', { format: 'png' });
    const file = join(dir, `${nn}.png`);
    writeFileSync(file, Buffer.from(shot.data, 'base64'));
    const info = await evaluate(cdp, COLLECT);
    const text = describeScreen(info);
    writeFileSync(join(dir, `${nn}.txt`), text);
    console.log(`Screenshot: ${file}\n${text}`);
  } finally {
    cdp.close();
  }
}

async function mouse(cdp, type, x, y, extra = {}) {
  await cdp.send('Input.dispatchMouseEvent', { type, x, y, button: 'left', clickCount: 1, ...extra });
}

async function act(cmd, args) {
  const cdp = await Cdp.page();
  const n = args.map(Number);
  try {
    switch (cmd) {
      case 'click':
      case 'dblclick':
      case 'rightclick': {
        const button = cmd === 'rightclick' ? 'right' : 'left';
        await mouse(cdp, 'mouseMoved', n[0], n[1], { button: 'none' });
        await mouse(cdp, 'mousePressed', n[0], n[1], { button });
        await mouse(cdp, 'mouseReleased', n[0], n[1], { button });
        if (cmd === 'dblclick') {
          await mouse(cdp, 'mousePressed', n[0], n[1], { clickCount: 2 });
          await mouse(cdp, 'mouseReleased', n[0], n[1], { clickCount: 2 });
        }
        break;
      }
      case 'hover':
        await mouse(cdp, 'mouseMoved', n[0], n[1], { button: 'none' });
        break;
      case 'drag': {
        const [x1, y1, x2, y2] = n;
        await mouse(cdp, 'mouseMoved', x1, y1, { button: 'none' });
        await mouse(cdp, 'mousePressed', x1, y1);
        for (let i = 1; i <= 12; i++) {
          await mouse(cdp, 'mouseMoved', x1 + ((x2 - x1) * i) / 12, y1 + ((y2 - y1) * i) / 12, { buttons: 1 });
          await sleep(30);
        }
        await mouse(cdp, 'mouseReleased', x2, y2);
        break;
      }
      case 'scroll': {
        const amount = Number(args[3] || 400) * (args[2] === 'up' ? -1 : 1);
        await cdp.send('Input.dispatchMouseEvent', { type: 'mouseWheel', x: n[0], y: n[1], deltaX: 0, deltaY: amount });
        break;
      }
      case 'type':
        await cdp.send('Input.insertText', { text: args.join(' ') });
        break;
      case 'key': {
        const key = parseKey(args[0] || '');
        await cdp.send('Input.dispatchKeyEvent', keyEvent(key, 'keyDown'));
        await cdp.send('Input.dispatchKeyEvent', keyEvent(key, 'keyUp'));
        break;
      }
      case 'reload':
        await cdp.send('Page.reload');
        break;
      case 'choose': {
        // A native dropdown (<select>) opens a list the browser draws itself, which a click can't
        // reach in a headless browser: pick the option by its text, as a person picking it would.
        const text = args.slice(2).join(' ');
        const picked = await evaluate(cdp, `(() => {
          const el = document.elementFromPoint(${n[0]}, ${n[1]});
          const sel = el && el.closest('select');
          if (!sel) return 'no dropdown at that point';
          const opt = [...sel.options].find((o) => o.text.trim() === ${JSON.stringify(text)}.trim());
          if (!opt) return 'no option ' + ${JSON.stringify(text)} + ' (options: ' + [...sel.options].map((o) => o.text).join(', ') + ')';
          sel.focus();
          Object.getOwnPropertyDescriptor(HTMLSelectElement.prototype, 'value').set.call(sel, opt.value);
          sel.dispatchEvent(new Event('input', { bubbles: true }));
          sel.dispatchEvent(new Event('change', { bubbles: true }));
          return 'ok';
        })()`);
        if (picked !== 'ok') throw new Error(picked);
        break;
      }
      default:
        throw new Error(`Unknown command ${cmd}`);
    }
    await sleep(500);
    console.log('ok');
  } finally {
    cdp.close();
  }
}

async function start(personaFile) {
  const persona = JSON.parse(readFileSync(personaFile, 'utf8'));
  if (process.env.DESKTOP_CHILD !== '1') {
    // Keep the server and Chrome running after this command returns.
    const child = spawn(process.execPath, [import.meta.filename, 'start', personaFile], { detached: true, stdio: 'ignore', env: { ...process.env, DESKTOP_CHILD: '1' } });
    child.unref();
    // Chrome on a busy CI runner can take a while to open its first page (once >15 s, 2026-12-10).
    const cdp = await Cdp.page(300);
    for (let i = 0; i < 60; i++) {
      const ready = await evaluate(cdp, 'document.readyState === "complete" && !!document.querySelector("#root > *")').catch(() => false);
      if (ready) break;
      await sleep(500);
    }
    cdp.close();
    await sleep(2500);
    console.log(`Planner is open in Chrome at ${persona.width}x${persona.height} (${persona.lang}, ${persona.theme}).`);
    return;
  }
  serve(persona);
  const profile = mkdtempSync(join(tmpdir(), 'planner-tester-'));
  const width = persona.width || 1280;
  const height = persona.height || 800;
  const args = [
    '--headless=new', `--remote-debugging-port=${CDP_PORT}`, `--user-data-dir=${profile}`, `--window-size=${width},${height}`,
    `--lang=${persona.locale || persona.lang || 'nl'}`, '--no-first-run', '--no-default-browser-check', '--disable-gpu', '--hide-scrollbars',
    `--force-device-scale-factor=${persona.scale || 1}`,
    ...(persona.theme === 'dark' ? ['--force-dark-mode', '--blink-settings=preferredColorScheme=0'] : []),
    ...(process.getuid && process.getuid() === 0 ? ['--no-sandbox'] : []),
    `http://127.0.0.1:${PORT}/`,
  ];
  const chrome = spawn(chromePath(), args, { stdio: 'ignore' });
  writeFileSync(STATE, JSON.stringify({ server: process.pid, chrome: chrome.pid }));
  chrome.on('exit', () => process.exit(0));
  // Set the viewport exactly (the window size includes nothing in headless mode, but be sure).
  const cdp = await Cdp.page(300);
  await cdp.send('Emulation.setDeviceMetricsOverride', { width, height, deviceScaleFactor: persona.scale || 1, mobile: false });
  if (persona.theme) await cdp.send('Emulation.setEmulatedMedia', { features: [{ name: 'prefers-color-scheme', value: persona.theme === 'dark' ? 'dark' : 'light' }] });
  if (persona.timezone) await cdp.send('Emulation.setTimezoneOverride', { timezoneId: persona.timezone });
  await cdp.send('Page.reload');
  // The overrides last while this connection is open: keep it.
}

function stop() {
  if (!existsSync(STATE)) return;
  const { server, chrome } = JSON.parse(readFileSync(STATE, 'utf8'));
  for (const pid of [chrome, server]) {
    try {
      process.kill(pid);
    } catch {
      // Already gone.
    }
  }
}

const [cmd, ...args] = process.argv.slice(2);
try {
  if (cmd === 'start') await start(args[0]);
  else if (cmd === 'screen') await screen(resolve(args[0]), args[1] || '00');
  else if (cmd === 'stop') stop();
  else await act(cmd, args);
  if (process.env.DESKTOP_CHILD !== '1') process.exit(0);
} catch (e) {
  console.error(String(e.message || e));
  process.exit(1);
}
