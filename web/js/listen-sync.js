/* Listen Together — pure sync math + protocol helpers.
   Kept DOM-free so it can be unit-tested in Node with a mock socket.
   Protocol: wss://<player-origin>/sync, JSON messages.
   No credentials ever go through the relay — track IDs/metadata only. */
(function (root) {
  'use strict';

  /* Clock offset from one ping/pong sample.
     t0 = client send time, t1 = client receive time, serverTime = relay clock.
     offset = serverTime - midpoint(t0, t1); add offset to Date.now() to
     estimate the relay's clock. */
  function offsetFromPong(t0, t1, serverTime) {
    return { offset: serverTime - (t0 + t1) / 2, rtt: t1 - t0 };
  }

  /* Keep the lowest-RTT sample (least queuing noise), but let samples age
     out so a stale best doesn't pin us to an old clock estimate forever. */
  function betterSample(current, candidate, now, maxAgeMs) {
    if (!candidate || !isFinite(candidate.offset) || candidate.rtt < 0) return current;
    if (!current) return { offset: candidate.offset, rtt: candidate.rtt, at: now };
    if (now - current.at > (maxAgeMs || 60000)) {
      return { offset: candidate.offset, rtt: candidate.rtt, at: now };
    }
    if (candidate.rtt < current.rtt) {
      return { offset: candidate.offset, rtt: candidate.rtt, at: now };
    }
    return current;
  }

  /* Where the guest should be right now, given the host's last state.
     state: {queue, index, playing, positionSec}; serverTime = relay clock
     when the state was stamped; offset from ping/pong; now = Date.now(). */
  function targetPosition(state, serverTime, offset, now) {
    if (!state) return 0;
    var pos = Number(state.positionSec) || 0;
    if (state.playing && serverTime != null) {
      pos += ((now + (offset || 0)) - serverTime) / 1000;
    }
    if (pos < 0) pos = 0;
    var track = state.queue && state.queue[state.index];
    var dur = track && Number(track.duration);
    if (dur > 0 && pos > dur) pos = dur;
    return pos;
  }

  /* Drift policy: hard-seek past 1.5s, gentle playbackRate nudge for
     0.25–1.5s (cleaner than audible seeks), leave smaller drift alone.
     drift = target - actual (positive = guest is behind). */
  function driftDecision(drift, playing) {
    if (!playing) {
      return Math.abs(drift) > 1.5
        ? { action: 'seek', rate: 1 }
        : { action: 'none', rate: 1 };
    }
    if (Math.abs(drift) > 1.5) return { action: 'seek', rate: 1 };
    if (drift > 0.25) return { action: 'nudge', rate: 1.03 };
    if (drift < -0.25) return { action: 'nudge', rate: 0.97 };
    return { action: 'none', rate: 1 };
  }

  function queueSignature(queue) {
    return (queue || []).map(function (t) { return t && t.id; }).join('|');
  }

  /* Join codes: uppercase alphanumerics, tolerant of spaces/dashes typed
     or pasted from a message. */
  function normalizeCode(code) {
    return String(code || '').toUpperCase().replace(/[^A-Z0-9]/g, '').slice(0, 12);
  }

  /* Minimal track shape that crosses the relay — never credentials.
     Strings are capped so a windowed queue has a bounded payload even
     with pathological metadata. */
  function relayTrack(song) {
    var cap = function (v) { return String(v || '').slice(0, 200); };
    var out = {
      id: song.id, title: cap(song.title), artist: cap(song.artist),
      album: cap(song.album), coverArt: cap(song.coverArt),
      duration: song.duration || 0
    };
    /* Free Radio in Listen Together: the station stream URL crosses
       the relay (public URL, no credentials) so everyone hears the
       same live broadcast. Live = no position sync, just play/pause. */
    if (song.radio && song.radio.streamUrl) {
      out.radioStream = cap(song.radio.streamUrl);
      if (song.radio.artUrl) out.radioArt = cap(song.radio.artUrl);
    }
    return out;
  }

  /* Synced-queue window (Dec 24, 2026 host reconnect loop): the relay
     caps queues at 200 tracks and messages at 256KB, but a host whose
     queue is the whole library (2,287 tracks ≈ 354KB of JSON) used to
     broadcast ALL of it right after 'created'. The relay terminated
     the socket (close 1009), the client rejoined ~1s later and
     re-broadcast the same oversized state, looping until the join
     rate limit kicked the host out. Guests never broadcast on join,
     which is why joining worked and hosting didn't.
     Fix: only a window around the current track crosses the relay —
     up to `prevCount` tracks behind (so Previous still works) and the
     rest ahead. The local queue is untouched; only the wire copy is
     windowed, with the index adjusted into the window. */
  var MAX_SYNC_QUEUE = 200;
  var SYNC_PREV = 40;
  function windowQueue(queue, index, maxTracks, prevCount) {
    queue = queue || [];
    var max = maxTracks > 0 ? Math.floor(maxTracks) : MAX_SYNC_QUEUE;
    var prev = prevCount == null ? SYNC_PREV : Math.max(0, Math.floor(prevCount));
    if (!queue.length) return { queue: [], index: 0, start: 0 };
    var idx = Number.isInteger(index) ? index : 0;
    idx = Math.min(Math.max(idx, 0), queue.length - 1);
    if (queue.length <= max) return { queue: queue.slice(), index: idx, start: 0 };
    var start = Math.min(Math.max(idx - prev, 0), queue.length - max);
    return { queue: queue.slice(start, start + max), index: idx - start, start: start };
  }

  var api = {
    offsetFromPong: offsetFromPong,
    betterSample: betterSample,
    targetPosition: targetPosition,
    driftDecision: driftDecision,
    queueSignature: queueSignature,
    normalizeCode: normalizeCode,
    relayTrack: relayTrack,
    windowQueue: windowQueue,
    MAX_SYNC_QUEUE: MAX_SYNC_QUEUE,
    SYNC_PREV: SYNC_PREV
  };
  root.ListenSync = api;
  if (typeof module !== 'undefined' && module.exports) module.exports = api;
})(typeof window !== 'undefined' ? window : globalThis);
