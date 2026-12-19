/** The button on an account row in Settings, as on the phone: an expired account (an extra Google
 * account too) signs in again; a Notion workspace chooses its shared pages again. */
export function accountRowAction(svc, a) {
  if (a?.expired) return 'signInAgain';
  return svc === 'notion' ? 'choosePages' : null;
}
