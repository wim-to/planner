import { test, beforeEach } from 'node:test';
import assert from 'node:assert/strict';
import { handleRequest } from './index.js';
import { MAX_DEVICES, MAX_RETRIES, devicesKey, timerMessage } from './push.js';
import { clearAccessToken, readServiceAccount, signedAssertion } from './fcm.js';
import { notionIndexKey } from './tokens.js';

const ORIGIN = 'https://planner.example.dev';

function memoryKv() {
  const map = new Map();
  return {
    map,
    async get(key, type) {
      const value = map.get(key);
      return value == null ? null : type === 'json' ? JSON.parse(value) : value;
    },
    async put(key, value) {
      map.set(key, value);
    },
    async delete(key) {
      map.delete(key);
    },
  };
}

async function makeServiceAccount() {
  const { privateKey } = await crypto.subtle.generateKey(
    { name: 'RSASSA-PKCS1-v1_5', modulusLength: 2048, publicExponent: new Uint8Array([1, 0, 1]), hash: 'SHA-256' },
    true,
    ['sign', 'verify'],
  );
  const der = Buffer.from(await crypto.subtle.exportKey('pkcs8', privateKey)).toString('base64');
  return {
    project_id: 'planner-wim',
    client_email: 'push@planner-wim.iam.gserviceaccount.com',
    private_key: `-----BEGIN PRIVATE KEY-----\n${der.match(/.{1,64}/g).join('\n')}\n-----END PRIVATE KEY-----\n`,
    token_uri: 'https://oauth2.googleapis.com/token',
  };
}

/** Google's tokeninfo ("good-<sub>"), Google's token endpoint and FCM, recording what FCM got. */
function fakeServices({ goneTokens = [], fcmFailures = 0, tokenFailures = 0 } = {}) {
  const sent = [];
  let tokenRequests = 0;
  let fcmCalls = 0;
  const fetchImpl = async (url, init = {}) => {
    const href = String(url);
    if (href.startsWith('https://oauth2.googleapis.com/tokeninfo')) {
      const token = new URL(href).searchParams.get('access_token');
      if (token.startsWith('good-')) return new Response(JSON.stringify({ azp: 'planner-id', aud: 'planner-id', sub: token.slice(5) }));
      return new Response('{"error":"invalid_token"}', { status: 400 });
    }
    if (href === 'https://oauth2.googleapis.com/token') {
      tokenRequests += 1;
      if (tokenFailures-- > 0) return new Response('{}', { status: 503 });
      const params = new URLSearchParams(init.body);
      assert.equal(params.get('grant_type'), 'urn:ietf:params:oauth:grant-type:jwt-bearer');
      assert.equal(params.get('assertion').split('.').length, 3);
      return new Response(JSON.stringify({ access_token: 'google-access', expires_in: 3600 }));
    }
    if (href === 'https://fcm.googleapis.com/v1/projects/planner-wim/messages:send') {
      fcmCalls += 1;
      if (fcmFailures-- > 0) return new Response('{}', { status: 503 });
      assert.equal(init.headers.Authorization, 'Bearer google-access');
      const { message } = JSON.parse(init.body);
      if (goneTokens.includes(message.token)) {
        return new Response(JSON.stringify({ error: { status: 'NOT_FOUND', details: [{ errorCode: 'UNREGISTERED' }] } }), { status: 404 });
      }
      sent.push(message);
      return new Response('{}');
    }
    throw new Error(`unexpected fetch ${href}`);
  };
  return { sent, fetchImpl, tokenRequests: () => tokenRequests, fcmCalls: () => fcmCalls };
}

let env;

function call(method, path, token, body, fetchImpl) {
  return handleRequest(
    new Request(`${ORIGIN}${path}`, {
      method,
      headers: { ...(token ? { Authorization: `Bearer ${token}` } : {}), 'Content-Type': 'application/json' },
      body: body === undefined ? undefined : JSON.stringify(body),
    }),
    env,
    fetchImpl,
  );
}

