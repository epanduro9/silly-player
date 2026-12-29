// Duet Stats tests (v11): fake-clock unit tests of the crediting
// logic in shared-api.js (two-user, group, opt-out, dedupe, cap,
// session instances, actions, privacy) plus an HTTP integration run
// against the real server with a mock Navidrome, seeded with a
// pre-v11 db.json (no duet key) to prove backward compatibility,
// including persistence across a restart.
//
//   node test-duet.js     (needs npm install first)
'use strict';
const http = require('http');
const fs = require('fs');
const os = require('os');
const path = require('path');
const { spawn } = require('child_process');

let passed = 0, failed = 0;
const check = (n, c, x = '') => {
  if (c) { passed++; console.log('  PASS', n); }
  else { failed++; console.log('  FAIL', n, x); }
};
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
const approx = (a, b) => Math.abs(a - b) < 0.01;

/* ---------- unit: fake clock ---------- */
function unitTests() {
  const dataDir = fs.mkdtempSync(path.join(os.tmpdir(), 'duet-unit-'));
  process.env.DATA_DIR = dataDir;
  delete require.cache[require.resolve('./shared-api')];
  const { _internals } = require('./shared-api');
  const { duetHeartbeat: hb, duetAction: act, duetStats: stats, duetSetEnabled } = _internals;
  const t1 = { id: 'song1', title: 'One', artist: 'Artist A' };
  const t2 = { id: 'song2', title: 'Two', artist: 'Artist B' };
  const T0 = 1700000000000;
  const pair = (user, other) => stats(user).pairs.find((p) => p.other === other);

  // default enabled, empty stats shape
  let st = stats('alice');
  check('default enabled + empty stats shape',
    st.enabled === true && st.username === 'alice' && st.pairs.length === 0 &&
    st.groups.length === 0 && st.totals.secondsTogether === 0 && st.totals.sessions === 0,
    JSON.stringify(st));

  // two-user session: first heartbeat credits 0, counts session + play
  let r = hb('alice', { sessionCode: 'ABC123', members: ['alice', 'bob'], playing: true, track: t1 }, T0);
  check('first heartbeat credits 0, enabled', r.ok && r.enabled && r.creditedSeconds === 0, JSON.stringify(r));
  check('session counted once, play counted',
    pair('alice', 'bob').sessions === 1 &&
    pair('alice', 'bob').topTracks[0].id === 'song1' &&
    pair('alice', 'bob').topTracks[0].plays === 1 &&
    pair('alice', 'bob').secondsTogether === 0,
    JSON.stringify(pair('alice', 'bob')));

  // second reporter 30s later credits the interval; a simultaneous
  // report from the first reporter credits ~0 (dedupe, no double count)
  r = hb('bob', { sessionCode: 'ABC123', members: ['bob', 'alice'], playing: true, track: t1 }, T0 + 30000);
  check('second reporter credits 30s', approx(r.creditedSeconds, 30), JSON.stringify(r));
  r = hb('alice', { sessionCode: 'ABC123', members: ['alice', 'bob'], playing: true, track: t1 }, T0 + 30000);
  check('simultaneous reporter deduped to 0', r.creditedSeconds === 0, JSON.stringify(r));
  check('pair seconds = 30, not 60', pair('alice', 'bob').secondsTogether === 30,
    JSON.stringify(pair('alice', 'bob')));

  // track change: interval attributed to previous track, new play counted
  r = hb('alice', { sessionCode: 'ABC123', members: ['alice', 'bob'], playing: true, track: t2 }, T0 + 60000);
  check('track-change heartbeat credits previous track interval', approx(r.creditedSeconds, 30));
  let top = pair('alice', 'bob').topTracks;
  check('top tracks: song1 60s/1 play, song2 0s/1 play',
    top[0].id === 'song1' && top[0].seconds === 60 && top[0].plays === 1 &&
    top[1].id === 'song2' && top[1].seconds === 0 && top[1].plays === 1,
    JSON.stringify(top));

  // pause: interval up to the pause heartbeat still credits; paused
  // time does not; resume does not recount the play
  r = hb('bob', { sessionCode: 'ABC123', members: ['alice', 'bob'], playing: false, track: t2 }, T0 + 90000);
  check('pause heartbeat credits playing interval', approx(r.creditedSeconds, 30));
  r = hb('alice', { sessionCode: 'ABC123', members: ['alice', 'bob'], playing: false, track: t2 }, T0 + 120000);
  check('paused interval credits 0', r.creditedSeconds === 0);
  r = hb('alice', { sessionCode: 'ABC123', members: ['alice', 'bob'], playing: true, track: t2 }, T0 + 150000);
  check('resume credits 0 for paused gap', r.creditedSeconds === 0);
  r = hb('bob', { sessionCode: 'ABC123', members: ['alice', 'bob'], playing: true, track: t2 }, T0 + 180000);
  top = pair('alice', 'bob').topTracks;
  check('song2 now 60s, still 1 play (no resume recount)',
    approx(r.creditedSeconds, 30) &&
    top.find((t) => t.id === 'song2').seconds === 60 &&
    top.find((t) => t.id === 'song2').plays === 1,
    JSON.stringify(top));
  check('pair total 120s / 1 session, lastTogetherAt set',
    pair('alice', 'bob').secondsTogether === 120 &&
    pair('alice', 'bob').sessions === 1 &&
    pair('alice', 'bob').lastTogetherAt === new Date(T0 + 180000).toISOString(),
    JSON.stringify(pair('alice', 'bob')));

  // cap: a 10-minute silence inside the gap window credits only 45s
  r = hb('alice', { sessionCode: 'ABC123', members: ['alice', 'bob'], playing: true, track: t2 }, T0 + 180000 + 600000);
  check('elapsed capped at 45s', approx(r.creditedSeconds, 45), JSON.stringify(r));
  check('cap interval still same session', pair('alice', 'bob').sessions === 1);

  // code reuse after >15min silence = a new session instance, no credit
  const T1 = T0 + 780000 + 20 * 60000;
  r = hb('alice', { sessionCode: 'ABC123', members: ['alice', 'bob'], playing: true, track: t1 }, T1);
  check('reused code after gap: new session, 0 credit',
    r.creditedSeconds === 0 && pair('alice', 'bob').sessions === 2,
    JSON.stringify(pair('alice', 'bob')));
  check('replayed track counts a new play',
    pair('alice', 'bob').topTracks.find((t) => t.id === 'song1').plays === 2);

  // group of 3: every pair + the group are credited
  const G0 = T1 + 60000;
  hb('alice', { sessionCode: 'GRP123', members: ['alice', 'bob', 'carol'], playing: true, track: t1 }, G0);
  r = hb('carol', { sessionCode: 'GRP123', members: ['carol', 'alice', 'bob'], playing: true, track: t1 }, G0 + 30000);
  check('group heartbeat credits 30s once in response', approx(r.creditedSeconds, 30));
  st = stats('carol');
  check('carol sees 2 pairs + 1 group',
    st.pairs.length === 2 && st.groups.length === 1 &&
    st.groups[0].users.join() === 'alice,bob,carol' &&
    st.groups[0].secondsTogether === 30 && st.groups[0].sessions === 1,
    JSON.stringify(st));
  check('group pairs each credited 30s',
    pair('carol', 'alice').secondsTogether === 30 &&
    pair('carol', 'bob').secondsTogether === 30 &&
    pair('alice', 'bob').secondsTogether === 120 + 45 + 30,
    JSON.stringify(stats('alice').pairs.map((p) => [p.other, p.secondsTogether])));
  check('totals sum pairs (group time inside pairs)',
    st.totals.secondsTogether === 60 && st.totals.sessions === 2,
    JSON.stringify(st.totals));

  // privacy: an outsider sees nothing of alice/bob/carol
  st = stats('mallory');
  check('outsider stats empty (no leaderboard)',
    st.pairs.length === 0 && st.groups.length === 0 && st.totals.secondsTogether === 0);

  // actions: attributed to the authenticated actor, mapped field names
  act('alice', { sessionCode: 'GRP123', members: ['alice', 'bob', 'carol'], action: 'skip', track: t2 }, G0 + 40000);
  act('bob', { sessionCode: 'GRP123', members: ['alice', 'bob', 'carol'], action: 'play_next' }, G0 + 41000);
  act('bob', { sessionCode: 'GRP123', members: ['alice', 'bob', 'carol'], action: 'queue' }, G0 + 42000);
  act('carol', { sessionCode: 'GRP123', members: ['alice', 'bob', 'carol'], action: 'pick' }, G0 + 43000);
  const grp = stats('alice').groups[0];
  check('group actions attributed per actor',
    grp.actions.alice.skip === 1 && grp.actions.bob.playNext === 1 &&
    grp.actions.bob.queue === 1 && grp.actions.carol.pick === 1 &&
    grp.actions.alice.queue === 0,
    JSON.stringify(grp.actions));
  check('pair actions mirror the same events',
    pair('alice', 'bob').actions.alice.skip === 1 &&
    pair('alice', 'bob').actions.bob.playNext === 1 &&
    pair('alice', 'carol').actions.carol.pick === 1);
  check('actions do not double-count the session', grp.sessions === 1);

  // action before any heartbeat still counts the session once
  act('alice', { sessionCode: 'NEW123', members: ['alice', 'dave'], action: 'pick' }, G0 + 50000);
  hb('dave', { sessionCode: 'NEW123', members: ['dave', 'alice'], playing: true, track: t1 }, G0 + 51000);
  check('action-first session counted once',
    pair('alice', 'dave').sessions === 1 && pair('alice', 'dave').actions.alice.pick === 1,
    JSON.stringify(pair('alice', 'dave')));

  // opt-out: carol off -> her pairs/group stop, alice+bob pair continues
  duetSetEnabled('carol', false);
  check('opt-out reflected in stats.enabled', stats('carol').enabled === false);
  const beforeAC = pair('alice', 'carol').secondsTogether;
  const beforeGrp = stats('alice').groups[0].secondsTogether;
  const beforeAB = pair('alice', 'bob').secondsTogether;
  hb('alice', { sessionCode: 'GRP123', members: ['alice', 'bob', 'carol'], playing: true, track: t1 }, G0 + 60000);
  r = hb('bob', { sessionCode: 'GRP123', members: ['alice', 'bob', 'carol'], playing: true, track: t1 }, G0 + 90000);
  check('opted-out member blocks her pairs + group, not the enabled pair',
    pair('alice', 'carol').secondsTogether === beforeAC &&
    stats('alice').groups[0].secondsTogether === beforeGrp &&
    pair('alice', 'bob').secondsTogether === beforeAB + 60,
    JSON.stringify({ beforeAC, beforeGrp, beforeAB, r }));
  r = hb('carol', { sessionCode: 'GRP123', members: ['alice', 'bob', 'carol'], playing: true, track: t1 }, G0 + 120000);
  check('opted-out reporter credits nothing, enabled:false',
    r.enabled === false && r.creditedSeconds === 0 &&
    pair('alice', 'bob').secondsTogether === beforeAB + 60);
  r = act('carol', { sessionCode: 'GRP123', members: ['alice', 'bob', 'carol'], action: 'skip' }, G0 + 121000);
  check('opted-out reporter action not counted',
    r.enabled === false && stats('alice').groups[0].actions.carol.skip === 0);
  duetSetEnabled('carol', true);
  check('opt back in', stats('carol').enabled === true);

  // validation
  const throwsInvalid = (fn) => {
    try { fn(); return false; } catch (e) { return e.code === 'invalid'; }
  };
  check('reporter not in members rejected', throwsInvalid(() =>
    hb('mallory', { sessionCode: 'ABC123', members: ['alice', 'bob'], playing: true, track: t1 }, G0)));
  check('bad session code rejected', throwsInvalid(() =>
    hb('alice', { sessionCode: 'x!', members: ['alice', 'bob'], playing: true, track: t1 }, G0)));
  check('single member rejected', throwsInvalid(() =>
    hb('alice', { sessionCode: 'ABC123', members: ['alice'], playing: true, track: t1 }, G0)));
  check('too many members rejected', throwsInvalid(() =>
    hb('alice', { sessionCode: 'ABC123', members: ['alice', 'b', 'c', 'd', 'e', 'f', 'g', 'h', 'i'], playing: true, track: t1 }, G0)));
  check('bad action rejected', throwsInvalid(() =>
    act('alice', { sessionCode: 'ABC123', members: ['alice', 'bob'], action: 'explode' }, G0)));
  check('bad track id rejected', throwsInvalid(() =>
    hb('alice', { sessionCode: 'ABC123', members: ['alice', 'bob'], playing: true, track: { id: 'a b', title: 'x' } }, G0)));
  check('non-boolean enabled rejected', throwsInvalid(() => duetSetEnabled('alice', 'yes')));
  check('duplicate members deduped', (() => {
    const rr = hb('alice', { sessionCode: 'DUP123', members: ['alice', 'alice', 'bob'], playing: false, track: null }, G0 + 200000);
    return rr.ok && pair('alice', 'bob').sessions >= 2;
  })());

  fs.rmSync(dataDir, { recursive: true, force: true });
}

