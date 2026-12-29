// Listen Together relay — synced group listening for Silly Player (Navidrome clients).
// Protocol: see README.md. JSON text messages over WebSocket at /sync.
// No credentials ever pass through here: display names + track metadata only.
'use strict';
const http = require('http');
const crypto = require('crypto');
const { WebSocketServer } = require('ws');

const PORT = parseInt(process.env.PORT || '8080', 10);
const GRACE_MS = parseInt(process.env.GRACE_MS || '60000', 10);        // host rejoin window
const IDLE_MS = parseInt(process.env.IDLE_MS || String(2 * 60 * 60 * 1000), 10); // no host state/ping
// Dec 24, 2026 host reconnect loop: a host with a whole-library queue
// (2,287 tracks ≈ 354KB JSON) broadcast it all right after 'created';
// maxPayload=256KB made ws terminate the socket (1009), the client
// rejoined ~1s later, re-broadcast, looped ~8x, then hit the join
// rate limit and got kicked out. Defenses, in order:
//  1. clients window the synced queue to MAX_QUEUE around the index;
//  2. cleanState windows oversized queues instead of rejecting them,
//     so even an old client that sends its whole library stays in;
//  3. the ws hard cap is far above any real queue, and messages over
//     the soft cap are dropped with an error, never by killing the
//     socket (only a >8MB frame — abuse, not a music queue — still
//     terminates at the ws layer);
//  4. a rejoin with a valid hostToken doesn't count toward the join
//     rate limit, so reconnect flapping can't lock the host out.
const MAX_PAYLOAD = 8 * 1024 * 1024;  // ws hard cap (frame size)
const MAX_MESSAGE = 2 * 1024 * 1024;  // soft cap: bigger = error, socket stays
const MAX_QUEUE = 200;                // tracks kept in a synced state
const MAX_QUEUE_INPUT = 20000;        // tracks accepted before windowing
const QUEUE_PREV = 40;                // window keeps this many behind index
const MAX_MEMBERS = 8;
const JOIN_LIMIT = 10;   // join attempts per IP per minute
const REJOIN_LIMIT = 60; // valid-hostToken rejoins per IP per minute
const LIST_LIMIT = 30;   // list requests per IP per minute
const CREATE_LIMIT = 10; // session creates per IP per minute
const MAX_SESSIONS = 200;
const MAX_CONNECTIONS_PER_IP = 20;
const ALPHABET = 'ABCDEFGHJKMNPQRSTUVWXYZ23456789'; // no 0/O/1/I/L

const sessions = new Map(); // code -> session
const rateBuckets = new Map(); // `${kind}:${ip}` -> [timestamps]
const connectionCounts = new Map(); // ip -> open sockets

function now() { return Date.now(); }
function log(...a) { console.log(new Date().toISOString(), ...a); }

function rateLimited(kind, ip, limit) {
  const key = kind + ':' + ip;
  const t = now();
  const arr = (rateBuckets.get(key) || []).filter((x) => t - x < 60000);
  arr.push(t);
  rateBuckets.set(key, arr);
  return arr.length > limit;
}
setInterval(() => { // prune rate buckets
  const t = now();
  for (const [k, arr] of rateBuckets) {
    const kept = arr.filter((x) => t - x < 60000);
    if (kept.length) rateBuckets.set(k, kept); else rateBuckets.delete(k);
  }
}, 60000).unref();

function makeCode() {
  for (;;) {
    let code = '';
    const bytes = crypto.randomBytes(6);
    for (let i = 0; i < 6; i++) code += ALPHABET[bytes[i] % ALPHABET.length];
    if (!sessions.has(code)) return code;
  }
}

function cleanName(name, fallback) {
  if (typeof name !== 'string') return fallback;
  const n = name.trim().slice(0, 32);
  return n || fallback;
}

