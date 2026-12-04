// Sensor traces: raw recordings of the frames the engine processed, plus its decisions.
// Mirrors engine/.../trace/SensorTrace.kt and writes the SAME CSV format (docs/TRACES.md), so a trace
// recorded in the browser replays on the JVM tool (./gradlew :engine:replayTraces) and a trace
// recorded on Android replays here. Within one engine the replay is exact: a fresh engine takes
// exactly the decisions the live engine took (beginTrace / restoreTraceStart in pipeline.js).
//
// JS frames: { t: ms, gyro: [x,y,z], accel: [x,y,z], rotation?: [x,y,z,w] }.
// File rows: t_ns (integer nanoseconds), gx,gy,gz, ax,ay,az, qw,qx,qy,qz (quaternion empty if none).

import { TRICK_BY_ID } from './tricks.js';
import { REJECT_REASONS, isBailReason } from './config.js';
import { CALIBRATION_ISSUES, NEUTRAL_CALIBRATION, makeCalibrationResult } from './calibration.js';
import { normAngle } from './axes.js';
import { SkateEngine } from './pipeline.js';

export const TRACE_MAGIC = '# skatemartin-trace v1';
export const TRACE_COLUMNS = 't_ns,gx,gy,gz,ax,ay,az,qw,qx,qy,qz';
const MAGIC_PREFIX = '# skatemartin-trace';

/** Same limits as the Android app: 2 minutes or 60 000 frames per recording. */
export const MAX_RECORDING_MS = 120000;
export const MAX_RECORDING_FRAMES = 60000;
export const LIMIT_REASON = 'límite de 2 minutos por grabación';
export const SOURCE_CHANGED_REASON = 'cambió la fuente de datos (sensores / simulación)';

export const TRACE_EVENT = Object.freeze({ POP: 'pop', RECOGNIZED: 'recognized', REJECTED: 'rejected', LANDED: 'landed' });

export class TraceFormatError extends Error {
  constructor(message, line = 0) {
    super(line > 0 ? `línea ${line}: ${message}` : message);
    this.name = 'TraceFormatError';
    this.line = line;
  }
}

// ------------------------------------------------------------------ numbers
// String(x) is the shortest text that parses back to the very same double and never uses a decimal
// comma; -0 is written as "-0" so that a replay sees exactly the values the live engine saw.
const num = (v) => (Object.is(v, -0) ? '-0' : String(v));
const v3 = (v) => `${num(v[0])},${num(v[1])},${num(v[2])}`;
/** [x,y,z,w] → "w,x,y,z" (file order, as in the Kotlin Quat). */
const q4 = (q) => `${num(q[3])},${num(q[0])},${num(q[1])},${num(q[2])}`;
const clean = (s) => String(s ?? '').replace(/[\r\n]/g, ' ').trim();

const NUM_RE = /^[+-]?(\d+\.?\d*|\.\d+)([eE][+-]?\d+)?$/;
const SPECIAL_RE = /^[+-]?(NaN|Infinity)$/;
const INT_RE = /^[+-]?\d+$/;
/** Decimal number (same forms Kotlin's toFloatOrNull reads from our writers); undefined if not a number. */
function parseNum(s) {
  const x = String(s).trim();
  if (NUM_RE.test(x)) return Number(x);
  if (SPECIAL_RE.test(x)) return Number(x.replace(/^\+/, ''));
  return undefined;
}

/** Frame time (ms) as stored in the file: whole nanoseconds, as an integer string. */
const msToNsText = (t) => String(Math.round(t * 1e6));
/** File nanoseconds → ms; BigInt keeps long Android timestamps exact. */
function nsTextToMs(s) {
  const digits = s.replace(/^[+-]/, '');
  if (digits.length <= 15) return Number(s) / 1e6;
  const b = BigInt(s);
  return Number(b / 1000000n) + Number(b % 1000000n) / 1e6;
}
/** The time a replay reads back for t (ms): the recorder feeds the live engine this exact value. */
export const quantizeMs = (t) => nsTextToMs(msToNsText(t));

// ------------------------------------------------------------------ events
/** Compact record of one detector event, comparable between the live engine and a replay. */
export function traceEvent(e) {
  const t = Math.floor(e.t);
  const base = { t, kind: String(e.type), trick: null, reason: null, landed: null, value: null };
  switch (e.type) {
    case TRACE_EVENT.RECOGNIZED: return { ...base, trick: e.result.trick, value: e.result.confidence };
    case TRACE_EVENT.REJECTED: return { ...base, reason: e.reason };
    case TRACE_EVENT.LANDED: return { ...base, trick: e.result.trick, landed: !!e.result.landed, value: e.result.quality };
    default: return base;
  }
}

