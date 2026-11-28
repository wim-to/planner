const { test } = require('node:test');
const assert = require('node:assert/strict');
const { restoreBounds, DEFAULT } = require('./windowState.cjs');

const screenA = { x: 0, y: 0, width: 1920, height: 1040 };

test('first start: the default size, centred by Electron', () => {
  assert.deepEqual(restoreBounds(null, [screenA]), { ...DEFAULT, maximized: false });
});

test('restores the saved size and position on a screen that exists', () => {
  assert.deepEqual(restoreBounds({ x: 100, y: 50, width: 1000, height: 700, maximized: true }, [screenA]), {
    x: 100,
    y: 50,
    width: 1000,
    height: 700,
    maximized: true,
  });
});

test('drops a position on a monitor that is gone, and clamps the size', () => {
  const out = restoreBounds({ x: 3000, y: 50, width: 5000, height: 100 }, [screenA]);
  assert.equal(out.x, undefined);
  assert.equal(out.width, 1920);
  assert.equal(out.height, 480);
});
