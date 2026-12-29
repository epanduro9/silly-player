// Two-client simulation for the Listen Together relay.
// Usage: node test-client.js [wss://player.example.com/sync]
// Env: SYNC_URL, GRACE_WAIT_MS (default 75000 — waits out the real 60s host grace)
// Needs Node >= 22 (built-in WebSocket client). No dependencies.
'use strict';
const URL_ = process.argv[2] || process.env.SYNC_URL || 'ws://localhost:8091/sync';
const GRACE_WAIT_MS = parseInt(process.env.GRACE_WAIT_MS || '75000', 10);
let passed = 0, failed = 0;
function check(name, cond, extra = '') {
  if (cond) { passed++; console.log(`  PASS ${name}`); }
  else { failed++; console.log(`  FAIL ${name} ${extra}`); }
}
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

class Client {
  constructor(label) { this.label = label; this.queue = []; this.waiters = []; }
  connect() {
    return new Promise((resolve, reject) => {
      this.ws = new WebSocket(URL_);
      this.ws.onopen = () => resolve();
      this.ws.onerror = (e) => reject(new Error(this.label + ' connect error'));
      this.ws.onmessage = (ev) => {
        const msg = JSON.parse(ev.data);
        const i = this.waiters.findIndex((w) => w.pred(msg));
        if (i >= 0) { const [w] = this.waiters.splice(i, 1); w.resolve(msg); }
        else this.queue.push(msg);
      };
    });
  }
  send(obj) { this.ws.send(JSON.stringify(obj)); }
  waitFor(type, timeoutMs = 8000, pred = () => true) {
    const i = this.queue.findIndex((m) => m.type === type && pred(m));
    if (i >= 0) return Promise.resolve(this.queue.splice(i, 1)[0]);
    return new Promise((resolve, reject) => {
      const w = { pred: (m) => m.type === type && pred(m), resolve };
      this.waiters.push(w);
      setTimeout(() => {
        const j = this.waiters.indexOf(w);
        if (j >= 0) { this.waiters.splice(j, 1); reject(new Error(`${this.label}: timeout waiting for ${type}`)); }
      }, timeoutMs);
    });
  }
  close() { try { this.ws.close(); } catch (_) {} }
}

