// Keeps the sign-ins encrypted on disk with Electron's safeStorage, which on Windows uses DPAPI:
// only this Windows user on this PC can decrypt them. Only the main process reads them; the
// renderer is told which accounts are connected, never a token.
//
// Two kinds (spec section 3, "Several accounts per connection"):
//  - get/set: one sign-in per service in `auth.<service>`: the main Google account, and a Notion,
//    ClickUp or Toggl sign-in from before the server kept several accounts (migrated once).
//  - getList/setList: the accounts the Planner server keeps (extra Google accounts, Notion, ClickUp,
//    Toggl) in `accounts.<service>`: only their access tokens, never a refresh token.
// If encryption is unavailable, it falls back to the plain `authPlain.<…>` / `accountsPlain.<…>`
// fields so the app keeps working. Electron-free (store and safeStorage are passed in), so it is
// unit tested in tokens.test.cjs.

const SERVICES = ['google', 'notion', 'clickup', 'toggl'];

function isSession(value) {
  return !!value && typeof value === 'object' && typeof value.accessToken === 'string' && !!value.accessToken;
}

function createTokenStore(store, safeStorage, log = console) {
  const canEncrypt = () => {
    try {
      return safeStorage.isEncryptionAvailable();
    } catch {
      return false;
    }
  };

  function read(key, what) {
    const encrypted = store.get(`${key}`);
    if (!encrypted) return undefined;
    try {
      return JSON.parse(safeStorage.decryptString(Buffer.from(encrypted, 'base64')));
    } catch (error) {
      // E.g. the settings file was copied from another PC or Windows user.
      log.warn(`Could not read the saved ${what}; the user has to sign in again.`, error?.message);
      return null;
    }
  }

  function write(key, plainKey, value) {
    if (canEncrypt()) {
      store.set(key, safeStorage.encryptString(JSON.stringify(value)).toString('base64'));
      store.delete(plainKey);
    } else {
      store.set(plainKey, value);
      store.delete(key);
    }
  }

  /** The saved sign-in for `service`, or null when there is none or it can't be decrypted. */
  function get(service) {
    if (!SERVICES.includes(service)) return null;
    const session = read(`auth.${service}`, `${service} sign-in`);
    if (session !== undefined) return isSession(session) ? session : null;
    const plain = store.get(`authPlain.${service}`);
    return isSession(plain) ? plain : null;
  }

  /** Saves a sign-in, or removes it when `session` is null. */
  function set(service, session) {
    if (!SERVICES.includes(service)) return;
    if (!isSession(session)) {
      store.delete(`auth.${service}`);
      store.delete(`authPlain.${service}`);
      return;
    }
    write(`auth.${service}`, `authPlain.${service}`, session);
  }

  /** The server's accounts of `service` as last stored ([{acct, accessToken, …}]), or null when never stored. */
  function getList(service) {
    if (!SERVICES.includes(service)) return null;
    let list = read(`accounts.${service}`, `${service} accounts`);
    if (list === undefined) list = store.get(`accountsPlain.${service}`);
    return Array.isArray(list) ? list.filter((item) => item && typeof item === 'object' && typeof item.acct === 'string') : null;
  }

  /** Saves the server's accounts of a service, or removes them when `list` is null. */
  function setList(service, list) {
    if (!SERVICES.includes(service)) return;
    if (!Array.isArray(list)) {
      store.delete(`accounts.${service}`);
      store.delete(`accountsPlain.${service}`);
      return;
    }
    write(`accounts.${service}`, `accountsPlain.${service}`, list);
  }

  return { get, set, getList, setList };
}

module.exports = { createTokenStore, SERVICES };