const CREDENTIAL_KEY = /pass|token|salt|auth|secret|credential/i;
function cleanTrack(t) {
  if (!t || typeof t !== 'object' || Array.isArray(t)) return null;
  const out = {};
  let kept = 0;
  for (const [k, v] of Object.entries(t)) {
    if (kept >= 32 || k.length > 64 || CREDENTIAL_KEY.test(k)) continue;
    kept++;
    if (typeof v === 'string') out[k] = v.slice(0, 200);
    else if (typeof v === 'number' && Number.isFinite(v)) out[k] = v;
    else if (typeof v === 'boolean') out[k] = v;
  }
  if (typeof out.id !== 'string' && typeof out.id !== 'number') return null;
  out.id = String(out.id);
  return out;
}

function cleanState(s) {
  if (!s || typeof s !== 'object' || Array.isArray(s)) return null;
  if (!Array.isArray(s.queue) || s.queue.length > MAX_QUEUE_INPUT) return null;
  // Window BEFORE cleaning: an oversized queue is trimmed around the
  // current index (some previous + upcoming), never rejected — the
  // session must survive a client that sends its whole library.
  let index = Number.isInteger(s.index) ? s.index : 0;
  if (s.queue.length === 0) index = 0;
  else index = Math.min(Math.max(index, 0), s.queue.length - 1);
  let start = 0;
  if (s.queue.length > MAX_QUEUE) {
    start = Math.min(Math.max(index - QUEUE_PREV, 0), s.queue.length - MAX_QUEUE);
  }
  const windowed = s.queue.slice(start, start + MAX_QUEUE);
  index -= start;
  const queue = [];
  let droppedBefore = 0;
  windowed.forEach((t, i) => {
    const c = cleanTrack(t);
    if (!c) { if (i <= index) droppedBefore++; return; } // skip junk, keep going
    queue.push(c);
  });
  index = Math.max(0, index - droppedBefore);
  if (queue.length === 0) index = 0;
  else index = Math.min(index, queue.length - 1);
  const positionSec = (typeof s.positionSec === 'number' && Number.isFinite(s.positionSec) && s.positionSec >= 0)
    ? s.positionSec : 0;
  const out = { queue, index, playing: s.playing === true, positionSec };
  // Shared-control extras (v3.6): shuffle/repeat are session state now,
  // so either listener toggling them moves everyone.
  if (typeof s.shuffle === 'boolean') out.shuffle = s.shuffle;
  if (s.repeat === 'off' || s.repeat === 'all' || s.repeat === 'one') out.repeat = s.repeat;
  return out;
}

function membersList(session) {
  return [...session.members.values()].map((m) => ({ name: m.name, role: m.role }));
}

function send(ws, obj) {
  if (ws.readyState === ws.OPEN) {
    try { ws.send(JSON.stringify(obj)); } catch (_) { /* socket dying */ }
  }
}
function sendError(ws, message, code) {
  // `code` lets clients tell transient errors (rate limit, server
  // error — reconnect, stay in the session) from definitive ones
  // (session not found — the session is really gone).
  const msg = { type: 'error', message };
  if (code) msg.code = code;
  send(ws, msg);
}

function broadcastMembers(session) {
  const msg = { type: 'members', members: membersList(session) };
  for (const ws of session.members.keys()) send(ws, msg);
}

function endSession(session, reason) {
  if (!sessions.has(session.code)) return;
  sessions.delete(session.code);
  if (session.graceTimer) clearTimeout(session.graceTimer);
  for (const [ws, m] of session.members) {
    if (m.role !== 'host') send(ws, { type: 'ended', reason });
    ws._session = null;
    ws._role = null;
  }
  session.members.clear();
  log('session ended', session.code, reason);
}

function hostGone(session) {
  // Host left or disconnected: 60s grace to rejoin with hostToken, then end.
  session.hostWs = null;
  broadcastMembers(session);
  if (session.graceTimer) clearTimeout(session.graceTimer);
  session.graceTimer = setTimeout(() => endSession(session, 'host_left'), GRACE_MS);
  session.graceTimer.unref();
  log('host gone, grace started', session.code);
}

