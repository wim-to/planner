// The few pages the worker shows in the browser during sign-in, in English and Dutch.

const TEXT = {
  en: {
    title: 'Planner',
    openApp: 'Signed in. Go back to Planner to finish.',
    openPicked: 'Go back to Planner to finish.',
    closePicked: 'You can close this window and go back to Planner.',
    button: 'Open Planner',
    expired: 'This sign-in link has expired. Start again from Planner.',
    badRequest: 'Something went wrong. Start the sign-in again from Planner.',
    consentTitle: 'Connect to Planner?',
    consentAsks: '{name} asks to use your Planner: your calendars, tasks, routines and time.',
    consentBack: 'After you allow it, you go back to {host}.',
    consentWarn: 'Only allow this if you just connected this app yourself.',
    allow: 'Allow',
    deny: 'Deny',
    unnamed: 'An app',
  },
  nl: {
    title: 'Planner',
    openApp: 'Aangemeld. Ga terug naar Planner om af te ronden.',
    openPicked: 'Ga terug naar Planner om af te ronden.',
    closePicked: 'Je kunt dit venster sluiten en teruggaan naar Planner.',
    button: 'Planner openen',
    expired: 'Deze aanmeldlink is verlopen. Begin opnieuw vanuit Planner.',
    badRequest: 'Er ging iets mis. Begin de aanmelding opnieuw vanuit Planner.',
    consentTitle: 'Verbinden met Planner?',
    consentAsks: '{name} vraagt toegang tot je Planner: je agenda\'s, taken, routines en tijd.',
    consentBack: 'Na het toestaan ga je terug naar {host}.',
    consentWarn: 'Sta dit alleen toe als je deze app net zelf hebt verbonden.',
    allow: 'Toestaan',
    deny: 'Weigeren',
    unnamed: 'Een app',
  },
};

/** The first of the browser's languages this page has, else English. */
export function pickLanguage(acceptLanguage) {
  for (const part of String(acceptLanguage || '').split(',')) {
    const lang = part.trim().split(/[-_;]/)[0].toLowerCase();
    if (TEXT[lang]) return lang;
  }
  return 'en';
}

const escapeHtml = (text) =>
  String(text).replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' })[c]);

/** A small page with `message`; with `link`, also a button to (and an automatic jump to) the app. */
export function messagePage(status, message, acceptLanguage, link, script) {
  const text = TEXT[pickLanguage(acceptLanguage)];
  const href = link ? escapeHtml(link) : '';
  const html = `<!DOCTYPE html>
<html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
${link ? `<meta http-equiv="refresh" content="0;url=${href}">` : ''}
<title>${escapeHtml(text.title)}</title>
<style>
body{font-family:system-ui,sans-serif;margin:0;min-height:100vh;display:flex;align-items:center;justify-content:center;background:#f3f3f3;color:#1b1b1b}
main{max-width:22rem;padding:2rem;text-align:center}
a{display:inline-block;margin-top:1rem;padding:.75rem 1.25rem;border-radius:.5rem;background:#2b5bb5;color:#fff;text-decoration:none;font-weight:600}
@media (prefers-color-scheme:dark){body{background:#202020;color:#f3f3f3}}
</style></head>
<body><main><p>${escapeHtml(text[message])}</p>${link ? `<a href="${href}">${escapeHtml(text.button)}</a>` : ''}</main>${script ? `<script nonce="${script.nonce}">${script.code}</script>` : ''}</body></html>`;
  return new Response(html, {
    status,
    headers: {
      'Content-Type': 'text/html; charset=utf-8',
      'Cache-Control': 'no-store',
      'Content-Security-Policy': `default-src 'none'; style-src 'unsafe-inline'; ${script ? `script-src 'nonce-${script.nonce}'; ` : ''}frame-ancestors 'none'`,
      'X-Frame-Options': 'DENY',
      'Referrer-Policy': 'no-referrer',
    },
  });
}

/**
 * The end of Google's file picker on the website: gives the answer to the website's other windows
 * (same address only) and closes. `challenge` tells the window that asked which answer is its own;
 * only that window has the verifier the server asks for.
 */
export function pickedPage(challenge, params, acceptLanguage) {
  const answer = { challenge };
  for (const name of ['code', 'state', 'error', 'picked_file_ids']) answer[name] = params.get(name);
  // JSON inside a script: "<" escaped, so no value can end the script.
  const data = JSON.stringify(answer).replace(/</g, '\\u003c');
  const code = `new BroadcastChannel('planner.drive').postMessage(${data});setTimeout(()=>window.close(),100)`;
  return messagePage(200, 'closePicked', acceptLanguage, null, { nonce: crypto.randomUUID(), code });
}

/**
 * The page before Google's sign-in for an assistant (mcpauth.js): which app asks and where the
 * sign-in returns, with Allow (a form back to this server with the sealed request) and Deny (back
 * to the app with access_denied). `cookie` binds the form to this browser.
 */
export function consentPage({ name, host, consent, denyUrl, cookie, acceptLanguage }) {
  const text = TEXT[pickLanguage(acceptLanguage)];
  // One pass, so a client name that contains "{host}" stays text.
  const slots = { name: name || text.unnamed, host };
  const fill = (s) => escapeHtml(s).replace(/\{(name|host)\}/g, (_, k) => `<b>${escapeHtml(slots[k])}</b>`);
  const html = `<!DOCTYPE html>
<html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
<title>${escapeHtml(text.consentTitle)}</title>
<style>
body{font-family:system-ui,sans-serif;margin:0;min-height:100vh;display:flex;align-items:center;justify-content:center;background:#f3f3f3;color:#1b1b1b}
main{max-width:24rem;padding:2rem}
h1{font-size:1.4rem;margin:0 0 1rem}
p{line-height:1.45}
.warn{color:#8a4b00}
.row{display:flex;gap:.75rem;margin-top:1.5rem;flex-wrap:wrap}
button,a.deny{font:inherit;font-weight:600;padding:.75rem 1.25rem;border-radius:.5rem;border:0;cursor:pointer;text-decoration:none}
button{background:#2b5bb5;color:#fff}
a.deny{background:transparent;color:#2b5bb5;border:1px solid #2b5bb5}
@media (prefers-color-scheme:dark){body{background:#202020;color:#f3f3f3}.warn{color:#ffb95c}a.deny{color:#9dbcff;border-color:#9dbcff}}
</style></head>
<body><main><h1>${escapeHtml(text.consentTitle)}</h1>
<p>${fill(text.consentAsks)}</p>
<p>${fill(text.consentBack)}</p>
<p class="warn">${escapeHtml(text.consentWarn)}</p>
<form method="post" action="/mcp/authorize"><input type="hidden" name="consent" value="${escapeHtml(consent)}">
<div class="row"><button type="submit">${escapeHtml(text.allow)}</button><a class="deny" href="${escapeHtml(denyUrl)}">${escapeHtml(text.deny)}</a></div></form>
</main></body></html>`;
  return new Response(html, {
    status: 200,
    headers: {
      'Content-Type': 'text/html; charset=utf-8',
      'Cache-Control': 'no-store',
      'Content-Security-Policy': "default-src 'none'; style-src 'unsafe-inline'; form-action 'self' https://accounts.google.com; frame-ancestors 'none'",
      'X-Frame-Options': 'DENY',
      'Referrer-Policy': 'no-referrer',
      'Set-Cookie': `mcp_consent=${cookie}; Path=/mcp/authorize; Max-Age=600; HttpOnly; Secure; SameSite=Strict`,
    },
  });
}