/** The decision itself (time, kind, trick/reason, landed), without the informative value. */
export const eventKey = (ev) => `${ev.t},${ev.kind},${ev.trick || ev.reason || ''},${ev.landed == null ? '' : ev.landed}`;

// ------------------------------------------------------------------ header
const rotationFromDegrees = (deg) => ({ 90: 90, 180: 180, 270: 270 })[((deg % 360) + 360) % 360] ?? 0;

/** Settings, calibration and context of a recording, taken from the engine that runs it. */
export function traceHeader(engine, { source = 'web', device = '', created = '', label = null, simulated = false, filterStart = null } = {}) {
  const s = engine.settings;
  return {
    source: String(source),
    device: String(device || ''),
    created: String(created || ''),
    label: label && TRICK_BY_ID[label] ? label : null,
    simulated: !!simulated,
    stance: s.stance === 'goofy' ? 'goofy' : 'regular',
    screenRotation: normAngle(s.screenRotation),
    invertFlip: !!s.invertFlip,
    invertShove: !!s.invertShove,
    sensitivity: Number(s.sensitivity),
    difficulty: Number(s.difficulty),
    calibration: engine.calibration || null,
    filterStart: filterStart ? [...filterStart] : null,
  };
}

export function traceHeaderLines(h) {
  const out = [TRACE_MAGIC, `# source=${clean(h.source)}`];
  if (clean(h.device)) out.push(`# device=${clean(h.device)}`);
  if (clean(h.created)) out.push(`# created=${clean(h.created)}`);
  out.push(
    `# label=${h.label || ''}`,
    `# simulated=${!!h.simulated}`,
    `# stance=${h.stance === 'goofy' ? 'GOOFY' : 'REGULAR'}`,
    `# screenRotation=${normAngle(h.screenRotation)}`,
    `# invertFlip=${!!h.invertFlip}`,
    `# invertShove=${!!h.invertShove}`,
    `# sensitivity=${num(h.sensitivity)}`,
    `# difficulty=${num(h.difficulty)}`,
  );
  const c = h.calibration;
  if (!c) out.push('# cal=none');
  else {
    out.push(
      `# cal.gyroBias=${v3(c.gyroBias)}`,
      `# cal.reference=${q4(c.referenceOrientation)}`,
      `# cal.gravity=${v3(c.gravityDevice)}`,
      `# cal.sampleRateHz=${num(c.sampleRateHz)}`,
      `# cal.gyroNoise=${num(c.gyroNoise)}`,
      `# cal.accelNoise=${num(c.accelNoise)}`,
      `# cal.tiltFromFlatDeg=${num(c.tiltFromFlatDeg)}`,
      `# cal.sampleCount=${Math.round(c.sampleCount || 0)}`,
      `# cal.issues=${(c.issues || []).join(',')}`,
    );
  }
  out.push(`# filterStart=${h.filterStart ? q4(h.filterStart) : 'none'}`, TRACE_COLUMNS);
  return out;
}

export const traceFrameLine = (f) => `${msToNsText(f.t)},${v3(f.gyro)},${v3(f.accel)},${f.rotation ? q4(f.rotation) : ',,,'}`;

export const traceEventLine = (e) =>
  `# event,${e.t},${e.kind},${e.trick || e.reason || ''},${e.landed == null ? '' : e.landed},${e.value == null ? '' : Number(e.value).toFixed(3)}`;

/** trace = { header, frames, events, eventsRecorded } → CSV text (one line per frame, '\n' endings). */
export function writeTrace(trace) {
  const lines = traceHeaderLines(trace.header);
  for (const f of trace.frames) lines.push(traceFrameLine(f));
  if (trace.eventsRecorded !== false) {
    for (const e of trace.events) lines.push(traceEventLine(e));
    lines.push(`# end,frames=${trace.frames.length},events=${trace.events.length}`);
  }
  return lines.join('\n') + '\n';
}

