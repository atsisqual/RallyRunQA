// ==UserScript==
// @name         RallyRun Mobile TAS Test Driver
// @namespace    local.rallyrun.tas
// @version      0.1.0
// @description  Replays editable, timed keyboard input for RallyRun test laps on Android browsers with userscript support.
// @match        https://rallyrun.io/*
// @run-at       document-idle
// @grant        none
// ==/UserScript==

(() => {
  'use strict';
  if (window.__rallyRunTasTestDriver) return;
  window.__rallyRunTasTestDriver = true;

  const css = `
    #rrtas-launch{position:fixed;z-index:2147483647;right:12px;top:12px;border:0;border-radius:12px;padding:10px 13px;background:#d22;color:#fff;font:700 14px system-ui;box-shadow:0 2px 10px #0008;touch-action:manipulation}
    #rrtas-panel{position:fixed;z-index:2147483647;right:10px;top:58px;width:min(330px,calc(100vw - 20px));max-height:75vh;overflow:auto;box-sizing:border-box;padding:12px;border-radius:14px;background:#17191f;color:#f5f5f5;box-shadow:0 5px 24px #000b;font:13px system-ui}
    #rrtas-panel[hidden]{display:none} #rrtas-panel h2{font-size:16px;margin:0 0 8px} #rrtas-panel p{line-height:1.35;margin:6px 0 10px;color:#ddd}
    #rrtas-panel textarea{width:100%;height:160px;box-sizing:border-box;background:#242832;color:#fff;border:1px solid #555;border-radius:8px;padding:8px;font:12px ui-monospace,monospace;resize:vertical}
    #rrtas-panel button{border:0;border-radius:8px;padding:9px 11px;margin:5px 5px 0 0;background:#e33;color:#fff;font-weight:700;touch-action:manipulation} #rrtas-panel button.secondary{background:#444}
    #rrtas-status{padding:7px 0;color:#9fe1a2;min-height:18px} #rrtas-panel small{color:#bbb}
  `;
  const style = document.createElement('style'); style.textContent = css; document.documentElement.append(style);
  const launch = document.createElement('button'); launch.id = 'rrtas-launch'; launch.type = 'button'; launch.textContent = 'TAS';
  const panel = document.createElement('section'); panel.id = 'rrtas-panel'; panel.hidden = true;
  panel.innerHTML = `<h2>RallyRun · mobile test driver</h2>
    <p>Reproduces a timed input sequence through ordinary WASD controls. Use only in an authorized test session; it does not post results.</p>
    <label for="rrtas-sequence">Sequence: one JSON row per segment, duration in ms, keys from W/A/S/D/Space.</label>
    <textarea id="rrtas-sequence" spellcheck="false"></textarea>
    <div><button id="rrtas-start" type="button">Start</button><button id="rrtas-stop" class="secondary" type="button">Stop</button><button id="rrtas-close" class="secondary" type="button">Close</button></div>
    <div id="rrtas-status">Idle · tap Start after the game is ready.</div>
    <small>Rows are sequential. Example: [{"ms":5000,"keys":["w"]},{"ms":900,"keys":["w","a"]}]</small>`;
  document.documentElement.append(launch, panel);

  const input = panel.querySelector('#rrtas-sequence');
  const status = panel.querySelector('#rrtas-status');
  const starter = [
    { ms: 5000, keys: ['w'] },
    { ms: 900, keys: ['w', 'a'] },
    { ms: 2200, keys: ['w'] },
    { ms: 900, keys: ['w', 'd'] },
    { ms: 2200, keys: ['w'] },
    { ms: 900, keys: ['w', 'a'] },
    { ms: 2200, keys: ['w'] },
    { ms: 900, keys: ['w', 'd'] },
    { ms: 2200, keys: ['w'] }
  ];
  input.value = JSON.stringify(starter, null, 2);

  const keyCodes = { w: 'KeyW', a: 'KeyA', s: 'KeyS', d: 'KeyD', space: 'Space' };
  const active = new Set();
  let timer = 0, stopped = true;
  const target = () => document;
  function send(key, down) {
    const k = key.toLowerCase(); const code = keyCodes[k];
    if (!code) throw new Error(`Unsupported key: ${key}`);
    const ev = new KeyboardEvent(down ? 'keydown' : 'keyup', { key: k === 'space' ? ' ' : k, code, bubbles: true, cancelable: true });
    target().dispatchEvent(ev);
    const canvas = document.querySelector('canvas');
    if (canvas) canvas.dispatchEvent(new KeyboardEvent(down ? 'keydown' : 'keyup', { key: k === 'space' ? ' ' : k, code, bubbles: true, cancelable: true }));
    if (down) active.add(k); else active.delete(k);
  }
  function releaseAll() { for (const k of [...active]) { try { send(k, false); } catch {} } }
  function stop(message = 'Stopped') { stopped = true; clearTimeout(timer); releaseAll(); status.textContent = message; }
  function parseSequence() {
    const rows = JSON.parse(input.value);
    if (!Array.isArray(rows) || !rows.length) throw new Error('Sequence must be a non-empty JSON array.');
    for (const [i, row] of rows.entries()) {
      if (!Number.isFinite(row.ms) || row.ms < 50 || row.ms > 60000) throw new Error(`Row ${i + 1}: ms must be 50–60000.`);
      if (!Array.isArray(row.keys) || row.keys.some(k => !keyCodes[String(k).toLowerCase()])) throw new Error(`Row ${i + 1}: use W/A/S/D/Space keys.`);
    }
    return rows;
  }
  function run(rows, i = 0) {
    if (stopped) return;
    if (i >= rows.length) { stop('Sequence complete.'); return; }
    const row = rows[i];
    const next = new Set(row.keys.map(k => String(k).toLowerCase()));
    for (const k of [...active]) if (!next.has(k)) send(k, false);
    for (const k of next) if (!active.has(k)) send(k, true);
    status.textContent = `Running segment ${i + 1}/${rows.length} · ${row.ms} ms`;
    timer = setTimeout(() => run(rows, i + 1), row.ms);
  }
  launch.addEventListener('click', () => { panel.hidden = !panel.hidden; });
  panel.querySelector('#rrtas-close').addEventListener('click', () => { stop(); panel.hidden = true; });
  panel.querySelector('#rrtas-stop').addEventListener('click', () => stop());
  panel.querySelector('#rrtas-start').addEventListener('click', () => {
    stop('Restarting sequence…');
    try { const rows = parseSequence(); stopped = false; run(rows); }
    catch (e) { stop(`Input error: ${e.message}`); }
  });
  // Do not stop on visibilitychange: Android may mark the page hidden while
  // the user switches apps briefly. Keep the sequence alive; background timers
  // can be throttled, so reliable timing still requires the game in foreground.
  window.addEventListener('pagehide', releaseAll);
})();