const startEvent = {
  event: 'active',
  previousEntryId: 'entry-0',
  entry: {
    id: 'entry-1',
    projectId: 'p1',
    start: '2026-11-29T09:03:00.000+01:00',
    description: 'Meeting',
    taskIds: ['task-1', 'bad id'],
    opdrachtIds: [],
  },
};

beforeEach(async () => {
  clearAccessToken();
  env = { GOOGLE_CLIENT_ID: 'planner-id', SYNC: memoryKv(), FCM_SERVICE_ACCOUNT: JSON.stringify(await makeServiceAccount()) };
});

test('a started timer reaches every phone of that Google account, and only theirs', async () => {
  const services = fakeServices();
  assert.equal((await call('PUT', '/push/devices', 'good-alice', { token: 'phone-a' }, services.fetchImpl)).status, 200);
  await call('PUT', '/push/devices', 'good-alice', { token: 'phone-b' }, services.fetchImpl);
  await call('PUT', '/push/devices', 'good-bob', { token: 'phone-bob' }, services.fetchImpl);

  const response = await call('POST', '/push/timer', 'good-alice', startEvent, services.fetchImpl);
  assert.equal(response.status, 200);
  assert.deepEqual(await response.json(), { sent: 2 });
  assert.deepEqual(services.sent.map((m) => m.token), ['phone-a', 'phone-b']);
  assert.deepEqual(services.sent[0].data, {
    type: 'timer',
    event: 'active',
    entryId: 'entry-1',
    previousEntryId: 'entry-0',
    projectId: 'p1',
    start: '2026-11-29T08:03:00.000Z',
    description: 'Meeting',
    taskIds: 'task-1',
    opdrachtIds: '',
  });
  assert.deepEqual(services.sent[0].android, { priority: 'HIGH', ttl: '600s' });
});

test('a stopped timer is sent at high priority too, so it is not held back behind the next start', async () => {
  const services = fakeServices();
  await call('PUT', '/push/devices', 'good-alice', { token: 'phone-a' }, services.fetchImpl);
  await call('POST', '/push/timer', 'good-alice', { event: 'stopped', entryId: 'entry-1' }, services.fetchImpl);
  assert.deepEqual(services.sent[0].data, { type: 'timer', event: 'stopped', entryId: 'entry-1' });
  assert.equal(services.sent[0].android.priority, 'HIGH');
});

test('only the push token is stored, per Google account', async () => {
  const services = fakeServices();
  await call('PUT', '/push/devices', 'good-alice', { token: 'phone-a' }, services.fetchImpl);
  await call('POST', '/push/timer', 'good-alice', startEvent, services.fetchImpl);
  assert.deepEqual([...env.SYNC.map.keys()], [devicesKey('alice')]);
  const stored = JSON.parse(env.SYNC.map.get(devicesKey('alice')));
  assert.deepEqual(stored.map((d) => Object.keys(d).sort()), [['registeredAt', 'token']]);
});

test('registering the same phone twice keeps it once', async () => {
  const services = fakeServices();
  await call('PUT', '/push/devices', 'good-alice', { token: 'phone-a' }, services.fetchImpl);
  await call('PUT', '/push/devices', 'good-alice', { token: 'phone-a' }, services.fetchImpl);
  await call('POST', '/push/timer', 'good-alice', startEvent, services.fetchImpl);
  assert.equal(services.sent.length, 1);
});

test('keeps the most recently registered phones', async () => {
  const services = fakeServices();
  for (let i = 0; i <= MAX_DEVICES; i++) await call('PUT', '/push/devices', 'good-alice', { token: `phone-${i}` }, services.fetchImpl);
  await call('POST', '/push/timer', 'good-alice', startEvent, services.fetchImpl);
  assert.equal(services.sent.length, MAX_DEVICES);
  assert.ok(!services.sent.some((m) => m.token === 'phone-0'));
});

