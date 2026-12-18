// The "Screenshots" run (docs/testing.md, "Screenshot run"): starts the real app, walks through the
// screens that need no sign-in and saves a screenshot of every step into <folder>/shots/, with the
// result of each step in <folder>/steps.jsonl and a table in <folder>/README.md.
//
//   npm run screenshots                 (builds the app first, then runs this)
//   node scripts/screenshots.mjs [folder]   (folder defaults to screenshots-out)
//
// No extra dependency: the app is started with Chromium's --remote-debugging-port and driven over
// the Chrome DevTools Protocol with Node's built-in fetch and WebSocket (Node 22 or newer). The
// logic that can be tested without a window is in screenshots-lib.mjs.
import { spawn } from 'node:child_process';
import { appendFileSync, mkdirSync, mkdtempSync, openSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { createRequire } from 'node:module';
import { tmpdir } from 'node:os';
import { join, resolve } from 'node:path';
import { backdrop, buildReport, findByLabel, findOption, parseSteps, pickPageTarget, shotName, textShown } from './screenshots-lib.mjs';

const APP_DIR = resolve(import.meta.dirname, '..');
const OUT = resolve(process.argv[2] || 'screenshots-out');
const SHOTS = join(OUT, 'shots');
const PORT = 9222;
const sleep = (ms) => new Promise((done) => setTimeout(done, ms));

// ---- Chrome DevTools Protocol, over Node's built-in WebSocket ----

class Cdp {
  constructor(socket) {
    this.socket = socket;
    this.next = 1;
    this.pending = new Map();
    this.events = [];
    socket.addEventListener('message', (message) => {
      const data = JSON.parse(String(message.data));
      if (data.id && this.pending.has(data.id)) {
        const { resolve: done, reject } = this.pending.get(data.id);
        this.pending.delete(data.id);
        if (data.error) reject(new Error(`${data.error.message}`));
        else done(data.result);
      } else if (data.method) this.events.push(data);
    });
  }
  static connect(url) {
    return new Promise((done, reject) => {
      const socket = new WebSocket(url);
      socket.addEventListener('open', () => done(new Cdp(socket)));
      socket.addEventListener('error', () => reject(new Error('Could not connect to the app over the debugging port')));
    });
  }
  send(method, params = {}) {
    const id = this.next++;
    return new Promise((done, reject) => {
      this.pending.set(id, { resolve: done, reject });
      this.socket.send(JSON.stringify({ id, method, params }));
    });
  }
}

// ---- Starting the app ----

let app = null;
let cdp = null;

async function startApp() {
  const electron = createRequire(import.meta.url)('electron');
  const userData = mkdtempSync(join(tmpdir(), 'screenshots-userdata-'));
  const env = { ...process.env, XDG_CONFIG_HOME: userData };
  // The app must load its built files (dist/), not a dev server, and run as an app, not as Node.js.
  delete env.VITE_DEV_SERVER_URL;
  delete env.ELECTRON_RUN_AS_NODE;
  const log = openSync(join(OUT, 'app.log'), 'w');
  const args = ['.', `--remote-debugging-port=${PORT}`, `--user-data-dir=${userData}`];
  // Linux containers run as root, where Chromium's sandbox cannot start. Windows keeps the sandbox.
  if (process.platform === 'linux') args.push('--no-sandbox');
  app = spawn(electron, args, { cwd: APP_DIR, env, stdio: ['ignore', log, log] });
  let exited = null;
  app.on('exit', (code) => (exited = code ?? 'signal'));

  let target = null;
  for (let i = 0; i < 150 && !target; i++) {
    if (exited !== null) throw new Error(`The app stopped at start-up (exit ${exited}), see app.log`);
    try {
      const list = await (await fetch(`http://127.0.0.1:${PORT}/json/list`)).json();
      target = pickPageTarget(list);
    } catch {
      // The debugging port is not open yet.
    }
    if (!target) await sleep(400);
  }
  if (!target) throw new Error('The app window did not show up within a minute');
  cdp = await Cdp.connect(target.webSocketDebuggerUrl);
  await cdp.send('Page.enable');
  await cdp.send('Runtime.enable');
  // Windows may be in dark mode on the machine that runs this: start from light, the way the app looks by default.
  await cdp.send('Emulation.setEmulatedMedia', { features: [{ name: 'prefers-color-scheme', value: 'light' }] });
}

async function stopApp() {
  if (cdp) {
    // The app closes the connection instead of answering, so don't wait for an answer.
    await Promise.race([cdp.send('Browser.close').catch(() => {}), sleep(2000)]);
  }
  await sleep(500);
  if (app && app.exitCode === null) app.kill();
}

// ---- Driving the page ----

/** Runs an expression in the page and returns its value. */
async function evaluate(expression) {
  const result = await cdp.send('Runtime.evaluate', { expression, awaitPromise: true, returnByValue: true });
  if (result.exceptionDetails) throw new Error(result.exceptionDetails.exception?.description || result.exceptionDetails.text);
  return result.result.value;
}

/** An expression that calls one of the functions of screenshots-lib.mjs inside the page. */
const inPage = (fn, ...args) => `(${fn.toString()})(document, ${args.map((a) => JSON.stringify(a)).join(', ')})`;

async function waitFor(what, check, seconds = 10) {
  const until = Date.now() + seconds * 1000;
  for (;;) {
    let value = false;
    try {
      value = await check();
    } catch {
      // The page is busy (for instance reloading); try again.
    }
    if (value) return;
    if (Date.now() > until) throw new Error(`Timed out after ${seconds} s waiting for ${what}`);
    await sleep(200);
  }
}

const pageText = () => evaluate('document.body.innerText');
const waitText = (text, seconds) => waitFor(`the text "${text}"`, async () => textShown(await pageText(), text), seconds);
const waitNoText = (text, seconds) => waitFor(`"${text}" to be gone`, async () => !textShown(await pageText(), text), seconds);

async function click(label, mode = 'exact') {
  await waitFor(`a button "${label}"`, () => evaluate(`(() => { const el = ${inPage(findByLabel, label, mode)}; if (!el) return false; el.click(); return true; })()`));
}

/** Chooses the option with this text in whichever drop-down list has it. */
async function choose(optionText) {
  const script = `(() => { const hit = ${inPage(findOption, optionText)}; if (!hit) return false;
    Object.getOwnPropertyDescriptor(HTMLSelectElement.prototype, 'value').set.call(hit.select, hit.value);
    hit.select.dispatchEvent(new Event('change', { bubbles: true })); return true; })()`;
  await waitFor(`an option "${optionText}"`, () => evaluate(script));
}

/** Types into the first text box inside `selector`, like a person would (real input events). */
async function type(selector, text) {
  await waitFor(`a text box in ${selector}`, () => evaluate(`(() => { const el = document.querySelector(${JSON.stringify(selector)}); if (!el) return false; el.focus(); return true; })()`));
  await cdp.send('Input.insertText', { text });
}

/** A key press, sent to whatever has the focus (the page's shortcuts listen on the window). */
async function press(key) {
  await evaluate(`(document.activeElement || document.body).dispatchEvent(new KeyboardEvent('keydown', { key: ${JSON.stringify(key)}, bubbles: true, cancelable: true }))`);
}

/** Settings: goes back to the start page (the Projecten tile and the cards), from however deep a page is open. */
async function settingsList() {
  for (let i = 0; i < 5 && (await evaluate("document.querySelector('.panel-back') !== null")); i++) {
    await evaluate("document.querySelector('.panel-back')?.click()");
    await sleep(150);
  }
  await waitFor('the settings start page', () => evaluate("document.getElementById('set-projects') !== null"));
}

/** Settings: clicks the row or card with this id and waits for the page `section` it opens. */
async function settingsOpen(id, section) {
  await waitFor(`the settings row ${id}`, () => evaluate(`(() => { const el = document.getElementById(${JSON.stringify(id)}); if (!el) return false; el.click(); return true; })()`));
  await waitFor(`the settings page ${section}`, () => evaluate(`document.getElementById(${JSON.stringify(section)}) !== null`));
}

/** Settings: opens one of the cards of the start page (going back to the start page first). */
async function settingsPage(page, section) {
  await settingsList();
  await settingsOpen(`set-${page}`, section);
}
const attribute = (name) => evaluate(`document.documentElement.getAttribute(${JSON.stringify(name)})`);

/** The size the page is laid out for, whatever the machine's screen is. */
async function viewport(width, height) {
  await cdp.send('Emulation.setDeviceMetricsOverride', { width, height, deviceScaleFactor: 1, mobile: false });
  await sleep(400);
}

// ---- Steps, screenshots and the report ----

const failures = [];
let shotCount = 0;

/** Runs one check, saves a screenshot either way and records the result; the walk goes on after a failure. */
async function step(flow, name, detail, check) {
  let status = 'OK';
  let shown = detail;
  try {
    await check();
  } catch (error) {
    status = 'FAIL';
    shown = String(error instanceof Error ? error.message : error).split('\n')[0];
    failures.push(`${flow}: ${name}: ${shown}`);
  }
  await sleep(250);
  shotCount += 1;
  const shot = shotName(shotCount, flow, name);
  try {
    // What Windows would paint behind the transparent (Mica) parts of the page: see backdrop().
    const dark = await evaluate("matchMedia('(prefers-color-scheme: dark)').matches");
    await cdp.send('Emulation.setDefaultBackgroundColorOverride', { color: backdrop(dark === true) });
  } catch {
    // An older Chromium without this command: the picture is still taken, on white.
  }
  try {
    const picture = await cdp.send('Page.captureScreenshot', { format: 'png' });
    writeFileSync(join(SHOTS, shot), Buffer.from(picture.data, 'base64'));
  } catch (error) {
    status = 'FAIL';
    shown = `no screenshot: ${error.message}`;
    failures.push(`${flow}: ${name}: ${shown}`);
  }
  appendFileSync(join(OUT, 'steps.jsonl'), JSON.stringify({ status, flow, step: name, detail: shown, shot }) + '\n');
  console.log(`${status === 'OK' ? 'ok  ' : 'FAIL'} ${flow}: ${name}${status === 'OK' ? '' : `: ${shown}`}`);
}

// ---- The walk through Planner (what is on screen without signing in) ----
// Planner starts in Dutch (the default language). A fresh settings folder is used, so the first
// screen is the first-run setup. Screens that need a Google, Notion or ClickUp account (the
// calendar, tasks, time) are not covered.

async function walk() {
  await viewport(1280, 800);
  await waitFor('the first screen', async () => !textShown(await pageText(), 'Laden…') && (await pageText()).trim() !== '', 30);

  let flow = 'Dutch, light';
  await step(flow, 'First-run setup', 'Shows "Welkom bij Planner" with only "Aanmelden met Google" (no step count before signing in)', async () => {
    await waitText('Welkom bij Planner');
    await waitText('Aanmelden met Google');
    if (textShown(await pageText(), 'Stap 1 van')) throw new Error('The welcome shows a step count');
  });
  await step(flow, 'Signed out after the setup', 'Shows the sign-in card "Meld je aan bij Google" and the top bar (search, settings; the calendar buttons come with the calendar)', async () => {
    // The welcome step has no skip (Planner needs Google): mark the setup done, as after signing out.
    // Reloaded from outside: the app blocks a page's own navigation (will-navigate), location.reload() too.
    await evaluate("localStorage.setItem('planner.onboarding', JSON.stringify({ done: true })); true");
    await cdp.send('Page.reload', { ignoreCache: false });
    await sleep(1500);
    await waitText('Meld je aan bij Google');
    await waitFor('the button "Zoeken (Ctrl+K)"', () => evaluate(`${inPage(findByLabel, 'Zoeken (Ctrl+K)')} !== null`));
  });
  await step(flow, 'Search', 'Search opens; a search without results says "Niets gevonden."', async () => {
    await click('Zoeken (Ctrl+K)');
    await waitText('Zoeken in taken en afspraken');
    await type('.panel input', 'zzz');
    await waitText('Niets gevonden.');
  });
  await step(flow, 'Close search', 'The panel closes again', async () => {
    await click('Sluiten');
    await waitNoText('Zoeken in taken en afspraken');
  });
  await step(flow, 'Keyboard shortcuts', 'The "?" key opens the list "Sneltoetsen", with Esc and the keys of a block and the small calendar', async () => {
    await press('?');
    await waitText('Sneltoetsen');
    await waitText('Menu, venster of paneel sluiten');
    await waitText('Acties van een blok tonen');
    await waitText('Vorige of volgende maand in de kleine kalender');
  });
  await step(flow, 'Close the shortcuts', 'The list closes again', async () => {
    await click('Sluiten');
    await waitNoText('Sneltoetsen');
  });
  await step(flow, 'Settings', 'The avatar button opens Instellingen: the big tile Projecten ("0 projecten") on top, then the cards Accounts, AI-assistenten, Meldingen and Weergave (the tile Agenda\u2019s joins it after Google sign-in)', async () => {
    await click('Instellingen');
    await waitText('Projecten');
    await waitText('0 projecten');
    for (const id of ['set-projects', 'set-accounts', 'set-claude', 'set-notify', 'set-display']) {
      if (!(await evaluate(`document.getElementById(${JSON.stringify(id)}) !== null`))) throw new Error(`The settings row ${id} is missing`);
    }
    if (await evaluate("document.getElementById('set-calendars') !== null")) throw new Error('Agenda\u2019s shows without a Google account');
  });
  for (const [page, id, name] of [['accounts', 's-accounts', 'Accounts'], ['claude', 's-claude', 'AI assistants'], ['notify', 's-notify', 'Notifications'], ['display', 's-display', 'Appearance']]) {
    await step(flow, `Settings: ${name}`, 'The page is on screen, with an arrow back to the start page', async () => {
      await settingsPage(page, id);
      if (!(await evaluate("document.querySelector('.panel-back') !== null"))) throw new Error('The page has no arrow back');
    });
  }
  await step(flow, 'Windows and back-up', 'Windows (start-up, mini timer) and Back-up are cards of their own on the start page, as in 1.53.3 (2026-12-16)', async () => {
    await settingsList();
    for (const id of ['set-windows', 'set-backup']) {
      if (!(await evaluate(`document.getElementById(${JSON.stringify(id)}) !== null`))) throw new Error(`The card ${id} is missing`);
    }
  });
  await step(flow, 'Notification order', 'Meldingen lists its parts in order: Afspraken, Taken, then the timer (Routines comes third once routines are on)', async () => {
    await settingsPage('notify', 's-notify');
    // Each part is its own page since PR 380: the start page holds one row per part.
    const ids = await evaluate("[...document.querySelectorAll('#s-notify [id^=\"notify-\"]')].map((el) => el.id)");
    if (ids.join('|') !== 'notify-events|notify-tasks|notify-timer') throw new Error(`The rows are ${ids.join(', ')}`);
  });
  await step(flow, 'Back to the start page', 'The arrow in the header returns to the Projecten tile and the cards', async () => {
    await evaluate("document.querySelector('.panel-back')?.click()");
    await waitFor('the settings start page', () => evaluate("document.getElementById('set-accounts') !== null && document.getElementById('set-projects') !== null"));
  });
  await step(flow, 'Add a project', 'The tile Projecten opens the list; "Project toevoegen" opens the new project\u2019s page with the name "Nieuw project"; typing "Demo" in its place and going back shows "Demo" in the list and "1 project" on the tile', async () => {
    await settingsPage('projects', 's-projects');
    await settingsOpen('set-project-add', 'pp-slots');
    await waitFor('the name box with "Nieuw project"', () => evaluate("(() => { const el = document.querySelector('.settings-panel .sub input'); if (!el || el.value !== 'Nieuw project') return false; el.value = ''; return true; })()"));
    await type('.settings-panel .sub input', 'Demo');
    // Leaving the box saves the name, as a click on the arrow back does.
    await evaluate('document.activeElement?.blur()');
    await evaluate("document.querySelector('.panel-back')?.click()");
    await waitFor('the project in the list', async () => (await evaluate("[...document.querySelectorAll('#s-projects .list-row')].map((r) => r.innerText).join('|')")).includes('Demo'));
    await settingsList();
    await waitFor('"1 project" on the tile', async () => (await evaluate("document.getElementById('set-projects')?.innerText || ''")).includes('1 project'));
  });
  await step(flow, 'Project page', 'The project opens on its own page: name, colour and the rows Projecttijd, Takenbronnen, Routines, Tijdregistratie and Vergaderverslagen, with an arrow back', async () => {
    await settingsPage('projects', 's-projects');
    await waitFor('the row of the project Demo', () => evaluate("(() => { const el = [...document.querySelectorAll('#s-projects .list-row-open')].find((b) => b.innerText.trim() === 'Demo'); if (!el) return false; el.click(); return true; })()"));
    for (const id of ['pp-slots', 'pp-sources', 'pp-routines', 'pp-time', 'pp-notes']) {
      await waitFor(`the project row ${id}`, () => evaluate(`document.getElementById(${JSON.stringify(id)}) !== null`));
    }
    if (!(await evaluate("document.querySelector('.panel-back') !== null"))) throw new Error('The project page has no arrow back');
  });
  await step(flow, 'Sources need an account', 'Takenbronnen: the "Toevoegen" button is greyed out, with "Nog niet verbonden: Notion, ClickUp, Google." under it', async () => {
    await settingsOpen('pp-sources', 's-part-sources');
    await waitText('Nog niet verbonden: Notion, ClickUp, Google.');
    if (!(await evaluate("[...document.querySelectorAll('#s-part-sources button')].some((b) => b.innerText.trim() === 'Toevoegen' && b.disabled)"))) throw new Error('The button "Toevoegen" can be clicked without an account');
  });
  await step(flow, 'Meeting notes per project', 'Vergaderverslagen: the button "Database voor verslagen kiezen" is greyed out without Notion', async () => {
    await evaluate("document.querySelector('.panel-back')?.click()");
    await settingsOpen('pp-notes', 's-part-notes');
    await waitFor('the meeting notes button', () => evaluate("[...document.querySelectorAll('#s-part-notes button')].some((b) => b.innerText.trim() === 'Database voor verslagen kiezen' && b.disabled)"));
  });
  await step(flow, 'Toggl for time tracking', 'Tijdregistratie, Toggl Track: one way to add a Toggl account, the button "Toggl-account toevoegen", no second key box', async () => {
    await evaluate("document.querySelector('.panel-back')?.click()");
    await settingsOpen('pp-time', 's-part-time');
    await click('Toggl Track');
    await waitFor('the button "Toggl-account toevoegen"', () => evaluate("[...document.querySelectorAll('#s-part-time button')].some((b) => b.innerText.trim() === 'Toggl-account toevoegen')"));
    if (await evaluate("document.querySelector('#s-part-time input[type=password]') !== null")) throw new Error('The project still has its own box for the Toggl key');
  });
  await step(flow, 'Question above the settings', 'On the project page, "Project verwijderen" asks "Demo verwijderen?" in front of the settings, not behind them', async () => {
    await evaluate("document.querySelector('.panel-back')?.click()");
    await click('Project verwijderen');
    await waitText('Demo verwijderen?');
    const onTop = await evaluate("(() => { const d = document.querySelector('.dialog'); if (!d) return false; const r = d.getBoundingClientRect(); const el = document.elementFromPoint(r.left + r.width / 2, r.top + 12); return !!el && d.contains(el); })()");
    if (!onTop) throw new Error('The question is covered by the settings panel');
  });
  await step(flow, 'Escape closes the question only', 'After Esc the question is gone and the project page is still open', async () => {
    await press('Escape');
    await waitNoText('Demo verwijderen?');
    await waitText('Project verwijderen');
  });

  flow = 'Dutch, dark';
  await step(flow, 'Dark theme', 'The whole app turns dark', async () => {
    await settingsPage('display', 's-display');
    await click('Donker');
    await waitFor('the dark theme', async () => (await attribute('data-theme')) === 'dark');
  });
  await step(flow, 'Sign-in card in dark', 'Esc goes back to the start page, Esc again closes the settings; the sign-in card is readable in dark', async () => {
    await press('Escape');
    await waitFor('the settings start page', () => evaluate("document.getElementById('set-display') !== null"));
    await press('Escape');
    await waitText('Meld je aan bij Google');
  });
  await step(flow, 'Mini timer', 'The mini timer shows its own small screen', async () => {
    // The mini timer button is not on a phone-sized window, so click it first.
    await click('Mini-timer');
    await viewport(340, 620);
    await waitFor('the mini timer', () => evaluate('document.querySelector(".mini") !== null'));
    await waitFor('the button "Volledig venster"', () => evaluate(`${inPage(findByLabel, 'Volledig venster')} !== null`));
  });
  await step(flow, 'Back to the full window', 'The sign-in card is back', async () => {
    await click('Volledig venster');
    await viewport(1280, 800);
    await waitText('Meld je aan bij Google');
  });

  flow = 'English, dark';
  await step(flow, 'Switch the language to English', 'The settings are now in English', async () => {
    await click('Instellingen');
    await settingsPage('display', 's-display');
    await choose('English');
    await waitText('Appearance');
    await waitFor('the page language', async () => (await attribute('lang')) === 'en-GB');
  });
  flow = 'English, light';
  await step(flow, 'Light theme', 'The whole app turns light', async () => {
    await click('Light');
    await waitFor('the light theme', async () => (await attribute('data-theme')) === 'light');
  });
  await step(flow, 'Sign-in card', 'Shows "Sign in with Google"', async () => {
    await press('Escape');
    await sleep(200);
    await press('Escape');
    await waitText('Sign in with Google');
  });
  await step(flow, 'Keyboard shortcuts', 'The list is in English: "Keyboard shortcuts"', async () => {
    await press('?');
    await waitText('Keyboard shortcuts');
    await click('Close');
  });

  flow = 'Narrow window (English, light)';
  await viewport(420, 760);
  await step(flow, 'Sign-in card', 'Nothing is cut off in a narrow window', async () => {
    await waitText('Sign in with Google');
    const overflow = await evaluate('document.documentElement.scrollWidth - document.documentElement.clientWidth');
    if (overflow > 0) throw new Error(`The page is ${overflow} px wider than the window`);
  });
  await step(flow, 'Settings', 'Settings fill the narrow window', async () => {
    await click('Settings');
    await waitText('Appearance');
    await settingsPage('display', 's-display');
  });
  await step(flow, 'Projects in a narrow window', 'Projects shows the project "Demo" with its arrows in full, nothing is wider than the window', async () => {
    await settingsPage('projects', 's-projects');
    await waitFor('the project in the list', async () => (await evaluate("document.querySelector('#s-projects .list-row')?.innerText || ''")).includes('Demo'));
    const overflow = await evaluate("(() => { const b = document.querySelector('.panel-body'); return b ? b.scrollWidth - b.clientWidth : 0; })()");
    if (overflow > 0) throw new Error(`The settings are ${overflow} px wider than the window`);
  });
  await viewport(1280, 800);
}

// ---- Main ----

rmSync(OUT, { recursive: true, force: true });
mkdirSync(SHOTS, { recursive: true });

let crashed = null;
try {
  await startApp();
  await walk();
} catch (error) {
  crashed = error;
  console.error(error);
} finally {
  await stopApp();
}

const steps = parseSteps(existsSteps());
if (crashed) steps.push({ status: 'FAIL', flow: 'Run', step: 'The walk stopped early', detail: String(crashed.message).split('\n')[0], shot: '' });
writeFileSync(join(OUT, 'README.md'), buildReport(steps));
console.log(`\n${steps.filter((s) => s.status === 'OK').length} of ${steps.length} steps passed. Results in ${OUT}`);
process.exit(crashed || failures.length ? 1 : 0);

function existsSteps() {
  try {
    return readFileSync(join(OUT, 'steps.jsonl'), 'utf8');
  } catch {
    return '';
  }
}
