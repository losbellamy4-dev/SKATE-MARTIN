// Sensor traces (docs/TRACES.md), web side: the CSV round trip is exact, a replay on a fresh engine
// takes exactly the decisions the live engine took while recording, and the format is the one the
// Kotlin engine reads and writes. Frames here are SIMULATED; real traces come from phones.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { SkateEngine } from '../js/engine/pipeline.js';
import { MotionSimulator } from '../js/engine/simulator.js';
import { createRng } from '../js/engine/rng.js';
import { vAdd, qRotate, qConj, qFromRotVec, DEG } from '../js/engine/math.js';
import { G } from '../js/engine/config.js';
import { NEUTRAL_CALIBRATION } from '../js/engine/calibration.js';
import {
  TRACE_MAGIC, TRACE_COLUMNS, TraceRecorder, TraceFormatError, LIMIT_REASON, SOURCE_CHANGED_REASON,
  parseTrace, writeTrace, replayTrace, eventKey, quantizeMs, traceDurationMs, traceRateHz,
} from '../js/engine/trace.js';

const SETTINGS = { stance: 'goofy', screenRotation: -90, difficulty: 1.05 };
const BIAS = [0.021, -0.013, 0.008];
const docs = (name) => readFileSync(new URL(`../../docs/traces/${name}`, import.meta.url), 'utf8');

/** Real calibration over 1.6 s of still frames, tilted 8° and carrying a gyro bias. */
function calibrate(engine, startMs) {
  const rng = createRng(5);
  const gravity = qRotate(qConj(qFromRotVec([8 * DEG, 0, 0])), [0, 0, G]);
  const s = engine.newCalibrationSession();
  for (let i = 0; !s.isComplete; i++) {
    s.add({ t: startMs + i * 5, gyro: vAdd(BIAS, [rng.next() * 0.004, rng.next() * 0.004, rng.next() * 0.004]), accel: gravity });
  }
  const r = s.result();
  assert.ok(r.ok, r.issues.join(','));
  engine.applyCalibration(r);
  return r;
}

/** Chained simulated gestures at 200 Hz with the same gyro bias a real phone adds (fractional ms times). */
function gestures(engine, tricks, startMs, { withRotation = false, seed = 1 } = {}) {
  const sim = new MotionSimulator(seed);
  const out = [];
  let t = startMs;
  for (const id of tricks) {
    const g = sim.generate(id, engine.mapper, { startMs: t, sampleRateHz: 200, leadInMs: 250, tailMs: 700 });
    for (const f of g) {
      const fr = { t: f.t, gyro: vAdd(f.gyro, BIAS), accel: f.accel };
      if (withRotation) fr.rotation = qFromRotVec([0, 0, (f.t % 7) * DEG]);
      out.push(fr);
    }
    t = g[g.length - 1].t + 5.123;
  }
  return out;
}

/** Records frames live; returns the recorder and the orientation estimate after every frame. */
function recordLive(engine, frames, { label = null } = {}) {
  const rec = new TraceRecorder(engine, { label, source: 'node-test', device: 'Node\ntest, device', created: '2026-12-04T00:00:00Z' });
  const orientations = [];
  for (const f of frames) { rec.process(f, false); orientations.push([...engine.orientation]); }
  return { rec, orientations };
}

test('CSV round trip is exact and the replay takes exactly the live decisions (real-sensor path)', () => {
  for (const withRotation of [false, true]) {
    const engine = new SkateEngine(SETTINGS);
    calibrate(engine, 1000);
    const tricks = ['KICKFLIP', 'HEELFLIP', 'SHUVIT', 'VARIAL_KICKFLIP', 'OLLIE', 'IMPOSSIBLE'];
    const { rec, orientations } = recordLive(engine, gestures(engine, tricks, 3000.25, { withRotation, seed: 11 }), { label: 'KICKFLIP' });
    assert.deepEqual(rec.events.filter((e) => e.kind === 'recognized').map((e) => e.trick), tricks, `rotation=${withRotation}`);
    assert.equal(rec.tricks, tricks.length);

    const parsed = parseTrace(rec.toText());
    assert.deepEqual(parsed.frames, rec.frames);
    assert.deepEqual(parsed.header, { ...rec.header, device: 'Node test, device' });
    assert.equal(parsed.header.screenRotation, 270);
    assert.deepEqual(parsed.events.map(eventKey), rec.events.map(eventKey));
    assert.equal(parsed.eventsRecorded, true);

    const replayed = [];
    const report = replayTrace(parsed, { onFrame: (e) => replayed.push([...e.orientation]) });
    assert.deepEqual(replayed, orientations, 'same filter state, frame by frame');
    assert.deepEqual(report.events, rec.events, 'bit-exact, not just the same tricks');
    assert.equal(report.matchesRecording, true);
    assert.deepEqual(report.recognized, tricks);
    assert.equal(report.labelHits, 1);
    assert.equal(report.attempts, tricks.length);
    assert.equal(report.bails, 0);
    assert.equal(report.landed, tricks.length);
  }
});

