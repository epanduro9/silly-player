// In-app music downloader backend (Soulseek via slskd + YouTube via
// yt-dlp fallback), served under /shared/v1/download/* by the relay
// process. Auth is handled by shared-api.js (Navidrome token/salt
// verified against /rest/ping) before this handler is called; the
// authenticated username arrives as ctx.username. slskd credentials
// live only in this process's environment and are never returned.
//
// Configuration (env; feature disables itself gracefully when
// unconfigured so public self-hosters can opt in):
//   DOWNLOAD_ENABLED          'false' hard-disables (default: on when
//                             Soulseek and/or YouTube is configured)
//   SLSKD_URL                 e.g. http://host.docker.internal:5030
//   SLSKD_API_KEY             slskd web API key (server-side only)
//   YTDLP_ENABLED             'false' disables the YouTube fallback
//                             (DOWNLOAD_YOUTUBE_ENABLED also accepted)
//   YTDLP_PATH / FFMPEG_PATH / FFPROBE_PATH   binary overrides
//   MUSIC_DIR                 library root the relay files into (/music)
//   DOWNLOADS_DIR             slskd completed-downloads dir as seen by
//                             the relay (/downloads)
//   DOWNLOAD_STAGING_DIR      scratch dir (default DATA_DIR/download-staging)
//   DOWNLOAD_MIN_BITRATE_KBPS quality floor for lossy files (192)
//   DOWNLOAD_MAX_CONCURRENT   simultaneous jobs (2)
//   DOWNLOAD_SEARCH_TIMEOUT_MS Soulseek search collection window (30000)
//   DOWNLOAD_JOB_TIMEOUT_MS   per-job download timeout (30 min)
//   NAVIDROME_URL             same instance shared-api verifies against
//   NAVIDROME_ADMIN_USER/_TOKEN/_SALT  optional: used only to trigger
//                             startScan after filing (regular users may
//                             not be allowed to scan). Without it the
//                             requesting user's token is used, held in
//                             memory for the job's lifetime only and
//                             never persisted or logged.
//
// Filing is beets-safe by construction: this module NEVER runs beets
// (a partial-album `beet import` with duplicate_action: remove would
// delete existing library tracks). A finished single track is tagged
// (only missing fields are filled), moved directly into
// MUSIC_DIR/<Artist>/<Album>/<Title>.<ext>, and Navidrome is asked to
// rescan. Existing files are never overwritten.
'use strict';
const fs = require('fs');
const path = require('path');
const crypto = require('crypto');
const { spawn, spawnSync } = require('child_process');

const NAVIDROME_URL = (process.env.NAVIDROME_URL || 'http://localhost:4533').replace(/\/+$/, '');
const DATA_DIR = process.env.DATA_DIR || path.join(__dirname, 'data');
const MUSIC_DIR = process.env.MUSIC_DIR || '/music';
const DOWNLOADS_DIR = process.env.DOWNLOADS_DIR || '/downloads';
const STAGING_DIR = process.env.DOWNLOAD_STAGING_DIR || path.join(DATA_DIR, 'download-staging');
const JOBS_FILE = path.join(DATA_DIR, 'download-jobs.json');
const SLSKD_URL = (process.env.SLSKD_URL || '').replace(/\/+$/, '');
const SLSKD_API_KEY = process.env.SLSKD_API_KEY || process.env.SLSKD_KEY || '';
const MIN_BITRATE = Math.max(0, parseInt(process.env.DOWNLOAD_MIN_BITRATE_KBPS || '192', 10) || 192);
const MAX_CONCURRENT = Math.min(8, Math.max(1, parseInt(process.env.DOWNLOAD_MAX_CONCURRENT || '2', 10) || 2));
const SEARCH_TIMEOUT_MS = Math.min(120000, Math.max(3000,
  parseInt(process.env.DOWNLOAD_SEARCH_TIMEOUT_MS || '30000', 10) || 30000));
const JOB_TIMEOUT_MS = Math.max(60000,
  parseInt(process.env.DOWNLOAD_JOB_TIMEOUT_MS || String(30 * 60 * 1000), 10) || 30 * 60 * 1000);
const YTDLP_PATH = process.env.YTDLP_PATH || 'yt-dlp';
const FFMPEG_PATH = process.env.FFMPEG_PATH || 'ffmpeg';
const FFPROBE_PATH = process.env.FFPROBE_PATH || 'ffprobe';
const MAX_RESULTS = 100;
const MAX_JOBS_KEPT = 200;
const RESULT_TTL_MS = 30 * 60 * 1000;
const AUDIO_EXTS = new Set(['flac', 'mp3', 'm4a', 'aac', 'ogg', 'opus', 'wav', 'aiff', 'alac', 'wma']);
const LOSSLESS_EXTS = new Set(['flac', 'alac', 'wav', 'aiff']);

function log(...a) { console.log(new Date().toISOString(), '[download]', ...a); }
function nowIso() { return new Date().toISOString(); }
function newId(prefix) { return prefix + crypto.randomBytes(9).toString('base64url'); }
function cleanStr(v, max) { return typeof v === 'string' ? v.trim().slice(0, max || 300) : ''; }

/* ---------------- error codes (DL-xxx) ---------------- */
const DL = {
  DISABLED: ['DL-001', 503, 'download_disabled'],
  INVALID: ['DL-002', 400, 'invalid_request'],
  SOULSEEK: ['DL-003', 502, 'soulseek_unavailable'],
  QUALITY: ['DL-004', 422, 'quality_below_floor'],
  RESULT_EXPIRED: ['DL-005', 404, 'result_expired'],
  YOUTUBE: ['DL-006', 502, 'youtube_unavailable'],
  DOWNLOAD_FAILED: ['DL-007', 502, 'download_failed'],
  FILING: ['DL-008', 500, 'filing_failed'],
  LOCKED: ['DL-009', 422, 'locked_file'],
  DUPLICATE: ['DL-010', 409, 'already_in_library'],
  FORBIDDEN: ['DL-011', 403, 'forbidden'],
  INTERRUPTED: ['DL-012', 500, 'interrupted'],
  RATE_LIMITED: ['DL-013', 429, 'rate_limited'],
  JOB_NOT_FOUND: ['DL-014', 404, 'job_not_found'],
  SCAN_PENDING: ['DL-015', 200, 'scan_or_playlist_pending'], // warning only
  TIMEOUT: ['DL-016', 504, 'timeout'],
  QUEUE_FULL: ['DL-018', 429, 'queue_full'],
};
class DlError extends Error {
  constructor(kind, message) {
    const [code, status, name] = DL[kind] || DL.INVALID;
    super(message || name);
    this.code = code; this.status = status; this.name2 = name; this.kind = kind;
  }
}
function errObj(e) {
  if (e instanceof DlError) return { code: e.code, name: e.name2, message: e.message };
  return { code: 'DL-008', name: 'server_error', message: 'server error' };
}
function sendJson(res, status, obj) {
  const body = JSON.stringify(obj);
  res.writeHead(status, {
    'Content-Type': 'application/json',
    'Content-Length': Buffer.byteLength(body),
    'Cache-Control': 'no-store',
  });
  res.end(body);
}
function sendDlError(res, e) {
  const o = errObj(e);
  sendJson(res, e instanceof DlError ? e.status : 500, { error: o });
}
function readJson(req, limit) {
  return new Promise((resolve, reject) => {
    const chunks = []; let size = 0; let settled = false;
    req.on('data', (c) => {
      if (settled) return;
      size += c.length;
      if (size > (limit || 64 * 1024)) {
        settled = true;
        reject(new DlError('INVALID', 'request body too large'));
        return;
      }
      chunks.push(c);
    });
    req.on('end', () => {
      if (settled) return;
      const buf = Buffer.concat(chunks);
      if (!buf.length) return resolve({});
      try { resolve(JSON.parse(buf.toString('utf8'))); }
      catch (_) { reject(new DlError('INVALID', 'invalid JSON')); }
    });
    req.on('error', reject);
  });
}

