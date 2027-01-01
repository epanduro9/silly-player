// Downloader backend tests: mock Navidrome + mock slskd + fake yt-dlp,
// real relay server child process, temp MUSIC/DOWNLOADS/DATA dirs.
// Run: node test-download.js   (needs npm install for ws/jpeg/png)
'use strict';
const http = require('http');
const fs = require('fs');
const os = require('os');
const path = require('path');
const { spawn } = require('child_process');

let passed = 0, failed = 0;
function check(name, cond, extra) {
  if (cond) { passed++; console.log('ok -', name); }
  else { failed++; console.log('FAIL -', name, extra ? JSON.stringify(extra).slice(0, 400) : ''); }
}
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

const tmp = fs.mkdtempSync(path.join(os.tmpdir(), 'dl-test-'));
const musicDir = path.join(tmp, 'music');
const downloadsDir = path.join(tmp, 'downloads');
const dataDir = path.join(tmp, 'data');
fs.mkdirSync(musicDir, { recursive: true });
fs.mkdirSync(path.join(downloadsDir, 'Heaven - Single'), { recursive: true });
fs.mkdirSync(dataDir, { recursive: true });
const flacBytes = Buffer.alloc(4096, 7);
function seedDownload() {
  fs.mkdirSync(path.join(downloadsDir, 'Heaven - Single'), { recursive: true });
  fs.writeFileSync(path.join(downloadsDir, 'Heaven - Single', '01 Heaven.flac'), flacBytes);
}
seedDownload();

/* ---- mock Navidrome ---- */
let scanned = false;
const navidrome = http.createServer((req, res) => {
  const u = new URL(req.url, 'http://x');
  const ok = (extra) => {
    res.writeHead(200, { 'Content-Type': 'application/json' });
    res.end(JSON.stringify({ 'subsonic-response': Object.assign(
      { status: 'ok', version: '1.16.1' }, extra || {}) }));
  };
  if (u.searchParams.get('t') !== 'goodtoken') {
    res.writeHead(200, { 'Content-Type': 'application/json' });
    return res.end(JSON.stringify({ 'subsonic-response': {
      status: 'failed', error: { code: 40, message: 'wrong username or password' } } }));
  }
  if (u.pathname === '/rest/ping') return ok();
  if (u.pathname === '/rest/startScan') { scanned = true; return ok(); }
  if (u.pathname === '/rest/search3') {
    const q = (u.searchParams.get('query') || '').toLowerCase();
    const songs = scanned && q.includes('heaven')
      ? [{ id: 'song1', title: 'Heaven', artist: 'Clairo', album: 'Heaven',
           albumId: 'alb1', artistId: 'art1', coverArt: 'cov1', duration: 122,
           suffix: 'flac', bitRate: 900 }]
      : [];
    return ok({ searchResult3: { song: songs } });
  }
  res.writeHead(404); res.end('{}');
});