test('a recording that starts in the middle of a session replays exactly', () => {
  const engine = new SkateEngine(SETTINGS);
  const cal = calibrate(engine, 1000);
  const before = gestures(engine, ['HEELFLIP', 'SHUVIT'], 3000, { seed: 3 });
  for (const f of before) engine.process(f, false); // the filter moves away from the calibration pose
  const after = gestures(engine, ['KICKFLIP', 'VARIAL_KICKFLIP'], before[before.length - 1].t + 5, { seed: 4 });
  const { rec, orientations } = recordLive(engine, after);
  assert.ok(rec.header.filterStart);
  assert.notDeepEqual(rec.header.filterStart, cal.referenceOrientation);
  const replayed = [];
  const report = replayTrace(parseTrace(rec.toText()), { onFrame: (e) => replayed.push([...e.orientation]) });
  assert.equal(report.matchesRecording, true);
  assert.deepEqual(report.events, rec.events);
  assert.deepEqual(replayed, orientations);
  assert.deepEqual(report.recognized, ['KICKFLIP', 'VARIAL_KICKFLIP']);
});

test('a replay with other thresholds shows that the decisions change', () => {
  const engine = new SkateEngine(SETTINGS);
  calibrate(engine, 1000);
  const { rec } = recordLive(engine, gestures(engine, ['KICKFLIP', 'SHUVIT'], 3000, { seed: 8 }));
  const strict = replayTrace(rec.trace, { difficulty: 3 }); // angle thresholds ×3: nothing is a trick
  assert.equal(strict.matchesRecording, false);
  assert.deepEqual(strict.recognized, []);
  const custom = replayTrace(rec.trace, { detector: { flipMinDeg: 400, shoveMinDeg: 400 } });
  assert.equal(custom.matchesRecording, false);
  assert.ok(!custom.recognized.includes('KICKFLIP'));
});

test('a simulated recording replays as simulated; a swapped trick at the same instant is a different decision', () => {
  const engine = new SkateEngine(SETTINGS);
  calibrate(engine, 1000); // carries a gyro bias, which simulated frames must NOT have subtracted
  const rec = new TraceRecorder(engine, { simulated: true });
  const orientations = [];
  for (const f of gestures(engine, ['KICKFLIP', 'SHUVIT'], 3000, { seed: 12 })) { rec.process(f, true); orientations.push([...engine.orientation]); }
  const parsed = parseTrace(rec.toText());
  assert.equal(parsed.header.simulated, true);
  const replayed = [];
  const r = replayTrace(parsed, { onFrame: (e) => replayed.push([...e.orientation]) });
  assert.deepEqual(replayed, orientations);
  assert.deepEqual(r.events, rec.events);
  assert.deepEqual(r.recognized, ['KICKFLIP', 'SHUVIT']);
  // Same frames with the flip axis inverted: a heelflip at the same instant → not the recorded decisions.
  const swapped = replayTrace({ ...parsed, header: { ...parsed.header, invertFlip: true } });
  assert.deepEqual(swapped.recognized, ['HEELFLIP', 'SHUVIT']);
  assert.deepEqual(swapped.events.map((e) => `${e.t},${e.kind}`), r.events.map((e) => `${e.t},${e.kind}`));
  assert.equal(swapped.matchesRecording, false);
  // Keys use exactly the Kotlin TraceEvent.key format.
  assert.equal(eventKey({ t: 1682, kind: 'recognized', trick: 'KICKFLIP', reason: null, landed: null, value: 1 }), '1682,recognized,KICKFLIP,');
  assert.equal(eventKey({ t: 1944, kind: 'landed', trick: 'KICKFLIP', reason: null, landed: false, value: 0.2 }), '1944,landed,KICKFLIP,false');
  assert.equal(eventKey({ t: 7, kind: 'rejected', trick: null, reason: 'SHAKE', landed: null, value: null }), '7,rejected,SHAKE,');
});

