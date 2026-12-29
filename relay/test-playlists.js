// Two-user test for the shared-playlist API (shared-api.js).
// Spins up a mock Navidrome (ping only) + the real relay server.js on
// a scratch DATA_DIR, then exercises: auth (good/bad/missing/cross-
// origin), shared playlist create/add (both users, who-added, dedupe)/
// remove/reorder/rename, cover upload for shared + regular playlists
// (server resize to <=512 JPEG), per-user order/favorites isolation,
// radio list shape, and persistence across a server restart.
//
//   node test-playlists.js            (needs npm install first)
//   BASE=https://player.example.com USER1=alice TOKEN1=.. SALT1=.. \
//     node test-playlists.js          (against a live deployment; creates
//                                      and deletes a throwaway playlist)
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

const LIVE = process.env.BASE || '';
const song = (id, title) => ({
  id, title, artist: 'Artist ' + id, album: 'Album ' + id,
  albumId: 'al' + id, artistId: 'ar' + id, coverArt: 'c' + id,
  duration: 200, genre: 'rock', suffix: 'flac', bitRate: 900, track: 1, year: 2020,
});

function makeJpeg(w, h) {
  const jpeg = require('jpeg-js');
  const data = new Uint8Array(w * h * 4);
  for (let i = 0; i < w * h; i++) {
    data[i * 4] = (i % w) / w * 255;
    data[i * 4 + 1] = Math.floor(i / w) / h * 255;
    data[i * 4 + 2] = 180;
    data[i * 4 + 3] = 255;
  }
  return jpeg.encode({ width: w, height: h, data }, 90).data;
}
function jpegSize(buf) {
  const jpeg = require('jpeg-js');
  const img = jpeg.decode(buf, { useTArray: true });
  return { width: img.width, height: img.height };
}

