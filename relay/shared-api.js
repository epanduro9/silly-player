// Shared playlists + playlist covers + per-user playlist order + free
// radio list + Duet Stats (Listen Together listening-together totals),
// served by the Listen Together relay process under
// /shared/v1/ (proxied same-origin by the web player's nginx; Android
// calls https://<player-origin>/shared/v1/... directly).
//
// Auth: the client sends its Navidrome username + Subsonic token/salt
// (headers X-Navidrome-User/-Token/-Salt, or u/t/s query params for
// <img> cover loads). Every request is verified against Navidrome's
// /rest/ping before it is served. Passwords never reach this service;
// tokens/salts are never stored or logged (the in-memory auth cache is
// keyed by a SHA-256 hash). Any valid Navidrome user may use the API
// (in practice: the two household users).
//
// Persistence: DATA_DIR/db.json (atomic tmp+rename writes) and
// DATA_DIR/covers/<key>.jpg. In Docker that is a bind-mounted volume
// (./data), so it survives container recreates.
//
// Covers: upload JPEG/PNG (<=10MB, <=4096px/side); the server center-
// crops to square, resizes to <=512px and re-encodes as JPEG, so what
// is stored/served is always a small JPEG regardless of client.
'use strict';
const fs = require('fs');
const path = require('path');
const crypto = require('crypto');
const jpeg = require('jpeg-js');
const { PNG } = require('pngjs');

const NAVIDROME_URL = (process.env.NAVIDROME_URL || 'http://localhost:4533').replace(/\/+$/, '');
const DATA_DIR = process.env.DATA_DIR || path.join(__dirname, 'data');
const COVER_DIR = path.join(DATA_DIR, 'covers');
const DB_FILE = path.join(DATA_DIR, 'db.json');
const MAX_JSON = 512 * 1024;
const MAX_IMAGE = 10 * 1024 * 1024;
const MAX_IMAGE_SIDE = 4096;
const COVER_SIZE = 512;
const AUTH_CACHE_MS = 5 * 60 * 1000;
const MAX_NAME = 120;
const MAX_SONGS_PER_ADD = 500;
const MAX_PLAYLIST_SONGS = 5000;
const MAX_SHARED_PLAYLISTS = 200;
const MAX_PLAYLIST_COVERS = 500;
/* Duet Stats (v11): clients heartbeat ~every 30s while in a Listen
   Together session; one heartbeat can credit at most this many
   seconds, so a client that was asleep/offline cannot claim the gap. */
const DUET_MAX_MEMBERS = 8;
const DUET_CREDIT_CAP_SEC = 45;
const DUET_SESSION_GAP_MS = 15 * 60 * 1000; // silence longer than this = a new session instance
const DUET_MAX_TRACKS_PER_RECORD = 500;
const DUET_MAX_PAIRS = 1000;
const DUET_MAX_GROUPS = 500;
const DUET_ACTION_FIELDS = {
  queue: 'queue', play_next: 'playNext', skip: 'skip', pick: 'pick',
  play: 'play', pause: 'pause', seek: 'seek',
};

function log(...a) { console.log(new Date().toISOString(), '[shared]', ...a); }

/* ---------------- free radio (curl-verified Dec 24, 2026) ----------------
   Every streamUrl below was fetched with curl -L from the server and
   returned HTTP 200 with an audio/* content type and real audio bytes.
   SomaFM mounts 302-redirect to a tokenised URL; browsers/ExoPlayer
   follow that automatically. SomaFM art is their official channel logo
   (api.somafm.com); other stations carry artUrl:null and clients draw a
   generated tile from emoji+colors. */
