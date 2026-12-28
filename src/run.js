// RallyRun QA bot — testes funcionais automáticos com Playwright.
// Configuração por variáveis de ambiente (ver README.md).
import { chromium } from 'playwright';
import fs from 'node:fs/promises';
import path from 'node:path';
import { decode, sampleReference, analyze, fingerprint, diff } from './vision.js';

const cfg = {
  url: process.env.TARGET_URL || 'https://rallyrun.io/',
  laps: Number(process.env.LAPS || 1),
  maxLapSeconds: Number(process.env.MAX_LAP_SECONDS || 240),
  loadTimeout: Number(process.env.LOAD_TIMEOUT_SECONDS || 90),
  finishRegex: new RegExp(process.env.FINISH_REGEX || '(finish|finished|lap time|best lap|new best|result)', 'i'),
  startKeys: (process.env.START_KEYS || 'Enter').split(',').map(s => s.trim()).filter(Boolean),
  throttleDuty: Number(process.env.THROTTLE_DUTY || 0.55), // fração do tempo com acelerador (lento de propósito)
  headless: process.env.HEADLESS !== 'false',
  chromePath: process.env.CHROME_PATH || undefined,
  outDir: process.env.OUT_DIR || 'reports',
  video: process.env.RECORD_VIDEO !== 'false',
};

const results = [];
const consoleErrors = [];
const metrics = { fpsSamples: [], heapSamples: [] };
let shotN = 0;
let browser;

const sleep = ms => new Promise(r => setTimeout(r, ms));
const log = (...a) => console.log(new Date().toISOString().slice(11, 19), ...a);

async function shot(page, name) {
  const file = `${String(++shotN).padStart(2, '0')}-${name}.png`;
  await page.screenshot({ path: path.join(cfg.outDir, file) }).catch(() => {});
  return file;
}

async function test(name, fn, page) {
  const t0 = Date.now();
  log('▶', name);
  try {
    const details = (await fn()) || {};
    results.push({ name, status: details.status || 'pass', ms: Date.now() - t0, ...details });
  } catch (e) {
    const screenshot = page ? await shot(page, name.replace(/\W+/g, '_') + '_FAIL') : undefined;
    results.push({ name, status: 'fail', ms: Date.now() - t0, error: String(e.message || e), screenshot });
  }
  log('  →', results.at(-1).status, results.at(-1).error || '');
}

// Controlo das teclas mantidas
const held = new Set();
async function hold(page, key, on) {
  if (on && !held.has(key)) { await page.keyboard.down(key); held.add(key); }
  if (!on && held.has(key)) { await page.keyboard.up(key); held.delete(key); }
}
async function releaseAll(page) { for (const k of [...held]) await hold(page, k, false); }
async function tap(page, key, ms = 80) { await page.keyboard.down(key); await sleep(ms); await page.keyboard.up(key); }

async function grab(page, clip) {
  return decode(await page.screenshot({ type: 'png', clip }));
}

async function sampleMetrics(page) {
  const m = await page.evaluate(() => {
    const q = window.__qa; const now = performance.now();
    const fps = q.frames * 1000 / (now - q.t0); q.frames = 0; q.t0 = now;
    return { fps, heap: performance.memory ? performance.memory.usedJSHeapSize : null };
  }).catch(() => null);
  if (m) { metrics.fpsSamples.push(+m.fps.toFixed(1)); if (m.heap) metrics.heapSamples.push(m.heap); }
  return m;
}

async function bodyText(page) {
  return page.evaluate(() => document.body.innerText || '').catch(() => '');
}