// ------------------------------------------------------------------ reader
function parseFrame(line, n) {
  const p = line.split(',');
  if (p.length !== 7 && p.length !== 11) throw new TraceFormatError(`se esperaban 7 u 11 columnas (${TRACE_COLUMNS}) y hay ${p.length}`, n);
  const ts = p[0].trim();
  if (!INT_RE.test(ts) || BigInt(ts) > 9223372036854775807n || BigInt(ts) < -9223372036854775808n) {
    throw new TraceFormatError(`t_ns no es un entero: «${p[0]}»`, n);
  }
  const names = ['gx', 'gy', 'gz', 'ax', 'ay', 'az'];
  const v = names.map((name, i) => {
    const x = parseNum(p[i + 1]);
    if (x === undefined) throw new TraceFormatError(`${name} no numérico: «${p[i + 1]}»`, n);
    return x;
  });
  const frame = { t: nsTextToMs(ts), gyro: v.slice(0, 3), accel: v.slice(3, 6) };
  if (p.length === 11) {
    const qs = p.slice(7, 11).map((s) => s.trim());
    if (qs.every((s) => s !== '')) {
      const q = ['qw', 'qx', 'qy', 'qz'].map((name, i) => {
        const x = parseNum(qs[i]);
        if (x === undefined) throw new TraceFormatError(`${name} no numérico: «${qs[i]}»`, n);
        return x;
      });
      frame.rotation = [q[1], q[2], q[3], q[0]];
    } else if (qs.some((s) => s !== '')) {
      throw new TraceFormatError('cuaternión incompleto (qw,qx,qy,qz: o los cuatro o ninguno)', n);
    }
  }
  // Order check on the integer itself: Number is exact up to 15 digits, BigInt beyond.
  return { frame, ns: ts.replace(/^[+-]/, '').length <= 15 ? Number(ts) : BigInt(ts), nsText: ts };
}

function parseEvent(body, n) {
  const p = body.split(',');
  if (p.length < 3) throw new TraceFormatError(`evento incompleto: «${body}»`, n);
  const ts = p[1].trim();
  if (!INT_RE.test(ts)) throw new TraceFormatError(`tiempo de evento no válido: «${p[1]}»`, n);
  const kind = p[2].trim();
  const subject = (p[3] || '').trim();
  const trick = (kind === TRACE_EVENT.RECOGNIZED || kind === TRACE_EVENT.LANDED) && TRICK_BY_ID[subject] ? subject : null;
  const reason = kind === TRACE_EVENT.REJECTED && REJECT_REASONS[subject] ? subject : null;
  const l = (p[4] || '').trim();
  const value = p[5] == null ? undefined : parseNum(p[5]);
  return { t: Number(ts), kind, trick, reason, landed: l === 'true' ? true : l === 'false' ? false : null, value: value === undefined ? null : value };
}

function vec(s, def) {
  if (s == null) return [...def];
  const p = s.split(',').map(parseNum).filter((x) => x !== undefined);
  return p.length === 3 ? p : [...def];
}

/** "w,x,y,z" → [x,y,z,w] (null unless exactly four numbers). */
function quat(s) {
  if (s == null) return null;
  const p = s.split(',').map(parseNum).filter((x) => x !== undefined);
  return p.length === 4 ? [p[1], p[2], p[3], p[0]] : null;
}

function parseHeader(kv) {
  const n = NEUTRAL_CALIBRATION;
  const numOr = (k, def) => { const v = kv.get(k); const x = v == null ? undefined : parseNum(v); return x === undefined ? def : x; };
  const intOr = (k, def) => { const v = kv.get(k); return v != null && INT_RE.test(v) ? Number(v) : def; };
  const boolOr = (k, def) => { const v = kv.get(k); return v === 'true' ? true : v === 'false' ? false : def; };
  const calibration = ![...kv.keys()].some((k) => k.startsWith('cal.')) ? null : makeCalibrationResult({
    gyroBias: vec(kv.get('cal.gyroBias'), n.gyroBias),
    referenceOrientation: quat(kv.get('cal.reference')) || [...n.referenceOrientation],
    gravityDevice: vec(kv.get('cal.gravity'), n.gravityDevice),
    sampleRateHz: numOr('cal.sampleRateHz', n.sampleRateHz),
    gyroNoise: numOr('cal.gyroNoise', n.gyroNoise),
    accelNoise: numOr('cal.accelNoise', n.accelNoise),
    tiltFromFlatDeg: numOr('cal.tiltFromFlatDeg', n.tiltFromFlatDeg),
    sampleCount: intOr('cal.sampleCount', n.sampleCount),
    issues: (kv.get('cal.issues') || '').split(',').map((s) => s.trim()).filter((s) => CALIBRATION_ISSUES[s]),
  });
  const label = kv.get('label');
  const rot = intOr('screenRotation', null);
  return {
    source: kv.get('source') || '',
    device: kv.get('device') || '',
    created: kv.get('created') || '',
    label: label && TRICK_BY_ID[label] ? label : null,
    simulated: boolOr('simulated', false),
    stance: kv.get('stance') === 'GOOFY' ? 'goofy' : 'regular',
    screenRotation: rot == null ? 90 : rotationFromDegrees(rot),
    invertFlip: boolOr('invertFlip', false),
    invertShove: boolOr('invertShove', false),
    sensitivity: numOr('sensitivity', 1),
    difficulty: numOr('difficulty', 1),
    calibration,
    filterStart: quat(kv.get('filterStart')),
  };
}

