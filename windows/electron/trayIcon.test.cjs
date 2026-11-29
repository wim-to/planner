const test = require('node:test');
const assert = require('node:assert/strict');
const zlib = require('node:zlib');
const { DEFAULT_COLOR, encodePNG, parseColor, tint } = require('./trayIcon.cjs');

test('parseColor reads #RRGGBB only', () => {
  assert.deepEqual(parseColor('#039BE5'), [3, 155, 229]);
  assert.equal(parseColor('red'), null);
  assert.equal(parseColor('#fff'), null);
  assert.equal(parseColor(undefined), null);
});

test('tint paints black in the colour, keeps white and alpha', () => {
  // Two pixels in one column: black body on top, white detail below.
  const template = Buffer.from([0, 0, 0, 255, 255, 255, 255, 128]);
  const out = tint(template, 1, 2, '#000000');
  // Top row is 20% toward white: 51.
  assert.deepEqual([...out.subarray(0, 4)], [51, 51, 51, 255]);
  assert.deepEqual([...out.subarray(4, 8)], [255, 255, 255, 128]);
});

test('tint falls back to the default colour', () => {
  const template = Buffer.from([0, 0, 0, 255]);
  assert.deepEqual(tint(template, 1, 1, 'nope'), tint(template, 1, 1, DEFAULT_COLOR));
});

test('encodePNG writes a valid PNG with the pixels', () => {
  const png = encodePNG(1, 1, Buffer.from([10, 20, 30, 40]));
  assert.deepEqual([...png.subarray(0, 8)], [0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]);
  assert.equal(png.readUInt32BE(16), 1);
  const idatLen = png.readUInt32BE(33);
  assert.equal(png.subarray(37, 41).toString('ascii'), 'IDAT');
  const raw = zlib.inflateSync(png.subarray(41, 41 + idatLen));
  assert.deepEqual([...raw], [0, 10, 20, 30, 40]);
});