const RADIO_STATIONS = [
  { id: 'somafm-groovesalad', name: 'Groove Salad', provider: 'SomaFM', genre: 'Ambient / downtempo', description: 'A nicely chilled plate of ambient/downtempo beats and grooves.', streamUrl: 'https://ice1.somafm.com/groovesalad-128-aac', format: 'aac', artUrl: 'https://api.somafm.com/logos/256/groovesalad256.png', homepage: 'https://somafm.com/groovesalad/', emoji: '🥗', colors: ['#2e7d5b', '#a8e6c8'] },
  { id: 'somafm-lush', name: 'Lush', provider: 'SomaFM', genre: 'Mellow vocals', description: 'Sensuous and mellow female vocals, many with an electronic influence.', streamUrl: 'https://ice1.somafm.com/lush-128-aac', format: 'aac', artUrl: 'https://api.somafm.com/logos/256/lush256.png', homepage: 'https://somafm.com/lush/', emoji: '🌸', colors: ['#d96c85', '#f7c3d4'] },
  { id: 'somafm-dronezone', name: 'Drone Zone', provider: 'SomaFM', genre: 'Ambient', description: 'Atmospheric textures with minimal beats. Served best chilled.', streamUrl: 'https://ice1.somafm.com/dronezone-128-aac', format: 'aac', artUrl: 'https://api.somafm.com/logos/256/dronezone256.png', homepage: 'https://somafm.com/dronezone/', emoji: '🛸', colors: ['#1d2147', '#7dd3fc'] },
  { id: 'somafm-secretagent', name: 'Secret Agent', provider: 'SomaFM', genre: 'Lounge / spy', description: 'The soundtrack for your stylish, mysterious, dangerous life.', streamUrl: 'https://ice1.somafm.com/secretagent-128-aac', format: 'aac', artUrl: 'https://api.somafm.com/logos/256/secretagent256.png', homepage: 'https://somafm.com/secretagent/', emoji: '🕶️', colors: ['#2b1a12', '#f2b25c'] },
  { id: 'somafm-7soul', name: 'Seven Inch Soul', provider: 'SomaFM', genre: 'Vintage soul', description: 'Vintage soul tracks from the original 45 RPM vinyl.', streamUrl: 'https://ice1.somafm.com/7soul-128-aac', format: 'aac', artUrl: 'https://api.somafm.com/logos/256/7soul256.png', homepage: 'https://somafm.com/7soul/', emoji: '🎷', colors: ['#7a2e2a', '#ffb37a'] },
  { id: 'somafm-seventies', name: 'Left Coast 70s', provider: 'SomaFM', genre: '70s album rock', description: 'Mellow album rock from the Seventies. Yacht not required.', streamUrl: 'https://ice1.somafm.com/seventies-128-aac', format: 'aac', artUrl: 'https://api.somafm.com/logos/256/seventies256.jpg', homepage: 'https://somafm.com/seventies/', emoji: '🌴', colors: ['#c65a2e', '#ffe98a'] },
  { id: 'somafm-indiepop', name: 'Indie Pop Rocks!', provider: 'SomaFM', genre: 'Indie pop', description: 'New and classic favorite indie pop tracks.', streamUrl: 'https://ice1.somafm.com/indiepop-128-aac', format: 'aac', artUrl: 'https://api.somafm.com/logos/256/indiepop256.png', homepage: 'https://somafm.com/indiepop/', emoji: '🎸', colors: ['#ff2e9a', '#8fb8f5'] },
  { id: 'somafm-u80s', name: 'Underground 80s', provider: 'SomaFM', genre: '80s synthpop', description: 'Early 80s UK synthpop and a bit of New Wave.', streamUrl: 'https://ice1.somafm.com/u80s-128-aac', format: 'aac', artUrl: 'https://api.somafm.com/logos/256/u80s256.png', homepage: 'https://somafm.com/u80s/', emoji: '📼', colors: ['#1b0533', '#00e5ff'] },
  { id: 'somafm-vaporwaves', name: 'Vaporwaves', provider: 'SomaFM', genre: 'Vaporwave', description: 'All vaporwave. All the time.', streamUrl: 'https://ice1.somafm.com/vaporwaves-128-aac', format: 'aac', artUrl: 'https://api.somafm.com/logos/256/vaporwaves256.png', homepage: 'https://somafm.com/vaporwaves/', emoji: '🌆', colors: ['#ff2e9a', '#00e5ff'] },
  { id: 'somafm-fluid', name: 'Fluid', provider: 'SomaFM', genre: 'Instrumental hip-hop', description: 'Instrumental hiphop, future soul and liquid trap.', streamUrl: 'https://ice1.somafm.com/fluid-128-aac', format: 'aac', artUrl: 'https://api.somafm.com/logos/256/fluid256.jpg', homepage: 'https://somafm.com/fluid/', emoji: '💧', colors: ['#0a4a6b', '#5eead4'] },
  { id: 'somafm-sonicuniverse', name: 'Sonic Universe', provider: 'SomaFM', genre: 'Jazz', description: 'Transcending the world of jazz with eclectic, avant-garde takes.', streamUrl: 'https://ice1.somafm.com/sonicuniverse-128-aac', format: 'aac', artUrl: 'https://api.somafm.com/logos/256/sonicuniverse256.png', homepage: 'https://somafm.com/sonicuniverse/', emoji: '🎺', colors: ['#14102e', '#f2c879'] },
  { id: 'somafm-illstreet', name: 'Illinois Street Lounge', provider: 'SomaFM', genre: 'Exotica / lounge', description: 'Classic bachelor pad, playful exotica and vintage music of tomorrow.', streamUrl: 'https://ice1.somafm.com/illstreet-128-aac', format: 'aac', artUrl: 'https://api.somafm.com/logos/256/illstreet256.jpg', homepage: 'https://somafm.com/illstreet/', emoji: '🍸', colors: ['#3b2314', '#f5e6c8'] },
  { id: 'somafm-folkfwd', name: 'Folk Forward', provider: 'SomaFM', genre: 'Indie folk', description: 'Indie folk, alt-folk and the occasional folk classics.', streamUrl: 'https://ice1.somafm.com/folkfwd-128-aac', format: 'aac', artUrl: 'https://api.somafm.com/logos/256/folkfwd256.png', homepage: 'https://somafm.com/folkfwd/', emoji: '🪕', colors: ['#265c38', '#f3e9cf'] },
  { id: 'somafm-deepspaceone', name: 'Deep Space One', provider: 'SomaFM', genre: 'Space ambient', description: 'Deep ambient electronic and space music, for inner and outer exploration.', streamUrl: 'https://ice1.somafm.com/deepspaceone-128-aac', format: 'aac', artUrl: 'https://api.somafm.com/logos/256/deepspaceone256.png', homepage: 'https://somafm.com/deepspaceone/', emoji: '🚀', colors: ['#0a0a2e', '#b79ced'] },
  { id: 'radio-paradise', name: 'Radio Paradise', provider: 'Radio Paradise', genre: 'Eclectic rock', description: 'Hand-mixed eclectic rock, world and electronic — commercial-free.', streamUrl: 'https://stream.radioparadise.com/mp3-192', format: 'mp3', artUrl: null, homepage: 'https://radioparadise.com', emoji: '🌅', colors: ['#ff8a4c', '#7dd3fc'] },
  { id: 'nightride', name: 'Nightride FM', provider: 'Nightride FM', genre: 'Synthwave', description: 'Synthwave, retrowave and outrun, all night long.', streamUrl: 'https://stream.nightride.fm/nightride.mp3', format: 'mp3', artUrl: null, homepage: 'https://nightride.fm', emoji: '🌃', colors: ['#1b0533', '#ff2e9a'] },
  { id: 'nightride-chillsynth', name: 'Chillsynth', provider: 'Nightride FM', genre: 'Chill synth', description: 'The softer, dreamier side of synthwave.', streamUrl: 'https://stream.nightride.fm/chillsynth.mp3', format: 'mp3', artUrl: null, homepage: 'https://nightride.fm', emoji: '🌙', colors: ['#2a0a4a', '#8fb8f5'] },
  { id: 'kexp', name: 'KEXP', provider: 'KEXP Seattle', genre: 'Alternative', description: 'Seattle listener-powered radio: new music, live sessions, DJs who care.', streamUrl: 'https://kexp.streamguys1.com/kexp160.aac', format: 'aac', artUrl: null, homepage: 'https://www.kexp.org', emoji: '📻', colors: ['#e63b2e', '#f2a93b'] },
  { id: 'wfmu', name: 'WFMU', provider: 'WFMU', genre: 'Freeform', description: 'Legendary freeform radio from New Jersey — expect anything.', streamUrl: 'https://stream0.wfmu.org/freeform-128k', format: 'mp3', artUrl: null, homepage: 'https://wfmu.org', emoji: '🎛️', colors: ['#17181c', '#3ddc84'] },
  { id: 'fip', name: 'FIP', provider: 'Radio France', genre: 'Eclectic', description: 'Paris eclectic mix: jazz, chanson, world, rock and surprises.', streamUrl: 'https://icecast.radiofrance.fr/fip-midfi.mp3', format: 'mp3', artUrl: null, homepage: 'https://www.radiofrance.fr/fip', emoji: '🗼', colors: ['#0b1226', '#f5a8c4'] },
  { id: 'nts-1', name: 'NTS 1', provider: 'NTS Radio', genre: 'Underground', description: 'London underground radio: club, experimental, global sounds.', streamUrl: 'https://stream-relay-geo.ntslive.net/stream', format: 'mp3', artUrl: null, homepage: 'https://www.nts.live', emoji: '🎧', colors: ['#101014', '#ffffff'] },
  { id: 'dublab', name: 'dublab', provider: 'dublab', genre: 'Future roots', description: 'Los Angeles future-roots radio: jazz, ambient, beats and beyond.', streamUrl: 'https://dublab.out.airtime.pro/dublab_a', format: 'mp3', artUrl: null, homepage: 'https://www.dublab.com', emoji: '🌊', colors: ['#07304a', '#f2c879'] },
];

