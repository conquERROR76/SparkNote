import fs from 'node:fs';
import path from 'node:path';
import zlib from 'node:zlib';

const SIZE = 512;
const outDir = path.resolve(process.cwd(), 'build');
fs.mkdirSync(outDir, { recursive: true });
const outPath = path.join(outDir, 'icon.png');

// Pure-Node 512x512 crisp RGBA PNG generator matching Android ic_launcher_foreground.xml
// Exact SparkNote v0.6.1+ centered logo (no ring behind page, crisp gold 4-point sparks)
const pixels = new Uint8Array(SIZE * SIZE * 4);

function blendPixel(x, y, r, g, b, a) {
  if (x < 0 || y < 0 || x >= SIZE || y >= SIZE || a <= 0) return;
  const idx = (y * SIZE + x) * 4;
  const srcA = a / 255;
  const dstA = pixels[idx + 3] / 255;
  const outA = srcA + dstA * (1 - srcA);
  if (outA <= 0) return;
  pixels[idx] = Math.round((r * srcA + pixels[idx] * dstA * (1 - srcA)) / outA);
  pixels[idx + 1] = Math.round((g * srcA + pixels[idx + 1] * dstA * (1 - srcA)) / outA);
  pixels[idx + 2] = Math.round((b * srcA + pixels[idx + 2] * dstA * (1 - srcA)) / outA);
  pixels[idx + 3] = Math.round(outA * 255);
}

function sdRoundedRect(px, py, cx, cy, hw, hh, r) {
  const qx = Math.abs(px - cx) - hw + r;
  const qy = Math.abs(py - cy) - hh + r;
  return Math.hypot(Math.max(qx, 0), Math.max(qy, 0)) + Math.min(Math.max(qx, qy), 0) - r;
}

function sdSegment(px, py, ax, ay, bx, by) {
  const pax = px - ax;
  const pay = py - ay;
  const bax = bx - ax;
  const bay = by - ay;
  const h = Math.max(0, Math.min(1, (pax * bax + pay * bay) / (bax * bax + bay * bay)));
  return Math.hypot(pax - bax * h, pay - bay * h);
}

// Exact 4-pointed star test in first quadrant (dx >= 0, dy >= 0):
// Star vertices in Q1 are (0, outerR), (innerR, innerR), (outerR, 0).
// A point (dx, dy) is INSIDE the star iff it is inside triangle (0,0)-(0,outerR)-(innerR,innerR)
// OR inside triangle (0,0)-(innerR,innerR)-(outerR,0):
//   Line from (0, outerR) to (innerR, innerR): dy <= outerR - ((outerR - innerR) / innerR) * dx
//   Line from (innerR, innerR) to (outerR, 0): dx <= outerR - ((outerR - innerR) / innerR) * dy
function insideSpark(px, py, cx, cy, outerR, innerR) {
  const dx = Math.abs(px - cx);
  const dy = Math.abs(py - cy);
  if (dx > outerR || dy > outerR) return false;
  const slope = (outerR - innerR) / innerR;
  return (dy <= outerR - slope * dx) || (dx <= outerR - slope * dy);
}

// Map Android 108x108 viewport (centered, scaled to fill 512x512 nicely)
// ic_launcher_foreground.xml:
//   page: x=34..73 (cx=53.5, hw=19.5), y=28.5..79.5 (cy=54, hh=25.5), rx=5, stroke=2.6
//   lines: (40,46)-(57,46), (40,55)-(54,55), (40,64)-(51,64), stroke=2.5, color=#6B6B7A
//   big spark: center=(65, 64), outerR=16, innerR=2.4
//   small spark: center=(77, 49), outerR=6.25, innerR=0.9375
const SCALE = 6.2;
const OX = 256 - 56.5 * SCALE; // optically centered including spark
const OY = 256 - 54.0 * SCALE;

function toPxX(vx) { return OX + vx * SCALE; }
function toPxY(vy) { return OY + vy * SCALE; }

