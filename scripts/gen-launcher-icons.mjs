#!/usr/bin/env node
import { spawnSync } from 'node:child_process';
import { copyFileSync, existsSync, mkdirSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const __filename = fileURLToPath(import.meta.url);
const __dirname = dirname(__filename);
const ROOT = resolve(__dirname, '..');

const SVG_SRC = join(ROOT, 'assets', 'icon', 'antigravity-icon.svg');
const PNG_FALLBACK = join(ROOT, 'assets', 'icon', 'antigravity-logo.png');
const RES_DIR = join(ROOT, 'app', 'src', 'main', 'res');

// Android adaptive icon foreground sizes (108dp canvas per density bucket)
const DENSITIES = [
  { bucket: 'mipmap-mdpi', size: 108 },
  { bucket: 'mipmap-hdpi', size: 162 },
  { bucket: 'mipmap-xhdpi', size: 216 },
  { bucket: 'mipmap-xxhdpi', size: 324 },
  { bucket: 'mipmap-xxxhdpi', size: 432 },
];

const PNG_MAGIC = Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]);

function hasRsvgConvert() {
  const probe = spawnSync('rsvg-convert', ['--version'], { encoding: 'utf8' });
  return probe.status === 0;
}

function getPngDimensions(filePath) {
  const buf = readFileSync(filePath);
  if (buf.length < 24 || !buf.subarray(0, 8).equals(PNG_MAGIC)) {
    throw new Error(`Invalid PNG at ${filePath}`);
  }
  return {
    width: buf.readUInt32BE(16),
    height: buf.readUInt32BE(20),
  };
}

function verifyAdaptiveIcons() {
  for (const { bucket, size } of DENSITIES) {
    const outFile = join(RES_DIR, bucket, 'ic_launcher_foreground.png');
    if (!existsSync(outFile)) {
      return false;
    }
    try {
      const { width, height } = getPngDimensions(outFile);
      if (width !== size || height !== size) {
        return false;
      }
    } catch {
      return false;
    }
  }
  return true;
}

function buildTransparentAdaptiveSvg(svgRaw) {
  // Strip circular backdrop and CSS media-query style so foreground sits transparently
  // inside the adaptive icon 66% safe zone (108dp canvas, expanded viewBox padding).
  let cleaned = svgRaw
    .replace(/<style>[\s\S]*?<\/style>/g, '')
    .replace(/<circle[^>]*class="fav-bg"[^>]*\/>/g, '');

  cleaned = cleaned.replace(
    /viewBox="0 0 136 136"/,
    'viewBox="-28 -28 192 192"'
  );
  return cleaned;
}

function main() {
  if (!existsSync(PNG_FALLBACK)) {
    throw new Error(`Missing fallback launcher asset: ${PNG_FALLBACK}`);
  }

  const useRsvg = existsSync(SVG_SRC) && hasRsvgConvert();
  let tempDir = null;
  let tempSvgPath = null;

  try {
    if (useRsvg) {
      tempDir = mkdtempSync(join(tmpdir(), 'agy-icon-'));
      tempSvgPath = join(tempDir, 'foreground.svg');
      const adaptiveSvg = buildTransparentAdaptiveSvg(readFileSync(SVG_SRC, 'utf8'));
      writeFileSync(tempSvgPath, adaptiveSvg, 'utf8');
    }

    for (const { bucket, size } of DENSITIES) {
      const outDir = join(RES_DIR, bucket);
      mkdirSync(outDir, { recursive: true });
      const outFile = join(outDir, 'ic_launcher_foreground.png');

      if (useRsvg) {
        const res = spawnSync(
          'rsvg-convert',
          ['-w', String(size), '-h', String(size), tempSvgPath, '-o', outFile],
          { encoding: 'utf8' }
        );
        if (res.status !== 0) {
          throw new Error(`rsvg-convert failed for ${bucket}: ${res.stderr || res.stdout}`);
        }
      } else {
        copyFileSync(PNG_FALLBACK, outFile);
      }

      const dims = getPngDimensions(outFile);
      if (useRsvg && (dims.width !== size || dims.height !== size)) {
        throw new Error(`Unexpected PNG dimensions at ${outFile}: ${dims.width}x${dims.height} != ${size}x${size}`);
      }
    }

    const mode = useRsvg ? 'rsvg-convert (transparent adaptive SVG)' : 'staged fallback (antigravity-logo.png)';
    console.log(`[gen-launcher-icons] Generated ${DENSITIES.length} mipmap densities via ${mode}`);
  } finally {
    if (tempDir) {
      rmSync(tempDir, { recursive: true, force: true });
    }
  }
}

if (process.argv.includes('--check')) {
  process.exit(verifyAdaptiveIcons() ? 0 : 1);
}

main();