test('uncalibrated simulated recording: cal=none, simulated flag, -0 kept', () => {
  const engine = new SkateEngine({});
  const frames = gestures(engine, ['OLLIE'], 50, { seed: 2 });
  frames[3] = { ...frames[3], gyro: [-0, 0, -0] }; // still lead-in: does not change the gesture
  const rec = new TraceRecorder(engine, { simulated: true });
  for (const f of frames) rec.process(f, true);
  const text = rec.toText();
  assert.ok(text.split('\n').includes('# cal=none'));
  assert.ok(text.split('\n').includes('# filterStart=none'));
  assert.ok(text.includes(',-0,0,-0,'));
  const parsed = parseTrace(text);
  assert.equal(parsed.header.calibration, null);
  assert.equal(parsed.header.filterStart, null);
  assert.equal(parsed.header.simulated, true);
  assert.ok(Object.is(parsed.frames[3].gyro[0], -0));
  const r = replayTrace(parsed);
  assert.equal(r.matchesRecording, true);
  assert.deepEqual(r.recognized, ['OLLIE']);
  assert.deepEqual(r.events, rec.events);
});

test('browser times are stored as whole nanoseconds; long Android times stay exact', () => {
  const rng = createRng(9);
  for (let i = 0; i < 2000; i++) {
    const t = rng.next() * 1e7 + rng.next();
    const q = quantizeMs(t);
    assert.equal(quantizeMs(q), q);
    assert.ok(Math.abs(q - t) <= 5e-7 + 1e-9);
  }
  const head = `${TRACE_MAGIC}\n${TRACE_COLUMNS}\n`;
  const long = parseTrace(`${head}9123456789012345678,0,0,0,0,0,9.8\n9123456789012345679,0,0,0,0,0,9.8\n`);
  assert.equal(Math.floor(long.frames[0].t), 9123456789012);
  assert.throws(() => parseTrace(`${head}9123456789012345679,0,0,0,0,0,9.8\n9123456789012345678,0,0,0,0,0,9.8\n`), /línea 4: el tiempo retrocede/);
});

test('malformed traces are rejected with the line number', () => {
  const head = `${TRACE_MAGIC}\n${TRACE_COLUMNS}\n`;
  const bad = [
    ['t_ns,gx\n1,2,3', 'skatemartin-trace'], // no magic line
    ['# skatemartin-trace v9\n', 'versión'],
    [`${head}1,2,3,4,5,6`, 'línea 3'], // 6 columns
    [`${head}1,0,0,0,0,0,x`, 'az no numérico'],
    [`${head}1,0,0,0,0,0,`, 'az no numérico'], // empty is not 0
    [`${head}1.5,0,0,0,0,0,9.8`, 't_ns'],
    [`${head}1,0,0,0,0,0,9.8,1,0,,0`, 'cuaternión incompleto'],
    [`${head}20,0,0,0,0,0,9.8\n10,0,0,0,0,0,9.8`, 'línea 4: el tiempo retrocede'],
    [`${head}# event,abc,pop`, 'tiempo de evento'],
    ['', 'vacía'],
  ];
  for (const [text, expected] of bad) {
    assert.throws(() => parseTrace(text), (e) => e instanceof TraceFormatError && e.message.includes(expected), `${JSON.stringify(text)} → ${expected}`);
  }
});