for (let y = 0; y < SIZE; y++) {
  for (let x = 0; x < SIZE; x++) {
    // 1. Background rounded square (#0D0D0F)
    const bgDist = sdRoundedRect(x, y, 256, 256, 240, 240, 108);
    if (bgDist <= 1) {
      const aa = Math.max(0, Math.min(1, 0.5 - bgDist));
      blendPixel(x, y, 13, 13, 15, Math.round(aa * 255));
    }

    // 2. Subtle border (#24242C)
    const borderDist = Math.abs(sdRoundedRect(x, y, 256, 256, 236, 236, 104)) - 2.5;
    if (borderDist <= 1) {
      const aa = Math.max(0, Math.min(1, 0.5 - borderDist));
      blendPixel(x, y, 36, 36, 44, Math.round(aa * 255));
    }

    // 3. Page outline (#F5F5F7)
    const pageDist = Math.abs(
      sdRoundedRect(x, y, toPxX(53.5), toPxY(54.0), 19.5 * SCALE, 25.5 * SCALE, 5.0 * SCALE)
    ) - (1.35 * SCALE);
    if (pageDist <= 1) {
      const aa = Math.max(0, Math.min(1, 0.5 - pageDist));
      blendPixel(x, y, 245, 245, 247, Math.round(aa * 255));
    }

    // 4. Three text lines (#6B6B7A)
    const lineHalfW = 1.25 * SCALE;
    const l1 = sdSegment(x, y, toPxX(40), toPxY(46), toPxX(57), toPxY(46)) - lineHalfW;
    const l2 = sdSegment(x, y, toPxX(40), toPxY(55), toPxX(54), toPxY(55)) - lineHalfW;
    const l3 = sdSegment(x, y, toPxX(40), toPxY(64), toPxX(51), toPxY(64)) - lineHalfW;
    const lineDist = Math.min(l1, l2, l3);
    if (lineDist <= 1) {
      const aa = Math.max(0, Math.min(1, 0.5 - lineDist));
      blendPixel(x, y, 107, 107, 122, Math.round(aa * 255));
    }

    // 5. Large gold spark + Small gold spark (#FFDD00) with 3x3 supersampling
    let hits = 0;
    const cx1 = toPxX(65), cy1 = toPxY(64), r1 = 16.0 * SCALE, ir1 = 2.4 * SCALE;
    const cx2 = toPxX(77), cy2 = toPxY(49), r2 = 6.25 * SCALE, ir2 = 0.9375 * SCALE;
    for (let sy = 0; sy < 3; sy++) {
      for (let sx = 0; sx < 3; sx++) {
        const px = x + (sx + 0.5) / 3;
        const py = y + (sy + 0.5) / 3;
        if (insideSpark(px, py, cx1, cy1, r1, ir1) || insideSpark(px, py, cx2, cy2, r2, ir2)) {
          hits++;
        }
      }
    }
    if (hits > 0) {
      blendPixel(x, y, 255, 221, 0, Math.round((hits / 9) * 255));
    }
  }
}

function crc32(buf) {
  let c = 0xffffffff;
  for (let i = 0; i < buf.length; i++) {
    c ^= buf[i];
    for (let k = 0; k < 8; k++) {
      c = (c >>> 1) ^ (0xedb88320 & -(c & 1));
    }
  }
  return (c ^ 0xffffffff) >>> 0;
}

function makeChunk(type, data) {
  const len = Buffer.alloc(4);
  len.writeUInt32BE(data.length, 0);
  const typeBuf = Buffer.from(type, 'ascii');
  const crcBuf = Buffer.alloc(4);
  crcBuf.writeUInt32BE(crc32(Buffer.concat([typeBuf, data])), 0);
  return Buffer.concat([len, typeBuf, data, crcBuf]);
}

const raw = Buffer.alloc(SIZE * (1 + SIZE * 4));
for (let y = 0; y < SIZE; y++) {
  const rowStart = y * (1 + SIZE * 4);
  raw[rowStart] = 0;
  for (let x = 0; x < SIZE * 4; x++) {
    raw[rowStart + 1 + x] = pixels[y * SIZE * 4 + x];
  }
}

const ihdr = Buffer.alloc(13);
ihdr.writeUInt32BE(SIZE, 0);
ihdr.writeUInt32BE(SIZE, 4);
ihdr[8] = 8;
ihdr[9] = 6;
ihdr[10] = 0;
ihdr[11] = 0;
ihdr[12] = 0;

const png = Buffer.concat([
  Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]),
  makeChunk('IHDR', ihdr),
  makeChunk('IDAT', zlib.deflateSync(raw, { level: 9 })),
  makeChunk('IEND', Buffer.alloc(0))
]);

fs.writeFileSync(outPath, png);
console.log(`Generated ${outPath} (${png.length} bytes)`);
