// Pass-through to the Notion, ClickUp and Toggl Track APIs for the web version of Planner.
//
// A web page may not call api.notion.com itself (Notion's API doesn't allow calls from other
// websites), so the web version calls /api/notion/... on its own address and this worker forwards
// the request with the user's own token. ClickUp and Toggl (read only) go the same way so all behave alike. The
// Windows and Android apps call the APIs directly and don't use this. Nothing is stored or logged.

export const UPSTREAMS = {
  notion: 'https://api.notion.com/v1/',
  clickup: 'https://api.clickup.com/api/v2/',
  toggl: 'https://api.track.toggl.com/api/v9/',
};

/** Notion API version used when the page doesn't send one. */
export const NOTION_VERSION = '2022-06-28';

const FORWARDED_HEADERS = ['authorization', 'content-type', 'notion-version'];
const METHODS = ['GET', 'POST', 'PATCH', 'PUT', 'DELETE'];
// Toggl Track is shown read only (spec section 5): nothing but GET is passed on.
const READ_ONLY = ['toggl'];

/** Only Planner's own web page may use the pass-through, not other websites. */
export function isSameOrigin(request, origin) {
  const fetchSite = request.headers.get('Sec-Fetch-Site');
  if (fetchSite) return fetchSite === 'same-origin';
  return request.headers.get('Origin') === origin;
}

/** The upstream URL for /api/<service>/<path>?query, or null if it is not one. */
export function upstreamUrl(url) {
  const match = /^\/api\/(notion|clickup|toggl)\/(.+)$/.exec(url.pathname);
  if (!match) return null;
  const path = match[2];
  // No way out of the API's own path.
  if (path.split('/').some((part) => part === '..' || part === '.' || part === '') || path.includes('\\')) return null;
  return { service: match[1], url: `${UPSTREAMS[match[1]]}${path}${url.search}` };
}

const json = (status, body) =>
  new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json', 'Cache-Control': 'no-store' },
  });

export async function handleProxy(request, fetchImpl = fetch) {
  const url = new URL(request.url);
  const target = upstreamUrl(url);
  if (!target) return json(404, { error: 'not_found' });
  if (!isSameOrigin(request, url.origin)) return json(403, { error: 'forbidden' });
  if (!METHODS.includes(request.method)) return json(405, { error: 'method_not_allowed' });
  if (READ_ONLY.includes(target.service) && request.method !== 'GET') return json(405, { error: 'method_not_allowed' });
  if (!request.headers.get('Authorization')) return json(401, { error: 'unauthorized' });

  const headers = new Headers();
  for (const name of FORWARDED_HEADERS) {
    const value = request.headers.get(name);
    if (value) headers.set(name, value);
  }
  if (target.service === 'notion' && !headers.has('notion-version')) headers.set('notion-version', NOTION_VERSION);

  const hasBody = !['GET', 'DELETE'].includes(request.method);
  const response = await fetchImpl(target.url, {
    method: request.method,
    headers,
    body: hasBody ? await request.text() : undefined,
  });
  return new Response(response.body, {
    status: response.status,
    headers: {
      'Content-Type': response.headers.get('Content-Type') || 'application/json',
      'Cache-Control': 'no-store',
    },
  });
}