function detach(ws) {
  const session = ws._session;
  if (!session) return;
  const wasHost = ws._role === 'host';
  session.members.delete(ws);
  ws._session = null;
  ws._role = null;
  if (wasHost) hostGone(session);
  else broadcastMembers(session);
}

function publicSessions() {
  const out = [];
  for (const s of sessions.values()) {
    if (s.private || !s.hostWs) continue; // listed only while host is connected
    let nowPlaying = null;
    let playing = false;
    if (s.state) {
      playing = s.state.playing;
      const t = s.state.queue[s.state.index];
      if (t) nowPlaying = { title: t.title || '', artist: t.artist || '' };
    }
    out.push({
      code: s.code,
      host: s.hostName,
      members: [...s.members.values()].map((m) => m.name),
      nowPlaying,
      playing,
      private: false,
    });
  }
  return out;
}

function handle(ws, msg) {
  const ip = ws._ip;
  switch (msg.type) {
    case 'list': {
      if (rateLimited('list', ip, LIST_LIMIT)) return sendError(ws, 'too many list requests, slow down', 'rate_limited');
      return send(ws, { type: 'sessions', sessions: publicSessions() });
    }
    case 'create': {
      if (rateLimited('create', ip, CREATE_LIMIT)) return sendError(ws, 'too many session creates, slow down', 'rate_limited');
      if (sessions.size >= MAX_SESSIONS) return sendError(ws, 'relay is at session capacity', 'capacity');
      if (ws._session) return sendError(ws, 'already in a session', 'already_in_session');
      const name = cleanName(msg.name, 'host');
      const session = {
        code: makeCode(),
        hostToken: crypto.randomBytes(24).toString('base64url'),
        hostName: name,
        hostWs: ws,
        private: msg.private === true,
        members: new Map(),
        state: null,
        stateServerTime: null,
        seq: 0, // monotonic state sequence: last-action-wins ordering
        lastHostActivity: now(),
        graceTimer: null,
      };
      session.members.set(ws, { name, role: 'host' });
      sessions.set(session.code, session);
      ws._session = session;
      ws._role = 'host';
      log('session created', session.code, session.private ? '(private)' : '(public)');
      return send(ws, {
        type: 'created', code: session.code, hostToken: session.hostToken,
        role: 'host', members: membersList(session), private: session.private,
      });
    }
    case 'join': {
      if (rateLimited('join', ip, JOIN_LIMIT)) return sendError(ws, 'too many join attempts, slow down', 'rate_limited');
      if (ws._session) return sendError(ws, 'already in a session', 'already_in_session');
      const code = typeof msg.code === 'string' ? msg.code.trim().toUpperCase() : '';
      const session = sessions.get(code);
      if (!session) return sendError(ws, 'session not found', 'not_found');
      if (session.members.size >= MAX_MEMBERS) return sendError(ws, 'session is full', 'full');
      const name = cleanName(msg.name, 'guest');
      session.members.set(ws, { name, role: 'guest' });
      ws._session = session;
      ws._role = 'guest';
      log('guest joined', code, `(${session.members.size} members)`);
      send(ws, {
        type: 'joined', code, role: 'guest', members: membersList(session),
        state: session.state, serverTime: session.stateServerTime || now(),
        seq: session.seq,
      });
      // Tell everyone else (the joiner already has the list in `joined`).
      const m = { type: 'members', members: membersList(session) };
      for (const other of session.members.keys()) if (other !== ws) send(other, m);
      return;
    }
    case 'rejoin': {
      if (ws._session) return sendError(ws, 'already in a session', 'already_in_session');
      const code = typeof msg.code === 'string' ? msg.code.trim().toUpperCase() : '';
      const session = sessions.get(code);
      const validToken = !!session && typeof msg.hostToken === 'string' &&
        msg.hostToken === session.hostToken;
      if (!validToken) {
        // Bad/absent token = a join attempt (brute-force surface), so
        // it counts toward the join limit. A VALID hostToken proves
        // ownership: reconnect flapping must never lock the host out
        // of their own session, so it gets its own generous limit.
        if (rateLimited('join', ip, JOIN_LIMIT)) return sendError(ws, 'too many join attempts, slow down', 'rate_limited');
        return sendError(ws, 'session not found', 'not_found');
      }
      if (rateLimited('rejoin', ip, REJOIN_LIMIT)) return sendError(ws, 'too many join attempts, slow down', 'rate_limited');
      if (session.hostWs && session.hostWs !== ws) {
        // Old host socket still around (half-open): replace it.
        const old = session.hostWs;
        session.members.delete(old);
        old._session = null; old._role = null;
        try { old.terminate(); } catch (_) {}
      }
      if (session.graceTimer) { clearTimeout(session.graceTimer); session.graceTimer = null; }
      const name = cleanName(msg.name, session.hostName);
      session.hostName = name;
      session.hostWs = ws;
      session.lastHostActivity = now();
      session.members.set(ws, { name, role: 'host' });
      ws._session = session;
      ws._role = 'host';
      log('host rejoined', code);
      send(ws, {
        type: 'created', code, hostToken: session.hostToken, role: 'host',
        members: membersList(session), private: session.private,
        state: session.state, serverTime: session.stateServerTime || now(),
        seq: session.seq,
      });
      const m = { type: 'members', members: membersList(session) };
      for (const other of session.members.keys()) if (other !== ws) send(other, m);
      return;
    }
    case 'state': {
      // Shared control (v3.6): ANY member may drive playback — guest
      // skip/pause/seek/queue/play-next are first-class. Last action
      // wins, ordered by the relay's monotonic seq. A heartbeat whose
      // sender hasn't seen the latest action (baseSeq behind) is stale
      // and dropped, so a host heartbeat can't clobber a guest's skip
      // that landed a moment earlier.
      const session = ws._session;
      if (!session) return sendError(ws, 'not in a session', 'not_in_session');
      const state = cleanState(msg.state);
      if (!state) return sendError(ws, 'invalid state', 'invalid_state');
      const baseSeq = Number.isInteger(msg.baseSeq) ? msg.baseSeq : null;
      if (msg.kind === 'heartbeat' && baseSeq !== null && baseSeq < session.seq) {
        return send(ws, { type: 'state-ack', seq: session.seq, dropped: true });
      }
      const serverTime = now();
      state.serverTime = serverTime; // listeners extrapolate positionSec from this stamp
      session.seq += 1;
      session.state = state;
      session.stateServerTime = serverTime;
      session.lastHostActivity = serverTime;
      const me = session.members.get(ws) || { name: 'someone', role: ws._role };
      const action = typeof msg.action === 'string'
        ? msg.action.trim().slice(0, 80) : '';
      const out = {
        type: 'state', state, serverTime, seq: session.seq,
        from: { name: me.name, role: me.role },
      };
      if (action) out.action = action;
      for (const other of session.members.keys()) if (other !== ws) send(other, out);
      // Sender already applied locally; ack carries the assigned seq so
      // its baseSeq stays current (no echo, no feedback loop).
      return send(ws, { type: 'state-ack', seq: session.seq });
    }
    case 'ping': {
      if (ws._session) ws._session.lastHostActivity = now();
      return send(ws, { type: 'pong', t0: msg.t0, serverTime: now() });
    }
    case 'leave': {
      detach(ws);
      return;
    }
    default:
      return sendError(ws, 'unknown message type', 'unknown_type');
  }
}

