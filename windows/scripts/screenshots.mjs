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

/** Settings: opens one of its pages from the list (going back to the list first when a page is open). */
async function settingsPage(page, section) {
  await evaluate("document.querySelector('.panel-back')?.click()");
  await waitFor(`the settings row ${page}`, () => evaluate(`(() => { const el = document.getElementById(${JSON.stringify(`set-${page}`)}); if (!el) return false; el.click(); return true; })()`));
  await waitFor(`the settings page ${section}`, () => evaluate(`document.getElementById(${JSON.stringify(section)}) !== null`));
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
  await step(flow, 'First-run setup', 'Shows "Welkom bij Planner" and "Stap 1 van 5" (Google, Agenda\'s, Koppelingen, first project, Startscherm)', async () => {
    await waitText('Welkom bij Planner');
    await waitText('Stap 1 van 5');
  });
  // The three places (docs/redesign/step4-6.md section 2): the rail on the left, one top bar per place.
  const placeTitle = () => evaluate("document.querySelector('.place-title')?.textContent.trim() || ''");
  const current = () => evaluate("document.querySelector('.place-item[aria-current=\"page\"] .place-label')?.textContent.trim() || ''");
  await step(flow, 'Skip the setup: Vandaag', 'Planner opens on its start place Vandaag: the rail (Vandaag, Plannen, Overzicht) with Vandaag chosen, the Nu card ("Hierna"), Straks and Nog te doen', async () => {
    await click('Instellen overslaan');
    await waitFor('the title "Vandaag"', async () => (await placeTitle()) === 'Vandaag');
    const items = await evaluate("[...document.querySelectorAll('.place-rail .place-label')].map((x) => x.textContent.trim())");
    if (items.join('|') !== 'Vandaag|Plannen|Overzicht') throw new Error(`The rail holds ${items.join(', ')}`);
    if ((await current()) !== 'Vandaag') throw new Error('Vandaag is not the chosen place');
    await waitText('Hierna');
    await waitText('Straks');
    await waitText('Nog te doen');
    await waitFor('the button "Zoeken (Ctrl+K)"', () => evaluate(`${inPage(findByLabel, 'Zoeken (Ctrl+K)')} !== null`));
  });
  await step(flow, 'Plannen (key 2)', 'The key 2 opens Plannen: without Google it shows the sign-in card "Meld je aan bij Google"', async () => {
    await press('2');
    await waitFor('the title "Plannen"', async () => (await placeTitle()) === 'Plannen');
    await waitText('Meld je aan bij Google');
  });
  await step(flow, 'Overzicht (key 3)', 'The key 3 opens Overzicht: the period (Week, Maand, Aangepast), the totals and the rows Alle taken and Alle routines', async () => {
    await press('3');
    await waitFor('the title "Overzicht"', async () => (await placeTitle()) === 'Overzicht');
    await waitText('Aangepast');
    await waitText('Alle taken');
    await waitText('Alle routines');
  });
  await step(flow, 'Overzicht: Alle taken', 'Alle taken opens as a full page inside Overzicht, with Terug in the top bar', async () => {
    await click('Alle taken', 'contains');
    await waitFor('the title "Alle taken"', async () => (await placeTitle()) === 'Alle taken');
    await waitFor('the button "Terug"', () => evaluate(`${inPage(findByLabel, 'Terug')} !== null`));
  });
  await step(flow, 'Back to Overzicht', 'Terug returns to Overzicht', async () => {
    await click('Terug');
    await waitFor('the title "Overzicht"', async () => (await placeTitle()) === 'Overzicht');
  });
  await step(flow, 'Vandaag (key 1)', 'The key 1 opens Vandaag again', async () => {
    await press('1');
    await waitFor('the title "Vandaag"', async () => (await placeTitle()) === 'Vandaag');
  });
  await step(flow, 'Plannen from the rail', 'A click on Plannen in the rail opens it: the sign-in card', async () => {
    await evaluate("[...document.querySelectorAll('.place-rail .place-item')].find((b) => b.textContent.trim() === 'Plannen')?.click()");
    await waitFor('the title "Plannen"', async () => (await placeTitle()) === 'Plannen');
    await waitText('Meld je aan bij Google');
  });
  await step(flow, 'Search', 'Search opens; a search without results says "Niets gevonden."', async () => {
    await click('Zoeken (Ctrl+K)');
    await waitFor('the search box', () => evaluate("document.querySelector('#search-input') !== null"));
    await type('.panel input', 'zzz');
    await waitText('Niets gevonden.');
  });
  await step(flow, 'Close search', 'The panel closes again', async () => {
    await click('Sluiten');
    await waitFor('the search box to be gone', () => evaluate("document.querySelector('#search-input') === null"));
  });
  await step(flow, 'Keyboard shortcuts', 'The "?" key opens the list "Sneltoetsen", grouped per place (Overal, Plannen, Overzicht), with Esc and the keys of a block and the small calendar', async () => {
    await press('?');
    await waitText('Sneltoetsen');
    const heads = await evaluate("[...document.querySelectorAll('.shortcut-group h3')].map((h) => h.textContent.trim())");
    if (heads.join('|') !== 'Overal|Plannen|Overzicht') throw new Error(`The headings are ${heads.join(', ')}`);
    await waitText('Menu, venster of paneel sluiten');
    await waitText('Acties van een blok tonen');
    await waitText('Vorige of volgende maand in de kleine kalender');
  });
  await step(flow, 'Close the shortcuts', 'The list closes again', async () => {
    await click('Sluiten');
    await waitNoText('Sneltoetsen');
  });
  await step(flow, 'Settings', 'Settings open on one list without group headings: Koppelingen, Projecten, Meldingen, Weergave, AI-assistenten, Back-up, Agendasynchronisatie, Windows (Agenda\'s appears after Google sign-in)', async () => {
    await click('Instellingen');
    await waitText('Weergave');
    await waitText('Koppelingen');
    for (const id of ['set-accounts', 'set-projects', 'set-notify', 'set-display', 'set-claude', 'set-backup', 'set-calsync', 'set-windows']) {
      if (!(await evaluate(`document.getElementById(${JSON.stringify(id)}) !== null`))) throw new Error(`The settings row ${id} is missing`);
    }
    // Tijdsloten, Taakbronnen, Tijdregistratie and Kalenderweergave are gone: they are on each project and on Weergave.
    // Routines too since step 3: its databases are under Koppelingen › Notion, the rest on each project.
    for (const id of ['set-slots', 'set-tasks', 'set-time', 'set-calview', 'set-routines']) {
      if (await evaluate(`document.getElementById(${JSON.stringify(id)}) !== null`)) throw new Error(`The settings row ${id} is still there`);
    }
    if (await evaluate("document.querySelector('.setting-group') !== null")) throw new Error('The settings list still has group headings');
  });
  for (const [page, id, name] of [['accounts', 's-accounts', 'Connections'], ['projects', 's-projects', 'Projects'], ['display', 's-display', 'Appearance'], ['notify', 's-notify', 'Notifications'], ['windows', 's-windows', 'Windows start-up'], ['backup', 's-backup', 'Back-up']]) {
    await step(flow, `Settings: ${name}`, 'The page is on screen, with an arrow back to the list', async () => {
      await settingsPage(page, id);
    });
  }
  await step(flow, 'Notification order', 'Meldingen starts with "Afspraken", then "Taken" and "Timer" (Verjaardagen comes second once a birthdays calendar is on)', async () => {
    await settingsPage('notify', 's-notify');
    const heads = await evaluate("[...document.querySelectorAll('#s-notify h3')].map((h) => h.textContent.trim())");
    if (heads.join('|') !== 'Afspraken|Taken|Timer') throw new Error(`The headings are ${heads.join(', ')}`);
  });
  await step(flow, 'Back to the list', 'The arrow in the header returns to the list of pages', async () => {
    await evaluate("document.querySelector('.panel-back')?.click()");
    await waitFor('the list of settings pages', () => evaluate("document.getElementById('set-accounts') !== null"));
  });
  await step(flow, 'Weergave holds the calendar and time entry settings', 'Weergave shows Startscherm (Vandaag, Plannen), the section "Agenda" (Eerste dag van de week) and "Tijdregistraties"; no "Overzicht bovenaan"', async () => {
    await settingsPage('display', 's-display');
    await waitText('Startscherm');
    await waitText('Plannen');
    const heads = await evaluate("[...document.querySelectorAll('#s-display h3')].map((h) => h.textContent.trim())");
    if (heads.join('|') !== 'Agenda|Tijdregistraties') throw new Error(`The headings are ${heads.join(', ')}`);
    await waitNoText('Overzicht bovenaan');
    await evaluate("document.querySelector('.panel-back')?.click()");
    await waitFor('the list of settings pages', () => evaluate("document.getElementById('set-accounts') !== null"));
  });
  await step(flow, 'Add a project', 'Nieuw project asks a name and a colour; "Demo" is made and its settings page opens', async () => {
    await settingsPage('projects', 's-projects');
    await waitFor('the label "Nieuw project"', () => evaluate("(document.querySelector('#s-projects form label')?.innerText || '').includes('Nieuw project')"));
    await type('#s-projects form input', 'Demo');
    await click('Project toevoegen');
    await waitFor('the project page', () => evaluate("document.querySelector('#s-project input')?.value === 'Demo'"));
  });
  await step(flow, 'One page per project', 'The project page shows its sections in order: Agenda, Taken, Tijd, Vergaderverslagen, Meldingen', async () => {
    const heads = await evaluate("[...document.querySelectorAll('#s-project .sub h3')].map((h) => h.textContent.trim())");
    if (heads.join('|') !== 'Agenda|Taken|Tijd|Vergaderverslagen|Meldingen') throw new Error(`The headings are ${heads.join(', ')}`);
  });
  await step(flow, 'Sources need an account', 'Under the greyed-out buttons: "Nog niet verbonden: Notion, ClickUp, Google."', async () => {
    await waitText('Nog niet verbonden: Notion, ClickUp, Google.');
  });
  await step(flow, 'Meeting notes per project', 'Under Tijd: the heading "Vergaderverslagen" with the button "Database voor verslagen kiezen" (greyed out without Notion)', async () => {
    await waitFor('the meeting notes button', () => evaluate("[...document.querySelectorAll('#s-project .sub h3')].some((h) => h.innerText.trim() === 'Vergaderverslagen') && [...document.querySelectorAll('#s-project .sub button')].some((b) => b.innerText.trim() === 'Database voor verslagen kiezen' && b.disabled)"));
  });
  await step(flow, 'Toggl for time tracking', 'One way to add a Toggl account: the button "Toggl-account toevoegen", no second key box', async () => {
    await click('Toggl Track');
    await waitFor('the button "Toggl-account toevoegen"', () => evaluate("[...document.querySelectorAll('#s-project .sub button')].some((b) => b.innerText.trim() === 'Toggl-account toevoegen')"));
    if (await evaluate("document.querySelector('#s-project .sub input[type=password]') !== null")) throw new Error('The project still has its own box for the Toggl key');
  });
  await step(flow, 'Question above the settings', 'The question "Demo verwijderen?" is in front of the settings, not behind them', async () => {
    await click('Project verwijderen');
    await waitText('Demo verwijderen?');
    const onTop = await evaluate("(() => { const d = document.querySelector('.dialog'); if (!d) return false; const r = d.getBoundingClientRect(); const el = document.elementFromPoint(r.left + r.width / 2, r.top + 12); return !!el && d.contains(el); })()");
    if (!onTop) throw new Error('The question is covered by the settings panel');
  });
  await step(flow, 'Escape closes the question only', 'After Esc the question is gone and the settings are still open, with the project', async () => {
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
  await step(flow, 'Sign-in card in dark', 'Esc goes back to the list, Esc again closes the settings; the sign-in card is readable in dark', async () => {
    await press('Escape');
    await waitFor('the list of settings pages', () => evaluate("document.getElementById('set-display') !== null"));
    await press('Escape');
    await waitText('Meld je aan bij Google');
  });
  await step(flow, 'Mini Vandaag', 'Mini Vandaag (was the mini timer) shows its own small screen', async () => {
    // The mini window's button is not on a phone-sized window, so click it first.
    await click('Mini Vandaag');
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
  await step(flow, 'Bottom navigation', 'Under 600 px the places are a bar at the bottom (Today, Plan, Overview), no rail', async () => {
    await waitFor('the bottom bar', () => evaluate("document.querySelector('.place-bar') !== null && document.querySelector('.place-rail') === null"));
    const items = await evaluate("[...document.querySelectorAll('.place-bar .place-label')].map((x) => x.textContent.trim())");
    if (items.join('|') !== 'Today|Plan|Overview') throw new Error(`The bar holds ${items.join(', ')}`);
  });
  await step(flow, 'Overview in a narrow window', 'Overview from the bottom bar: its period on top of the page, nothing wider than the window', async () => {
    await evaluate("[...document.querySelectorAll('.place-bar .place-item')].find((b) => b.textContent.trim() === 'Overview')?.click()");
    await waitText('All tasks');
    await waitText('Custom');
    const overflow = await evaluate('document.documentElement.scrollWidth - document.documentElement.clientWidth');
    if (overflow > 0) throw new Error(`The page is ${overflow} px wider than the window`);
    await evaluate("[...document.querySelectorAll('.place-bar .place-item')].find((b) => b.textContent.trim() === 'Plan')?.click()");
    await waitText('Sign in with Google');
  });
  await step(flow, 'Settings', 'Settings fill the narrow window', async () => {
    await click('Settings');
    await waitText('Appearance');
    await settingsPage('display', 's-display');
  });
  await step(flow, 'Projects in a narrow window', 'The project row shows its name and "0 sources" in full, nothing is wider than the window', async () => {
    await settingsPage('projects', 's-projects');
    await waitText('0 sources');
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