/* ---------------- store ---------------- */
function emptyDuet() { return { settings: {}, pairs: {}, groups: {}, live: {} }; }
let db = { version: 1, sharedPlaylists: [], playlistCovers: {}, orders: {}, duet: emptyDuet() };
function loadDb() {
  try {
    fs.mkdirSync(COVER_DIR, { recursive: true });
    if (fs.existsSync(DB_FILE)) {
      const parsed = JSON.parse(fs.readFileSync(DB_FILE, 'utf8'));
      if (parsed && typeof parsed === 'object') {
        db = {
          version: 1,
          sharedPlaylists: Array.isArray(parsed.sharedPlaylists) ? parsed.sharedPlaylists : [],
          playlistCovers: parsed.playlistCovers && typeof parsed.playlistCovers === 'object' ? parsed.playlistCovers : {},
          orders: parsed.orders && typeof parsed.orders === 'object' ? parsed.orders : {},
          // Duet Stats added in v11; older db.json files simply lack it.
          duet: parsed.duet && typeof parsed.duet === 'object' ? {
            settings: parsed.duet.settings && typeof parsed.duet.settings === 'object' ? parsed.duet.settings : {},
            pairs: parsed.duet.pairs && typeof parsed.duet.pairs === 'object' ? parsed.duet.pairs : {},
            groups: parsed.duet.groups && typeof parsed.duet.groups === 'object' ? parsed.duet.groups : {},
            live: parsed.duet.live && typeof parsed.duet.live === 'object' ? parsed.duet.live : {},
          } : emptyDuet(),
        };
      }
    }
  } catch (e) {
    // Never let the next save silently overwrite a corrupt DB: move
    // it aside first so it can be inspected/recovered by hand.
    try {
      if (fs.existsSync(DB_FILE)) {
        const aside = DB_FILE + '.corrupt-' + Date.now();
        fs.renameSync(DB_FILE, aside);
        log('db load failed; corrupt file moved to', aside + ':', e.message);
      } else log('db load failed, starting empty:', e.message);
    } catch (_) { log('db load failed, starting empty:', e.message); }
  }
}
function saveDb() {
  fs.mkdirSync(COVER_DIR, { recursive: true });
  const tmp = DB_FILE + '.tmp-' + process.pid;
  const fd = fs.openSync(tmp, 'w');
  try {
    fs.writeFileSync(fd, JSON.stringify(db, null, 1));
    fs.fsyncSync(fd);
  } finally { fs.closeSync(fd); }
  // Keep one rotating backup of the previous good DB.
  try { if (fs.existsSync(DB_FILE)) fs.copyFileSync(DB_FILE, DB_FILE + '.bak'); } catch (_) {}
  fs.renameSync(tmp, DB_FILE); // atomic on the same filesystem
}
loadDb();

/* ---------------- helpers ---------------- */
function nowIso() { return new Date().toISOString(); }
function newId(prefix) { return prefix + crypto.randomBytes(9).toString('base64url'); }
function cleanStr(v, max) {
  return typeof v === 'string' ? v.trim().slice(0, max || 200) : '';
}
function cleanId(v) {
  const s = cleanStr(v, 200);
  return /^[A-Za-z0-9._~\-]+$/.test(s) ? s : '';
}
function coverFile(key) { return path.join(COVER_DIR, key + '.jpg'); }
function sharedCoverKey(id) { return 'shared-' + id; }
function playlistCoverKey(id) { return 'pl-' + Buffer.from(String(id), 'utf8').toString('base64url'); }

function sendJson(res, status, obj) {
  const body = JSON.stringify(obj);
  res.writeHead(status, {
    'Content-Type': 'application/json',
    'Content-Length': Buffer.byteLength(body),
    'Cache-Control': 'no-store',
  });
  res.end(body);
}
function sendError(res, status, code, message) {
  sendJson(res, status, { error: { code, message } });
}
function readBody(req, limit) {
  return new Promise((resolve, reject) => {
    const chunks = [];
    let size = 0;
    let settled = false;
    req.on('data', (c) => {
      if (settled) return; // drain the rest so the 413 can be delivered
      size += c.length;
      if (size > limit) {
        settled = true;
        const e = new Error('body too large');
        e.code = 'too_large';
        reject(e);
        return;
      }
      chunks.push(c);
    });
    req.on('end', () => resolve(Buffer.concat(chunks)));
    req.on('error', reject);
  });
}
async function readJson(req, limit) {
  const buf = await readBody(req, limit || MAX_JSON);
  if (!buf.length) return {};
  try { return JSON.parse(buf.toString('utf8')); }
  catch (_) { const e = new Error('invalid JSON'); e.code = 'invalid'; throw e; }
}

/* ---------------- auth (verify against Navidrome, cache hash) ---------------- */
const authCache = new Map(); // sha256(user\0token\0salt) -> {username, at}
const duetRateBuckets = new Map(); // `${username}|${kind}` -> [timestamps]
const authFailBuckets = new Map(); // ip -> [timestamps]
function authRateLimited(ip) {
  const t = Date.now();
  const arr = (authFailBuckets.get(ip) || []).filter((x) => t - x < 60000);
  authFailBuckets.set(ip, arr);
  return arr.length >= 30;
}
function noteAuthFailure(ip) {
  const arr = authFailBuckets.get(ip) || [];
  arr.push(Date.now());
  authFailBuckets.set(ip, arr);
}
setInterval(() => {
  const t = Date.now();
  for (const [k, v] of authCache) if (t - v.at > AUTH_CACHE_MS) authCache.delete(k);
  for (const [k, arr] of authFailBuckets) {
    const kept = arr.filter((x) => t - x < 60000);
    if (kept.length) authFailBuckets.set(k, kept); else authFailBuckets.delete(k);
  }
  for (const [k, arr] of duetRateBuckets) {
    const kept = arr.filter((x) => t - x < 60000);
    if (kept.length) duetRateBuckets.set(k, kept); else duetRateBuckets.delete(k);
  }
}, 60000).unref();

function credentialsFrom(req, url) {
  const h = req.headers;
  const user = cleanStr(h['x-navidrome-user'] || url.searchParams.get('u') || '', 100);
  const token = cleanStr(h['x-navidrome-token'] || url.searchParams.get('t') || '', 200);
  const salt = cleanStr(h['x-navidrome-salt'] || url.searchParams.get('s') || '', 200);
  return { user, token, salt };
}