// Idle expiry: no host state/ping for IDLE_MS ends the session.
setInterval(() => {
  const t = now();
  for (const s of [...sessions.values()]) {
    if (s.hostWs && t - s.lastHostActivity > IDLE_MS) endSession(s, 'expired');
  }
}, 60000).unref();

const { handleShared } = require('./shared-api');

const server = http.createServer((req, res) => {
  const pathname = (req.url || '').split('?')[0];
  // Shared playlists / covers / order / radio HTTP API (shared-api.js).
  // Auth is verified there against Navidrome; nothing with credentials
  // is logged here either.
  if (pathname === '/shared' || pathname.startsWith('/shared/')) {
    handleShared(req, res).catch((e) => {
      log('shared handler error', e.message);
      if (!res.headersSent) {
        res.writeHead(500, { 'Content-Type': 'application/json' });
        res.end(JSON.stringify({ error: { code: 'server_error', message: 'server error' } }));
      }
    });
    return;
  }
  if (req.url === '/health' || req.url === '/') {
    res.writeHead(200, { 'Content-Type': 'application/json' });
    res.end(JSON.stringify({ ok: true, sessions: sessions.size, uptimeSec: Math.floor(process.uptime()) }));
  } else {
    res.writeHead(404, { 'Content-Type': 'application/json' });
    res.end(JSON.stringify({ ok: false }));
  }
});