/** CSV text → { header, frames, events, eventsRecorded }. Throws TraceFormatError (with the line). */
export function parseTrace(text) {
  const lines = String(text).split(/\r\n|\r|\n/);
  const kv = new Map();
  const frames = [];
  const events = [];
  let sawMagic = false;
  let sawEnd = false;
  let last = null;
  for (let i = 0; i < lines.length; i++) {
    const n = i + 1;
    const line = (i === 0 ? lines[0].replace(/^﻿/, '') : lines[i]).trim();
    if (!line) continue;
    if (!sawMagic) {
      if (line === TRACE_MAGIC) { sawMagic = true; continue; }
      if (line.startsWith(MAGIC_PREFIX)) throw new TraceFormatError(`versión de traza no soportada: «${line}»`, n);
      throw new TraceFormatError(`no es una traza de Skate Martin (falta «${TRACE_MAGIC}» al principio)`, n);
    }
    if (line.startsWith('#')) {
      const body = line.slice(1).trim();
      if (body.startsWith('event,')) events.push(parseEvent(body, n));
      else if (body.startsWith('end')) sawEnd = true;
      else if (body.includes('=')) {
        const k = body.indexOf('=');
        kv.set(body.slice(0, k).trim(), body.slice(k + 1).trim());
      }
      continue;
    }
    if (line.startsWith('t_ns')) continue;
    const r = parseFrame(line, n);
    if (last && r.ns < last.ns) throw new TraceFormatError(`el tiempo retrocede (${r.nsText} < ${last.nsText})`, n);
    last = r;
    frames.push(r.frame);
  }
  if (!sawMagic) throw new TraceFormatError('traza vacía');
  return { header: parseHeader(kv), frames, events, eventsRecorded: sawEnd || events.length > 0 };
}

export const traceDurationMs = (trace) => (trace.frames.length < 2 ? 0 : trace.frames[trace.frames.length - 1].t - trace.frames[0].t);
export function traceRateHz(trace) {
  const d = traceDurationMs(trace);
  return d > 0 ? ((trace.frames.length - 1) * 1000) / d : 0;
}

// ------------------------------------------------------------------ replay
/** What a replay found: recognized tricks, landings, bails, discarded windows, label hit rate. */
export function replayReport(trace, events) {
  const recognized = events.filter((e) => e.kind === TRACE_EVENT.RECOGNIZED && e.trick).map((e) => e.trick);
  const discarded = {};
  for (const e of events) if (e.kind === TRACE_EVENT.REJECTED && e.reason && !isBailReason(e.reason)) discarded[e.reason] = (discarded[e.reason] || 0) + 1;
  const label = trace.header.label;
  const recordedKeys = trace.events.map(eventKey);
  const keys = events.map(eventKey);
  return {
    trace,
    events,
    recognized,
    landed: events.filter((e) => e.kind === TRACE_EVENT.LANDED && e.landed === true).length,
    bails: events.filter((e) => (e.kind === TRACE_EVENT.LANDED && e.landed === false) || (e.kind === TRACE_EVENT.REJECTED && e.reason && isBailReason(e.reason))).length,
    discarded,
    labelHits: label ? recognized.filter((t) => t === label).length : 0,
    attempts: recognized.length + events.filter((e) => e.kind === TRACE_EVENT.REJECTED && e.reason === 'LOW_CONFIDENCE').length,
    /** null = the writer did not record live events; true = the replay took exactly the live decisions. */
    matchesRecording: trace.eventsRecorded ? recordedKeys.length === keys.length && recordedKeys.every((k, i) => k === keys[i]) : null,
  };
}

/**
 * Replays a trace on a fresh engine with the recording's settings and calibration. `detector`
 * (partial DetectorConfig) / `difficulty` try other thresholds on the same data; `onFrame(engine)`
 * sees the engine after every frame.
 */