async function verifyAuth(req, url) {
  const { user, token, salt } = credentialsFrom(req, url);
  if (!user || !token || !salt) return null;
  const key = crypto.createHash('sha256').update(user + '\0' + token + '\0' + salt).digest('hex');
  const hit = authCache.get(key);
  if (hit && Date.now() - hit.at < AUTH_CACHE_MS) return hit.username;
  const ping = NAVIDROME_URL + '/rest/ping?u=' + encodeURIComponent(user) +
    '&t=' + encodeURIComponent(token) + '&s=' + encodeURIComponent(salt) +
    '&v=1.16.1&c=NavidromeShared&f=json';
  let resp;
  try {
    resp = await fetch(ping, { signal: AbortSignal.timeout(8000) });
  } catch (_) {
    const e = new Error('could not reach Navidrome to verify login');
    e.code = 'upstream';
    throw e;
  }
  let ok = false;
  try {
    const json = await resp.json();
    ok = !!(json && json['subsonic-response'] && json['subsonic-response'].status === 'ok');
  } catch (_) { ok = false; }
  if (!ok) return null;
  authCache.set(key, { username: user, at: Date.now() });
  return user;
}

/* ---------------- song / playlist shapes ---------------- */
const SONG_STR_FIELDS = ['title', 'artist', 'album', 'albumId', 'artistId', 'coverArt', 'genre', 'suffix'];
function cleanSong(input) {
  if (!input || typeof input !== 'object' || Array.isArray(input)) return null;
  const id = cleanId(input.id || input.songId);
  if (!id) return null;
  const song = { id };
  for (const f of SONG_STR_FIELDS) {
    const v = cleanStr(input[f], 300);
    if (v) song[f] = v;
  }
  if (!song.title) song.title = 'Unknown';
  if (!song.artist) song.artist = 'Unknown artist';
  for (const f of ['duration', 'track', 'year', 'bitRate']) {
    const v = Number(input[f]);
    if (Number.isFinite(v) && v >= 0) song[f] = Math.round(v);
  }
  return song;
}
function sharedCoverUrl(p) {
  return p.coverVersion ? '/shared/v1/shared-playlists/' + p.id + '/cover?v=' + p.coverVersion : null;
}
function playlistSummary(p) {
  return {
    id: p.id, name: p.name, createdBy: p.createdBy, createdAt: p.createdAt,
    updatedAt: p.updatedAt, songCount: p.songs.length,
    coverVersion: p.coverVersion || 0, coverUrl: sharedCoverUrl(p),
  };
}
function playlistFull(p) {
  return Object.assign(playlistSummary(p), {
    songs: p.songs.map((e) => Object.assign({}, e.song, {
      entryId: e.entryId, addedBy: e.addedBy, addedAt: e.addedAt,
    })),
  });
}
function findShared(id) { return db.sharedPlaylists.find((p) => p.id === id) || null; }

/* ---------------- cover image processing ---------------- */
function decodeImage(buf) {
  if (buf.length > 3 && buf[0] === 0xff && buf[1] === 0xd8 && buf[2] === 0xff) {
    const img = jpeg.decode(buf, { useTArray: true, maxResolutionInMP: 20, maxMemoryUsageInMB: 256 });
    return { width: img.width, height: img.height, data: img.data };
  }
  if (buf.length > 8 && buf[0] === 0x89 && buf[1] === 0x50 && buf[2] === 0x4e && buf[3] === 0x47) {
    // Reject decompression bombs from the IHDR header BEFORE decoding:
    // width/height are big-endian uint32 at bytes 16..24.
    if (buf.length >= 24) {
      const w = buf.readUInt32BE(16), h = buf.readUInt32BE(20);
      if (!w || !h || w > MAX_IMAGE_SIDE || h > MAX_IMAGE_SIDE) {
        const e = new Error('cover image is too large (max ' + MAX_IMAGE_SIDE + 'px per side)');
        e.code = 'invalid';
        throw e;
      }
    }
    const png = PNG.sync.read(buf);
    return { width: png.width, height: png.height, data: png.data };
  }
  const e = new Error('cover must be a JPEG or PNG image');
  e.code = 'invalid';
  throw e;
}
/* Center-crop square + bilinear resize to <=512 + JPEG encode. */
function processCover(buf) {
  const img = decodeImage(buf);
  if (!img.width || !img.height || img.width > MAX_IMAGE_SIDE || img.height > MAX_IMAGE_SIDE) {
    const e = new Error('cover image is too large (max ' + MAX_IMAGE_SIDE + 'px per side)');
    e.code = 'invalid';
    throw e;
  }
  const side = Math.min(img.width, img.height);
  const ox = Math.floor((img.width - side) / 2);
  const oy = Math.floor((img.height - side) / 2);
  const out = Math.min(COVER_SIZE, side);
  const data = new Uint8Array(out * out * 4);
  const scale = side / out;
  for (let y = 0; y < out; y++) {
    const sy = oy + (y + 0.5) * scale - 0.5;
    const y0 = Math.max(0, Math.floor(sy));
    const y1 = Math.min(img.height - 1, y0 + 1);
    const fy = Math.min(1, Math.max(0, sy - y0));
    for (let x = 0; x < out; x++) {
      const sx = ox + (x + 0.5) * scale - 0.5;
      const x0 = Math.max(0, Math.floor(sx));
      const x1 = Math.min(img.width - 1, x0 + 1);
      const fx = Math.min(1, Math.max(0, sx - x0));
      const di = (y * out + x) * 4;
      for (let ch = 0; ch < 3; ch++) {
        const p00 = img.data[(y0 * img.width + x0) * 4 + ch];
        const p10 = img.data[(y0 * img.width + x1) * 4 + ch];
        const p01 = img.data[(y1 * img.width + x0) * 4 + ch];
        const p11 = img.data[(y1 * img.width + x1) * 4 + ch];
        data[di + ch] = Math.round(
          (p00 * (1 - fx) + p10 * fx) * (1 - fy) + (p01 * (1 - fx) + p11 * fx) * fy);
      }
      data[di + 3] = 255;
    }
  }
  return jpeg.encode({ width: out, height: out, data }, 85).data;
}
function storeCover(key, buf) {
  fs.mkdirSync(COVER_DIR, { recursive: true });
  const jpg = processCover(buf);
  const tmp = coverFile(key) + '.tmp-' + process.pid;
  fs.writeFileSync(tmp, jpg);
  fs.renameSync(tmp, coverFile(key));
  return jpg.length;
}
function serveCover(res, key) {
  const file = coverFile(key);
  if (!fs.existsSync(file)) return sendError(res, 404, 'not_found', 'no custom cover');
  const data = fs.readFileSync(file);
  res.writeHead(200, {
    'Content-Type': 'image/jpeg',
    'Content-Length': data.length,
    // versioned URL (?v=) makes long caching safe
    'Cache-Control': 'private, max-age=86400',
  });
  res.end(data);
}