test('an unregistered phone gets nothing', async () => {
  const services = fakeServices();
  await call('PUT', '/push/devices', 'good-alice', { token: 'phone-a' }, services.fetchImpl);
  assert.equal((await call('DELETE', '/push/devices', 'good-alice', { token: 'phone-a' }, services.fetchImpl)).status, 200);
  assert.deepEqual(await (await call('POST', '/push/timer', 'good-alice', startEvent, services.fetchImpl)).json(), { sent: 0 });
  assert.equal(env.SYNC.map.size, 0);
});

test('a phone Firebase no longer knows is forgotten', async () => {
  const services = fakeServices({ goneTokens: ['phone-old'] });
  await call('PUT', '/push/devices', 'good-alice', { token: 'phone-old' }, services.fetchImpl);
  await call('PUT', '/push/devices', 'good-alice', { token: 'phone-a' }, services.fetchImpl);
  assert.deepEqual(await (await call('POST', '/push/timer', 'good-alice', startEvent, services.fetchImpl)).json(), { sent: 1 });
  const stored = JSON.parse(env.SYNC.map.get(devicesKey('alice')));
  assert.deepEqual(stored.map((d) => d.token), ['phone-a']);
});

test('Google access tokens for FCM are reused', async () => {
  const services = fakeServices();
  await call('PUT', '/push/devices', 'good-alice', { token: 'phone-a' }, services.fetchImpl);
  await call('POST', '/push/timer', 'good-alice', startEvent, services.fetchImpl);
  await call('POST', '/push/timer', 'good-alice', { event: 'stopped', entryId: 'entry-1' }, services.fetchImpl);
  assert.equal(services.tokenRequests(), 1);
});

test('without the Firebase key nothing is sent, and the app is not told off', async () => {
  const services = fakeServices();
  delete env.FCM_SERVICE_ACCOUNT;
  await call('PUT', '/push/devices', 'good-alice', { token: 'phone-a' }, services.fetchImpl);
  const response = await call('POST', '/push/timer', 'good-alice', startEvent, services.fetchImpl);
  assert.equal(response.status, 200);
  assert.deepEqual(await response.json(), { sent: 0 });
  assert.equal(services.fcmCalls(), 0);
});

test('refuses requests without a valid Planner Google sign-in', async () => {
  const services = fakeServices();
  assert.equal((await call('PUT', '/push/devices', null, { token: 'phone-a' }, services.fetchImpl)).status, 401);
  assert.equal((await call('PUT', '/push/devices', 'bad-token', { token: 'phone-a' }, services.fetchImpl)).status, 401);
  assert.equal((await call('POST', '/push/timer', 'bad-token', startEvent, services.fetchImpl)).status, 401);
});

test('refuses bad input', async () => {
  const services = fakeServices();
  assert.equal((await call('PUT', '/push/devices', 'good-alice', { token: '' }, services.fetchImpl)).status, 400);
  assert.equal((await call('PUT', '/push/devices', 'good-alice', { token: 'a b' }, services.fetchImpl)).status, 400);
  assert.equal((await call('GET', '/push/devices', 'good-alice', undefined, services.fetchImpl)).status, 405);
  assert.equal((await call('POST', '/push/timer', 'good-alice', { event: 'other' }, services.fetchImpl)).status, 400);
  assert.equal((await call('GET', '/push/timer', 'good-alice', undefined, services.fetchImpl)).status, 405);
  assert.equal((await call('POST', '/push/other', 'good-alice', {}, services.fetchImpl)).status, 404);
});