/* ---- mock slskd ---- */
const slskd = http.createServer((req, res) => {
  const u = new URL(req.url, 'http://x');
  const json = (obj) => {
    res.writeHead(200, { 'Content-Type': 'application/json' });
    res.end(JSON.stringify(obj));
  };
  if (req.headers['x-api-key'] !== 'testkey') { res.writeHead(401); return res.end('{}'); }
  if (u.pathname === '/api/v0/server') return json({ isConnected: true, isConnecting: false });
  if (u.pathname === '/api/v0/searches' && req.method === 'POST') return json({ id: 'search1' });
  if (u.pathname === '/api/v0/searches/search1') {
    return json({ id: 'search1', state: 'Completed', responseCount: 2, fileCount: 4 });
  }
  if (u.pathname === '/api/v0/searches/search1/responses') {
    return json([
      { username: 'peer1', hasFreeUploadSlot: true, queueLength: 0, uploadSpeed: 2097152,
        files: [
          { filename: '@@abc\\Music\\Clairo\\Heaven - Single\\01 Heaven.flac',
            size: flacBytes.length, bitRate: 900, bitDepth: 16, sampleRate: 44100, length: 122 },
          { filename: '@@abc\\Music\\Clairo\\Heaven - Single\\cover.jpg', size: 1000 },
        ],
        lockedFiles: [
          { filename: '@@abc\\Music\\Clairo\\Heaven - Single\\02 Locked.flac', size: 10 },
        ] },
      { username: 'peer2', hasFreeUploadSlot: false, queueLength: 3, uploadSpeed: 100000,
        files: [
          { filename: 'Clairo - Heaven.mp3', size: 2000000, bitRate: 128, length: 122 },
          { filename: 'Clairo - Heaven (320).mp3', size: 5000000, bitRate: 320, length: 122 },
        ],
        lockedFiles: [] },
    ]);
  }
  if (u.pathname.startsWith('/api/v0/transfers/downloads/') && req.method === 'POST') {
    seedDownload();
    return json({});
  }
  if (u.pathname.startsWith('/api/v0/transfers/downloads/') && req.method === 'GET') {
    return json({ username: 'peer1', directories: [{ directory: 'x', files: [
      { id: 't1', filename: '@@abc\\Music\\Clairo\\Heaven - Single\\01 Heaven.flac',
        size: flacBytes.length, bytesTransferred: flacBytes.length,
        percentComplete: 100, averageSpeed: 1000000, state: 'Completed, Succeeded' },
    ] }] });
  }
  if (req.method === 'DELETE') return json({});
  res.writeHead(404); res.end('{}');
});

/* ---- fake yt-dlp ---- */
const fakeYt = path.join(tmp, 'yt-dlp');
fs.writeFileSync(fakeYt, `#!/usr/bin/env node
const fs = require('fs');
const args = process.argv.slice(2);
if (args.includes('--version')) { console.log('2026.01.01'); process.exit(0); }
if (args.includes('--dump-single-json')) {
  console.log(JSON.stringify({ id: 'vid1', title: 'Fake Artist - Fake Song (Official Video)',
    track: 'Fake Song', artist: 'Fake Artist', album: '', uploader: 'Fake Artist - Topic',
    duration: 180, thumbnail: null, webpage_url: 'https://www.youtube.com/watch?v=vid1' }));
  process.exit(0);
}
const oi = args.indexOf('-o');
const out = args[oi + 1].replace('%(ext)s', 'm4a');
console.log('DLPROG:500:1000:12345');
fs.writeFileSync(out, Buffer.alloc(2048, 3));
console.log('DLPROG:1000:1000:12345');
`, { mode: 0o755 });