export function replayTrace(trace, { detector = null, difficulty = trace.header.difficulty, onFrame = null } = {}) {
  const h = trace.header;
  const settings = {
    stance: h.stance, screenRotation: h.screenRotation, invertFlip: h.invertFlip, invertShove: h.invertShove,
    sensitivity: h.sensitivity, difficulty,
  };
  if (detector) settings.detector = detector;
  const engine = new SkateEngine(settings);
  engine.restoreTraceStart(h.calibration, h.filterStart);
  const events = [];
  for (const f of trace.frames) {
    for (const e of engine.process(f, h.simulated).events) events.push(traceEvent(e));
    if (onFrame) onFrame(engine);
  }
  return replayReport(trace, events);
}

// ------------------------------------------------------------------ live recorder
const pad = (x) => String(x).padStart(2, '0');

/**
 * Records every frame the engine processes, plus its decisions. Use it instead of engine.process()
 * while recording: it feeds the engine the frame exactly as the file will store it, so the replay
 * of the saved trace takes the same decisions. All frames of one recording must share the same
 * `simulated` flag (the replay applies the header's flag to every frame): a frame from the other
 * source stops the recording.
 */
export class TraceRecorder {
  constructor(engine, { label = null, simulated = false, device = '', source = 'web', created = new Date().toISOString(),
    maxMs = MAX_RECORDING_MS, maxFrames = MAX_RECORDING_FRAMES } = {}) {
    this.engine = engine;
    this.header = traceHeader(engine, { source, device, created, label, simulated, filterStart: engine.beginTrace() });
    this.frames = [];
    this.events = [];
    this.tricks = 0;
    this.maxMs = maxMs;
    this.maxFrames = maxFrames;
    /** Why the recording stopped by itself (null while it can go on). */
    this.stopReason = null;
  }

  get done() { return this.stopReason !== null; }
  get elapsedMs() { return traceDurationMs(this); }
  get trace() { return { header: this.header, frames: this.frames, events: this.events, eventsRecorded: true }; }

  /** Same contract as engine.process(frame, simulated): returns { events, snapshot }. */
  process(frame, simulated = false) {
    if (this.done) return this.engine.process(frame, simulated);
    if (!!simulated !== this.header.simulated) {
      this.stopReason = SOURCE_CHANGED_REASON;
      return this.engine.process(frame, simulated);
    }
    const f = {
      t: quantizeMs(frame.t),
      gyro: [Number(frame.gyro[0]), Number(frame.gyro[1]), Number(frame.gyro[2])],
      accel: [Number(frame.accel[0]), Number(frame.accel[1]), Number(frame.accel[2])],
    };
    if (frame.rotation) f.rotation = frame.rotation.map(Number);
    if (this.frames.length && f.t < this.frames[this.frames.length - 1].t) f.t = this.frames[this.frames.length - 1].t;
    const out = this.engine.process(f, simulated);
    this.frames.push(f);
    for (const e of out.events) {
      this.events.push(traceEvent(e));
      if (e.type === TRACE_EVENT.RECOGNIZED) this.tricks++;
    }
    if (this.elapsedMs >= this.maxMs || this.frames.length >= this.maxFrames) this.stopReason = LIMIT_REASON;
    return out;
  }

  toText() { return writeTrace(this.trace); }

  /** skate-traza-AAAAMMDD-HHMMSS-<truco|libre>.csv (local time, like the Android app). */
  fileName(date = new Date()) {
    const stamp = `${date.getFullYear()}${pad(date.getMonth() + 1)}${pad(date.getDate())}-${pad(date.getHours())}${pad(date.getMinutes())}${pad(date.getSeconds())}`;
    return `skate-traza-${stamp}-${this.header.label ? this.header.label.toLowerCase() : 'libre'}.csv`;
  }

  /** "585 muestras · 5,8 s · 100 Hz · 4 trucos · SIMULADA" (+ why it stopped by itself). */
  summary() {
    const s = (traceDurationMs(this) / 1000).toLocaleString('es-ES', { minimumFractionDigits: 1, maximumFractionDigits: 1 });
    return `${this.frames.length} muestras · ${s} s · ${Math.round(traceRateHz(this))} Hz · ${this.tricks} ${this.tricks === 1 ? 'truco' : 'trucos'}`
      + (this.header.simulated ? ' · SIMULADA' : '')
      + (this.stopReason ? ` · detenida: ${this.stopReason}` : '');
  }
}