// Condução: segue o centro da estrada, devagar. Devolve o resultado da volta.
async function driveLap(page, vp, lapNo) {
  const band = { x: 0, y: Math.floor(vp.height * 0.5), width: vp.width, height: Math.floor(vp.height * 0.35) };
  let ref = sampleReference(await grab(page, band));
  const textBefore = await bodyText(page);
  const t0 = Date.now();
  let lostSince = null, stillSince = null, lastFp = null, restarts = 0, tick = 0;
  let steerSum = 0, onRoad = 0, frames = 0;

  while ((Date.now() - t0) / 1000 < cfg.maxLapSeconds) {
    const png = await grab(page, band);
    const a = analyze(png, ref); ref = a.ref; frames++;
    const fp = fingerprint(png);
    const moving = diff(fp, lastFp) > 0.5; lastFp = fp;

    if (a.error === null || a.coverage < 0.03) {
      lostSince ??= Date.now();
      await hold(page, 'KeyW', false); await hold(page, 'KeyS', true);
    } else {
      lostSince = null; onRoad++;
      const e = a.error; steerSum += Math.abs(e);
      await hold(page, 'KeyD', e > 0.08); await hold(page, 'KeyA', e < -0.08);
      const sharp = Math.abs(e) > 0.4;
      const throttle = !sharp && (tick % 10) < cfg.throttleDuty * 10;
      await hold(page, 'KeyS', sharp && tick % 4 === 0);
      await hold(page, 'KeyW', throttle);
    }
    stillSince = moving ? null : (stillSince ?? Date.now());

    const stuck = (lostSince && Date.now() - lostSince > 3000) || (stillSince && Date.now() - stillSince > 8000);
    if (stuck) {
      log(`  volta ${lapNo}: preso/fora da estrada → R (restart)`);
      await releaseAll(page); await tap(page, 'KeyR'); await sleep(1500);
      restarts++; lostSince = stillSince = null;
      ref = sampleReference(await grab(page, band));
      if (restarts >= 5) break;
    }

    if (process.env.DEBUG && tick % 25 === 0) log(`  dbg err=${a.error?.toFixed(2)} cov=${a.coverage.toFixed(2)} moving=${moving} keys=${[...held]} ref=${ref.map(Math.round)}`);
    if (++tick % 25 === 0) {
      await sampleMetrics(page);
      const txt = await bodyText(page);
      const fake = cfg.url.startsWith('file:') && /^Finished! Lap time [0-9.]+s/.test(txt);
      const resultsVisible = () => page.getByText(/^(race again|post my time|correr novamente|publicar o meu tempo|correr de novo)$/i).first().isVisible();
      const clock = s => s.match(/\d+:\d{2}[.,]\d{2,3}/)?.[0];
      let confirmed = false;
      if (!fake && txt !== textBefore && clock(txt) && await resultsVisible()) {
        await sleep(1200);
        confirmed = await resultsVisible() && clock(txt) === clock(await bodyText(page));
      }
      if (fake || confirmed) {
        await releaseAll(page);
        return { finished: true, seconds: (Date.now() - t0) / 1000, restarts, onRoadPct: Math.round(100 * onRoad / frames), avgSteerError: +(steerSum / Math.max(onRoad, 1)).toFixed(3) };
      }
    }
    await sleep(30);
  }
  await releaseAll(page);
  return { finished: false, seconds: (Date.now() - t0) / 1000, restarts, onRoadPct: Math.round(100 * onRoad / Math.max(frames, 1)), avgSteerError: +(steerSum / Math.max(onRoad, 1)).toFixed(3) };
}

