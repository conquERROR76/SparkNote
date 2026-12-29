import fs from 'node:fs';
import path from 'node:path';
import zlib from 'node:zlib';

const SIZE = 512;
const outDir = path.resolve(process.cwd(), 'build');
fs.mkdirSync(outDir, { recursive: true });
const outPath = path.join(outDir, 'icon.png');

// Pure-Node 512x512 crisp RGBA PNG generator for SparkNote bykyo icon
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

// 4-pointed star signed distance approximation (astroid / diamond-star)
function insideSpark(px, py, cx, cy, outerR, innerR) {
  const dx = Math.abs(px - cx);
  const dy = Math.abs(py - cy);
  if (dx > outerR || dy > outerR) return false;
  // Cross-diamond test: triangle from (0, outerR), (innerR, innerR), (outerR, 0)
  // Line 1: from (0, outerR) to (innerR, innerR)
  // Line 2: from (innerR, innerR) to (outerR, 0)
  const cross1 = (innerR - 0) * (dy - outerR) - (innerR - outerR) * (dx - 0);
  const cross2 = (outerR - innerR) * (dy - innerR) - (0 - innerR) * (dx - innerR);
  return cross1 >= 0 && cross2 >= 0;
}

for (let y = 0; y < SIZE; y++) {
  for (let x = 0; x < SIZE; x++) {
    // 1. Background rounded square (#0D0D0F)
    const bgDist = sdRoundedRect(x, y, 256, 256, 240, 240, 108);
    if (bgDist <= 1) {
      const aa = Math.max(0, Math.min(1, 0.5 - bgDist));
      blendPixel(x, y, 13, 13, 15, Math.round(aa * 255));
    }

    // 2. Subtle border (#2C2C35)
    const borderDist = Math.abs(sdRoundedRect(x, y, 256, 256, 226, 226, 94)) - 3;
    if (borderDist <= 1) {
      const aa = Math.max(0, Math.min(1, 0.5 - borderDist));
      blendPixel(x, y, 44, 44, 53, Math.round(aa * 255));
    }

    // 3. Page outline (#F5F5F7)
    const pageDist = Math.abs(sdRoundedRect(x, y, 240, 256, 118, 152, 28)) - 9;
    if (pageDist <= 1) {
      const aa = Math.max(0, Math.min(1, 0.5 - pageDist));
      blendPixel(x, y, 245, 245, 247, Math.round(aa * 255));
    }

    // 4. Three text lines (#9A9AA6)
    const l1 = sdSegment(x, y, 165, 206, 282, 206) - 8;
    const l2 = sdSegment(x, y, 165, 258, 260, 258) - 8;
    const l3 = sdSegment(x, y, 165, 310, 238, 310) - 8;
    const lineDist = Math.min(l1, l2, l3);
    if (lineDist <= 1) {
      const aa = Math.max(0, Math.min(1, 0.5 - lineDist));
      blendPixel(x, y, 154, 154, 166, Math.round(aa * 255));
    }

    // 5. Large gold spark (#FFDD00) + Small gold spark (#FFDD00)
    // 2x2 supersampling for crisp spark edges
    let hits = 0;
    for (let sy = 0; sy < 2; sy++) {
      for (let sx = 0; sx < 2; sx++) {
        const px = x + (sx + 0.5) / 2;
        const py = y + (sy + 0.5) / 2;
        if (insideSpark(px, py, 336, 336, 96, 17) || insideSpark(px, py, 404, 214, 38, 7)) {
          hits++;
        }
      }
    }
    if (hits > 0) {
      blendPixel(x, y, 255, 221, 0, Math.round((hits / 4) * 255));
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
  raw[rowStart] = 0; // filter type None
  for (let x = 0; x < SIZE * 4; x++) {
    raw[rowStart + 1 + x] = pixels[y * SIZE * 4 + x];
  }
}

const ihdr = Buffer.alloc(13);
ihdr.writeUInt32BE(SIZE, 0);
ihdr.writeUInt32BE(SIZE, 4);
ihdr[8] = 8; // bit depth
ihdr[9] = 6; // color type RGBA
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