/* ---------------- config / feature detection ---------------- */
function soulseekConfigured() { return !!(SLSKD_URL && SLSKD_API_KEY); }
let ytdlpCache = null; // {available, version}
function ytdlpInfo() {
  if (ytdlpCache) return ytdlpCache;
  const envOff = process.env.YTDLP_ENABLED === 'false' ||
    process.env.DOWNLOAD_YOUTUBE_ENABLED === 'false';
  if (envOff) { ytdlpCache = { available: false, version: null, disabledByEnv: true }; return ytdlpCache; }
  try {
    const r = spawnSync(YTDLP_PATH, ['--version'], { timeout: 10000, encoding: 'utf8' });
    const version = (r.stdout || '').trim().split('\n')[0] || null;
    ytdlpCache = { available: r.status === 0 && !!version, version };
  } catch (_) { ytdlpCache = { available: false, version: null }; }
  return ytdlpCache;
}
function downloadEnabled() {
  if (process.env.DOWNLOAD_ENABLED === 'false') return false;
  return soulseekConfigured() || ytdlpInfo().available;
}
function requireEnabled() {
  if (!downloadEnabled()) {
    throw new DlError('DISABLED',
      'downloads are not configured on this server (set SLSKD_URL + SLSKD_API_KEY, or enable yt-dlp)');
  }
}
let slskdStatusCache = { at: 0, connected: null };
async function soulseekConnected() {
  if (!soulseekConfigured()) return null;
  if (Date.now() - slskdStatusCache.at < 30000) return slskdStatusCache.connected;
  let connected = false;
  try {
    const r = await slskdFetch('/server', { timeoutMs: 3000 });
    connected = !!(r && (r.isConnected || r.isConnecting));
  } catch (_) { connected = false; }
  slskdStatusCache = { at: Date.now(), connected };
  return connected;
}
async function downloadStatus() {
  const yt = ytdlpInfo();
  let musicWritable = false;
  try { fs.accessSync(MUSIC_DIR, fs.constants.W_OK); musicWritable = true; } catch (_) {}
  return {
    enabled: downloadEnabled(),
    soulseek: { configured: soulseekConfigured(), connected: await soulseekConnected() },
    youtube: { enabled: yt.available, version: yt.version },
    qualityFloorKbps: MIN_BITRATE,
    maxConcurrent: MAX_CONCURRENT,
    musicDirWritable: musicWritable,
    activeJobs: jobs.filter((j) => ACTIVE_STATES.has(j.status)).length,
    queuedJobs: jobs.filter((j) => j.status === 'queued').length,
  };
}

/* ---------------- rate limits (per user) ---------------- */
const rateBuckets = new Map();
function rateLimited(username, kind, limit) {
  const key = username + '|' + kind;
  const t = Date.now();
  const arr = (rateBuckets.get(key) || []).filter((x) => t - x < 60000);
  arr.push(t);
  rateBuckets.set(key, arr);
  return arr.length > limit;
}
setInterval(() => {
  const t = Date.now();
  for (const [k, arr] of rateBuckets) {
    const kept = arr.filter((x) => t - x < 60000);
    if (kept.length) rateBuckets.set(k, kept); else rateBuckets.delete(k);
  }
  for (const [k, v] of resultCache) if (t > v.expiresAt) resultCache.delete(k);
  for (const [k, v] of searchSessions) if (t - v.createdAt > RESULT_TTL_MS) searchSessions.delete(k);
}, 60000).unref();