/* ---------------- Duet Stats (v11) ----------------
   Listening-together totals for Listen Together sessions, keyed by
   Navidrome username. Clients heartbeat ~every 30s (plus on join /
   track change) with the session code + member usernames; the server
   credits the elapsed time since the previous heartbeat for that
   pair/group, capped at DUET_CREDIT_CAP_SEC, only while playing.
   Dedupe: the "live" entry per (sessionCode, pair|group) is shared
   by every reporter, so two clients heartbeating the same session
   split the elapsed time between them instead of double-counting it,
   and a track's play is counted once per continuous run of that
   track in that session instance.
   Sessions: a pair/group counts one session per session instance —
   the first heartbeat/action for a code, and again only after
   DUET_SESSION_GAP_MS of silence for that code+pair/group (so a
   reused code much later counts as a new session, a reconnect does
   not). Heartbeats keep arriving while paused, so a long pause
   inside a session does not split it.
   Opt-out: per user, default enabled. If the reporter has opted
   out, nothing is credited. A pair is credited only when both of
   its members are enabled; a group only when every member is.
   Opting out stops future counting; past totals are kept (and still
   shown to the people in them). There is no public leaderboard:
   stats only ever return pairs/groups containing the requester.
   Trust model (residual): the reporter is authenticated and must be
   listed in members, members/track/action are validated and capped,
   and endpoints are rate-limited — but member usernames are still
   client-reported, so an authenticated household user could in
   principle fabricate together-time with another opted-in user.
   The relay's WS sessions carry display names only (no Navidrome
   auth), so there is no trustworthy server-side roster to check
   against without breaking self-hosted/test setups; opt-out is the
   hard stop. No credentials are stored or logged here. */
function duetInvalid(message) {
  const e = new Error(message);
  e.code = 'invalid';
  return e;
}
function duetEnabled(username) { return db.duet.settings[username] !== false; }
function duetRateLimited(username, kind, limit) {
  const key = username + '|' + kind;
  const t = Date.now();
  const arr = (duetRateBuckets.get(key) || []).filter((x) => t - x < 60000);
  arr.push(t);
  duetRateBuckets.set(key, arr);
  return arr.length > limit;
}
function cleanDuetCode(v) {
  const code = typeof v === 'string' ? v.trim().toUpperCase() : '';
  return /^[A-Z0-9][A-Z0-9-]{3,15}$/.test(code) ? code : '';
}
function cleanDuetMembers(body, reporter) {
  if (!body || !Array.isArray(body.members) ||
      body.members.length < 2 || body.members.length > DUET_MAX_MEMBERS) {
    throw duetInvalid('members must be an array of 2-' + DUET_MAX_MEMBERS + ' usernames');
  }
  const members = [];
  for (const raw of body.members) {
    const name = cleanStr(raw, 64);
    // '|' and control chars would corrupt live-entry keys / logs.
    if (!name || /[|\u0000-\u001f\u007f]/.test(name)) {
      throw duetInvalid('invalid member username');
    }
    if (!members.includes(name)) members.push(name);
  }
  if (members.length < 2) throw duetInvalid('members must contain at least 2 distinct usernames');
  if (!members.includes(reporter)) {
    throw duetInvalid('reporter must be one of the members');
  }
  return members;
}
function cleanDuetTrack(input) {
  if (input == null) return null;
  if (typeof input !== 'object' || Array.isArray(input)) {
    throw duetInvalid('track must be an object or null');
  }
  const id = cleanStr(typeof input.id === 'number' ? String(input.id) : input.id, 200);
  if (!/^[A-Za-z0-9._~:\-]+$/.test(id)) throw duetInvalid('invalid track id');
  return {
    id,
    title: cleanStr(input.title, 200) || 'Unknown',
    artist: cleanStr(input.artist, 200) || 'Unknown artist',
  };
}
function duetRecordFor(map, users, cap) {
  const sorted = users.slice().sort();
  const key = JSON.stringify(sorted);
  let rec = map[key];
  if (!rec) {
    if (Object.keys(map).length >= cap) return null; // storage bound; skip crediting
    rec = {
      users: sorted, secondsTogether: 0, sessions: 0,
      lastTogetherAt: null, tracks: {}, actions: {},
    };
    map[key] = rec;
  }
  if (!rec.tracks || typeof rec.tracks !== 'object') rec.tracks = {};
  if (!rec.actions || typeof rec.actions !== 'object') rec.actions = {};
  return { key, rec };
}
function duetActionsFor(rec, username) {
  if (!rec.actions[username]) {
    rec.actions[username] = {
      queue: 0, playNext: 0, skip: 0, pick: 0, play: 0, pause: 0, seek: 0,
    };
  }
  return rec.actions[username];
}
function duetCreditTrack(rec, track, seconds, plays) {
  if (!track) return;
  let entry = rec.tracks[track.id];
  if (!entry) {
    entry = { id: track.id, title: track.title, artist: track.artist, seconds: 0, plays: 0 };
    rec.tracks[track.id] = entry;
  }
  entry.title = track.title || entry.title;
  entry.artist = track.artist || entry.artist;
  entry.seconds += seconds || 0;
  entry.plays += plays || 0;
  const ids = Object.keys(rec.tracks);
  if (ids.length > DUET_MAX_TRACKS_PER_RECORD) {
    ids.sort((a, b) =>
      (rec.tracks[a].seconds + rec.tracks[a].plays * 60) -
      (rec.tracks[b].seconds + rec.tracks[b].plays * 60));
    for (const id of ids.slice(0, ids.length - DUET_MAX_TRACKS_PER_RECORD)) {
      delete rec.tracks[id];
    }
  }
}
/* Live entry for one (code, pair|group). A gap in reports longer
   than DUET_SESSION_GAP_MS starts a new session instance. */
function duetLiveFor(code, kind, recordKey, nowMs) {
  const liveKey = JSON.stringify([code, kind, recordKey]);
  let live = db.duet.live[liveKey];
  let isNewInstance = false;
  if (!live || nowMs - (live.lastSeenAt || 0) > DUET_SESSION_GAP_MS) {
    live = {
      lastHeartbeatAt: 0, lastSeenAt: nowMs,
      playing: false, track: null, playCounted: false,
    };
    db.duet.live[liveKey] = live;
    isNewInstance = true;
  }
  return { live, isNewInstance };
}
function duetPruneLive(nowMs) {
  const keys = Object.keys(db.duet.live);
  if (keys.length <= 1000) return;
  for (const k of keys) {
    if (nowMs - (db.duet.live[k].lastSeenAt || 0) > 30 * 24 * 3600 * 1000) {
      delete db.duet.live[k];
    }
  }
  const left = Object.keys(db.duet.live);
  if (left.length > 2000) {
    left.sort((a, b) => (db.duet.live[a].lastSeenAt || 0) - (db.duet.live[b].lastSeenAt || 0));
    for (const k of left.slice(0, left.length - 2000)) delete db.duet.live[k];
  }
}
/* Every pair in the session, plus the whole group when >2. A target
   is skipped when any of ITS members has opted out. */
