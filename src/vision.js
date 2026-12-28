// Visão simples: encontra a estrada numa faixa horizontal do ecrã.
// Aprende a cor da estrada no arranque (à frente do carro) e segue o centro dela.
import { PNG } from 'pngjs';

const STEP = 4; // amostra 1 em cada 4 píxeis

function readPixel(png, x, y) {
  const i = (png.width * y + x) << 2;
  return [png.data[i], png.data[i + 1], png.data[i + 2]];
}

function dist(a, b) {
  const dr = a[0] - b[0], dg = a[1] - b[1], db = a[2] - b[2];
  return Math.sqrt(dr * dr + dg * dg + db * db);
}

export function decode(buf) {
  return PNG.sync.read(buf);
}

// Cor dominante de um retângulo central à frente do carro (calibra a cor da estrada).
// Usa a moda das cores quantizadas, para não misturar estrada com relva.
export function sampleReference(png, wFrac = 0.12, hFrac = 0.35) {
  const w = Math.floor(png.width * wFrac), h = Math.floor(png.height * hFrac);
  const x0 = Math.floor((png.width - w) / 2), y0 = png.height - h;
  const bins = new Map();
  for (let y = y0; y < png.height; y += 2) {
    for (let x = x0; x < x0 + w; x += 2) {
      const p = readPixel(png, x, y);
      const k = (p[0] >> 4) << 8 | (p[1] >> 4) << 4 | (p[2] >> 4);
      const b = bins.get(k) || { n: 0, r: 0, g: 0, b: 0 };
      b.n++; b.r += p[0]; b.g += p[1]; b.b += p[2]; bins.set(k, b);
    }
  }
  let best = null;
  for (const b of bins.values()) if (!best || b.n > best.n) best = b;
  return [best.r / best.n, best.g / best.n, best.b / best.n];
}

// Analisa 3 linhas (longe, meio, perto) da faixa.
// Devolve o erro de direção (-1 esquerda .. +1 direita), a cobertura de estrada
// e uma referência de cor atualizada lentamente.
export function analyze(png, ref, threshold = 48) {
  const rows = [0.2, 0.5, 0.85].map(f => Math.floor(png.height * f));
  const half = png.width / 2;
  const out = [];
  let acc = [0, 0, 0], accN = 0;
  for (const y of rows) {
    let sum = 0, n = 0, total = 0;
    for (let x = 0; x < png.width; x += STEP) {
      total++;
      const p = readPixel(png, x, y);
      if (dist(p, ref) < threshold) {
        sum += x; n++;
        if (Math.abs(x - half) < png.width * 0.15) { acc[0] += p[0]; acc[1] += p[1]; acc[2] += p[2]; accN++; }
      }
    }
    out.push({ center: n ? (sum / n - half) / half : null, coverage: n / total });
  }
  const [far, mid, near] = out;
  const parts = [[far, 0.3], [mid, 0.5], [near, 0.2]].filter(([r]) => r.center !== null);
  const wsum = parts.reduce((s, [, w]) => s + w, 0);
  const error = wsum ? parts.reduce((s, [r, w]) => s + r.center * w, 0) / wsum : null;
  let newRef = ref;
  if (accN > 20) {
    const m = acc.map(v => v / accN);
    newRef = ref.map((v, i) => v * 0.95 + m[i] * 0.05);
  }
  return { error, coverage: (far.coverage + mid.coverage + near.coverage) / 3, rows: out, ref: newRef };
}

// Pequena "impressão digital" em tons de cinzento para detetar se a imagem mudou.
export function fingerprint(png, grid = 16) {
  const f = [];
  for (let gy = 0; gy < grid; gy++) {
    for (let gx = 0; gx < grid; gx++) {
      const p = readPixel(png, Math.floor((gx + 0.5) * png.width / grid), Math.floor((gy + 0.5) * png.height / grid));
      f.push((p[0] + p[1] + p[2]) / 3);
    }
  }
  return f;
}

export function diff(a, b) {
  if (!a || !b) return 255;
  let s = 0;
  for (let i = 0; i < a.length; i++) s += Math.abs(a[i] - b[i]);
  return s / a.length;
}
