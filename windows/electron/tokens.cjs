// Keeps the sign-ins (Google, Notion, ClickUp) encrypted on disk with Electron's safeStorage,
// which on Windows uses DPAPI: only this Windows user on this PC can decrypt them. Only the main
// process reads them; the renderer is told which accounts are connected, never a token.
//
// Stored per service as base64 in `auth.<service>`. If encryption is unavailable, it falls back to
// the plain `authPlain.<service>` field so the app keeps working. Electron-free (store and
// safeStorage are passed in), so it is unit tested in tokens.test.cjs.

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

  /** The saved sign-in for `service`, or null when there is none or it can't be decrypted. */
  function get(service) {
    if (!SERVICES.includes(service)) return null;
    const encrypted = store.get(`auth.${service}`);
    if (encrypted) {
      try {
        const session = JSON.parse(safeStorage.decryptString(Buffer.from(encrypted, 'base64')));
        return isSession(session) ? session : null;
      } catch (error) {
        // E.g. the settings file was copied from another PC or Windows user.
        log.warn(`Could not read the saved ${service} sign-in; the user has to sign in again.`, error?.message);
        return null;
      }
    }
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
    if (canEncrypt()) {
      store.set(`auth.${service}`, safeStorage.encryptString(JSON.stringify(session)).toString('base64'));
      store.delete(`authPlain.${service}`);
    } else {
      store.set(`authPlain.${service}`, session);
      store.delete(`auth.${service}`);
    }
  }

  return { get, set };
}

module.exports = { createTokenStore, SERVICES };
