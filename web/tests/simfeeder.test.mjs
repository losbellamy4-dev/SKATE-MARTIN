// SIMULATION feeder (the source behind the on-screen trick buttons and keyboard shortcuts):
// quick taps must never be dropped by the detector's landing/cooldown window.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { SimFeeder, SIM_GESTURE_GAP_MS } from '../js/platform/simfeeder.js';
import { runEngine, recognizedIds, ofType } from './helpers.mjs';

/** Drives the feeder with a fake clock (no timers): pump(ms) advances time in 10 ms steps. */
function withFakeClock(fn) {
  const realNow = performance.now;
  let now = 50_000;
  performance.now = () => now;
  try {
    const feeder = new SimFeeder();
    const frames = [];
    feeder.subscribe((f) => frames.push(f));
    feeder.simT = now; // what start() does, without the interval timer
    const pump = (ms) => { for (let i = 0; i < ms / 10; i++) { now += 10; feeder._pump(); } };
    pump(1700); // still phone: enough for the 1.5 s calibration in runEngine
    fn({ feeder, pump });
    return frames;
  } finally {
    performance.now = realNow;
  }
}

const describe = (events) => events.map((e) => (e.type === 'recognized' ? e.result.trick : e.type === 'rejected' ? `x:${e.reason}` : null)).filter(Boolean);

test('two quick taps (second queued behind the first) are both recognized', () => {
  const frames = withFakeClock(({ feeder, pump }) => {
    assert.ok(feeder.trigger('KICKFLIP'));
    assert.ok(feeder.trigger('HEELFLIP'));
    pump(3000);
  });
  const { events } = runEngine(frames, { screenRotation: 90 }, { simulated: true });
  assert.deepEqual(recognizedIds(events), ['KICKFLIP', 'HEELFLIP'], describe(events).join(' '));
  assert.equal(ofType(events, 'landed').filter((e) => e.result.landed).length, 2);
});

test('a tap right after the previous gesture finished playing is recognized too', () => {
  const frames = withFakeClock(({ feeder, pump }) => {
    feeder.trigger('SHUVIT');
    while (feeder.busy) pump(10); // the last queued frame has just been played
    feeder.trigger('FS_SHUVIT');
    pump(400);
    feeder.trigger('OLLIE'); // in the middle of the previous gesture
    pump(3000);
  });
  const { events } = runEngine(frames, { screenRotation: 90 }, { simulated: true });
  assert.deepEqual(recognizedIds(events), ['SHUVIT', 'FS_SHUVIT', 'OLLIE'], describe(events).join(' '));
});

test('gap between queued gestures is SIM_GESTURE_GAP_MS after the previous last frame', () => {
  withFakeClock(({ feeder }) => {
    feeder.trigger('KICKFLIP');
    const lastOfFirst = feeder.queue[feeder.queue.length - 1].rel;
    feeder.trigger('HEELFLIP');
    const firstOfSecond = feeder.queue.find((q) => q.rel > lastOfFirst).rel;
    assert.equal(Math.round(firstOfSecond - lastOfFirst), Math.round(1000 / feeder.hz + SIM_GESTURE_GAP_MS));
  });
});