test('timer messages only carry known fields, as text, cut to length', () => {
  assert.equal(timerMessage({ event: 'active', entry: { ...startEvent.entry, start: 'yesterday' } }), null);
  assert.equal(timerMessage({ event: 'active', entry: { ...startEvent.entry, id: '' } }), null);
  assert.equal(timerMessage({ event: 'active', entry: { ...startEvent.entry, id: '../x' } }), null);
  assert.equal(timerMessage({ event: 'active', entry: { ...startEvent.entry, projectId: '' } }), null);
  assert.equal(timerMessage({ event: 'stopped' }), null);
  const message = timerMessage({ event: 'active', entry: { ...startEvent.entry, description: 'x'.repeat(2000), extra: 'no', taskIds: 'nope' } });
  assert.equal(message.description.length, 500);
  assert.equal(message.previousEntryId, '');
  assert.equal(message.taskIds, '');
  assert.equal('extra' in message, false);
  assert.ok(Object.values(message).every((v) => typeof v === 'string'));
  const many = timerMessage({ event: 'active', entry: { ...startEvent.entry, taskIds: Array.from({ length: 50 }, (_, i) => `t${i}`) } });
  assert.equal(many.taskIds.split(',').length, 20);
});

test('reads the service account key only when it is complete', async () => {
  assert.equal(readServiceAccount(undefined), null);
  assert.equal(readServiceAccount('not json'), null);
  assert.equal(readServiceAccount('{"client_email":"a"}'), null);
  assert.equal(readServiceAccount(env.FCM_SERVICE_ACCOUNT).project_id, 'planner-wim');
});

