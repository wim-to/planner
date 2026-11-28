// The tray icon while a timer runs: the app's calendar shape painted in the running project's
// colour, as Time Tracker did with its stopwatch. Electron-free so it is unit tested; main.cjs
// turns the PNG into a nativeImage.
//
// tray-template.png has a black body and white details. Each pixel's grey level says how far it
// sits toward white, so any colour can be painted in.

const zlib = require('node:zlib');

// The app icon's blue, for a project without a colour.
const DEFAULT_COLOR = '#2D7FF9';

const CRC_TABLE = Array.from({ length: 256 }, (_, n) => {
  let c = n;
  for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1;
  return c >>> 0;
});
function crc32(buf) {
  let c = 0xffffffff;
  for (const b of buf) c = CRC_TABLE[(c ^ b) & 0xff] ^ (c >>> 8);
  return (c ^ 0xffffffff) >>> 0;
}

function chunk(type, data) {
  const len = Buffer.alloc(4);
  len.writeUInt32BE(data.length);
  const body = Buffer.concat([Buffer.from(type, 'ascii'), data]);
  const crc = Buffer.alloc(4);
  crc.writeUInt32BE(crc32(body));
  return Buffer.concat([len, body, crc]);
}

/** A PNG file from RGBA pixels. */
function encodePNG(width, height, rgba) {
  const ihdr = Buffer.alloc(13);
  ihdr.writeUInt32BE(width, 0);
  ihdr.writeUInt32BE(height, 4);
  ihdr[8] = 8;
  ihdr[9] = 6;
  const raw = Buffer.alloc(height * (1 + width * 4));
  for (let y = 0; y < height; y++) rgba.copy(raw, y * (1 + width * 4) + 1, y * width * 4, (y + 1) * width * 4);
  return Buffer.concat([Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]), chunk('IHDR', ihdr), chunk('IDAT', zlib.deflateSync(raw, { level: 9 })), chunk('IEND', Buffer.alloc(0))]);
}

/** '#RRGGBB' as [r, g, b], or null. */
function parseColor(hex) {
  if (typeof hex !== 'string' || !/^#[0-9a-f]{6}$/i.test(hex)) return null;
  return [1, 3, 5].map((i) => parseInt(hex.slice(i, i + 2), 16));
}

const mix = (from, to, t) => from.map((v, i) => v + (to[i] - v) * t);

/** Paints the template (BGRA or RGBA: grey reads the same) in `hex`, lighter at the top and
 *  darker at the bottom like the app icon. Returns RGBA pixels. */
function tint(template, width, height, hex) {
  const rgb = parseColor(hex) || parseColor(DEFAULT_COLOR);
  const top = mix(rgb, [255, 255, 255], 0.2);
  const bottom = mix(rgb, [0, 0, 0], 0.15);
  const out = Buffer.alloc(width * height * 4);
  for (let y = 0; y < height; y++) {
    const body = mix(top, bottom, height > 1 ? y / (height - 1) : 0);
    for (let x = 0; x < width; x++) {
      const i = (y * width + x) * 4;
      const [r, g, b] = mix(body, [255, 255, 255], template[i + 1] / 255);
      out[i] = Math.round(r);
      out[i + 1] = Math.round(g);
      out[i + 2] = Math.round(b);
      out[i + 3] = template[i + 3];
    }
  }
  return out;
}

module.exports = { DEFAULT_COLOR, encodePNG, parseColor, tint };