test('hand-written and Kotlin-written traces parse (BOM, -90°, 7/11 columns, w,x,y,z order)', () => {
  const text = '﻿' + [
    '# skatemartin-trace v1', '# source=android', '# label=HEELFLIP', '# simulated=false', '# stance=GOOFY',
    '# screenRotation=-90', '# someFutureKey=whatever', '# cal.gyroBias=1.0E-3,-2.5E-4,0.0', '# cal.reference=0.5,0.1,0.2,0.3',
    '# filterStart=none', TRACE_COLUMNS, '',
    '1000000,0.001,-2e-7,9.313339E-4,0.1,0.2,9.8',
    '6000000,0.002,0,0,0.1,0.2,9.8,,,,',
    '11000000,0.003,0,0,0.1,0.2,9.8,0.5,0.1,0.2,0.3',
  ].join('\r\n');
  const t = parseTrace(text);
  assert.equal(t.header.source, 'android');
  assert.equal(t.header.label, 'HEELFLIP');
  assert.equal(t.header.stance, 'goofy');
  assert.equal(t.header.screenRotation, 270);
  assert.deepEqual(t.header.calibration.gyroBias, [0.001, -0.00025, 0]);
  assert.deepEqual(t.header.calibration.referenceOrientation, [0.1, 0.2, 0.3, 0.5]); // file w,x,y,z → JS [x,y,z,w]
  assert.deepEqual(t.header.calibration.gravityDevice, NEUTRAL_CALIBRATION.gravityDevice);
  assert.equal(t.header.calibration.ok, true);
  assert.equal(t.header.filterStart, null);
  assert.equal(t.frames.length, 3);
  assert.equal(t.frames[0].gyro[1], -2e-7);
  assert.equal(t.frames[0].gyro[2], 9.313339e-4);
  assert.equal(t.frames[1].rotation, undefined);
  assert.deepEqual(t.frames[2].rotation, [0.1, 0.2, 0.3, 0.5]);
  assert.equal(t.eventsRecorded, false);
  assert.equal(replayTrace(t).matchesRecording, null);
  assert.equal(traceDurationMs(t), 10);
  assert.equal(traceRateHz(t), 200);
  // Writing it again keeps the quaternion order.
  assert.ok(writeTrace(t).includes('# cal.reference=0.5,0.1,0.2,0.3'));
  assert.ok(writeTrace(t).includes('11000000,0.003,0,0,0.1,0.2,9.8,0.5,0.1,0.2,0.3'));
});

test('recorder: a frame from the other source or the 2-minute limit stops the recording', () => {
  const engine = new SkateEngine({});
  const frames = gestures(engine, ['KICKFLIP'], 100, { seed: 6 });
  const rec = new TraceRecorder(engine, { simulated: true });
  for (let i = 0; i < 50; i++) rec.process(frames[i], true);
  rec.process(frames[50], false); // a real-sensor frame in a simulated recording
  for (let i = 51; i < 80; i++) rec.process(frames[i], true);
  assert.equal(rec.stopReason, SOURCE_CHANGED_REASON);
  assert.equal(rec.frames.length, 50);

  const short = new TraceRecorder(new SkateEngine({}), { maxMs: 500, label: 'KICKFLIP' });
  for (const f of frames) short.process(f, false);
  assert.equal(short.stopReason, LIMIT_REASON);
  assert.ok(short.elapsedMs >= 500 && short.elapsedMs < 520, String(short.elapsedMs));
  assert.match(short.summary(), /^\d+ muestras · 0,5 s · \d+ Hz · 0 trucos · detenida: límite/);
  assert.equal(short.fileName(new Date(2026, 11, 4, 9, 30, 5)), 'skate-traza-20261204-093005-kickflip.csv');
  assert.equal(rec.fileName(new Date(2026, 0, 2, 3, 4, 5)), 'skate-traza-20260102-030405-libre.csv');
});

test('the Kotlin sample trace (docs/traces/ejemplo-simulado.csv) replays on the web engine', () => {
  const t = parseTrace(docs('ejemplo-simulado.csv'));
  assert.equal(t.header.source, 'jvm-sim');
  assert.equal(t.header.simulated, true);
  const r = replayTrace(t);
  // Kotlin uses 32-bit floats and JS 64-bit doubles: the same tricks, not necessarily bit-exact.
  assert.deepEqual(r.recognized, ['KICKFLIP', 'HEELFLIP', 'SHUVIT', 'VARIAL_KICKFLIP']);
  assert.equal(r.landed, 4);
});

test('the web sample trace (docs/traces/ejemplo-simulado-web.csv) stays valid and replays exactly', () => {
  const t = parseTrace(docs('ejemplo-simulado-web.csv'));
  assert.equal(t.header.source, 'web-sim');
  assert.equal(t.header.simulated, true, 'the sample must be marked as simulated');
  const r = replayTrace(t);
  assert.equal(r.matchesRecording, true);
  assert.deepEqual(r.recognized, ['OLLIE', 'KICKFLIP', 'FS_SHUVIT', 'HARDFLIP']);
});
