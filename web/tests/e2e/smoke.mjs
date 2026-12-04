// End-to-end smoke test of the web version in headless Chromium (Playwright), in SIMULATION mode
// (headless Chromium has no motion sensors). It is NOT part of `node --test web/tests/` because it
// needs a browser. Run from the repository root:
//
//   node web/tests/e2e/smoke.mjs                 # checks only
//   node web/tests/e2e/smoke.mjs --shots out/    # also writes screenshots to out/
//   node web/tests/e2e/smoke.mjs --root _site --prefix /SKATE-MARTIN/
//                                                # another folder, under a URL prefix (as on GitHub Pages)
//
// It serves web/ (or --root) from a local static server (127.0.0.1, no external network), walks every
// screen, plays simulated tricks through the real engine and fails on any console/page error.

import http from 'node:http';
import { readFile } from 'node:fs/promises';
import { createRequire } from 'node:module';
import path from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';

const arg = (name) => { const i = process.argv.indexOf(name); return i > 0 ? process.argv[i + 1] : null; };
const WEB_ROOT = path.resolve(arg('--root') ?? path.join(path.dirname(fileURLToPath(import.meta.url)), '..', '..'));
const SHOTS = arg('--shots') ? path.resolve(arg('--shots')) : null;
// URL path the site is served under: '/' by default, '/SKATE-MARTIN/' to mimic GitHub Pages.
const PREFIX = `/${(arg('--prefix') ?? '').split('/').filter(Boolean).join('/')}/`.replace('//', '/');

const MIME = {
  '.html': 'text/html; charset=utf-8', '.js': 'text/javascript; charset=utf-8', '.mjs': 'text/javascript; charset=utf-8',
  '.css': 'text/css; charset=utf-8', '.png': 'image/png', '.json': 'application/json', '.svg': 'image/svg+xml',
};

function serve() {
  const server = http.createServer(async (req, res) => {
    try {
      const fullPath = decodeURIComponent(new URL(req.url, 'http://x').pathname);
      if (!fullPath.startsWith(PREFIX)) { res.writeHead(404).end(); return; }
      const urlPath = '/' + fullPath.slice(PREFIX.length);
      const file = path.resolve(WEB_ROOT, '.' + (urlPath.endsWith('/') ? urlPath + 'index.html' : urlPath));
      if (!file.startsWith(WEB_ROOT + path.sep)) { res.writeHead(403).end(); return; }
      const body = await readFile(file);
      res.writeHead(200, { 'content-type': MIME[path.extname(file)] || 'application/octet-stream' }).end(body);
    } catch (_) {
      res.writeHead(404).end();
    }
  });
  return new Promise((resolve) => server.listen(0, '127.0.0.1', () => resolve(server)));
}

function loadPlaywright() {
  const require = createRequire(import.meta.url);
  try { return require('playwright'); } catch (_) { return require('@playwright/test'); }
}

const results = [];
function check(name, ok, detail = '') {
  results.push({ name, ok: !!ok, detail });
  console.log(`${ok ? 'ok  ' : 'FAIL'}  ${name}${detail ? '  — ' + detail : ''}`);
}