function duetTargets(members) {
  const targets = [];
  for (let i = 0; i < members.length; i++) {
    for (let j = i + 1; j < members.length; j++) {
      const users = [members[i], members[j]];
      if (users.every(duetEnabled)) {
        targets.push({ kind: 'pair', users, map: db.duet.pairs, cap: DUET_MAX_PAIRS });
      }
    }
  }
  if (members.length > 2 && members.every(duetEnabled)) {
    targets.push({ kind: 'group', users: members.slice(), map: db.duet.groups, cap: DUET_MAX_GROUPS });
  }
  return targets;
}
function duetHeartbeat(username, body, nowMs) {
  nowMs = typeof nowMs === 'number' ? nowMs : Date.now();
  const code = cleanDuetCode(body && body.sessionCode);
  if (!code) throw duetInvalid('invalid sessionCode');
  const members = cleanDuetMembers(body, username);
  if (body.playing != null && typeof body.playing !== 'boolean') {
    throw duetInvalid('playing must be a boolean');
  }
  const playing = body.playing === true;
  const track = cleanDuetTrack(body.track);
  if (!duetEnabled(username)) return { ok: true, enabled: false, creditedSeconds: 0 };
  duetPruneLive(nowMs);
  let credited = 0;
  for (const target of duetTargets(members)) {
    const found = duetRecordFor(target.map, target.users, target.cap);
    if (!found) continue;
    const { rec } = found;
    const { live, isNewInstance } = duetLiveFor(code, target.kind, found.key, nowMs);
    if (isNewInstance) rec.sessions += 1;
    /* Credit the interval since the previous heartbeat, attributed
       to the track/state that was playing during it. The shared
       live entry is what dedupes multiple reporters. */
    let interval = 0;
    if (live.lastHeartbeatAt && live.playing) {
      interval = Math.min(Math.max((nowMs - live.lastHeartbeatAt) / 1000, 0),
        DUET_CREDIT_CAP_SEC);
    }
    if (interval > 0) {
      rec.secondsTogether += interval;
      duetCreditTrack(rec, live.track, interval, 0);
      credited = Math.max(credited, interval);
    }
    const prevTrackId = live.track ? live.track.id : null;
    if (!track || track.id !== prevTrackId) live.playCounted = false;
    if (playing && track && !live.playCounted) {
      duetCreditTrack(rec, track, 0, 1);
      live.playCounted = true;
    }
    live.lastHeartbeatAt = nowMs;
    live.lastSeenAt = nowMs;
    live.playing = playing;
    live.track = track;
    rec.lastTogetherAt = new Date(nowMs).toISOString();
  }
  return {
    ok: true, enabled: true,
    creditedSeconds: Math.round(credited * 1000) / 1000,
  };
}
function duetAction(username, body, nowMs) {
  nowMs = typeof nowMs === 'number' ? nowMs : Date.now();
  const code = cleanDuetCode(body && body.sessionCode);
  if (!code) throw duetInvalid('invalid sessionCode');
  const members = cleanDuetMembers(body, username);
  const field = DUET_ACTION_FIELDS[body && body.action];
  if (!field) throw duetInvalid('invalid action');
  if (body.track != null) cleanDuetTrack(body.track); // validate shape; not stored
  if (!duetEnabled(username)) return { ok: true, enabled: false };
  for (const target of duetTargets(members)) {
    const found = duetRecordFor(target.map, target.users, target.cap);
    if (!found) continue;
    const { rec } = found;
    const { live, isNewInstance } = duetLiveFor(code, target.kind, found.key, nowMs);
    if (isNewInstance) rec.sessions += 1;
    live.lastSeenAt = nowMs; // an action keeps the instance alive, steals no credit
    duetActionsFor(rec, username)[field] += 1;
    rec.lastTogetherAt = new Date(nowMs).toISOString();
  }
  return { ok: true, enabled: true };
}
function duetFormatRecord(rec, username) {
  const topTracks = Object.values(rec.tracks || {})
    .map((t) => ({
      id: t.id, title: t.title, artist: t.artist,
      seconds: Math.round(t.seconds || 0), plays: t.plays || 0,
    }))
    .sort((a, b) => (b.seconds - a.seconds) || (b.plays - a.plays))
    .slice(0, 10);
  const actions = {};
  for (const user of rec.users) {
    const a = (rec.actions && rec.actions[user]) || {};
    actions[user] = {
      queue: a.queue || 0, playNext: a.playNext || 0, skip: a.skip || 0,
      pick: a.pick || 0, play: a.play || 0, pause: a.pause || 0, seek: a.seek || 0,
    };
  }
  const out = {
    users: rec.users.slice(),
    secondsTogether: Math.round(rec.secondsTogether || 0),
    sessions: rec.sessions || 0,
    lastTogetherAt: rec.lastTogetherAt || null,
    topTracks,
    actions,
  };
  if (rec.users.length === 2) {
    out.other = rec.users[0] === username ? rec.users[1] : rec.users[0];
  }
  return out;
}
function duetStats(username) {
  const pairs = Object.values(db.duet.pairs)
    .filter((rec) => Array.isArray(rec.users) && rec.users.includes(username))
    .map((rec) => duetFormatRecord(rec, username))
    .sort((a, b) => b.secondsTogether - a.secondsTogether);
  const groups = Object.values(db.duet.groups)
    .filter((rec) => Array.isArray(rec.users) && rec.users.includes(username))
    .map((rec) => duetFormatRecord(rec, username))
    .sort((a, b) => b.secondsTogether - a.secondsTogether);
  /* Totals sum the pairs (group time is already inside each pair). */
  return {
    enabled: duetEnabled(username),
    username,
    pairs,
    groups,
    totals: {
      secondsTogether: pairs.reduce((n, p) => n + p.secondsTogether, 0),
      sessions: pairs.reduce((n, p) => n + p.sessions, 0),
    },
  };
}
function duetSetEnabled(username, enabled) {
  if (typeof enabled !== 'boolean') throw duetInvalid('enabled must be a boolean');
  db.duet.settings[username] = enabled;
  return { enabled };
}