(async () => {
  console.log('Testing', URL_);
  const host = new Client('host'), guest = new Client('guest'),
        browser = new Client('browser'), privHost = new Client('privHost'),
        privGuest = new Client('privGuest');
  await Promise.all([host.connect(), guest.connect(), browser.connect(), privHost.connect(), privGuest.connect()]);
  check('all clients connect', true);

  // create public session
  host.send({ type: 'create', name: 'alice-test' });
  const created = await host.waitFor('created');
  check('create returns 6-char unambiguous code', /^[ABCDEFGHJKMNPQRSTUVWXYZ23456789]{6}$/.test(created.code), created.code);
  check('create returns hostToken + role host', !!created.hostToken && created.role === 'host');
  check('created members = [host]', created.members.length === 1 && created.members[0].name === 'alice-test');
  const code = created.code;

  // wrong code rejected
  guest.send({ type: 'join', code: code === 'ZZZZZZ' ? 'YYYYYY' : 'ZZZZZZ', name: 'bob-test' });
  const err = await guest.waitFor('error');
  check('join with wrong code rejected', /not found/i.test(err.message), err.message);

  // guest joins mid-session (no state yet)
  guest.send({ type: 'join', code, name: 'bob-test' });
  const joined = await guest.waitFor('joined');
  check('guest joined, role guest', joined.role === 'guest' && joined.code === code);
  check('joined state null before host sends state', joined.state === null);
  check('joined serverTime ~ now', Math.abs(joined.serverTime - Date.now()) < 10000, String(joined.serverTime - Date.now()));
  const hostMembers = await host.waitFor('members');
  check('host sees members update with guest', hostMembers.members.some((m) => m.name === 'bob-test'));

  // list shows public session
  browser.send({ type: 'list' });
  let list = await browser.waitFor('sessions');
  let entry = list.sessions.find((s) => s.code === code);
  check('list shows public session', !!entry);
  check('list entry host + members', !!entry && entry.host === 'alice-test' &&
    entry.members.includes('alice-test') && entry.members.includes('bob-test'), JSON.stringify(entry));
  check('list nowPlaying null before state', !!entry && entry.nowPlaying === null && entry.playing === false);

  // host sends state -> guest receives with serverTime stamp
  const sendAt = Date.now();
  host.send({ type: 'state', state: {
    queue: [
      { id: 'track1', title: 'Test Song One', artist: 'Test Artist', album: 'Test Album', coverArt: 'cover1', duration: 213 },
      { id: 'track2', title: 'Test Song Two', artist: 'Test Artist', album: 'Test Album', coverArt: 'cover2', duration: 180 },
    ],
    index: 0, playing: true, positionSec: 42.5,
  }});
  const st = await guest.waitFor('state');
  check('guest receives state', st.state.queue.length === 2 && st.state.index === 0 && st.state.playing === true);
  check('state stamped with serverTime', typeof st.serverTime === 'number' && st.state.serverTime === st.serverTime);
  check('serverTime at/after send (clock sanity)', st.serverTime >= sendAt - 10000 && st.serverTime <= Date.now() + 10000);
  const extrapolated = st.state.positionSec + (Date.now() - st.serverTime) / 1000;
  check('position extrapolation sane', extrapolated >= 42.5 && extrapolated < 47, String(extrapolated));

  // list now shows nowPlaying
  browser.send({ type: 'list' });
  list = await browser.waitFor('sessions');
  entry = list.sessions.find((s) => s.code === code);
  check('list nowPlaying from latest state', !!entry && entry.nowPlaying &&
    entry.nowPlaying.title === 'Test Song One' && entry.nowPlaying.artist === 'Test Artist' && entry.playing === true,
    JSON.stringify(entry));

  // ping/pong offset math
  const t0 = Date.now();
  guest.send({ type: 'ping', t0 });
  const pong = await guest.waitFor('pong');
  const t1 = Date.now();
  const offset = pong.serverTime - (t0 + t1) / 2;
  check('pong echoes t0', pong.t0 === t0);
  check('ping/pong clock offset small', Math.abs(offset) < 5000, `offset=${Math.round(offset)}ms rtt=${t1 - t0}ms`);
  console.log(`       (offset ${Math.round(offset)}ms, rtt ${t1 - t0}ms)`);

  // shared control (v3.6): guest state is accepted and reaches the host
  guest.send({ type: 'state', kind: 'action', action: 'paused', state: {
    queue: [
      { id: 'track1', title: 'Test Song One', artist: 'Test Artist', album: 'Test Album', coverArt: 'cover1', duration: 213 },
      { id: 'track2', title: 'Test Song Two', artist: 'Test Artist', album: 'Test Album', coverArt: 'cover2', duration: 180 },
    ],
    index: 0, playing: true, positionSec: 43,
  } });
  const guestState = await host.waitFor('state');
  check('guest state reaches host (shared control)',
    guestState.state.positionSec === 43 && guestState.from.name === 'bob-test',
    JSON.stringify(guestState.from));
  const guestAck = await guest.waitFor('state-ack');
  check('guest state acked with seq', typeof guestAck.seq === 'number');

  // private session: hidden from list, joinable by code
  privHost.send({ type: 'create', name: 'priv-host', private: true });
  const privCreated = await privHost.waitFor('created');
  browser.send({ type: 'list' });
  list = await browser.waitFor('sessions');
  check('private session hidden from list', !list.sessions.some((s) => s.code === privCreated.code));
  privGuest.send({ type: 'join', code: privCreated.code, name: 'priv-guest' });
  const privJoined = await privGuest.waitFor('joined');
  check('private session joinable by code', privJoined.code === privCreated.code);
  privGuest.send({ type: 'leave' });
  privHost.close(); // goes into grace, then ends on its own

  // guest leave -> members update; rejoin mid-session gets latest state
  await sleep(1500);
  guest.send({ type: 'leave' });
  const afterLeave = await host.waitFor('members', 8000, (m) => !m.members.some((x) => x.name === 'bob-test'));
  check('guest leave -> host members update', afterLeave.members.length === 1);
  guest.send({ type: 'join', code, name: 'bob-test' });
  const rejoined = await guest.waitFor('joined');
  check('late joiner gets latest state', !!rejoined.state && rejoined.state.queue.length === 2);
  const latePos = rejoined.state.positionSec + (Date.now() - rejoined.state.serverTime) / 1000;
  check('late joiner extrapolation from stored stamp', latePos > 43 && latePos < 60, String(latePos));

  // host disconnect -> grace -> rejoin with token (no ended)
  host.close();
  const noHost = await guest.waitFor('members', 8000, (m) => !m.members.some((x) => x.role === 'host'));
  check('host disconnect -> members without host', !!noHost);
  await sleep(3000);
  check('no ended during grace', !guest.queue.some((m) => m.type === 'ended'));
  const host2 = new Client('host2');
  await host2.connect();
  host2.send({ type: 'rejoin', code, hostToken: created.hostToken, name: 'alice-test' });
  const reCreated = await host2.waitFor('created');
  check('host rejoin within grace restores host role', reCreated.code === code && reCreated.role === 'host');
  const backMembers = await guest.waitFor('members', 8000, (m) => m.members.some((x) => x.role === 'host'));
  check('guest sees host back in members', !!backMembers);
  host2.send({ type: 'state', state: {
    queue: [{ id: 'track2', title: 'Test Song Two', artist: 'Test Artist', album: 'Test Album', coverArt: 'cover2', duration: 180 }],
    index: 0, playing: true, positionSec: 5,
  }});
  const st2 = await guest.waitFor('state', 8000, (m) => m.state.queue[0].id === 'track2');
  check('state flows again after host rejoin', !!st2);

  // host disconnect for good -> ended after grace
  console.log(`  ... waiting out host grace (${GRACE_WAIT_MS}ms max) for ended`);
  host2.close();
  const ended = await guest.waitFor('ended', GRACE_WAIT_MS);
  check('guest gets ended after grace expires', ended.reason === 'host_left', JSON.stringify(ended));

  // session gone from list
  browser.send({ type: 'list' });
  list = await browser.waitFor('sessions');
  check('ended session no longer listed', !list.sessions.some((s) => s.code === code));

  [guest, browser, privGuest].forEach((c) => c.close());
  console.log(`\n${passed} passed, ${failed} failed`);
  process.exit(failed ? 1 : 0);
})().catch((e) => { console.error('TEST ERROR', e.message); process.exit(1); });
