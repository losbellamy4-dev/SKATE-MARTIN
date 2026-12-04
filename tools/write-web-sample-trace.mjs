// Writes docs/traces/ejemplo-simulado-web.csv: a deterministic SIMULATED sensor trace recorded by the
// WEB engine with the same recorder the browser uses (never real sensor data; marked simulated=true).
// The Kotlin TraceTest reads and replays it, and docs/traces/ejemplo-simulado.csv (written by the
// Kotlin engine) is replayed by web/tests/trace.test.mjs, so both writers and readers stay compatible.
//
//   node tools/write-web-sample-trace.mjs            # from the repository root
//
// No external dependencies: Node 18+ only.

import { writeFileSync } from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { SkateEngine } from '../web/js/engine/pipeline.js';
import { MotionSimulator, concatFrames } from '../web/js/engine/simulator.js';
import { TraceRecorder } from '../web/js/engine/trace.js';
import { createMapper } from '../web/js/engine/mapper.js';

export const WEB_SAMPLE_TRICKS = Object.freeze(['OLLIE', 'KICKFLIP', 'FS_SHUVIT', 'HARDFLIP']);

export function simulatedWebSample() {
  const engine = new SkateEngine({});
  const s = engine.settings;
  const mapper = createMapper({ rotation: s.screenRotation, stance: s.stance, invertFlip: s.invertFlip, invertShove: s.invertShove });
  // Same calibration the web app uses in simulation mode (1.6 s of simulated stillness).
  const cal = engine.newCalibrationSession();
  for (const f of new MotionSimulator(5).idle(mapper, 1600, 0, 100)) cal.add(f);
  engine.applyCalibration(cal.result());
  const rec = new TraceRecorder(engine, { simulated: true, source: 'web-sim', created: '2026-12-04T00:00:00.000Z' });
  const sim = new MotionSimulator(2027);
  const parts = WEB_SAMPLE_TRICKS.map((id) => sim.generate(id, mapper, { sampleRateHz: 100, leadInMs: 300, tailMs: 600 }));
  // Fractional-millisecond times starting where performance.now() might be: the recorder rounds
  // them to whole nanoseconds, exactly as in the browser.
  for (const f of concatFrames(...parts)) rec.process({ ...f, t: f.t + 1234.5678 }, true);
  return rec;
}

if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  const out = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..', 'docs', 'traces', 'ejemplo-simulado-web.csv');
  const rec = simulatedWebSample();
  writeFileSync(out, rec.toText());
  console.log(`Traza de ejemplo SIMULADA (web) escrita en ${path.relative(process.cwd(), out)}: ${rec.summary()}`);
}