/* ---------------- HTTP handler ---------------- */
async function handleShared(req, res) {
  const url = new URL(req.url, 'http://localhost');
  const parts = url.pathname.split('/').filter(Boolean); // ['shared','v1',...]
  const rest = parts.slice(2);
  const method = req.method || 'GET';
  const ip = (typeof req.headers['x-forwarded-for'] === 'string' &&
    req.headers['x-forwarded-for'].split(',')[0].trim()) ||
    req.socket.remoteAddress || 'unknown';

  // Same-origin only for browsers: a cross-origin Origin is rejected.
  // Native clients (Android) send no Origin and are fine.
  const origin = req.headers.origin;
  if (origin) {
    let originHost = '';
    try { originHost = new URL(origin).host; } catch (_) { originHost = 'invalid'; }
    if (originHost !== req.headers.host) {
      return sendError(res, 403, 'forbidden', 'cross-origin requests are not allowed');
    }
  }

  if (rest.length === 1 && rest[0] === 'health' && method === 'GET') {
    let download = null;
    try { download = await require('./download-api').downloadStatus(); } catch (_) {}
    return sendJson(res, 200, {
      ok: true, version: 1, sharedPlaylists: db.sharedPlaylists.length,
      radioStations: RADIO_STATIONS.length,
      duetPairs: Object.keys(db.duet.pairs).length,
      download,
    });
  }

  let username;
  try {
    if (authRateLimited(ip)) return sendError(res, 429, 'rate_limited', 'too many failed logins, slow down');
    username = await verifyAuth(req, url);
  } catch (e) {
    return sendError(res, 502, 'upstream', e.message);
  }
  if (!username) {
    noteAuthFailure(ip);
    return sendError(res, 401, 'unauthorized', 'missing or invalid Navidrome login');
  }

  try {
    /* /download/* — in-app downloader (download-api.js). Same auth as
       everything else here; slskd credentials never leave the server. */
    if (rest[0] === 'download') {
      return require('./download-api').handleDownload(req, res, {
        username, creds: credentialsFrom(req, url), rest: rest.slice(1),
      });
    }

    /* GET /me */
    if (rest.length === 1 && rest[0] === 'me' && method === 'GET') {
      return sendJson(res, 200, { username });
    }

    /* GET /radio */
    if (rest.length === 1 && rest[0] === 'radio' && method === 'GET') {
      return sendJson(res, 200, { stations: RADIO_STATIONS });
    }

    /* /duet/* — Duet Stats (see the duet section above for semantics) */
    if (rest.length === 2 && rest[0] === 'duet') {
      if (rest[1] === 'stats' && method === 'GET') {
        if (duetRateLimited(username, 'stats', 60)) {
          return sendError(res, 429, 'rate_limited', 'too many stats requests, slow down');
        }
        return sendJson(res, 200, duetStats(username));
      }
      if (rest[1] === 'settings' && method === 'PUT') {
        if (duetRateLimited(username, 'settings', 30)) {
          return sendError(res, 429, 'rate_limited', 'too many settings changes, slow down');
        }
        const body = await readJson(req, 4096);
        const result = duetSetEnabled(username, body.enabled);
        saveDb();
        return sendJson(res, 200, result);
      }
      if (rest[1] === 'heartbeat' && method === 'POST') {
        if (duetRateLimited(username, 'heartbeat', 120)) {
          return sendError(res, 429, 'rate_limited', 'too many heartbeats, slow down');
        }
        const body = await readJson(req, 16 * 1024);
        const result = duetHeartbeat(username, body, Date.now());
        saveDb();
        return sendJson(res, 200, result);
      }
      if (rest[1] === 'action' && method === 'POST') {
        if (duetRateLimited(username, 'action', 180)) {
          return sendError(res, 429, 'rate_limited', 'too many actions, slow down');
        }
        const body = await readJson(req, 16 * 1024);
        const result = duetAction(username, body, Date.now());
        saveDb();
        return sendJson(res, 200, result);
      }
    }

    /* /order — per-user playlist order + favorites */
    if (rest.length === 1 && rest[0] === 'order') {
      if (method === 'GET') {
        const o = db.orders[username] || { order: [], favorites: [] };
        return sendJson(res, 200, { order: o.order || [], favorites: o.favorites || [], updatedAt: o.updatedAt || null });
      }
      if (method === 'PUT') {
        const body = await readJson(req);
        const cleanList = (v) => Array.isArray(v)
          ? [...new Set(v.map((x) => cleanStr(x, 300)).filter(Boolean))].slice(0, 1000) : null;
        const order = cleanList(body.order);
        const favorites = cleanList(body.favorites == null ? [] : body.favorites);
        if (!order || !favorites) return sendError(res, 400, 'invalid', 'order and favorites must be arrays of playlist ids');
        db.orders[username] = { order, favorites, updatedAt: nowIso() };
        saveDb();
        return sendJson(res, 200, { order, favorites, updatedAt: db.orders[username].updatedAt });
      }
    }

    /* /playlist-covers[/:playlistId] — custom cover for a regular
       Navidrome playlist, keyed by its Navidrome playlist id. */
    if (rest[0] === 'playlist-covers') {
      if (rest.length === 1 && method === 'GET') {
        const covers = {};
        for (const [pid, meta] of Object.entries(db.playlistCovers)) {
          covers[pid] = {
            version: meta.version, updatedBy: meta.updatedBy, updatedAt: meta.updatedAt,
            coverUrl: '/shared/v1/playlist-covers/' + encodeURIComponent(pid) + '?v=' + meta.version,
          };
        }
        return sendJson(res, 200, { covers });
      }
      if (rest.length === 2) {
        const pid = cleanStr(decodeURIComponent(rest[1]), 300);
        if (!pid) return sendError(res, 400, 'invalid', 'missing playlist id');
        const key = playlistCoverKey(pid);
        if (method === 'GET') return serveCover(res, key);
        if (method === 'PUT') {
          const buf = await readBody(req, MAX_IMAGE);
          if (!buf.length) return sendError(res, 400, 'invalid', 'empty image body');
          if (!db.playlistCovers[pid] &&
              Object.keys(db.playlistCovers).length >= MAX_PLAYLIST_COVERS) {
            return sendError(res, 409, 'capacity', 'playlist cover limit reached');
          }
          storeCover(key, buf);
          const version = Date.now();
          db.playlistCovers[pid] = { version, updatedBy: username, updatedAt: nowIso() };
          saveDb();
          log('playlist cover set by', username);
          return sendJson(res, 200, {
            playlistId: pid, version,
            coverUrl: '/shared/v1/playlist-covers/' + encodeURIComponent(pid) + '?v=' + version,
          });
        }
        if (method === 'DELETE') {
          try { fs.unlinkSync(coverFile(key)); } catch (_) {}
          delete db.playlistCovers[pid];
          saveDb();
          return sendJson(res, 200, { playlistId: pid, deleted: true });
        }
      }
    }

    /* /shared-playlists... */
    if (rest[0] === 'shared-playlists') {
      if (rest.length === 1) {
        if (method === 'GET') {
          const playlists = db.sharedPlaylists
            .slice()
            .sort((a, b) => String(b.updatedAt).localeCompare(String(a.updatedAt)))
            .map(playlistSummary);
          return sendJson(res, 200, { playlists });
        }
        if (method === 'POST') {
          const body = await readJson(req);
          const name = cleanStr(body.name, MAX_NAME);
          if (!name) return sendError(res, 400, 'invalid', 'name is required');
          if (db.sharedPlaylists.length >= MAX_SHARED_PLAYLISTS) {
            return sendError(res, 409, 'capacity', 'shared playlist limit reached');
          }
          const p = {
            id: newId('sp_'), name, createdBy: username,
            createdAt: nowIso(), updatedAt: nowIso(), coverVersion: 0, songs: [],
          };
          if (Array.isArray(body.songs)) addSongs(p, body.songs, username);
          db.sharedPlaylists.push(p);
          saveDb();
          log('shared playlist created by', username, '(' + p.songs.length + ' songs)');
          return sendJson(res, 201, { playlist: playlistFull(p) });
        }
      }
      if (rest.length >= 2) {
        const p = findShared(cleanId(rest[1]));
        if (!p) return sendError(res, 404, 'not_found', 'shared playlist not found');
        if (rest.length === 2) {
          if (method === 'GET') return sendJson(res, 200, { playlist: playlistFull(p) });
          if (method === 'PATCH') {
            const body = await readJson(req);
            const name = cleanStr(body.name, MAX_NAME);
            if (!name) return sendError(res, 400, 'invalid', 'name is required');
            p.name = name;
            p.updatedAt = nowIso();
            saveDb();
            return sendJson(res, 200, { playlist: playlistFull(p) });
          }
          if (method === 'DELETE') {
            db.sharedPlaylists = db.sharedPlaylists.filter((x) => x.id !== p.id);
            try { fs.unlinkSync(coverFile(sharedCoverKey(p.id))); } catch (_) {}
            saveDb();
            log('shared playlist deleted by', username);
            return sendJson(res, 200, { id: p.id, deleted: true });
          }
        }
        if (rest.length === 3 && rest[2] === 'songs' && method === 'POST') {
          const body = await readJson(req);
          const input = Array.isArray(body.songs) ? body.songs
            : body.song ? [body.song] : null;
          if (!input || !input.length) {
            return sendError(res, 400, 'invalid', 'songs array is required');
          }
          if (input.length > MAX_SONGS_PER_ADD) {
            return sendError(res, 400, 'invalid', 'too many songs in one add (max ' + MAX_SONGS_PER_ADD + ')');
          }
          const result = addSongs(p, input, username);
          p.updatedAt = nowIso();
          saveDb();
          return sendJson(res, 200, {
            playlist: playlistFull(p), added: result.added, skipped: result.skipped,
          });
        }
        if (rest.length === 4 && rest[2] === 'songs' && method === 'DELETE') {
          const entryId = cleanId(rest[3]);
          const before = p.songs.length;
          p.songs = p.songs.filter((e) => e.entryId !== entryId);
          if (p.songs.length === before) {
            return sendError(res, 404, 'not_found', 'song entry not found');
          }
          p.updatedAt = nowIso();
          saveDb();
          return sendJson(res, 200, { playlist: playlistFull(p) });
        }
        if (rest.length === 3 && rest[2] === 'order' && method === 'PUT') {
          const body = await readJson(req);
          const entryIds = Array.isArray(body.entryIds) ? body.entryIds.map((x) => cleanId(x)) : null;
          if (!entryIds || entryIds.length !== p.songs.length ||
              new Set(entryIds).size !== entryIds.length ||
              !entryIds.every((id) => p.songs.some((e) => e.entryId === id))) {
            return sendError(res, 400, 'invalid', 'entryIds must be a permutation of the current entries');
          }
          const byId = new Map(p.songs.map((e) => [e.entryId, e]));
          p.songs = entryIds.map((id) => byId.get(id));
          p.updatedAt = nowIso();
          saveDb();
          return sendJson(res, 200, { playlist: playlistFull(p) });
        }
        if (rest.length === 3 && rest[2] === 'cover') {
          const key = sharedCoverKey(p.id);
          if (method === 'GET') return serveCover(res, key);
          if (method === 'PUT') {
            const buf = await readBody(req, MAX_IMAGE);
            if (!buf.length) return sendError(res, 400, 'invalid', 'empty image body');
            storeCover(key, buf);
            p.coverVersion = Date.now();
            p.updatedAt = nowIso();
            saveDb();
            log('shared playlist cover set by', username);
            return sendJson(res, 200, { playlist: playlistFull(p) });
          }
          if (method === 'DELETE') {
            try { fs.unlinkSync(coverFile(key)); } catch (_) {}
            p.coverVersion = 0;
            p.updatedAt = nowIso();
            saveDb();
            return sendJson(res, 200, { playlist: playlistFull(p) });
          }
        }
      }
    }

    return sendError(res, 404, 'not_found', 'unknown endpoint');
  } catch (e) {
    if (e.code === 'too_large') return sendError(res, 413, 'too_large', 'request body too large');
    if (e.code === 'invalid') return sendError(res, 400, 'invalid', e.message);
    log('handler error:', e.message);
    return sendError(res, 500, 'server_error', 'server error');
  }
}