/* ---------------- text helpers ---------------- */
function normalizeText(s) {
  return String(s || '')
    .normalize('NFD').replace(/[\u0300-\u036f]/g, '')
    .toLowerCase().replace(/[^a-z0-9]+/g, ' ').trim().replace(/\s+/g, ' ');
}
function tokens(s) { return normalizeText(s).split(' ').filter((t) => t.length > 1); }
function stripQualityTags(s) {
  return String(s || '')
    .replace(/\[[^\]]*\]/g, ' ')
    .replace(/\((?:official[^)]*|lyrics?|audio|video|hd|hq|4k|remaster(?:ed)?[^)]*|explicit|clean)\)/gi, ' ')
    .replace(/\b(?:flac|mp3|320\s?kbps|256\s?kbps|192\s?kbps|lossless|24[-\s]?bit|16[-\s]?bit|44\.1\s?khz|48\s?khz)\b/gi, ' ')
    .replace(/\s+/g, ' ').trim();
}
/* Guess artist/title from a remote filename or a "Artist - Title" string. */
function guessArtistTitle(rawName, fallbackArtist) {
  let stem = String(rawName || '').replace(/\\/g, '/').split('/').pop() || '';
  stem = stem.replace(/\.[a-z0-9]{2,5}$/i, '');
  stem = stripQualityTags(stem.replace(/_/g, ' '));
  // Track number: "01. Title", "01 - Title", "01 Title" (leading zero
  // only for the bare-space form, so "7 Years" / "99 Problems" survive).
  stem = stem.replace(/^\s*(?:\d{1,3}\s*[.\-–—)]\s*|0\d\s+)/, '').trim();
  const parts = stem.split(/\s+[-–—]\s+/).map((p) => p.trim()).filter(Boolean);
  if (parts.length >= 2) {
    // "01 - Artist - Title" already lost the number above; if the first
    // part is still purely numeric it was a disc/track marker.
    const usable = /^\d+$/.test(parts[0]) && parts.length > 2 ? parts.slice(1) : parts;
    return { artist: usable[0], title: usable.slice(1).join(' - ') };
  }
  return { artist: fallbackArtist || '', title: stem };
}
function sanitizeComponent(s, fallback) {
  let out = String(s || '')
    .replace(/[/\\:*?"<>|\u0000-\u001f\u007f]/g, ' ')
    .replace(/\s+/g, ' ').trim()
    .replace(/[. ]+$/, '')
    .slice(0, 120).trim();
  if (!out || out === '.' || out === '..') out = fallback || 'Unknown';
  return out;
}
function extOf(filename) {
  const m = String(filename || '').toLowerCase().match(/\.([a-z0-9]+)$/);
  return m ? m[1] : '';
}

/* ---------------- link metadata (oEmbed / official APIs only) ---------------- */
function parseLink(link) {
  let u;
  try { u = new URL(String(link || '').trim()); } catch (_) { return null; }
  if (u.protocol !== 'https:' && u.protocol !== 'http:') return null;
  const host = u.hostname.toLowerCase().replace(/^www\./, '');
  if (host === 'youtube.com' || host === 'm.youtube.com' || host === 'music.youtube.com' ||
      host === 'youtu.be' || host === 'youtube-nocookie.com') {
    return { source: 'youtube', url: u.toString() };
  }
  if (host === 'open.spotify.com' || host === 'spotify.link') {
    return { source: 'spotify', url: u.toString() };
  }
  if (host === 'music.apple.com' || host === 'itunes.apple.com') {
    return { source: 'apple', url: u.toString(), parsed: u };
  }
  return { source: 'unsupported', url: u.toString() };
}
async function fetchJson(url, timeoutMs) {
  const resp = await fetch(url, {
    signal: AbortSignal.timeout(timeoutMs || 10000),
    headers: { 'User-Agent': 'SillyPlayerRelay/1.0 (+download metadata)' },
  });
  if (!resp.ok) throw new Error('HTTP ' + resp.status);
  return resp.json();
}
function cleanVideoTitle(title) {
  return stripQualityTags(String(title || '')
    .replace(/\((?:official\s*)?(?:music\s*)?(?:video|audio|lyric video|visualizer)\)/gi, ' ')
    .replace(/\[(?:official\s*)?(?:music\s*)?(?:video|audio|lyric video|visualizer)\]/gi, ' ')
    .replace(/\b(?:official\s+(?:music\s+)?(?:video|audio))\b/gi, ' '));
}
async function metadataFromLink(link) {
  const info = parseLink(link);
  if (!info || info.source === 'unsupported') {
    throw new DlError('INVALID',
      'unsupported link — paste a YouTube, Spotify or Apple Music track link, or search by name');
  }
  try {
    if (info.source === 'youtube') {
      const o = await fetchJson('https://www.youtube.com/oembed?format=json&url=' +
        encodeURIComponent(info.url));
      const author = cleanStr(o.author_name, 200).replace(/\s*-\s*Topic$/i, '');
      const rawTitle = cleanVideoTitle(o.title);
      const guess = guessArtistTitle(rawTitle, '');
      const isTopic = /-\s*Topic$/i.test(String(o.author_name || ''));
      return {
        source: 'youtube', link: info.url,
        title: isTopic ? rawTitle : (guess.title || rawTitle),
        artist: isTopic ? author : (guess.artist || author),
        album: '', durationSec: null,
        coverUrl: cleanStr(o.thumbnail_url, 500) || null,
      };
    }
    if (info.source === 'spotify') {
      const o = await fetchJson('https://open.spotify.com/oembed?url=' +
        encodeURIComponent(info.url));
      const author = cleanStr(o.author_name, 200);
      const guess = guessArtistTitle(cleanStr(o.title, 300), '');
      return {
        source: 'spotify', link: info.url,
        title: guess.title || cleanStr(o.title, 300),
        artist: (author && !/^spotify$/i.test(author)) ? author : (guess.artist || ''),
        album: '', durationSec: null,
        coverUrl: cleanStr(o.thumbnail_url, 500) || null,
      };
    }
    // Apple Music: official iTunes Lookup API by track id.
    const u = info.parsed;
    let id = u.searchParams.get('i') || '';
    if (!id) {
      const m = u.pathname.match(/\/(\d+)\/?$/);
      if (m) id = m[1];
    }
    if (!/^\d+$/.test(id)) {
      throw new DlError('INVALID', 'could not find a track id in that Apple Music link');
    }
    const data = await fetchJson('https://itunes.apple.com/lookup?id=' + id);
    const track = (data.results || []).find((r) => r.wrapperType === 'track') ||
      (data.results || [])[0];
    if (!track) throw new DlError('INVALID', 'Apple Music track not found');
    return {
      source: 'apple', link: info.url,
      title: cleanStr(track.trackName, 300),
      artist: cleanStr(track.artistName, 200),
      album: cleanStr(track.collectionName, 300),
      durationSec: track.trackTimeMillis ? Math.round(track.trackTimeMillis / 1000) : null,
      coverUrl: track.artworkUrl100
        ? String(track.artworkUrl100).replace(/\/\d+x\d+bb\./, '/600x600bb.') : null,
    };
  } catch (e) {
    if (e instanceof DlError) throw e;
    throw new DlError('INVALID', 'could not read that link (' + e.message + ') — try searching by name');
  }
}
function searchQueryFromMetadata(meta) {
  const artist = cleanStr(meta.artist, 200).replace(/\s*(?:feat\.?|ft\.?|featuring)\s+.*$/i, '');
  const title = cleanStr(meta.title, 300)
    .replace(/\s*\((?:feat\.?|ft\.?|featuring)[^)]*\)/i, '');
  return (artist + ' ' + title).trim();
}

/* ---------------- Navidrome (duplicate check / scan / find) ---------------- */
function subsonicUrl(endpoint, creds, params) {
  const q = new URLSearchParams(Object.assign({
    u: creds.user, t: creds.token, s: creds.salt,
    v: '1.16.1', c: 'SillyPlayerDownload', f: 'json',
  }, params || {}));
  return NAVIDROME_URL + '/rest/' + endpoint + '?' + q.toString();
}
async function subsonic(endpoint, creds, params, timeoutMs) {
  const resp = await fetch(subsonicUrl(endpoint, creds, params),
    { signal: AbortSignal.timeout(timeoutMs || 10000) });
  const json = await resp.json();
  const body = json && json['subsonic-response'];
  if (!body || body.status !== 'ok') {
    const msg = (body && body.error && body.error.message) || ('HTTP ' + resp.status);
    throw new Error(msg);
  }
  return body;
}
function songMatchesMeta(song, title, artist) {
  const st = normalizeText(song.title), tt = normalizeText(title);
  if (!st || !tt) return false;
  const titleOk = st === tt || st.includes(tt) || tt.includes(st);
  if (!titleOk) return false;
  if (!artist) return true;
  const sa = normalizeText(song.artist), ta = normalizeText(artist);
  return sa === ta || sa.includes(ta) || ta.includes(sa) ||
    tokens(artist).some((t) => sa.includes(t));
}
async function libraryMatches(creds, query, title, artist) {
  try {
    const body = await subsonic('search3', creds, {
      query: query || ((artist || '') + ' ' + (title || '')).trim(),
      songCount: '20', albumCount: '0', artistCount: '0',
    });
    const songs = (body.searchResult3 && body.searchResult3.song) || [];
    return songs
      .filter((s) => !title || songMatchesMeta(s, title, artist))
      .map((s) => ({
        id: String(s.id), title: s.title || '', artist: s.artist || '',
        album: s.album || '', albumId: s.albumId ? String(s.albumId) : null,
        artistId: s.artistId ? String(s.artistId) : null,
        coverArt: s.coverArt || null,
        duration: s.duration || null, suffix: s.suffix || null,
        bitRate: s.bitRate || null, track: s.track || null, year: s.year || null,
        genre: s.genre || null,
      }));
  } catch (_) {
    return null; // duplicate check unavailable; caller decides
  }
}
async function triggerScan(creds) {
  const admin = (process.env.NAVIDROME_ADMIN_USER && process.env.NAVIDROME_ADMIN_TOKEN &&
    process.env.NAVIDROME_ADMIN_SALT)
    ? { user: process.env.NAVIDROME_ADMIN_USER, token: process.env.NAVIDROME_ADMIN_TOKEN,
        salt: process.env.NAVIDROME_ADMIN_SALT }
    : creds;
  if (!admin || !admin.user) return false;
  try { await subsonic('startScan', admin, {}, 15000); return true; }
  catch (_) { return false; } // non-admin users: Navidrome watcher/schedule still picks it up
}

/* ---------------- slskd client ---------------- */
async function slskdFetch(pathname, opts) {
  opts = opts || {};
  if (!soulseekConfigured()) throw new DlError('SOULSEEK', 'Soulseek is not configured on this server');
  let resp;
  try {
    resp = await fetch(SLSKD_URL + '/api/v0' + pathname, {
      method: opts.method || 'GET',
      headers: Object.assign(
        { 'X-API-Key': SLSKD_API_KEY, Accept: 'application/json' },
        opts.body !== undefined ? { 'Content-Type': 'application/json' } : {}),
      body: opts.body !== undefined ? JSON.stringify(opts.body) : undefined,
      signal: AbortSignal.timeout(opts.timeoutMs || 20000),
    });
  } catch (e) {
    throw new DlError('SOULSEEK', 'could not reach Soulseek (slskd): ' + e.message);
  }
  const text = await resp.text();
  if (!resp.ok) {
    throw new DlError('SOULSEEK',
      'Soulseek (slskd) returned HTTP ' + resp.status + (resp.status === 401 || resp.status === 403
        ? ' — check the server API key' : ''));
  }
  if (!text) return null;
  try { return JSON.parse(text); } catch (_) { return null; }
}
const resultCache = new Map(); // resultId -> {result, meta, expiresAt}
const searchSessions = new Map(); // searchId -> {slskdId, query, meta, createdAt}

function qualityOf(file) {
  const ext = extOf(file.filename);
  const lossless = LOSSLESS_EXTS.has(ext);
  let bitrate = Number(file.bitRate) || null;
  if (!bitrate && !lossless && file.length && file.size) {
    bitrate = Math.round((file.size * 8) / file.length / 1000);
  }
  const belowFloor = !lossless && bitrate !== null && bitrate < MIN_BITRATE;
  return { ext, lossless, bitrateKbps: bitrate, belowFloor };
}
function scoreResult(file, resp, query, meta) {
  const q = qualityOf(file);
  const hay = normalizeText(String(file.filename || '').replace(/\\/g, ' '));
  const qTokens = tokens(query);
  const covered = qTokens.length
    ? qTokens.filter((t) => hay.includes(t)).length / qTokens.length : 0;
  let score = covered * 50;
  if (meta && meta.title && hay.includes(normalizeText(meta.title))) score += 10;
  if (q.ext === 'flac' || q.ext === 'alac') score += 20;
  else if (q.lossless) score += 12;
  else if (q.bitrateKbps >= 320) score += 12;
  else if (q.bitrateKbps >= 256) score += 10;
  else if (q.bitrateKbps >= MIN_BITRATE) score += 6;
  else if (q.bitrateKbps) score -= 10;
  if (resp.hasFreeUploadSlot) score += 10;
  const queue = Number(resp.queueLength) || 0;
  if (queue > 0) score -= Math.min(10, queue);
  const speed = Number(resp.uploadSpeed) || 0;
  if (speed > 0) score += Math.min(5, speed / (1024 * 1024));
  if (meta && meta.durationSec && file.length) {
    const diff = Math.abs(file.length - meta.durationSec);
    if (diff <= 3) score += 10;
    else if (diff <= 10) score += 4;
    else if (diff > 30) score -= 8;
  }
  return Math.max(0, Math.min(100, Math.round(score)));
}
function shapeResults(responses, query, meta, library) {
  const results = [];
  let lockedCount = 0, fileCount = 0;
  for (const resp of responses || []) {
    const files = Array.isArray(resp.files) ? resp.files : [];
    lockedCount += Array.isArray(resp.lockedFiles) ? resp.lockedFiles.length : 0;
    for (const file of files) {
      fileCount++;
      const ext = extOf(file.filename);
      if (!AUDIO_EXTS.has(ext)) continue;
      if (file.isLocked) { lockedCount++; continue; }
      const q = qualityOf(file);
      const remotePath = String(file.filename || '');
      const basename = remotePath.replace(/\\/g, '/').split('/').pop();
      const dirParts = remotePath.replace(/\\/g, '/').split('/').filter(Boolean);
      const directory = dirParts.length > 1 ? dirParts[dirParts.length - 2] : '';
      const guess = guessArtistTitle(basename, meta ? meta.artist : '');
      if (!guess.artist && query) {
        // Plain "Artist Title" query: whatever query words are not in
        // the guessed title are probably the artist.
        const titleTokens = new Set(tokens(guess.title));
        const rest = String(query).split(/\s+/)
          .filter((w) => w && !titleTokens.has(normalizeText(w)));
        if (rest.length && rest.length <= 4) guess.artist = rest.join(' ');
      }
      const inLibrary = !!(library && library.some((s) =>
        songMatchesMeta(s, guess.title, guess.artist || (meta && meta.artist))));
      const result = {
        resultId: newId('r_'),
        filename: basename,
        directory,
        remotePath,
        username: resp.username || '',
        sizeBytes: Number(file.size) || 0,
        format: ext,
        lossless: q.lossless,
        bitrateKbps: q.bitrateKbps,
        bitDepth: Number(file.bitDepth) || null,
        sampleRate: Number(file.sampleRate) || null,
        durationSec: Number(file.length) || null,
        hasFreeUploadSlot: !!resp.hasFreeUploadSlot,
        queueLength: Number(resp.queueLength) || 0,
        uploadSpeedBps: Number(resp.uploadSpeed) || null,
        titleGuess: guess.title,
        artistGuess: guess.artist,
        score: scoreResult(file, resp, query, meta),
        qualityOk: q.belowFloor ? false : (q.lossless || q.bitrateKbps ? true : null),
        belowQualityFloor: q.belowFloor,
        alreadyInLibrary: inLibrary,
      };
      resultCache.set(result.resultId, {
        result, meta: meta || null, query, expiresAt: Date.now() + RESULT_TTL_MS,
      });
      results.push(result);
    }
  }
  // FLAC/lossless first, then likely-match score.
  results.sort((a, b) =>
    (Number(b.lossless) - Number(a.lossless)) || (b.score - a.score) ||
    ((b.bitrateKbps || 0) - (a.bitrateKbps || 0)));
  const trimmed = results.slice(0, MAX_RESULTS);
  // Group by normalized song guess so the UI can collapse duplicates.
  const groupMap = new Map();
  for (const r of trimmed) {
    const key = normalizeText(r.artistGuess + ' ' + r.titleGuess) || r.resultId;
    if (!groupMap.has(key)) {
      groupMap.set(key, {
        key, titleGuess: r.titleGuess, artistGuess: r.artistGuess,
        bestResultId: r.resultId, alreadyInLibrary: r.alreadyInLibrary,
        results: [],
      });
    }
    const g = groupMap.get(key);
    g.results.push(r);
    if (r.alreadyInLibrary) g.alreadyInLibrary = true;
  }
  return {
    results: trimmed,
    groups: [...groupMap.values()],
    stats: {
      responses: (responses || []).length, files: fileCount,
      lockedFiles: lockedCount, returned: trimmed.length,
    },
  };
}
async function soulseekSearch(query, meta, library, waitMs) {
  const created = await slskdFetch('/searches', {
    method: 'POST',
    body: { searchText: query, fileLimit: 10000, responseLimit: 200 },
    timeoutMs: 20000,
  });
  const slskdId = created && created.id;
  if (!slskdId) throw new DlError('SOULSEEK', 'Soulseek search could not be started');
  const searchId = newId('s_');
  searchSessions.set(searchId, { slskdId, query, meta: meta || null, createdAt: Date.now() });
  const deadline = Date.now() + (waitMs || SEARCH_TIMEOUT_MS);
  let state = 'InProgress';
  while (Date.now() < deadline) {
    await sleep(1500);
    try {
      const st = await slskdFetch('/searches/' + encodeURIComponent(slskdId),
        { timeoutMs: 10000 });
      state = (st && st.state) || state;
      if (/completed|timedout|cancelled/i.test(String(state))) break;
    } catch (_) { break; }
  }
  const responses = await slskdFetch(
    '/searches/' + encodeURIComponent(slskdId) + '/responses', { timeoutMs: 20000 });
  const shaped = shapeResults(responses, query, meta, library);
  return Object.assign({ searchId, soulseekState: state }, shaped);
}
function sleep(ms) { return new Promise((r) => setTimeout(r, ms)); }

/* ---------------- jobs ---------------- */
const ACTIVE_STATES = new Set(['downloading', 'filing', 'scanning']);
let jobs = [];
const jobRuntime = new Map(); // jobId -> {creds, cancel(), child} memory only
function publicJob(j) {
  return {
    id: j.id, source: j.source, status: j.status,
    progress: j.progress || { percent: null, bytesTransferred: null, totalBytes: null, speedBps: null },
    title: j.title || '', artist: j.artist || '', album: j.album || '',
    filename: j.filename || null, peerUsername: j.peerUsername || null,
    format: j.format || null, bitrateKbps: j.bitrateKbps || null,
    addedBy: j.addedBy, createdAt: j.createdAt, updatedAt: j.updatedAt,
    startedAt: j.startedAt || null, completedAt: j.completedAt || null,
    error: j.error || null, warnings: j.warnings || [],
    alreadyInLibrary: !!j.alreadyInLibrary,
    filedPath: j.filedPath || null, librarySongId: j.librarySongId || null,
    addToSharedPlaylistId: j.addToSharedPlaylistId || null,
    playlistAdd: j.playlistAdd || 'none',
  };
}
function loadJobs() {
  try {
    if (fs.existsSync(JOBS_FILE)) {
      const parsed = JSON.parse(fs.readFileSync(JOBS_FILE, 'utf8'));
      if (Array.isArray(parsed)) jobs = parsed.slice(0, MAX_JOBS_KEPT);
    }
  } catch (e) { log('jobs load failed, starting empty:', e.message); jobs = []; }
  let changed = false;
  for (const j of jobs) {
    if (j.status === 'queued' || ACTIVE_STATES.has(j.status)) {
      j.status = 'failed';
      j.error = { code: DL.INTERRUPTED[0], name: DL.INTERRUPTED[2],
        message: 'interrupted by a server restart — try again' };
      j.updatedAt = nowIso();
      changed = true;
    }
  }
  if (changed) saveJobs();
}
function saveJobs() {
  try {
    fs.mkdirSync(DATA_DIR, { recursive: true });
    const tmp = JOBS_FILE + '.tmp-' + process.pid;
    fs.writeFileSync(tmp, JSON.stringify(jobs.slice(0, MAX_JOBS_KEPT), null, 1));
    fs.renameSync(tmp, JOBS_FILE);
  } catch (e) { log('jobs save failed:', e.message); }
}
loadJobs();
function touchJob(j) { j.updatedAt = nowIso(); saveJobs(); }
function failJob(j, e) {
  j.status = 'failed';
  j.error = errObj(e);
  j.completedAt = nowIso();
  touchJob(j);
  log('job failed', j.id, j.error.code, j.error.message);
}

/* ---------------- tagging / filing ---------------- */
function runCapture(cmd, args, timeoutMs) {
  return new Promise((resolve) => {
    let out = '', err = '';
    let child;
    try { child = spawn(cmd, args, { stdio: ['ignore', 'pipe', 'pipe'] }); }
    catch (e) { return resolve({ status: -1, stdout: '', stderr: e.message }); }
    const timer = setTimeout(() => { try { child.kill('SIGKILL'); } catch (_) {} },
      timeoutMs || 60000);
    child.stdout.on('data', (d) => { out += d; if (out.length > 4 * 1024 * 1024) out = out.slice(-1024 * 1024); });
    child.stderr.on('data', (d) => { err += d; if (err.length > 512 * 1024) err = err.slice(-128 * 1024); });
    child.on('error', (e) => { clearTimeout(timer); resolve({ status: -1, stdout: out, stderr: err + e.message }); });
    child.on('close', (status) => { clearTimeout(timer); resolve({ status, stdout: out, stderr: err }); });
  });
}
async function probeTags(file) {
  const r = await runCapture(FFPROBE_PATH, [
    '-v', 'quiet', '-print_format', 'json', '-show_format', '-show_streams', file,
  ], 30000);
  if (r.status !== 0) return null;
  try {
    const data = JSON.parse(r.stdout);
    const tags = {};
    for (const [k, v] of Object.entries((data.format && data.format.tags) || {})) {
      tags[k.toLowerCase()] = v;
    }
    const hasCover = (data.streams || []).some((s) =>
      s.codec_type === 'video' && s.disposition && s.disposition.attached_pic);
    return { tags, hasCover, durationSec: Number(data.format && data.format.duration) || null };
  } catch (_) { return null; }
}
/* Fill only missing title/artist/album (+ cover when we have one and the
   file has none) via an ffmpeg stream-copy remux. Existing tags are
   mapped through untouched; if ffmpeg is unavailable the file is filed
   as-is. Returns the (possibly new) file path. */
async function ensureTags(file, meta, coverFile) {
  const probe = await probeTags(file);
  if (!probe) return file;
  const tags = probe.tags;
  const want = {};
  if (!tags.title && meta.title) want.title = meta.title;
  if (!tags.artist && meta.artist) want.artist = meta.artist;
  if (!tags.album_artist && !tags.albumartist && meta.artist) want.album_artist = meta.artist;
  if (!tags.album && meta.album) want.album = meta.album;
  const addCover = coverFile && !probe.hasCover && fs.existsSync(coverFile);
  if (!Object.keys(want).length && !addCover) return file;
  const ext = extOf(file);
  const tmp = file + '.tagged.' + ext;
  const args = ['-y', '-v', 'error', '-i', file];
  if (addCover) args.push('-i', coverFile);
  args.push('-map', '0:a', '-map_metadata', '0');
  if (probe.hasCover) args.push('-map', '0:v');
  else if (addCover) args.push('-map', '1:v', '-disposition:v', 'attached_pic');
  args.push('-c', 'copy');
  for (const [k, v] of Object.entries(want)) args.push('-metadata', k + '=' + v);
  if (ext === 'mp3') args.push('-id3v2_version', '3');
  args.push(tmp);
  const r = await runCapture(FFMPEG_PATH, args, 120000);
  if (r.status === 0 && fs.existsSync(tmp) && fs.statSync(tmp).size > 0) {
    fs.renameSync(tmp, file);
  } else {
    try { fs.unlinkSync(tmp); } catch (_) {}
    log('tagging skipped (ffmpeg):', (r.stderr || '').slice(0, 200));
  }
  return file;
}
async function downloadCoverSquare(coverUrl, destJpg) {
  if (!coverUrl) return null;
  try {
    const resp = await fetch(coverUrl, {
      signal: AbortSignal.timeout(15000),
      headers: { 'User-Agent': 'SillyPlayerRelay/1.0 (+cover)' },
    });
    if (!resp.ok) return null;
    const buf = Buffer.from(await resp.arrayBuffer());
    if (!buf.length || buf.length > 10 * 1024 * 1024) return null;
    const raw = destJpg + '.raw';
    fs.writeFileSync(raw, buf);
    // Center-crop square + cap at 800px (handles webp thumbnails too).
    const r = await runCapture(FFMPEG_PATH, [
      '-y', '-v', 'error', '-i', raw,
      '-vf', "crop='min(iw,ih)':'min(iw,ih)',scale='min(800,iw)':-2",
      '-frames:v', '1', destJpg,
    ], 60000);
    try { fs.unlinkSync(raw); } catch (_) {}
    if (r.status === 0 && fs.existsSync(destJpg)) return destJpg;
    return null;
  } catch (_) { return null; }
}
/* Move a finished single track into MUSIC_DIR/<Artist>/<Album>/.
   Never overwrites; beets is never invoked (see header). */
function fileIntoLibrary(srcFile, meta, job) {
  const artist = sanitizeComponent(meta.albumArtist || meta.artist, 'Unknown Artist');
  const album = sanitizeComponent(meta.album, 'Singles');
  const title = sanitizeComponent(meta.title, 'Unknown Title');
  const ext = extOf(srcFile) || 'mp3';
  const trackPrefix = meta.track ? String(meta.track).padStart(2, '0') + ' ' : '';
  const destDir = path.join(MUSIC_DIR, artist, album);
  const dest = path.join(destDir, trackPrefix + title + '.' + ext);
  const rel = path.relative(MUSIC_DIR, dest);
  if (rel.startsWith('..')) throw new DlError('FILING', 'refusing to file outside the music library');
  if (fs.existsSync(dest)) {
    throw new DlError('DUPLICATE',
      'that file already exists in the library (' + rel + ')');
  }
  try {
    fs.mkdirSync(destDir, { recursive: true });
    const tmpDest = dest + '.part-' + job.id;
    fs.copyFileSync(srcFile, tmpDest);
    const srcSize = fs.statSync(srcFile).size;
    if (fs.statSync(tmpDest).size !== srcSize) {
      try { fs.unlinkSync(tmpDest); } catch (_) {}
      throw new DlError('FILING', 'copy into the library was incomplete');
    }
    fs.renameSync(tmpDest, dest);
    try { fs.chmodSync(dest, 0o644); } catch (_) {}
  } catch (e) {
    if (e instanceof DlError) throw e;
    throw new DlError('FILING', 'could not file into the library: ' + e.message);
  }
  return rel;
}
async function finishJob(job, stagedFile, meta, coverUrl) {
  const runtime = jobRuntime.get(job.id) || {};
  job.status = 'filing';
  job.progress = { percent: 100, bytesTransferred: job.progress.totalBytes,
    totalBytes: job.progress.totalBytes, speedBps: null };
  touchJob(job);
  // File tags win over guesses for Soulseek files; job meta fills gaps.
  const probe = await probeTags(stagedFile);
  const tags = (probe && probe.tags) || {};
  const finalMeta = {
    title: tags.title || meta.title || job.title,
    artist: tags.artist || meta.artist || job.artist,
    albumArtist: tags.album_artist || tags.albumartist || meta.albumArtist || '',
    album: tags.album || meta.album || job.album || '',
    track: parseInt(tags.track, 10) || meta.track || null,
  };
  if (job.source === 'youtube') {
    // YouTube files carry our tags already; meta is authoritative.
    finalMeta.title = meta.title || finalMeta.title;
    finalMeta.artist = meta.artist || finalMeta.artist;
    finalMeta.album = meta.album || finalMeta.album;
  }
  // Single-track download with no known album: file/tag it as a
  // single named after the song (not "[Unknown Album]").
  if (!finalMeta.album) finalMeta.album = finalMeta.title;
  job.title = finalMeta.title; job.artist = finalMeta.artist; job.album = finalMeta.album;
  let coverFile = null;
  if (coverUrl && !(probe && probe.hasCover)) {
    coverFile = await downloadCoverSquare(coverUrl,
      path.join(STAGING_DIR, job.id, 'cover.jpg'));
  }
  await ensureTags(stagedFile, finalMeta, coverFile);
  const rel = fileIntoLibrary(stagedFile, finalMeta, job);
  job.filedPath = rel;
  job.status = 'scanning';
  touchJob(job);
  const scanOk = await triggerScan(runtime.creds);
  // Find the song in Navidrome (also proves the scan/watcher picked it up)
  // and add it to the shared playlist when requested. Poll in the
  // background for up to 10 minutes; the job itself completes now.
  const findAndAdd = async () => {
    const deadline = Date.now() + 10 * 60 * 1000;
    while (Date.now() < deadline) {
      const found = runtime.creds
        ? await libraryMatches(runtime.creds, '', finalMeta.title, finalMeta.artist)
        : null;
      if (found && found.length) {
        job.librarySongId = found[0].id;
        if (job.addToSharedPlaylistId) {
          try {
            const shared = require('./shared-api');
            const res = shared.addToSharedPlaylist(
              job.addToSharedPlaylistId, found[0], job.addedBy);
            job.playlistAdd = res && res.added ? 'added' : (res ? 'added' : 'failed');
            if (!res) {
              job.warnings.push({ code: DL.SCAN_PENDING[0], name: DL.SCAN_PENDING[2],
                message: 'shared playlist no longer exists; song was still added to the library' });
            }
          } catch (e) {
            job.playlistAdd = 'failed';
            job.warnings.push({ code: DL.SCAN_PENDING[0], name: DL.SCAN_PENDING[2],
              message: 'could not add to the shared playlist: ' + e.message });
          }
        }
        touchJob(job);
        return;
      }
      await sleep(5000);
    }
    if (job.addToSharedPlaylistId && job.playlistAdd === 'pending') {
      job.playlistAdd = 'failed';
      job.warnings.push({ code: DL.SCAN_PENDING[0], name: DL.SCAN_PENDING[2],
        message: 'song filed but not seen in Navidrome after 10 minutes; add it to the playlist manually once it appears' });
      touchJob(job);
    }
  };
  if (!scanOk) {
    job.warnings.push({ code: DL.SCAN_PENDING[0], name: DL.SCAN_PENDING[2],
      message: 'could not trigger a Navidrome scan (needs admin); it should appear on the next automatic scan' });
  }
  if (job.addToSharedPlaylistId) job.playlistAdd = 'pending';
  job.status = 'completed';
  job.completedAt = nowIso();
  touchJob(job);
  log('job completed', job.id, 'by', job.addedBy, '->', rel);
  findAndAdd().catch((e) => log('find/playlist-add error', job.id, e.message));
}

/* ---------------- Soulseek job runner ---------------- */
function locateDownloadedFile(result) {
  // slskd saves into DOWNLOADS_DIR preserving the remote parent folder
  // name: <downloads>/<remote parent dir>/<basename>. Fall back to a
  // shallow scan for the basename with matching size.
  const basename = result.filename;
  const candidates = [];
  if (result.directory) candidates.push(path.join(DOWNLOADS_DIR, result.directory, basename));
  candidates.push(path.join(DOWNLOADS_DIR, basename));
  const parts = String(result.remotePath || '').replace(/\\/g, '/').split('/').filter(Boolean);
  if (parts.length > 1) candidates.push(path.join(DOWNLOADS_DIR, ...parts.slice(-3)));
  for (const c of candidates) {
    try {
      const st = fs.statSync(c);
      if (st.isFile() && (!result.sizeBytes || st.size === result.sizeBytes)) return c;
    } catch (_) {}
  }
  try {
    for (const entry of fs.readdirSync(DOWNLOADS_DIR, { withFileTypes: true })) {
      if (!entry.isDirectory()) continue;
      const c = path.join(DOWNLOADS_DIR, entry.name, basename);
      try {
        const st = fs.statSync(c);
        if (st.isFile() && (!result.sizeBytes || st.size === result.sizeBytes)) return c;
      } catch (_) {}
    }
  } catch (_) {}
  return null;
}
async function runSoulseekJob(job, result, meta) {
  const runtime = jobRuntime.get(job.id) || {};
  job.status = 'downloading';
  job.startedAt = nowIso();
  job.progress = { percent: 0, bytesTransferred: 0, totalBytes: result.sizeBytes || null, speedBps: null };
  touchJob(job);
  await slskdFetch('/transfers/downloads/' + encodeURIComponent(result.username), {
    method: 'POST',
    body: [{ filename: result.remotePath, size: result.sizeBytes }],
    timeoutMs: 20000,
  });
  const deadline = Date.now() + JOB_TIMEOUT_MS;
  let transferId = null;
  for (;;) {
    if (runtime.cancelled) {
      if (transferId) {
        await slskdFetch('/transfers/downloads/' + encodeURIComponent(result.username) +
          '/' + encodeURIComponent(transferId) + '?remove=true',
          { method: 'DELETE', timeoutMs: 10000 }).catch(() => {});
      }
      job.status = 'cancelled'; job.completedAt = nowIso(); touchJob(job);
      return;
    }
    if (Date.now() > deadline) {
      throw new DlError('TIMEOUT',
        'download timed out after ' + Math.round(JOB_TIMEOUT_MS / 60000) +
        ' minutes (peer may be slow or offline) — try another result');
    }
    await sleep(3000);
    let data;
    try {
      data = await slskdFetch('/transfers/downloads/' + encodeURIComponent(result.username),
        { timeoutMs: 15000 });
    } catch (e) {
      if (e instanceof DlError) throw e;
      continue;
    }
    let found = null;
    for (const dir of (data && data.directories) || []) {
      for (const f of dir.files || []) {
        if (f.filename === result.remotePath) found = f;
      }
    }
    if (!found) continue; // not registered yet
    transferId = found.id || transferId;
    runtime.transferId = transferId;
    const state = String(found.state || '');
    job.progress = {
      percent: typeof found.percentComplete === 'number'
        ? Math.round(found.percentComplete * 10) / 10
        : (result.sizeBytes ? Math.round((found.bytesTransferred || 0) / result.sizeBytes * 1000) / 10 : null),
      bytesTransferred: found.bytesTransferred || 0,
      totalBytes: found.size || result.sizeBytes || null,
      speedBps: found.averageSpeed || null,
    };
    touchJob(job);
    if (/^Completed/i.test(state)) {
      if (/Succeeded/i.test(state)) break;
      throw new DlError('DOWNLOAD_FAILED',
        'Soulseek download did not succeed (' + state + ') — try another result');
    }
    if (/Errored|Rejected|Aborted|TimedOut|Cancelled/i.test(state) && !/Queued|InProgress|Initializing/i.test(state)) {
      throw new DlError('DOWNLOAD_FAILED',
        'Soulseek download failed (' + state + ') — try another result');
    }
  }
  const downloaded = locateDownloadedFile(result);
  if (!downloaded) {
    throw new DlError('FILING',
      'download finished but the file was not found in the downloads folder');
  }
  // Stage a copy, file it, then remove the Soulseek original so a later
  // album import can never trip over a leftover single track.
  const stageDir = path.join(STAGING_DIR, job.id);
  fs.mkdirSync(stageDir, { recursive: true });
  const staged = path.join(stageDir, sanitizeComponent(
    result.filename.replace(/\.[a-z0-9]+$/i, ''), 'track') + '.' + result.format);
  fs.copyFileSync(downloaded, staged);
  await finishJob(job, staged, meta, meta.coverUrl || null);
  try { fs.unlinkSync(downloaded); } catch (e) {
    job.warnings.push({ code: DL.SCAN_PENDING[0], name: 'cleanup_warning',
      message: 'filed into the library, but the copy in the downloads folder could not be removed: ' + e.message });
    touchJob(job);
  }
  try {
    const parent = path.dirname(downloaded);
    if (path.dirname(parent) === DOWNLOADS_DIR && fs.readdirSync(parent).length === 0) {
      fs.rmdirSync(parent);
    }
  } catch (_) {}
  cleanupStaging(job.id);
}
function cleanupStaging(jobId) {
  try { fs.rmSync(path.join(STAGING_DIR, jobId), { recursive: true, force: true }); }
  catch (_) {}
}

/* ---------------- YouTube job runner ---------------- */
async function youtubeMetadata(target) {
  // target: {link} (YouTube URL) or {query} (ytsearch1:)
  const arg = target.link ? target.link : 'ytsearch1:' + target.query;
  const r = await runCapture(YTDLP_PATH, [
    '--dump-single-json', '--no-playlist', '--no-warnings',
    '--socket-timeout', '20', arg,
  ], 60000);
  if (r.status !== 0) {
    throw new DlError('YOUTUBE',
      'YouTube lookup failed: ' + (r.stderr || '').trim().split('\n').pop().slice(0, 200));
  }
  let data;
  try { data = JSON.parse(r.stdout); } catch (_) {
    throw new DlError('YOUTUBE', 'YouTube lookup returned unreadable data');
  }
  if (data.entries && data.entries.length) data = data.entries[0];
  const rawTitle = cleanVideoTitle(data.track || data.title || '');
  const guess = guessArtistTitle(rawTitle, '');
  const artist = cleanStr(data.artist || data.creator ||
    String(data.uploader || '').replace(/\s*-\s*Topic$/i, ''), 200);
  return {
    videoId: data.id || null,
    url: data.webpage_url || target.link || null,
    title: data.track ? cleanStr(data.track, 300) : (guess.title || rawTitle),
    artist: artist || guess.artist || '',
    album: cleanStr(data.album, 300),
    durationSec: data.duration ? Math.round(data.duration) : null,
    coverUrl: data.thumbnail || null,
  };
}
async function runYoutubeJob(job, target, metaOverride) {
  const runtime = jobRuntime.get(job.id) || {};
  if (!ytdlpInfo().available) {
    throw new DlError('YOUTUBE', 'YouTube fallback is not available on this server (yt-dlp missing/disabled)');
  }
  job.status = 'downloading';
  job.startedAt = nowIso();
  job.progress = { percent: 0, bytesTransferred: 0, totalBytes: null, speedBps: null };
  touchJob(job);
  const meta = await youtubeMetadata(target);
  if (metaOverride.title) meta.title = metaOverride.title;
  if (metaOverride.artist) meta.artist = metaOverride.artist;
  if (metaOverride.album) meta.album = metaOverride.album;
  if (!meta.album) meta.album = meta.title; // single
  job.title = meta.title; job.artist = meta.artist; job.album = meta.album;
  touchJob(job);
  const stageDir = path.join(STAGING_DIR, job.id);
  fs.mkdirSync(stageDir, { recursive: true });
  const outTemplate = path.join(stageDir, 'audio.%(ext)s');
  const args = [
    '--no-playlist', '--no-warnings', '--socket-timeout', '20',
    '--max-filesize', '100M',
    '-f', 'bestaudio[ext=m4a]/bestaudio[ext=webm]/bestaudio',
    '--progress-template',
    'DLPROG:%(progress.downloaded_bytes)s:%(progress.total_bytes)s:%(progress.speed)s',
    '-o', outTemplate,
    meta.url || target.link || ('ytsearch1:' + target.query),
  ];
  await new Promise((resolve, reject) => {
    const child = spawn(YTDLP_PATH, args, { stdio: ['ignore', 'pipe', 'pipe'] });
    runtime.child = child;
    let stderr = '';
    const timer = setTimeout(() => { try { child.kill('SIGKILL'); } catch (_) {} },
      Math.min(JOB_TIMEOUT_MS, 15 * 60 * 1000));
    child.stdout.on('data', (d) => {
      for (const line of String(d).split('\n')) {
        const m = line.match(/DLPROG:(\d+|None):(\d+|None):([\d.]+|None)/);
        if (!m) continue;
        const done = m[1] === 'None' ? null : Number(m[1]);
        const total = m[2] === 'None' ? null : Number(m[2]);
        job.progress = {
          percent: done !== null && total ? Math.round(done / total * 1000) / 10 : null,
          bytesTransferred: done, totalBytes: total,
          speedBps: m[3] === 'None' ? null : Math.round(Number(m[3])),
        };
        touchJob(job);
      }
    });
    child.stderr.on('data', (d) => { stderr += d; if (stderr.length > 256 * 1024) stderr = stderr.slice(-64 * 1024); });
    child.on('error', (e) => { clearTimeout(timer); reject(new DlError('YOUTUBE', 'yt-dlp failed to start: ' + e.message)); });
    child.on('close', (status) => {
      clearTimeout(timer);
      runtime.child = null;
      if (runtime.cancelled) return resolve();
      if (status !== 0) {
        return reject(new DlError('YOUTUBE',
          'YouTube download failed: ' + stderr.trim().split('\n').pop().slice(0, 200)));
      }
      resolve();
    });
  });
  if (runtime.cancelled) {
    job.status = 'cancelled'; job.completedAt = nowIso(); touchJob(job);
    cleanupStaging(job.id);
    return;
  }
  const files = fs.readdirSync(stageDir).filter((f) => f.startsWith('audio.'));
  if (!files.length) throw new DlError('YOUTUBE', 'YouTube download produced no audio file');
  let audioFile = path.join(stageDir, files[0]);
  const ext = extOf(audioFile);
  job.format = ext;
  // Square cover from the thumbnail, embedded with title/artist/album.
  const coverFile = await downloadCoverSquare(meta.coverUrl, path.join(stageDir, 'cover.jpg'));
  if (ext === 'webm' || ext === 'opus') {
    // Opus cover embedding is unreliable in Navidrome; transcode the
    // (already lossy) fallback to MP3 320k with embedded art instead.
    const mp3 = path.join(stageDir, 'audio.mp3');
    const ffArgs = ['-y', '-v', 'error', '-i', audioFile];
    if (coverFile) ffArgs.push('-i', coverFile);
    ffArgs.push('-map', '0:a');
    if (coverFile) ffArgs.push('-map', '1:v', '-disposition:v', 'attached_pic');
    ffArgs.push('-c:a', 'libmp3lame', '-b:a', '320k', '-id3v2_version', '3',
      '-metadata', 'title=' + meta.title,
      '-metadata', 'artist=' + meta.artist,
      '-metadata', 'album_artist=' + meta.artist,
      '-metadata', 'album=' + meta.album,
      mp3);
    const r = await runCapture(FFMPEG_PATH, ffArgs, 180000);
    if (r.status !== 0 || !fs.existsSync(mp3)) {
      throw new DlError('YOUTUBE', 'could not convert YouTube audio: ' +
        (r.stderr || '').slice(0, 200));
    }
    audioFile = mp3;
    job.format = 'mp3';
    job.bitrateKbps = 320;
  } else {
    await ensureTags(audioFile, meta, coverFile);
  }
  await finishJob(job, audioFile, meta, null);
  cleanupStaging(job.id);
}

/* ---------------- queue ---------------- */
let activeCount = 0;
function pumpQueue() {
  while (activeCount < MAX_CONCURRENT) {
    const next = jobs.find((j) => j.status === 'queued');
    if (!next) return;
    const runtime = jobRuntime.get(next.id);
    if (!runtime || !runtime.run) { next.status = 'failed'; touchJob(next); continue; }
    activeCount++;
    runtime.run()
      .catch((e) => { if (next.status !== 'cancelled') failJob(next, e); })
      .finally(() => {
        activeCount--;
        jobRuntime.delete(next.id);
        pumpQueue();
      });
  }
}
function enqueueJob(job, runtime) {
  jobs.unshift(job);
  jobs = jobs.slice(0, MAX_JOBS_KEPT);
  jobRuntime.set(job.id, runtime);
  saveJobs();
  pumpQueue();
  return job;
}

/* ---------------- HTTP handler ----------------
   Called by shared-api.js after Navidrome auth. ctx: {username, creds,
   rest} where rest is the path after /shared/v1/download. */
async function handleDownload(req, res, ctx) {
  const { username, creds, rest } = ctx;
  const method = req.method || 'GET';
  try {
    /* GET /download/status */
    if (rest.length === 1 && rest[0] === 'status' && method === 'GET') {
      return sendJson(res, 200, await downloadStatus());
    }
    requireEnabled();

    /* POST /download/search {query} | {link} */
    if (rest.length === 1 && rest[0] === 'search' && method === 'POST') {
      if (rateLimited(username, 'dl-search', 12)) {
        throw new DlError('RATE_LIMITED', 'too many searches, slow down');
      }
      const body = await readJson(req);
      let meta = null;
      let query = cleanStr(body.query, 300);
      const link = cleanStr(body.link || body.url, 1000);
      if (link) {
        meta = await metadataFromLink(link);
        query = searchQueryFromMetadata(meta);
      }
      if (!query) throw new DlError('INVALID', 'query or link is required');
      const guess = meta || guessArtistTitle(query, '');
      const library = await libraryMatches(creds, query,
        meta ? meta.title : guess.title, meta ? meta.artist : guess.artist);
      let searchPart = { searchId: null, soulseekState: 'unconfigured',
        results: [], groups: [], stats: { responses: 0, files: 0, lockedFiles: 0, returned: 0 } };
      if (soulseekConfigured()) {
        searchPart = await soulseekSearch(query, meta, library);
      }
      return sendJson(res, 200, Object.assign({}, searchPart, {
        query,
        metadata: meta,
        alreadyInLibrary: !!(library && library.length),
        libraryMatches: library || [],
        libraryCheckAvailable: library !== null,
        youtubeAvailable: ytdlpInfo().available,
        qualityFloorKbps: MIN_BITRATE,
      }));
    }

    /* GET /download/search/:searchId — refresh results (search may
       still have been collecting responses when first returned) */
    if (rest.length === 2 && rest[0] === 'search' && method === 'GET') {
      if (rateLimited(username, 'dl-search', 12)) {
        throw new DlError('RATE_LIMITED', 'too many searches, slow down');
      }
      const session = searchSessions.get(rest[1]);
      if (!session) throw new DlError('RESULT_EXPIRED', 'that search expired — search again');
      const library = await libraryMatches(creds, session.query,
        session.meta && session.meta.title, session.meta && session.meta.artist);
      const responses = await slskdFetch(
        '/searches/' + encodeURIComponent(session.slskdId) + '/responses',
        { timeoutMs: 20000 });
      const shaped = shapeResults(responses, session.query, session.meta, library);
      return sendJson(res, 200, Object.assign({}, shaped, {
        searchId: rest[1], query: session.query, metadata: session.meta,
        alreadyInLibrary: !!(library && library.length),
        libraryMatches: library || [],
        libraryCheckAvailable: library !== null,
        youtubeAvailable: ytdlpInfo().available,
        qualityFloorKbps: MIN_BITRATE,
      }));
    }

    /* POST /download/start
       Soulseek: {resultId, allowLowQuality?, allowDuplicate?,
                  addToSharedPlaylistId?, title?, artist?, album?}
       YouTube:  {source:'youtube', query|link, ...same options}
                 (aliases: youtubeQuery / youtubeLink) */
    if (rest.length === 1 && rest[0] === 'start' && method === 'POST') {
      if (rateLimited(username, 'dl-start', 6)) {
        throw new DlError('RATE_LIMITED', 'too many download starts, slow down');
      }
      const body = await readJson(req);
      const queued = jobs.filter((j) => j.status === 'queued').length;
      if (queued >= 20) throw new DlError('QUEUE_FULL', 'download queue is full, try again later');
      const addToSharedPlaylistId = cleanStr(body.addToSharedPlaylistId, 200) || null;
      if (addToSharedPlaylistId) {
        const shared = require('./shared-api');
        if (!shared.sharedPlaylistExists(addToSharedPlaylistId)) {
          throw new DlError('INVALID', 'shared playlist not found');
        }
      }
      const overrides = {
        title: cleanStr(body.title, 300), artist: cleanStr(body.artist, 200),
        album: cleanStr(body.album, 300),
      };
      const baseJob = {
        id: newId('job_'), status: 'queued',
        progress: { percent: null, bytesTransferred: null, totalBytes: null, speedBps: null },
        addedBy: username, createdAt: nowIso(), updatedAt: nowIso(),
        startedAt: null, completedAt: null, error: null, warnings: [],
        filedPath: null, librarySongId: null,
        addToSharedPlaylistId, playlistAdd: 'none',
      };

      if (body.resultId) {
        const cached = resultCache.get(cleanStr(body.resultId, 200));
        if (!cached || Date.now() > cached.expiresAt) {
          throw new DlError('RESULT_EXPIRED', 'that result expired — search again');
        }
        const result = cached.result;
        if (result.belowQualityFloor && body.allowLowQuality !== true) {
          throw new DlError('QUALITY',
            'that file is ' + result.bitrateKbps + ' kbps, below the ' + MIN_BITRATE +
            ' kbps floor — resend with allowLowQuality:true to download it anyway');
        }
        const meta = {
          title: overrides.title || (cached.meta && cached.meta.title) || result.titleGuess,
          artist: overrides.artist || (cached.meta && cached.meta.artist) || result.artistGuess,
          album: overrides.album || (cached.meta && cached.meta.album) || '',
          coverUrl: cached.meta ? cached.meta.coverUrl : null,
        };
        const library = await libraryMatches(creds, '', meta.title, meta.artist);
        const inLibrary = !!(library && library.length) || result.alreadyInLibrary;
        if (inLibrary && body.allowDuplicate !== true) {
          const e = new DlError('DUPLICATE',
            'already in the library' + (library && library[0]
              ? ' (' + library[0].artist + ' — ' + library[0].title + ')' : '') +
            ' — resend with allowDuplicate:true to download another copy');
          e.libraryMatches = library || [];
          throw e;
        }
        const job = Object.assign({}, baseJob, {
          source: 'soulseek', title: meta.title, artist: meta.artist, album: meta.album,
          filename: result.filename, peerUsername: result.username,
          format: result.format, bitrateKbps: result.bitrateKbps,
          alreadyInLibrary: inLibrary,
        });
        const runtime = { creds, cancelled: false,
          run: () => runSoulseekJob(job, result, meta) };
        enqueueJob(job, runtime);
        log('job queued', job.id, 'soulseek by', username);
        return sendJson(res, 202, { job: publicJob(job) });
      }

      const ytQuery = cleanStr(body.youtubeQuery ||
        (body.source === 'youtube' ? body.query : ''), 300);
      const ytLinkRaw = cleanStr(body.youtubeLink ||
        (body.source === 'youtube' ? (body.link || body.url) : ''), 1000);
      if (ytQuery || ytLinkRaw) {
        if (!ytdlpInfo().available) {
          throw new DlError('YOUTUBE', 'YouTube fallback is not available on this server');
        }
        let target = { query: ytQuery || null, link: null };
        let linkMeta = null;
        if (ytLinkRaw) {
          const info = parseLink(ytLinkRaw);
          if (!info || info.source === 'unsupported') {
            throw new DlError('INVALID', 'unsupported link for YouTube download');
          }
          if (info.source === 'youtube') target = { link: info.url, query: null };
          else {
            // Spotify/Apple link -> search YouTube for the same track.
            linkMeta = await metadataFromLink(ytLinkRaw);
            target = { query: searchQueryFromMetadata(linkMeta), link: null };
          }
        }
        const job = Object.assign({}, baseJob, {
          source: 'youtube',
          title: overrides.title || (linkMeta && linkMeta.title) || ytQuery || '',
          artist: overrides.artist || (linkMeta && linkMeta.artist) || '',
          album: overrides.album || (linkMeta && linkMeta.album) || '',
          filename: null, peerUsername: null, format: null, bitrateKbps: null,
          alreadyInLibrary: false,
        });
        const metaOverride = {
          title: overrides.title || (linkMeta && linkMeta.title) || '',
          artist: overrides.artist || (linkMeta && linkMeta.artist) || '',
          album: overrides.album || (linkMeta && linkMeta.album) || '',
        };
        const runtime = { creds, cancelled: false,
          run: () => runYoutubeJob(job, target, metaOverride) };
        enqueueJob(job, runtime);
        log('job queued', job.id, 'youtube by', username);
        return sendJson(res, 202, { job: publicJob(job) });
      }

      throw new DlError('INVALID',
        'start needs resultId (Soulseek) or source:"youtube" with query/link');
    }

    /* GET /download/jobs — shared queue (everyone's, with addedBy) */
    if (rest.length === 1 && rest[0] === 'jobs' && method === 'GET') {
      if (rateLimited(username, 'dl-jobs', 60)) {
        throw new DlError('RATE_LIMITED', 'too many job polls, slow down');
      }
      return sendJson(res, 200, { jobs: jobs.slice(0, 100).map(publicJob) });
    }

    /* POST /download/cancel {jobId} — own jobs only */
    if (rest.length === 1 && rest[0] === 'cancel' && method === 'POST') {
      if (rateLimited(username, 'dl-cancel', 30)) {
        throw new DlError('RATE_LIMITED', 'too many cancels, slow down');
      }
      const body = await readJson(req);
      const job = jobs.find((j) => j.id === cleanStr(body.jobId, 200));
      if (!job) throw new DlError('JOB_NOT_FOUND', 'job not found');
      if (job.addedBy !== username) {
        throw new DlError('FORBIDDEN', 'only ' + job.addedBy + ' can cancel that download');
      }
      if (['completed', 'failed', 'cancelled'].includes(job.status)) {
        return sendJson(res, 200, { job: publicJob(job) });
      }
      const runtime = jobRuntime.get(job.id);
      if (runtime) {
        runtime.cancelled = true;
        if (runtime.child) { try { runtime.child.kill('SIGTERM'); } catch (_) {} }
      }
      if (job.status === 'queued') {
        job.status = 'cancelled';
        job.completedAt = nowIso();
        touchJob(job);
      }
      // Active Soulseek jobs notice within one poll cycle (<=3s) and
      // remove the transfer; YouTube jobs are killed above.
      log('job cancel requested', job.id, 'by', username);
      return sendJson(res, 200, { job: publicJob(job) });
    }

    throw new DlError('INVALID', 'unknown download endpoint');
  } catch (e) {
    if (e instanceof DlError && e.libraryMatches) {
      return sendJson(res, e.status,
        { error: errObj(e), libraryMatches: e.libraryMatches });
    }
    if (!(e instanceof DlError)) log('handler error:', e.message);
    return sendDlError(res, e);
  }
}

module.exports = {
  handleDownload, downloadStatus, downloadEnabled,
  _internals: {
    guessArtistTitle, normalizeText, sanitizeComponent, parseLink,
    shapeResults, qualityOf, scoreResult, fileIntoLibrary, DL,
    _jobs: () => jobs,
  },
};