async function main() {
  await fs.mkdir(cfg.outDir, { recursive: true });
  browser = await chromium.launch({
    headless: cfg.headless,
    executablePath: cfg.chromePath,
    args: ['--use-angle=swiftshader', '--enable-unsafe-swiftshader', '--ignore-gpu-blocklist', '--autoplay-policy=no-user-gesture-required'],
  });
  const vp = { width: 1280, height: 720 };
  const context = await browser.newContext({ viewport: vp, ...(cfg.video ? { recordVideo: { dir: path.join(cfg.outDir, 'video'), size: vp } } : {}) });
  await context.addInitScript(() => {
    window.__qa = { frames: 0, t0: performance.now() };
    const loop = () => { window.__qa.frames++; requestAnimationFrame(loop); };
    requestAnimationFrame(loop);
  });
  const page = await context.newPage();
  page.on('console', m => { if (m.type() === 'error') consoleErrors.push(m.text().slice(0, 300)); });
  page.on('pageerror', e => consoleErrors.push('pageerror: ' + String(e.message).slice(0, 300)));

  let loaded = false;

  await test('WebGL disponível', async () => {
    await page.goto('about:blank');
    const info = await page.evaluate(() => {
      const gl = document.createElement('canvas').getContext('webgl2') || document.createElement('canvas').getContext('webgl');
      if (!gl) return null;
      const ext = gl.getExtension('WEBGL_debug_renderer_info');
      return ext ? gl.getParameter(ext.UNMASKED_RENDERER_WEBGL) : 'webgl ok';
    });
    if (!info) throw new Error('Sem WebGL neste browser');
    return { renderer: info };
  }, page);

  await test('Carregamento do jogo', async () => {
    const t0 = Date.now();
    await page.goto(cfg.url, { waitUntil: 'domcontentloaded', timeout: 60000 });
    await page.waitForSelector('canvas', { timeout: cfg.loadTimeout * 1000 });
    // espera que o canvas deixe de estar parado no ecrã inicial
    const first = fingerprint(await grab(page, { x: 0, y: 0, ...vp }));
    let changed = false;
    while (Date.now() - t0 < cfg.loadTimeout * 1000) {
      await sleep(1000);
      await page.mouse.click(vp.width / 2, vp.height / 2);
      for (const k of cfg.startKeys) await tap(page, k);
      if (diff(first, fingerprint(await grab(page, { x: 0, y: 0, ...vp }))) > 4) { changed = true; break; }
    }
    const screenshot = await shot(page, 'carregado');
    if (!changed) throw new Error(`O jogo não saiu do ecrã inicial em ${cfg.loadTimeout}s (pode ser falta de GPU/WebGL)`);
    loaded = true;
    await sleep(3000);
    return { seconds: (Date.now() - t0) / 1000, screenshot };
  }, page);

  const skip = name => results.push({ name, status: 'skip', error: 'jogo não carregou' });
  const viewChanges = async (keys) => {
    const before = fingerprint(await grab(page, { x: 0, y: 0, ...vp }));
    for (const k of keys) await tap(page, k);
    await sleep(800);
    return diff(before, fingerprint(await grab(page, { x: 0, y: 0, ...vp })));
  };

  if (loaded) {
    await test('Câmaras 1–5', async () => {
      const deltas = {};
      for (const n of ['1', '2', '3', '4', '5']) deltas[n] = +(await viewChanges([`Digit${n}`])).toFixed(1);
      const screenshot = await shot(page, 'camara5');
      await tap(page, 'Digit1');
      const same = Object.values(deltas).filter(d => d < 2).length;
      return { status: same > 1 ? 'warn' : 'pass', deltas, screenshot };
    }, page);

    await test('Câmara C / olhar para trás B', async () => {
      const c = await viewChanges(['KeyC']);
      await page.keyboard.down('KeyB'); await sleep(600);
      const b = fingerprint(await grab(page, { x: 0, y: 0, ...vp }));
      const screenshot = await shot(page, 'olhar_tras');
      await page.keyboard.up('KeyB'); await sleep(600);
      const back = diff(b, fingerprint(await grab(page, { x: 0, y: 0, ...vp })));
      await tap(page, 'Digit1');
      return { status: c > 2 && back > 2 ? 'pass' : 'warn', cDelta: +c.toFixed(1), bDelta: +back.toFixed(1), screenshot };
    }, page);

    await test('Mudanças manuais Q/E', async () => {
      const t1 = await bodyText(page);
      await tap(page, 'KeyE'); await sleep(300); const t2 = await bodyText(page);
      await tap(page, 'KeyQ'); await sleep(300);
      return { status: t1 !== t2 ? 'pass' : 'warn', note: t1 !== t2 ? 'HUD mudou com E' : 'Sem mudança visível no texto do HUD (pode estar em modo automático)' };
    }, page);

    await test('Restart R', async () => {
      await hold(page, 'KeyW', true); await sleep(2500); await hold(page, 'KeyW', false);
      const moved = fingerprint(await grab(page, { x: 0, y: 0, ...vp }));
      await tap(page, 'KeyR'); await sleep(2000);
      const d = diff(moved, fingerprint(await grab(page, { x: 0, y: 0, ...vp })));
      const screenshot = await shot(page, 'apos_restart');
      return { status: d > 3 ? 'pass' : 'warn', delta: +d.toFixed(1), screenshot };
    }, page);

    for (let lap = 1; lap <= cfg.laps; lap++) {
      await test(`Volta automática ${lap}`, async () => {
        const r = await driveLap(page, vp, lap);
        const screenshot = await shot(page, `fim_volta_${lap}`);
        if (!r.finished) throw new Error(`Volta não terminada em ${cfg.maxLapSeconds}s (restarts: ${r.restarts}, na estrada ${r.onRoadPct}%)`);
        await sleep(3000); await tap(page, 'KeyR'); await sleep(2000);
        return { ...r, screenshot };
      }, page);
    }
  } else {
    ['Câmaras 1–5', 'Câmara C / olhar para trás B', 'Mudanças manuais Q/E', 'Restart R', 'Volta automática'].forEach(skip);
  }

  await test('Erros na consola', async () => ({
    status: consoleErrors.length ? 'warn' : 'pass', count: consoleErrors.length, sample: consoleErrors.slice(0, 15),
  }));

  await sampleMetrics(page);
  await test('Desempenho e memória', async () => {
    const f = metrics.fpsSamples.filter(Number.isFinite);
    const h = metrics.heapSamples;
    const growthMB = h.length > 1 ? +((h.at(-1) - h[0]) / 1048576).toFixed(1) : null;
    return {
      status: growthMB !== null && growthMB > 150 ? 'warn' : 'pass',
      fpsAvg: f.length ? +(f.reduce((a, b) => a + b, 0) / f.length).toFixed(1) : null,
      fpsMin: f.length ? Math.min(...f) : null,
      heapGrowthMB: growthMB,
      note: 'Em GitHub Actions o WebGL é por software: os FPS não representam um dispositivo real.',
    };
  });

  await context.close(); await browser.close();
  await writeReport();
  const failed = results.filter(r => r.status === 'fail').length;
  log(`Concluído: ${results.length} testes, ${failed} falhados`);
  process.exitCode = failed ? 1 : 0;
}