/* Adds songs, skipping ones already in the playlist (first adder keeps
   the who-added credit). Returns counts. */
function addSongs(p, input, username) {
  let added = 0, skipped = 0;
  const present = new Set(p.songs.map((e) => e.song.id));
  for (const raw of input) {
    const song = cleanSong(raw);
    if (!song || present.has(song.id) || p.songs.length >= MAX_PLAYLIST_SONGS) {
      skipped++;
      continue;
    }
    present.add(song.id);
    p.songs.push({ entryId: newId('e_'), song, addedBy: username, addedAt: nowIso() });
    added++;
  }
  return { added, skipped };
}

/* Used by download-api.js after a downloaded song lands in Navidrome:
   add it to a shared playlist with who-added credit. Returns
   {added, skipped} or null when the playlist does not exist. */
function sharedPlaylistExists(id) { return !!findShared(cleanId(id)); }
function addToSharedPlaylist(id, songMeta, username) {
  const p = findShared(cleanId(id));
  if (!p) return null;
  const result = addSongs(p, [songMeta], username);
  p.updatedAt = nowIso();
  saveDb();
  return result;
}

module.exports = {
  handleShared, RADIO_STATIONS, sharedPlaylistExists, addToSharedPlaylist,
  _internals: {
    processCover, cleanSong, addSongs,
    duetHeartbeat, duetAction, duetStats, duetSetEnabled, duetEnabled,
    _db: () => db,
  },
};