async function main() {
  const { chromium } = loadPlaywright();
  const server = await serve();
  const base = `http://127.0.0.1:${server.address().port}${PREFIX}`;
  console.log(`serving ${path.relative(process.cwd(), WEB_ROOT) || '.'} at ${base}`);
  const browser = await chromium.launch();
  const errors = [];
  try {
    // ---------- Landscape desktop-sized viewport ----------
    const ctx = await browser.newContext({ viewport: { width: 1280, height: 720 }, acceptDownloads: true });
    const page = await ctx.newPage();
    page.on('console', (m) => { if (m.type() === 'error') errors.push(`console: ${m.text()}`); });
    page.on('pageerror', (e) => errors.push(`pageerror: ${e.message}`));
    const settle = async () => { // the leaving screen fades out for 200 ms before it is removed
      await page.waitForFunction(() => document.querySelectorAll('#screen-root > *').length === 1, null, { timeout: 5000 });
      await page.waitForTimeout(250);
    };
    const shot = async (name) => { if (SHOTS) { await settle(); await page.screenshot({ path: path.join(SHOTS, `${name}.png`) }); } };
    const hash = () => page.evaluate(() => location.hash);
    const h1 = () => page.locator('#screen-root > :last-child h1').first().innerText();
    const back = async () => { await page.locator('#screen-root > :last-child [aria-label="Volver"]').first().click(); };
    const stats = () => page.evaluate(() => JSON.parse(localStorage.getItem('skatemartin.v1.stats') || '{"data":{}}').data);

    await page.goto(base);
    await page.getByTestId('start').click();
    await page.waitForFunction(() => location.hash === '#/tutorial', null, { timeout: 8000 });
    check('splash → tutorial on first run', true);
    check('no sensors in headless Chromium → SIMULATION mode', await page.evaluate(() => window.__skate.input.mode === 'sim'));
    await shot('01-tutorial');
    await page.getByTestId('tut-next').click();
    await page.getByRole('button', { name: 'Saltar' }).click();
    await page.waitForFunction(() => location.hash === '#/inicio');
    await page.getByTestId('play').waitFor();
    check('tutorial "Saltar" → home', true);
    check('home shows the SIMULACIÓN status', await page.locator('.input-status .tag-sim').isVisible());
    await shot('02-inicio');

    // Every home button opens its screen, and "Volver" returns home.
    const homeButtons = [
      ['Desafíos', '#/desafios'], ['Entrenar', '#/entrenamiento'], ['S.K.A.T.E.', '#/skate'], ['Trucos', '#/trucos'],
      ['Logros', '#/logros'], ['Estadísticas', '#/estadisticas'], ['Personalizar', '#/personalizar'],
      ['Calibrar', '#/calibrar'], ['Ajustes', '#/ajustes'],
    ];
    for (const [label, target] of homeButtons) {
      // .last(): "Ajustes" is also a header icon button (checked below); the grid button comes later in the DOM.
      await page.locator('#screen-root > :last-child').getByRole('button', { name: label, exact: true }).last().click();
      await page.waitForFunction((t) => location.hash.startsWith(t), target, { timeout: 5000 });
      const title = await h1();
      await shot(`03-${target.slice(2)}`);
      await back();
      await page.waitForFunction(() => location.hash === '#/inicio', null, { timeout: 5000 });
      check(`home "${label}" → ${target} ("${title.replace(/\s+/g, ' ').trim()}") → back`, title.length > 0);
    }

    await page.locator('#screen-root > :last-child header [aria-label="Ajustes"]').click();
    await page.waitForFunction(() => location.hash === '#/ajustes', null, { timeout: 5000 });
    await back();
    await page.waitForFunction(() => location.hash === '#/inicio', null, { timeout: 5000 });
    check('home header gear icon → #/ajustes → back', true);

    // Opened from "Elige modo", "Volver" returns to "Elige modo" (and from there to home).
    await page.getByTestId('play').click();
    await page.waitForFunction(() => location.hash === '#/modos');
    await shot('03-modos');
    for (const target of ['#/skate', '#/entrenamiento', '#/desafios']) {
      await page.locator(`[data-mode="${target}"]`).click();
      await page.waitForFunction((t) => location.hash.startsWith(t), target, { timeout: 5000 });
      await back();
      await page.waitForFunction(() => location.hash === '#/modos', null, { timeout: 5000 });
      check(`modes card ${target} → back returns to "Elige modo"`, true);
    }

    // Free mode with simulated tricks.
    await page.locator('[data-mode="#/jugar?modo=libre"]').click();
    await page.getByTestId('score').waitFor();
    const score = async () => Number((await page.getByTestId('score').innerText()).replace(/\D/g, '')) || 0;
    check('free session starts with score 0', (await score()) === 0);

    // Log every text shown by the "last trick" line: a message can be replaced before a poll sees it.
    await page.evaluate(() => {
      window.__trickLog = [];
      const el = document.querySelector('[data-testid="last-trick"]');
      new MutationObserver(() => window.__trickLog.push(`${Math.round(performance.now())} ${el.textContent}`))
        .observe(el, { childList: true, characterData: true, subtree: true });
    });
    const waitTrick = async (name) => {
      try {
        await page.waitForFunction((n) => window.__trickLog.some((t) => t.includes(n)), name, { timeout: 8000 });
      } catch (e) {
        const dbg = await page.evaluate(() => ({ log: window.__trickLog.slice(-8), queue: window.__skate.input.sim.queue.length, lag: Math.round(performance.now() - window.__skate.input.sim.simT) }));
        throw new Error(`${name} not shown: ${JSON.stringify(dbg)}`);
      }
    };

    await page.locator('[data-sim="KICKFLIP"]').click();
    await waitTrick('Kickflip');
    await page.waitForFunction(() => /Kickflip ·/.test(document.querySelector('[data-testid="last-trick"]').textContent), null, { timeout: 8000 }); // landed
    const afterKickflip = await score();
    const lastTxt = await page.getByTestId('last-trick').innerText();
    check('simulated Kickflip is recognized by the engine and scored', afterKickflip > 0, `score ${afterKickflip}, "${lastTxt}"`);
    check('the recognized trick is labelled SIMULADO', /SIMULADO/.test(lastTxt));
    await shot('04-partida-kickflip');

    await page.keyboard.press('h'); // keyboard shortcut for Heelflip
    await waitTrick('Heelflip');
    check('keyboard shortcut (H) triggers a simulated Heelflip', true);

    const beforeShake = await score();
    const lastBeforeShake = await page.getByTestId('last-trick').innerText();
    await page.locator('[data-sim="SHAKE"]').click();
    await page.waitForTimeout(3500); // shake (0.9 s) + combo window, any score change would be visible
    const lastAfterShake = await page.getByTestId('last-trick').innerText();
    check('shaking the phone produces no trick', lastAfterShake === lastBeforeShake || !/flip|shuv|ollie/i.test(lastAfterShake.replace(lastBeforeShake, '')),
      `before "${lastBeforeShake}" after "${lastAfterShake}"`);
    check('shaking does not lower the score', (await score()) >= beforeShake);

    await page.locator('[data-sim="FREE_FALL"]').click();
    const banner = page.getByText('¡No sueltes el móvil! Truco anulado').first();
    await banner.waitFor({ timeout: 8000 });
    check('free-fall reading voids the trick with the safety banner', true);
    await shot('05-aviso-seguridad');

    await page.locator('#screen-root > :last-child [aria-label="Pausa"]').first().click();
    await page.getByTestId('end').click();
    await page.waitForFunction(() => location.hash.startsWith('#/resultados'), null, { timeout: 8000 });
    const resultsText = await page.locator('#screen-root > :last-child').innerText();
    check('pause → "Terminar y ver resultados" → results screen', /Resultados/i.test(resultsText));
    check('results are marked SIMULADO with the simulated-session notice', /SIMULADO/.test(resultsText) && /Sesión simulada/.test(resultsText));
    await shot('06-resultados');

    const st = await stats();
    check('simulated session counts as a session but not as landed tricks/records',
      st.sessions === 1 && st.simulatedSessions === 1 && st.tricksLanded === 0 && st.bestScore === 0,
      `sessions ${st.sessions}, simulated ${st.simulatedSessions}, tricksLanded ${st.tricksLanded}, bestScore ${st.bestScore}`);

    // "Otra vez" replays the same mode.
    await page.getByTestId('again').click();
    await page.waitForFunction(() => location.hash.startsWith('#/jugar'), null, { timeout: 5000 });
    check('results "Otra vez" restarts the mode', true);
    await page.locator('#screen-root > :last-child [aria-label="Pausa"]').first().click();
    await page.getByRole('button', { name: 'Salir sin guardar' }).click();
    await page.getByRole('dialog').getByRole('button', { name: 'Salir' }).click();
    await page.waitForFunction(() => !location.hash.startsWith('#/jugar'), null, { timeout: 5000 });
    check('"Salir sin guardar" + confirm leaves the session', (await stats()).sessions === 1);

    // S.K.A.T.E. duel setup and one turn.
    await page.goto(base + '#/skate');
    await page.getByTestId('skate-start').click();
    await page.getByTestId('skate-ready').click();
    check('S.K.A.T.E. duel starts', true);
    await shot('07-skate');

    // Settings persist across a reload.
    await page.goto(base + '#/ajustes');
    await page.waitForFunction(() => location.hash === '#/ajustes');
    const persisted = await page.evaluate(() => {
      window.__skate.saveSettings({ stance: 'goofy' });
      return JSON.parse(localStorage.getItem('skatemartin.v1.settings')).data.stance;
    });
    check('settings are persisted in localStorage', persisted === 'goofy');

    // Calibration (simulated) + sensor-trace recording: the CSV is downloaded and replays exactly.
    const { parseTrace, replayTrace } = await import(pathToFileURL(path.join(WEB_ROOT, 'js', 'engine', 'trace.js')).href);
    await page.goto(base + '#/calibrar');
    await page.getByTestId('calib-start').click();
    await page.getByTestId('rec-toggle').waitFor({ timeout: 8000 });
    check('calibration (simulated) reaches the test step with the trace recorder', true);
    await page.getByTestId('rec-label').selectOption('OLLIE');
    await page.getByTestId('rec-toggle').click();
    await page.getByTestId('rec-badge').waitFor({ state: 'visible', timeout: 3000 });
    // The counter updates every 200 ms, so it is not announced to screen readers while recording.
    check('recording shows the GRABANDO badge, locks the label and silences the live counter',
      (await page.getByTestId('rec-label').isDisabled()) && (await page.getByTestId('rec-status').getAttribute('aria-live')) === 'off');
    await page.locator('[data-sim="OLLIE"]').click();
    await page.waitForFunction(() => /Detectado: Ollie/.test(document.querySelector('[data-testid="calib-detected"]').textContent), null, { timeout: 8000 });
    await page.waitForTimeout(1200); // landing + a still tail in the recording
    await page.waitForFunction(() => /1 truco/.test(document.querySelector('[data-testid="rec-status"]').textContent), null, { timeout: 3000 });
    await shot('09-calibracion-grabando');
    const [download] = await Promise.all([page.waitForEvent('download', { timeout: 5000 }), page.getByTestId('rec-toggle').click()]);
    const csv = await readFile(await download.path(), 'utf8');
    const trace = parseTrace(csv);
    const replay = replayTrace(trace);
    check('"Parar y descargar" downloads skate-traza-…-ollie.csv (web, SIMULADA, label OLLIE)',
      /^skate-traza-\d{8}-\d{6}-ollie\.csv$/.test(download.suggestedFilename()) && trace.header.source === 'web' && trace.header.simulated && trace.header.label === 'OLLIE',
      download.suggestedFilename());
    check('the trace stores only a coarse browser description', trace.header.device === 'Linux/ChromeOS · Chrome (web)', trace.header.device);
    check('the downloaded trace replays exactly in the engine (Ollie, same decisions)',
      replay.matchesRecording === true && replay.recognized.length === 1 && replay.recognized[0] === 'OLLIE' && trace.frames.length > 100,
      `${trace.frames.length} frames, recognized ${replay.recognized.join(',')}, match ${replay.matchesRecording}`);
    const summary = await page.getByTestId('rec-summary').innerText();
    check('after stopping, the summary and "Descargar CSV" are shown (status announced again)',
      /muestras · .* s · \d+ Hz · 1 truco · SIMULADA/.test(summary) && !(await page.getByTestId('rec-badge').isVisible())
        && (await page.getByTestId('rec-status').getAttribute('aria-live')) === 'polite', summary);
    await shot('10-calibracion-traza');
    const [again] = await Promise.all([page.waitForEvent('download', { timeout: 5000 }), page.getByTestId('rec-download').click()]);
    check('"Descargar CSV" downloads the same trace again', (await readFile(await again.path(), 'utf8')) === csv);
    // Leaving the screen while recording saves the recording too (as the Android app does).
    await page.getByTestId('rec-toggle').click();
    await page.waitForTimeout(400);
    const [onLeave] = await Promise.all([page.waitForEvent('download', { timeout: 5000 }), page.getByTestId('calib-continue').click()]);
    const leaveTrace = parseTrace(await readFile(await onLeave.path(), 'utf8'));
    check('leaving the test step while recording downloads that recording', /-ollie\.csv$/.test(onLeave.suggestedFilename()) && leaveTrace.frames.length > 10 && replayTrace(leaveTrace).matchesRecording === true,
      `${onLeave.suggestedFilename()}, ${leaveTrace.frames.length} frames`);
    await ctx.close();

    // ---------- Phone in portrait (touch) ----------
    const phone = await browser.newContext({ viewport: { width: 390, height: 844 }, isMobile: true, hasTouch: true, deviceScaleFactor: 1 });
    const pp = await phone.newPage();
    pp.on('console', (m) => { if (m.type() === 'error') errors.push(`console(phone): ${m.text()}`); });
    pp.on('pageerror', (e) => errors.push(`pageerror(phone): ${e.message}`));
    await pp.goto(base + '#/jugar?modo=libre');
    await pp.getByTestId('start').click();
    await pp.waitForFunction(() => location.hash.startsWith('#/jugar'), null, { timeout: 8000 });
    await pp.waitForTimeout(300);
    check('phone portrait: the game asks to rotate the phone', await pp.locator('#rotate-hint').isVisible());
    if (SHOTS) await pp.screenshot({ path: path.join(SHOTS, '08-movil-vertical.png') });
    await phone.close();
    // ---------- Embedded in an iframe (motion is blocked by the frame) ----------
    const emb = await browser.newContext({ viewport: { width: 1280, height: 720 } });
    const ep = await emb.newPage();
    ep.on('pageerror', (e) => errors.push(`pageerror(iframe): ${e.message}`));
    await ep.setContent(`<iframe src="${base}" style="width:1200px;height:680px;border:0"></iframe>`);
    await ep.frameLocator('iframe').getByTestId('start').click();
    const frame = ep.frames().find((f) => f.url().startsWith(base));
    await frame.waitForFunction(() => window.__skate && window.__skate.started, null, { timeout: 8000 });
    const reason = await frame.evaluate(() => window.__skate.input.reason);
    check('inside an iframe the SIMULATION reason says the embedded view blocks the sensors', /vista integrada/.test(reason), reason);
    await emb.close();
  } finally {
    await browser.close();
    server.close();
  }

  check('no console errors or page errors', errors.length === 0, errors.slice(0, 5).join(' | '));
  const failed = results.filter((r) => !r.ok);
  console.log(`\n${results.length - failed.length}/${results.length} checks passed`);
  process.exit(failed.length ? 1 : 0);
}

main().catch((e) => { console.error(e); process.exit(1); });