async function main() {
  await new Promise((r) => navidrome.listen(0, '127.0.0.1', r));
  await new Promise((r) => slskd.listen(0, '127.0.0.1', r));
  const navPort = navidrome.address().port;
  const slskPort = slskd.address().port;
  const port = 18099;
  const server = spawn('node', ['server.js'], {
    cwd: __dirname,
    env: Object.assign({}, process.env, {
      PORT: String(port),
      DATA_DIR: dataDir,
      NAVIDROME_URL: 'http://127.0.0.1:' + navPort,
      SLSKD_URL: 'http://127.0.0.1:' + slskPort,
      SLSKD_API_KEY: 'testkey',
      MUSIC_DIR: musicDir,
      DOWNLOADS_DIR: downloadsDir,
      YTDLP_PATH: fakeYt,
      DOWNLOAD_SEARCH_TIMEOUT_MS: '3000',
    }),
    stdio: ['ignore', 'pipe', 'pipe'],
  });
  let serverLog = '';
  server.stdout.on('data', (d) => { serverLog += d; });
  server.stderr.on('data', (d) => { serverLog += d; });
  const base = 'http://127.0.0.1:' + port + '/shared/v1';
  const auth = (user) => ({
    'X-Navidrome-User': user || 'alice',
    'X-Navidrome-Token': 'goodtoken', 'X-Navidrome-Salt': 'salt',
    'Content-Type': 'application/json',
  });
  async function call(method, p, body, user, headers) {
    const resp = await fetch(base + p, {
      method, headers: headers || auth(user),
      body: body !== undefined ? JSON.stringify(body) : undefined,
    });
    const text = await resp.text();
    let json = null;
    try { json = JSON.parse(text); } catch (_) {}
    return { status: resp.status, json };
  }
  try {
    for (let i = 0; i < 50; i++) {
      try { const r = await fetch(base + '/health'); if (r.ok) break; } catch (_) {}
      await sleep(200);
    }
    const health = await call('GET', '/health', undefined, null, {});
    check('health reports download enabled',
      health.json.download && health.json.download.enabled === true &&
      health.json.download.soulseek.configured === true &&
      health.json.download.youtube.enabled === true, health.json);
    check('health leaks no api key', !JSON.stringify(health.json).includes('testkey'));

    const bad = await call('POST', '/download/search', { query: 'Clairo Heaven' }, null, {
      'X-Navidrome-User': 'alice', 'X-Navidrome-Token': 'bad', 'X-Navidrome-Salt': 'x',
      'Content-Type': 'application/json',
    });
    check('bad token 401', bad.status === 401, bad);

    const status = await call('GET', '/download/status');
    check('status soulseek connected + floor 192',
      status.json.soulseek.connected === true && status.json.qualityFloorKbps === 192, status.json);

    const search = await call('POST', '/download/search', { query: 'Clairo Heaven' });
    check('search returns results', search.status === 200 && search.json.results.length === 3, search.json);
    check('FLAC first', search.json.results[0].format === 'flac' &&
      search.json.results[0].lossless === true, search.json.results[0]);
    const low = search.json.results.find((r) => r.bitrateKbps === 128);
    check('128kbps below floor flagged', low && low.belowQualityFloor === true &&
      low.qualityOk === false, low);
    check('locked excluded + counted', search.json.stats.lockedFiles === 1, search.json.stats);
    check('groups present', Array.isArray(search.json.groups) && search.json.groups.length >= 1);
    check('not in library yet', search.json.alreadyInLibrary === false);
    check('score present', typeof search.json.results[0].score === 'number');

    const badLink = await call('POST', '/download/search', { link: 'https://example.com/song' });
    check('unsupported link DL-002', badLink.status === 400 &&
      badLink.json.error.code === 'DL-002', badLink.json);

    const lowStart = await call('POST', '/download/start', { resultId: low.resultId });
    check('low quality start rejected DL-004', lowStart.status === 422 &&
      lowStart.json.error.code === 'DL-004', lowStart.json);

    const expired = await call('POST', '/download/start', { resultId: 'r_nope' });
    check('expired result DL-005', expired.status === 404 &&
      expired.json.error.code === 'DL-005', expired.json);

    // Shared playlist to add into.
    const pl = await call('POST', '/shared-playlists', { name: 'Test Mix' });
    const playlistId = pl.json.playlist.id;
    check('shared playlist created', !!playlistId, pl.json);

    const flac = search.json.results[0];
    const start = await call('POST', '/download/start',
      { resultId: flac.resultId, addToSharedPlaylistId: playlistId });
    check('start 202 queued/downloading', start.status === 202 &&
      ['queued', 'downloading'].includes(start.json.job.status), start.json);
    check('job addedBy alice', start.json.job.addedBy === 'alice');
    const jobId = start.json.job.id;

    let job = null;
    for (let i = 0; i < 40; i++) {
      const jobs = await call('GET', '/download/jobs');
      job = jobs.json.jobs.find((j) => j.id === jobId);
      if (job && ['completed', 'failed', 'cancelled'].includes(job.status) &&
          job.playlistAdd !== 'pending') break;
      await sleep(500);
    }
    check('soulseek job completed', job && job.status === 'completed', job);
    check('filed into Artist/Album', job && job.filedPath ===
      path.join('Clairo', 'Heaven', 'Heaven.flac'), job && job.filedPath);
    check('file exists in library',
      fs.existsSync(path.join(musicDir, 'Clairo', 'Heaven', 'Heaven.flac')));
    check('soulseek source removed',
      !fs.existsSync(path.join(downloadsDir, 'Heaven - Single', '01 Heaven.flac')));
    check('playlistAdd added', job && job.playlistAdd === 'added', job);
    check('librarySongId set', job && job.librarySongId === 'song1', job);
    const plAfter = await call('GET', '/shared-playlists/' + playlistId);
    check('shared playlist has song with credit',
      plAfter.json.playlist.songs.length === 1 &&
      plAfter.json.playlist.songs[0].addedBy === 'alice', plAfter.json.playlist.songs);

    // Duplicate detection now that the mock library has it.
    const search2 = await call('POST', '/download/search', { query: 'Clairo Heaven' });
    check('alreadyInLibrary after filing', search2.json.alreadyInLibrary === true &&
      search2.json.libraryMatches.length === 1, search2.json.libraryMatches);
    const dupStart = await call('POST', '/download/start',
      { resultId: search2.json.results[0].resultId });
    check('duplicate start DL-010', dupStart.status === 409 &&
      dupStart.json.error.code === 'DL-010', dupStart.json);

    // Cancel rules.
    const cancelOther = await call('POST', '/download/cancel', { jobId }, 'bob');
    check('cancel other user DL-011', cancelOther.status === 403 &&
      cancelOther.json.error.code === 'DL-011', cancelOther.json);
    const cancelMissing = await call('POST', '/download/cancel', { jobId: 'job_nope' });
    check('cancel missing DL-014', cancelMissing.status === 404 &&
      cancelMissing.json.error.code === 'DL-014', cancelMissing.json);

    // YouTube fallback via fake yt-dlp.
    const yt = await call('POST', '/download/start',
      { source: 'youtube', query: 'Fake Artist Fake Song' }, 'bob');
    check('youtube start 202', yt.status === 202 && yt.json.job.source === 'youtube', yt.json);
    let ytJob = null;
    for (let i = 0; i < 40; i++) {
      const jobs = await call('GET', '/download/jobs');
      ytJob = jobs.json.jobs.find((j) => j.id === yt.json.job.id);
      if (ytJob && ['completed', 'failed'].includes(ytJob.status)) break;
      await sleep(500);
    }
    check('youtube job completed', ytJob && ytJob.status === 'completed', ytJob);
    check('youtube filed Artist/Song/Song.m4a', ytJob && ytJob.filedPath ===
      path.join('Fake Artist', 'Fake Song', 'Fake Song.m4a'), ytJob && ytJob.filedPath);
    check('youtube addedBy bob', ytJob && ytJob.addedBy === 'bob');

    const jobsAll = await call('GET', '/download/jobs');
    check('shared queue lists both users',
      jobsAll.json.jobs.some((j) => j.addedBy === 'alice') &&
      jobsAll.json.jobs.some((j) => j.addedBy === 'bob'));
    check('jobs leak no creds', !JSON.stringify(jobsAll.json).includes('goodtoken') &&
      !JSON.stringify(jobsAll.json).includes('testkey'));
    const jobsFile = fs.readFileSync(path.join(dataDir, 'download-jobs.json'), 'utf8');
    check('persisted jobs leak no creds', !jobsFile.includes('goodtoken') &&
      !jobsFile.includes('testkey'));
  } finally {
    server.kill('SIGTERM');
    navidrome.close();
    slskd.close();
    if (failed) console.log('--- server log ---\n' + serverLog.slice(-3000));
    fs.rmSync(tmp, { recursive: true, force: true });
  }
  console.log('\n' + passed + ' passed, ' + failed + ' failed');
  process.exit(failed ? 1 : 0);
}
main().catch((e) => { console.error(e); process.exit(1); });
