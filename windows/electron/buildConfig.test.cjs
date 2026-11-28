// The installer settings (package.json "build" and electron-builder.dev.cjs). Once released,
// the identity must not change by accident: Windows would install a second app.
const { test } = require('node:test');
const assert = require('node:assert/strict');
const pkg = require('../package.json');
const dev = require('../electron-builder.dev.cjs');

test('the real app keeps its name, app ID and installer ID', () => {
  assert.equal(pkg.productName, 'Planner');
  assert.equal(pkg.build.productName, 'Planner');
  assert.equal(pkg.build.appId, 'to.wim.planner');
  assert.equal(pkg.build.nsis.guid, 'cb2cc6b7-6cc8-5e98-81b8-b1db2f18f1b7');
  assert.equal(pkg.build.nsis.perMachine, false);
});

test('the Dev build is a separate app that never replaces the real one', () => {
  assert.equal(dev.productName, 'Planner Dev');
  assert.equal(dev.extraMetadata.productName, 'Planner Dev');
  assert.equal(dev.appId, 'to.wim.planner.dev');
  assert.equal(dev.nsis.guid, '21427c51-365e-5cdc-9e81-d6f8ad16d19a');
  assert.notEqual(dev.nsis.guid, pkg.build.nsis.guid);
  assert.equal(dev.nsis.perMachine, false);
});

test('the real app updates from the GitHub releases, the Dev build never', () => {
  assert.deepEqual(pkg.build.publish, [{ provider: 'github', owner: 'wimvdon', repo: 'planner' }]);
  // No spaces: GitHub renames assets with spaces, and latest.yml would point to a missing file.
  assert.equal(pkg.build.nsis.artifactName, 'Planner-Setup-${version}.${ext}');
  assert.equal(dev.publish, null);
  assert.ok(!/\s/.test(dev.nsis.artifactName));
  assert.ok(pkg.dependencies['electron-updater']);
});
