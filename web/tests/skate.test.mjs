import { test } from 'node:test';
import assert from 'node:assert/strict';
import { SkateGame } from '../js/engine/skate.js';

const land = (trick) => ({ trick, landed: true, quality: 0.6 });
const miss = (trick = null) => ({ trick, landed: false, quality: 0 });

test('setter lands → matcher must match; a match gives no letter and the setter keeps setting', () => {
  const g = new SkateGame(['Ana', 'Leo']);
  assert.equal(g.state.phase, 'SET');
  assert.equal(g.submit(land('KICKFLIP')).outcome, 'SET_TRICK');
  assert.equal(g.state.phase, 'MATCH');
  assert.equal(g.state.activeIndex, 1);
  assert.equal(g.submit(land('KICKFLIP')).outcome, 'MATCHED');
  assert.equal(g.state.phase, 'SET');
  assert.equal(g.state.activeIndex, 0);
  assert.deepEqual(g.state.players.map((p) => p.letters), [0, 0]);
});

test('failing to match (or a different trick) gives a letter', () => {
  const g = new SkateGame(['Ana', 'Leo']);
  g.submit(land('HEELFLIP'));
  const r = g.submit(land('KICKFLIP')); // wrong trick
  assert.equal(r.outcome, 'MATCH_FAILED_LETTER');
  assert.equal(r.lettersAfter, 'S');
  assert.equal(g.lettersOf(1), 'S');
  assert.equal(g.state.setterIndex, 0);
  g.submit(land('SHUVIT'));
  g.submit(miss('SHUVIT')); // bailed landing
  assert.equal(g.lettersOf(1), 'SK');
});

test('a failed set passes the setter role to the rival', () => {
  const g = new SkateGame(['Ana', 'Leo']);
  const r = g.submit(miss());
  assert.equal(r.outcome, 'SET_FAILED');
  assert.equal(g.state.setterIndex, 1);
  assert.equal(g.state.activeIndex, 1);
  assert.equal(g.state.phase, 'SET');
});

test('S-K-A-T-E completes → game over, the other player wins; last letter gets 2 attempts', () => {
  const g = new SkateGame(['Ana', 'Leo'], { lastLetterRetry: true });
  for (let i = 0; i < 4; i++) { g.submit(land('OLLIE')); g.submit(miss()); }
  assert.equal(g.lettersOf(1), 'SKAT');
  g.submit(land('IMPOSSIBLE'));
  assert.equal(g.state.attemptsLeft, 2);
  assert.equal(g.submit(miss()).outcome, 'MATCH_FAILED_RETRY');
  assert.equal(g.state.phase, 'MATCH');
  const last = g.submit(miss());
  assert.equal(last.outcome, 'GAME_WON');
  assert.equal(g.state.phase, 'GAME_OVER');
  assert.equal(g.state.winnerIndex, 0);
  assert.equal(g.lettersOf(1), 'SKATE');
  assert.throws(() => g.submit(land('OLLIE')));
  assert.equal(g.state.history.length, 11);
});

test('without the retry option the 5th letter ends the game immediately', () => {
  const g = new SkateGame(['Ana', 'Leo'], { lastLetterRetry: false });
  for (let i = 0; i < 4; i++) { g.submit(land('OLLIE')); g.submit(miss()); }
  g.submit(land('OLLIE'));
  assert.equal(g.state.attemptsLeft, 1);
  assert.equal(g.submit(miss()).outcome, 'GAME_WON');
});

test('retry can still be saved by matching on the second attempt; history is recorded', () => {
  const g = new SkateGame(['Ana', 'Leo']);
  for (let i = 0; i < 4; i++) { g.submit(land('OLLIE')); g.submit(miss()); }
  g.submit(land('KICKFLIP'));
  g.submit(miss());
  assert.equal(g.submit(land('KICKFLIP')).outcome, 'MATCHED');
  assert.equal(g.lettersOf(1), 'SKAT');
  const h = g.state.history;
  assert.equal(h[h.length - 1].role, 'MATCHER');
  assert.equal(h[0].outcome, 'SET_TRICK');
  assert.throws(() => new SkateGame(['solo']));
  assert.equal(new SkateGame(['', ' ']).state.players[0].name, 'Jugador');
});