test('the token request is a signed JWT for FCM that Google can check', async () => {
  const account = await makeServiceAccount();
  const assertion = await signedAssertion(account, 1_800_000_000);
  const [header, claims, signature] = assertion.split('.');
  const decode = (part) => JSON.parse(Buffer.from(part, 'base64url').toString());
  assert.deepEqual(decode(header), { alg: 'RS256', typ: 'JWT' });
  assert.deepEqual(decode(claims), {
    iss: account.client_email,
    scope: 'https://www.googleapis.com/auth/firebase.messaging',
    aud: 'https://oauth2.googleapis.com/token',
    iat: 1_800_000_000,
    exp: 1_800_003_600,
  });
  const der = Buffer.from(account.private_key.replace(/-----[A-Z ]+-----|\s/g, ''), 'base64');
  const privateKey = await crypto.subtle.importKey('pkcs8', der, { name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-256' }, true, ['sign']);
  const jwk = await crypto.subtle.exportKey('jwk', privateKey);
  const publicKey = await crypto.subtle.importKey('jwk', { kty: jwk.kty, n: jwk.n, e: jwk.e }, { name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-256' }, false, ['verify']);
  const ok = await crypto.subtle.verify('RSASSA-PKCS1-v1_5', publicKey, Buffer.from(signature, 'base64url'), new TextEncoder().encode(`${header}.${claims}`));
  assert.equal(ok, true);
});

function googlePing(token, state = 'exists') {
  return handleRequest(
    new Request(`${ORIGIN}/push/calendar`, {
      method: 'POST',
      headers: { 'X-Goog-Channel-ID': 'pl-1', 'X-Goog-Channel-Token': token, 'X-Goog-Resource-State': state, 'X-Goog-Resource-ID': 'r1' },
    }),
    env,
    fakeServices().fetchImpl,
  );
}

test('a watched calendar that changed reaches the phones of that account at high priority, folded into one', async () => {
  env.STATE_SECRET = 'state-secret';
  const services = fakeServices();
  await call('PUT', '/push/devices', 'good-alice', { token: 'phone-a' }, services.fetchImpl);
  await call('PUT', '/push/devices', 'good-bob', { token: 'phone-bob' }, services.fetchImpl);
  const answer = await call('GET', '/push/watch', 'good-alice', undefined, services.fetchImpl);
  assert.equal(answer.status, 200);
  const { token, address } = await answer.json();
  assert.equal(address, `${ORIGIN}/push/calendar`);
  assert.ok(token.startsWith('alice.') && token.length <= 256);

  const response = await handleRequest(
    new Request(address, { method: 'POST', headers: { 'X-Goog-Channel-Token': token, 'X-Goog-Resource-State': 'exists' } }),
    env,
    services.fetchImpl,
  );
  assert.deepEqual(await response.json(), { sent: 1 });
  assert.deepEqual(services.sent.map((m) => m.token), ['phone-a']);
  assert.deepEqual(services.sent[0].data, { type: 'calendar' });
  assert.deepEqual(services.sent[0].android, { priority: 'HIGH', ttl: '86400s', collapse_key: 'calendar' });
});

test("a channel's first message only confirms it, and forged or foreign tokens send nothing", async () => {
  env.STATE_SECRET = 'state-secret';
  const services = fakeServices();
  await call('PUT', '/push/devices', 'good-alice', { token: 'phone-a' }, services.fetchImpl);
  const { token } = await (await call('GET', '/push/watch', 'good-alice', undefined, services.fetchImpl)).json();
  assert.deepEqual(await (await googlePing(token, 'sync')).json(), { sent: 0 });
  assert.equal((await googlePing('alice.forged')).status, 401);
  assert.equal((await googlePing(token.replace('alice', 'bob'))).status, 401);
  assert.equal((await googlePing('')).status, 401);
  env.STATE_SECRET = 'another-secret';
  assert.equal((await googlePing(token)).status, 401);
});

test('the watch token needs a Google sign-in and the server secret', async () => {
  const services = fakeServices();
  assert.equal((await call('GET', '/push/watch', 'good-alice', undefined, services.fetchImpl)).status, 503);
  env.STATE_SECRET = 'state-secret';
  assert.equal((await call('GET', '/push/watch', 'bad', undefined, services.fetchImpl)).status, 401);
  assert.equal((await call('POST', '/push/watch', 'good-alice', {}, services.fetchImpl)).status, 405);
});

test('a ClickUp or Toggl change reaches the phones of the token, and Toggl validation is answered', async () => {
  env.STATE_SECRET = 'state-secret';
  const services = fakeServices();
  await call('PUT', '/push/devices', 'good-alice', { token: 'phone-a' }, services.fetchImpl);
  const { token } = await (await call('GET', '/push/watch', 'good-alice', undefined, services.fetchImpl)).json();
  const hook = (s, t, body) =>
    handleRequest(new Request(`${ORIGIN}/push/hook?s=${s}&t=${encodeURIComponent(t)}`, { method: 'POST', body: JSON.stringify(body) }), env, services.fetchImpl);

  assert.deepEqual(await (await hook('toggl', token, { payload: 'ping', validation_code: 'v-123' })).json(), { validation_code: 'v-123' });
  assert.equal(services.sent.length, 0);
  assert.deepEqual(await (await hook('clickup', token, { event: 'taskUpdated', task_id: 'x' })).json(), { sent: 1 });
  assert.deepEqual(await (await hook('toggl', token, { payload: { id: 1 } })).json(), { sent: 1 });
  assert.deepEqual(services.sent.map((m) => m.data.type), ['tasks', 'time']);
  assert.equal(services.sent[0].android.collapse_key, 'tasks');
  assert.equal((await hook('clickup', 'alice.forged', {})).status, 401);
  assert.equal((await hook('other', token, {})).status, 404);
});

test('a signed Notion event reaches the phones of every account filed under its workspace; the verification code is shown for a while', async () => {
  const services = fakeServices();
  const ws = '1b2c3d4e-0000-4000-8000-00000000abcd';
  await call('PUT', '/push/devices', 'good-alice', { token: 'phone-a' }, services.fetchImpl);
  await env.SYNC.put(notionIndexKey(ws), JSON.stringify(['alice']));
  const post = (body, signature) =>
    handleRequest(
      new Request(`${ORIGIN}/push/notion`, { method: 'POST', headers: signature ? { 'X-Notion-Signature': signature } : {}, body }),
      env,
      services.fetchImpl,
    );

  assert.equal((await handleRequest(new Request(`${ORIGIN}/push/notion`), env, services.fetchImpl)).status, 404);
  assert.equal((await post(JSON.stringify({ verification_token: 'secret_abc' }))).status, 200);
  const shown = await handleRequest(new Request(`${ORIGIN}/push/notion`), env, services.fetchImpl);
  assert.equal(await shown.text(), 'secret_abc');
  // Nobody can replace the waiting code.
  assert.equal((await post(JSON.stringify({ verification_token: 'forged' }))).status, 409);
  assert.equal(await (await handleRequest(new Request(`${ORIGIN}/push/notion`), env, services.fetchImpl)).text(), 'secret_abc');

  const event = JSON.stringify({ type: 'page.properties_updated', workspace_id: ws, entity: { id: 'p', type: 'page' } });
  // Not yet set up in Cloudflare: nothing sent.
  assert.deepEqual(await (await post(event, 'sha256=00')).json(), { sent: 0 });
  env.NOTION_WEBHOOK_SECRET = 'secret_abc';
  // Set up: the code is no longer shown and no new one is taken.
  assert.equal((await handleRequest(new Request(`${ORIGIN}/push/notion`), env, services.fetchImpl)).status, 404);
  assert.equal((await post(JSON.stringify({ verification_token: 'other' }))).status, 409);
  assert.equal((await post(event, 'sha256=00')).status, 401);
  const key = await crypto.subtle.importKey('raw', new TextEncoder().encode('secret_abc'), { name: 'HMAC', hash: 'SHA-256' }, false, ['sign']);
  const mac = Buffer.from(await crypto.subtle.sign('HMAC', key, new TextEncoder().encode(event))).toString('hex');
  assert.deepEqual(await (await post(event, `sha256=${mac}`)).json(), { sent: 1 });
  assert.equal(services.sent[0].data.type, 'tasks');
  assert.equal(services.sent[0].android.collapse_key, 'tasks');
  // A workspace nobody signed in to: nobody to tell.
  const other = JSON.stringify({ type: 'page.created', workspace_id: '00000000-0000-4000-8000-000000000000' });
  const otherMac = Buffer.from(await crypto.subtle.sign('HMAC', key, new TextEncoder().encode(other))).toString('hex');
  assert.deepEqual(await (await post(other, `sha256=${otherMac}`)).json(), { sent: 0 });
});

test('a change message is tried once more after a hiccup; without Firebase at all Google is asked to send it again', async () => {
  env.STATE_SECRET = 'state-secret';
  const once = fakeServices({ fcmFailures: 1, tokenFailures: 1 });
  await call('PUT', '/push/devices', 'good-alice', { token: 'phone-a' }, once.fetchImpl);
  const { token } = await (await call('GET', '/push/watch', 'good-alice', undefined, once.fetchImpl)).json();
  const ping = (fetchImpl) => handleRequest(new Request(`${ORIGIN}/push/calendar`, { method: 'POST', headers: { 'X-Goog-Channel-Token': token, 'X-Goog-Resource-State': 'exists' } }), env, fetchImpl);
  assert.deepEqual(await (await ping(once.fetchImpl)).json(), { sent: 1 });
  assert.equal(once.fcmCalls(), 2);
  clearAccessToken();
  const down = fakeServices({ tokenFailures: 2 });
  assert.equal((await ping(down.fetchImpl)).status, 503);
});

test('while Firebase fails, only a few sends are tried again, so a request stays within the subrequest budget', async () => {
  env.STATE_SECRET = 'state-secret';
  const down = fakeServices({ fcmFailures: 1000 });
  for (let i = 0; i < MAX_DEVICES; i += 1) await call('PUT', '/push/devices', 'good-alice', { token: `phone-${i}` }, down.fetchImpl);
  const { token } = await (await call('GET', '/push/watch', 'good-alice', undefined, down.fetchImpl)).json();
  await handleRequest(new Request(`${ORIGIN}/push/calendar`, { method: 'POST', headers: { 'X-Goog-Channel-Token': token, 'X-Goog-Resource-State': 'exists' } }), env, down.fetchImpl);
  assert.equal(down.fcmCalls(), MAX_DEVICES + MAX_RETRIES);
});