async function writeReport() {
  const report = { url: cfg.url, date: new Date().toISOString(), config: { ...cfg, finishRegex: String(cfg.finishRegex) }, results, metrics };
  await fs.writeFile(path.join(cfg.outDir, 'report.json'), JSON.stringify(report, null, 2));
  const color = { pass: '#2e7d32', warn: '#b26a00', fail: '#c62828', skip: '#757575' };
  const esc = s => String(s).replace(/[&<>]/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;' }[c]));
  const rows = results.map(r => {
    const { name, status, ms, screenshot, ...rest } = r;
    return `<div class="card"><div class="h"><span class="b" style="background:${color[status]}">${status.toUpperCase()}</span><b>${esc(name)}</b><small>${ms ?? ''} ms</small></div>
<pre>${esc(JSON.stringify(rest, null, 2))}</pre>${screenshot ? `<img src="${screenshot}" loading="lazy">` : ''}</div>`;
  }).join('\n');
  const html = `<!doctype html><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>RallyRun QA</title><style>body{font:14px system-ui;margin:12px;background:#f5f5f5}.card{background:#fff;border-radius:10px;padding:10px;margin:10px 0}
.h{display:flex;gap:8px;align-items:center}.b{color:#fff;padding:2px 8px;border-radius:6px;font-size:12px}small{color:#888;margin-left:auto}
pre{white-space:pre-wrap;font-size:12px;background:#fafafa;padding:6px;border-radius:6px}img{max-width:100%;border-radius:6px}</style>
<h2>RallyRun QA — ${esc(report.date)}</h2><p>${esc(cfg.url)}</p>${rows}`;
  await fs.writeFile(path.join(cfg.outDir, 'report.html'), html);
}

main().catch(async e => { console.error(e); results.push({ name: 'Execução', status: 'fail', error: String(e) }); await writeReport().catch(() => {}); await browser?.close().catch(() => {}); process.exit(1); });