const wss = new WebSocketServer({ server, maxPayload: MAX_PAYLOAD });

wss.on('connection', (ws, req) => {
  const path = (req.url || '').split('?')[0];
  if (path !== '/sync' && path !== '/') { ws.close(4404, 'not found'); return; }
  const fwd = req.headers['x-forwarded-for'];
  ws._ip = (typeof fwd === 'string' && fwd.split(',')[0].trim()) || req.socket.remoteAddress || 'unknown';
  const openForIp = (connectionCounts.get(ws._ip) || 0) + 1;
  if (openForIp > MAX_CONNECTIONS_PER_IP) { ws.close(4429, 'too many connections'); return; }
  connectionCounts.set(ws._ip, openForIp);
  ws._session = null;
  ws._role = null;
  ws._alive = true;
  ws._msgWindow = { at: now(), state: 0, ping: 0, other: 0 };
  ws.on('pong', () => { ws._alive = true; });
  ws.on('message', (data, isBinary) => {
    if (isBinary) return sendError(ws, 'text JSON only', 'invalid_message');
    let msg;
    try { msg = JSON.parse(data.toString('utf8')); } catch (_) { return sendError(ws, 'invalid JSON', 'invalid_message'); }
    // Soft size cap for every message type. A state under the cap is
    // still windowed by cleanState; anything over it is dropped with
    // an error and the socket/session stay alive.
    if (data.length > MAX_MESSAGE) {
      return sendError(ws, 'message too large', 'too_large');
    }
    if (!msg || typeof msg.type !== 'string') return sendError(ws, 'invalid message', 'invalid_message');
    // Per-socket message-rate budget: playback state is frequent but
    // never legitimately >10/s; ping is a 10s clock check.
    const win = ws._msgWindow;
    if (now() - win.at >= 1000) { win.at = now(); win.state = 0; win.ping = 0; win.other = 0; }
    const bucket = msg.type === 'state' ? 'state' : msg.type === 'ping' ? 'ping' : 'other';
    win[bucket]++;
    const msgLimit = bucket === 'state' ? 10 : bucket === 'ping' ? 2 : 20;
    if (win[bucket] > msgLimit) return sendError(ws, 'too many messages, slow down', 'rate_limited');
    try { handle(ws, msg); } catch (e) { log('handler error', e.message); sendError(ws, 'server error', 'server_error'); }
  });
  ws.on('close', () => {
    const left = (connectionCounts.get(ws._ip) || 1) - 1;
    if (left > 0) connectionCounts.set(ws._ip, left); else connectionCounts.delete(ws._ip);
    detach(ws);
  });
  ws.on('error', () => { /* close follows */ });
});

// Protocol-level heartbeat: drop half-open sockets (triggers host grace).
setInterval(() => {
  for (const ws of wss.clients) {
    if (!ws._alive) { try { ws.terminate(); } catch (_) {} continue; }
    ws._alive = false;
    try { ws.ping(); } catch (_) {}
  }
}, 30000).unref();

server.listen(PORT, () => log(`sync relay listening on :${PORT} (ws path /sync)`));
