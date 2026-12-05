// Installer for pull request / test builds (npm run dist:dev): the normal build settings from
// package.json, but as a separate app, "Planner Dev", with its own app ID,
// Start menu entry and settings folder. It installs next to the real app, so testing a
// pull request never touches your real settings, sign-ins.
const pkg = require('./package.json');

const productName = `${pkg.build.productName} Dev`;

module.exports = {
  ...pkg.build,
  appId: `${pkg.build.appId}.dev`,
  productName,
  // The installer's own ID (Windows' list of installed apps).
  // Never the real app's guid: then a Dev build would replace the real app.
  nsis: { ...pkg.build.nsis, guid: '21427c51-365e-5cdc-9e81-d6f8ad16d19a', artifactName: 'Planner-Dev-Setup-${version}.${ext}' },
  // Its own file type for .ics files, so removing the Dev build leaves the real app's in place.
  fileAssociations: pkg.build.fileAssociations.map((a) => ({ ...a, name: 'PlannerDev.iCalendar' })),
  // The Dev build never updates itself (electron/updater.cjs) and publishes no update files.
  publish: null,
  // The packaged package.json decides the app's name at runtime, and with it the settings
  // folder (%APPDATA%\Planner Dev) and the single-instance lock.
  extraMetadata: { name: `${pkg.name}-dev`, productName },
};