async function main() {
  let base = LIVE;
  let user1, user2, serverProc = null, mock = null, dataDir = null;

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

  if (!LIVE) {
    // Mock Navidrome: ping succeeds for alice/good-alice, bob/good-bob.
    mock = http.createServer((req, res) => {
      const u = new URL(req.url, 'http://x');
      const ok = (u.searchParams.get('u') === 'alice' && u.searchParams.get('t') === 'good-alice') ||
                 (u.searchParams.get('u') === 'bob' && u.searchParams.get('t') === 'good-bob');
      res.writeHead(200, { 'Content-Type': 'application/json' });
      res.end(JSON.stringify({ 'subsonic-response': ok
        ? { status: 'ok', version: '1.16.1' }
        : { status: 'failed', error: { code: 40, message: 'Wrong username or password' } } }));
    });
    await new Promise((r) => mock.listen(0, '127.0.0.1', r));
    dataDir = fs.mkdtempSync(path.join(os.tmpdir(), 'shared-test-'));
    serverProc = await startServer(18092);
    base = 'http://127.0.0.1:18092';
    user1 = { user: 'alice', token: 'good-alice', salt: 's1' };
    user2 = { user: 'bob', token: 'good-bob', salt: 's2' };
  } else {
    user1 = { user: process.env.USER1, token: process.env.TOKEN1, salt: process.env.SALT1 };
    user2 = process.env.USER2
      ? { user: process.env.USER2, token: process.env.TOKEN2, salt: process.env.SALT2 }
      : user1;
    if (!user1.user || !user1.token) throw new Error('live mode needs USER1/TOKEN1/SALT1');
  }

  const call = async (who, method, p, body, extraHeaders) => {
    const headers = { ...(extraHeaders || {}) };
    if (who) {
      headers['X-Navidrome-User'] = who.user;
      headers['X-Navidrome-Token'] = who.token;
      headers['X-Navidrome-Salt'] = who.salt;
    }
    let payload;
    if (body !== undefined && body !== null) {
      if (Buffer.isBuffer(body)) { payload = body; headers['Content-Type'] = 'image/jpeg'; }
      else { payload = JSON.stringify(body); headers['Content-Type'] = 'application/json'; }
    }
    const resp = await fetch(base + '/shared/v1' + p, { method, headers, body: payload });
    const ct = resp.headers.get('content-type') || '';
    const data = ct.includes('application/json') ? await resp.json()
      : Buffer.from(await resp.arrayBuffer());
    return { status: resp.status, data, headers: resp.headers };
  };

  // health + auth
  let r = await call(null, 'GET', '/health');
  check('health open', r.status === 200 && r.data.ok === true, JSON.stringify(r.data));
  r = await call(null, 'GET', '/shared-playlists');
  check('no auth -> 401', r.status === 401 && r.data.error.code === 'unauthorized');
  r = await call({ user: user1.user, token: 'wrong', salt: 'x' }, 'GET', '/me');
  check('bad token -> 401', r.status === 401);
  r = await call(user1, 'GET', '/me');
  check('me returns username', r.status === 200 && r.data.username === user1.user);
  r = await call(user1, 'GET', '/me', null, { Origin: 'https://evil.example' });
  check('cross-origin Origin -> 403', r.status === 403, String(r.status));

  // radio
  r = await call(user1, 'GET', '/radio');
  const stations = r.data.stations || [];
  check('radio list present', stations.length >= 15, String(stations.length));
  check('radio station shape', stations.every((s) => s.id && s.name && /^https:\/\//.test(s.streamUrl) && s.format));

  // create + add by both users
  r = await call(user1, 'POST', '/shared-playlists', { name: 'Test Mix ' + Date.now(), songs: [song('s1', 'One')] });
  check('create shared playlist', r.status === 201 && r.data.playlist.songs.length === 1, JSON.stringify(r.data).slice(0, 200));
  const pl = r.data.playlist;
  check('who-added = creator', pl.songs[0].addedBy === user1.user);
  r = await call(user2, 'POST', '/shared-playlists/' + pl.id + '/songs',
    { songs: [song('s2', 'Two'), song('s1', 'One again'), song('s3', 'Three')] });
  check('second user adds, duplicates skipped', r.status === 200 && r.data.added === 2 && r.data.skipped === 1,
    JSON.stringify({ a: r.data.added, s: r.data.skipped }));
  check('who-added = second user', r.data.playlist.songs[1].addedBy === user2.user);
  r = await call(user2, 'GET', '/shared-playlists');
  check('list shows playlist + count', r.data.playlists.some((p) => p.id === pl.id && p.songCount === 3));
  r = await call(user1, 'GET', '/shared-playlists/' + pl.id);
  const entries = r.data.playlist.songs;
  check('get full playlist', entries.length === 3 && entries[0].entryId && entries[0].title === 'One');

  // reorder (reverse) by second user
  const reversed = entries.map((e) => e.entryId).reverse();
  r = await call(user2, 'PUT', '/shared-playlists/' + pl.id + '/order', { entryIds: reversed });
  check('reorder songs', r.status === 200 && r.data.playlist.songs[0].id === 's3');
  r = await call(user2, 'PUT', '/shared-playlists/' + pl.id + '/order', { entryIds: reversed.slice(1) });
  check('non-permutation order -> 400', r.status === 400);

  // remove by first user
  r = await call(user1, 'DELETE', '/shared-playlists/' + pl.id + '/songs/' + reversed[0]);
  check('remove song', r.status === 200 && r.data.playlist.songs.length === 2);
  r = await call(user1, 'DELETE', '/shared-playlists/' + pl.id + '/songs/nope');
  check('remove missing entry -> 404', r.status === 404);

  // rename by second user
  r = await call(user2, 'PATCH', '/shared-playlists/' + pl.id, { name: 'Renamed Mix' });
  check('rename', r.status === 200 && r.data.playlist.name === 'Renamed Mix');

  // covers: shared playlist (800x400 upload -> <=512 square JPEG)
  const bigJpeg = makeJpeg(800, 400);
  r = await call(user2, 'PUT', '/shared-playlists/' + pl.id + '/cover', bigJpeg);
  check('shared cover upload', r.status === 200 && !!r.data.playlist.coverUrl, JSON.stringify(r.data).slice(0, 160));
  const coverPath = r.data.playlist.coverUrl.replace('/shared/v1', '');
  r = await call(user1, 'GET', coverPath);
  const sz = Buffer.isBuffer(r.data) ? jpegSize(r.data) : {};
  check('shared cover served resized <=512 square JPEG',
    r.status === 200 && sz.width <= 512 && sz.width === sz.height, JSON.stringify(sz));
  // cover via query auth (the <img> path)
  const q = '?u=' + encodeURIComponent(user1.user) + '&t=' + encodeURIComponent(user1.token) +
    '&s=' + encodeURIComponent(user1.salt);
  const imgResp = await fetch(base + '/shared/v1/shared-playlists/' + pl.id + '/cover' + q);
  check('cover via u/t/s query auth', imgResp.status === 200);
  await imgResp.arrayBuffer();
  r = await call(user1, 'PUT', '/shared-playlists/' + pl.id + '/cover', Buffer.from('not an image'));
  check('non-image cover -> 400', r.status === 400);

  // regular Navidrome playlist cover, keyed by playlist id
  const fakePlId = 'test-pl-' + Date.now();
  r = await call(user1, 'PUT', '/playlist-covers/' + fakePlId, bigJpeg);
  check('regular playlist cover upload', r.status === 200 && r.data.version > 0);
  r = await call(user2, 'GET', '/playlist-covers');
  check('cover index lists it for other user', !!(r.data.covers && r.data.covers[fakePlId]));
  r = await call(user2, 'GET', '/playlist-covers/' + fakePlId);
  check('regular cover served', r.status === 200 && Buffer.isBuffer(r.data) && r.data[0] === 0xff);
  r = await call(user1, 'DELETE', '/playlist-covers/' + fakePlId);
  check('regular cover delete', r.status === 200);
  r = await call(user1, 'GET', '/playlist-covers/' + fakePlId);
  check('deleted cover -> 404', r.status === 404);

  // per-user order + favorites isolation
  const order1 = ['pl-a', 'shared:' + pl.id, 'pl-b'];
  r = await call(user1, 'PUT', '/order', { order: order1, favorites: ['pl-b'] });
  check('put order user1', r.status === 200 && r.data.order.join() === order1.join());
  r = await call(user2, 'GET', '/order');
  check('order isolated per user', JSON.stringify(r.data.order) !== JSON.stringify(order1) || user2 === user1);
  r = await call(user2, 'PUT', '/order', { order: ['pl-b', 'pl-a'], favorites: [] });
  r = await call(user1, 'GET', '/order');
  check('user1 order untouched by user2', r.data.order.join() === order1.join() && r.data.favorites[0] === 'pl-b');

  // persistence across restart (local mode only)
  if (!LIVE) {
    serverProc.kill();
    await sleep(300);
    serverProc = await startServer(18092);
    r = await call(user2, 'GET', '/shared-playlists/' + pl.id);
    check('playlist survives restart', r.status === 200 && r.data.playlist.name === 'Renamed Mix' &&
      r.data.playlist.songs.length === 2 && !!r.data.playlist.coverUrl);
    r = await call(user1, 'GET', '/order');
    check('order survives restart', r.data.order.join() === order1.join());
  }

  // delete shared playlist (cleanup; also the live-mode throwaway)
  r = await call(user2, 'DELETE', '/shared-playlists/' + pl.id);
  check('delete shared playlist', r.status === 200 && r.data.deleted === true);
  r = await call(user1, 'GET', '/shared-playlists/' + pl.id);
  check('deleted playlist -> 404', r.status === 404);
  if (LIVE) { // restore orders we touched is impossible to know; leave as-is note
    console.log('  NOTE live mode: /order for the test users was overwritten');
  }

  if (serverProc) serverProc.kill();
  if (mock) mock.close();
  if (dataDir) fs.rmSync(dataDir, { recursive: true, force: true });
  console.log(`\n${passed} passed, ${failed} failed`);
  process.exit(failed ? 1 : 0);
}
main().catch((e) => { console.error('TEST ERROR', e); process.exit(2); });