/* ---------- HTTP integration ---------- */
async function httpTests() {
  const mock = http.createServer((req, res) => {
    const u = new URL(req.url, 'http://x');
    const good = { alice: 'good-alice', bob: 'good-bob', carol: 'good-carol' };
    const ok = good[u.searchParams.get('u')] === u.searchParams.get('t');
    res.writeHead(200, { 'Content-Type': 'application/json' });
    res.end(JSON.stringify({ 'subsonic-response': ok
      ? { status: 'ok', version: '1.16.1' }
      : { status: 'failed', error: { code: 40, message: 'Wrong username or password' } } }));
  });
  await new Promise((r) => mock.listen(0, '127.0.0.1', r));

  const dataDir = fs.mkdtempSync(path.join(os.tmpdir(), 'duet-http-'));
  // Pre-v11 db.json: no duet key at all.
  fs.writeFileSync(path.join(dataDir, 'db.json'), JSON.stringify({
    version: 1, sharedPlaylists: [], playlistCovers: {},
    orders: { alice: { order: ['pl-keep'], favorites: [] } },
  }));

  const startServer = (port) => new Promise((resolve, reject) => {
    const proc = spawn(process.execPath, [path.join(__dirname, 'server.js')], {
      env: {
        ...process.env, PORT: String(port), DATA_DIR: dataDir,
        NAVIDROME_URL: 'http://127.0.0.1:' + mock.address().port,
      },
      stdio: ['ignore', 'pipe', 'pipe'],
    });
    let out = '';
    proc.stdout.on('data', (d) => { out += d; if (out.includes('listening')) resolve(proc); });
    proc.stderr.on('data', (d) => { out += d; });
    proc.on('exit', (c) => reject(new Error('server exited ' + c + ': ' + out)));
    setTimeout(() => reject(new Error('server start timeout: ' + out)), 10000);
  });

  let proc = await startServer(18093);
  const base = 'http://127.0.0.1:18093/shared/v1';
  const call = async (user, method, p, body) => {
    const headers = {};
    if (user) {
      headers['X-Navidrome-User'] = user;
      headers['X-Navidrome-Token'] = 'good-' + user;
      headers['X-Navidrome-Salt'] = 's';
    }
    let payload;
    if (body !== undefined) {
      payload = typeof body === 'string' ? body : JSON.stringify(body);
      headers['Content-Type'] = 'application/json';
    }
    const resp = await fetch(base + p, { method, headers, body: payload });
    const data = await resp.json().catch(() => ({}));
    return { status: resp.status, data };
  };

  let r = await call(null, 'GET', '/duet/stats');
  check('duet stats requires auth', r.status === 401, String(r.status));
  r = await call('alice', 'GET', '/order');
  check('pre-v11 db.json still loads (order intact)',
    r.status === 200 && r.data.order[0] === 'pl-keep', JSON.stringify(r.data));
  r = await call('alice', 'GET', '/duet/stats');
  check('duet stats on old db: enabled, empty',
    r.status === 200 && r.data.enabled === true && r.data.pairs.length === 0,
    JSON.stringify(r.data));

  r = await call('alice', 'POST', '/duet/heartbeat', {
    sessionCode: 'HTTP12', members: ['alice', 'bob'], playing: true,
    track: { id: 'song1', title: 'One', artist: 'Artist A' },
  });
  check('HTTP heartbeat ok', r.status === 200 && r.data.ok === true && r.data.enabled === true,
    JSON.stringify(r.data));
  await sleep(1100);
  r = await call('bob', 'POST', '/duet/heartbeat', {
    sessionCode: 'HTTP12', members: ['bob', 'alice'], playing: true,
    track: { id: 'song1', title: 'One', artist: 'Artist A' },
  });
  check('HTTP heartbeat credits ~1s elapsed',
    r.status === 200 && r.data.creditedSeconds > 0.5 && r.data.creditedSeconds < 5,
    JSON.stringify(r.data));
  r = await call('alice', 'POST', '/duet/action', {
    sessionCode: 'HTTP12', members: ['alice', 'bob'], action: 'skip',
  });
  check('HTTP action ok', r.status === 200 && r.data.ok === true);
  r = await call('bob', 'GET', '/duet/stats');
  check('HTTP stats shape (pair/other/actions/totals)',
    r.data.username === 'bob' && r.data.pairs.length === 1 &&
    r.data.pairs[0].other === 'alice' && r.data.pairs[0].sessions === 1 &&
    r.data.pairs[0].actions.alice.skip === 1 &&
    r.data.pairs[0].topTracks[0].plays === 1 &&
    r.data.totals.sessions === 1,
    JSON.stringify(r.data));
  r = await call('carol', 'GET', '/duet/stats');
  check('HTTP stats privacy: carol sees no alice/bob pair',
    r.data.pairs.length === 0 && r.data.groups.length === 0);

  r = await call('alice', 'POST', '/duet/heartbeat', {
    sessionCode: 'HTTP12', members: ['bob', 'carol'], playing: true, track: null,
  });
  check('HTTP reporter-not-member -> 400', r.status === 400, String(r.status));
  r = await call('alice', 'POST', '/duet/action', {
    sessionCode: 'HTTP12', members: ['alice', 'bob'], action: 'nope',
  });
  check('HTTP bad action -> 400', r.status === 400);
  r = await call('alice', 'POST', '/duet/heartbeat',
    JSON.stringify({ sessionCode: 'HTTP12', members: ['alice', 'bob'], playing: true, pad: 'x'.repeat(20000) }));
  check('HTTP oversized duet body -> 413', r.status === 413, String(r.status));

  r = await call('bob', 'PUT', '/duet/settings', { enabled: false });
  check('HTTP opt-out', r.status === 200 && r.data.enabled === false);
  r = await call('alice', 'POST', '/duet/heartbeat', {
    sessionCode: 'HTTP12', members: ['alice', 'bob'], playing: true,
    track: { id: 'song1', title: 'One', artist: 'Artist A' },
  });
  check('partner opt-out blocks pair credit (reporter still enabled)',
    r.status === 200 && r.data.enabled === true && r.data.creditedSeconds === 0,
    JSON.stringify(r.data));
  r = await call('bob', 'PUT', '/duet/settings', { enabled: 'yes' });
  check('HTTP non-boolean enabled -> 400', r.status === 400);
  await call('bob', 'PUT', '/duet/settings', { enabled: true });

  // persistence across restart
  proc.kill();
  await sleep(300);
  proc = await startServer(18093);
  r = await call('alice', 'GET', '/duet/stats');
  check('duet stats survive restart',
    r.data.pairs.length === 1 && r.data.pairs[0].sessions === 1 &&
    r.data.pairs[0].actions.alice.skip === 1,
    JSON.stringify(r.data));
  const dbOnDisk = JSON.parse(fs.readFileSync(path.join(dataDir, 'db.json'), 'utf8'));
  check('db.json keeps old keys + gains duet, no credentials stored',
    dbOnDisk.orders.alice.order[0] === 'pl-keep' && !!dbOnDisk.duet &&
    !JSON.stringify(dbOnDisk).match(/good-alice|token|salt|password/i));

  proc.kill();
  mock.close();
  fs.rmSync(dataDir, { recursive: true, force: true });
}

(async () => {
  unitTests();
  await httpTests();
  console.log(`\n${passed} passed, ${failed} failed`);
  process.exit(failed ? 1 : 0);
})().catch((e) => { console.error('TEST ERROR', e); process.exit(2); });
