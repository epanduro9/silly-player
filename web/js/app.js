/* Navidrome Player — web edition (PWA) v13. Feature parity target with
   the Android app: 40 animated themes (incl. Chiikawa, Hachiware,
   Usagi, Momonga, Cinnamoroll), Moods, Surprise me,
   Discovery, sort + Randomize, Play next / Add to queue, Liked,
   More like this, artwork add/search, error codes + Diagnostics.
   Dec 24, 2026: shared playlists with the partner, custom playlist covers,
   drag-reorder playlists (favorites pinned), Artist Shuffle and
   Free Radio — backend API in the relay (shared-api.js, /shared/v1).
   v11: sleep timer (fade + local-only pause), Duet Stats, karaoke
   synced lyrics, Smart Radio.
   Browser/iOS can't do: offline downloads, CarPlay. */
(function () {
'use strict';
var $ = function (s, r) { return (r || document).querySelector(s); };
var el = function (html) { var d = document.createElement('div'); d.innerHTML = html; return d.firstElementChild; };
var esc = function (s) { return String(s == null ? '' : s).replace(/[&<>"']/g, function (c) {
  return { '&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;' }[c]; }); };
var fmtTime = function (sec) {
  sec = Number(sec);
  if (!isFinite(sec) || sec < 0) sec = 0; /* transcoded streams report Infinity */
  sec = Math.floor(sec);
  var m = Math.floor(sec / 60), s = sec % 60;
  return m + ':' + (s < 10 ? '0' : '') + s;
};
var shuffle = function (a) { a = a.slice(); for (var i = a.length - 1; i > 0; i--) {
  var j = Math.floor(Math.random() * (i + 1)); var t = a[i]; a[i] = a[j]; a[j] = t; } return a; };

/* ---------------- storage ---------------- */
var store = {
  get: function (k, d) { try { var v = localStorage.getItem('npw.' + k);
    return v == null ? d : JSON.parse(v); } catch (e) { return d; } },
  set: function (k, v) { try { localStorage.setItem('npw.' + k, JSON.stringify(v)); } catch (e) {} },
  del: function (k) { try { localStorage.removeItem('npw.' + k); } catch (e) {} }
};
var settings = Object.assign({
  theme: 'pastel_dream', style: null, quality: 'mp3_256', scrobble: true,
  sort: {}, lastTab: 'home', volume: 1, muted: false, sleepDim: false
}, store.get('settings', {}));
if (typeof settings.volume !== 'number' || !isFinite(settings.volume))
  settings.volume = 1;
settings.volume = Math.min(1, Math.max(0, settings.volume));
settings.muted = !!settings.muted;
function saveSettings() { store.set('settings', settings); }
var session = store.get('session', null); /* {server, username, salt, token} — never the password */
var artOverrides = store.get('artOverrides', {});
var diagnostics = store.get('diagnostics', []);

/* ---------------- errors (same codes as Android) ---------------- */
var ERROR_TEXT = {
  'SRV-001': 'The server took too long to respond. Check your connection and try again.',
  'AUTH-002': 'Login failed — wrong username or password.',
  'NET-003': 'No network connection. Check Wi-Fi or mobile data.',
  'PLAY-004': 'Playback failed — the song could not be played. Check your connection or try another song.',
  'PLST-005': 'Playlist could not be loaded or saved. Try again.',
  'ART-006': 'Artwork search found nothing. Try adding your own image instead.',
  'SRV-008': 'The server returned an error.',
  /* Add-music downloader (relay DL-001..DL-018, DOWNLOAD_API.md) */
  'DL-001': 'The downloader is not configured on this server.',
  'DL-002': 'That input or link is not supported.',
  'DL-003': 'Soulseek is unavailable right now. Try again later, or use the YouTube fallback.',
  'DL-004': 'That file is below the quality floor.',
  'DL-005': 'That search result expired. Search again.',
  'DL-006': 'The YouTube fallback is unavailable or failed.',
  'DL-007': 'That download failed — the peer may have gone offline. Pick another result.',
  'DL-008': 'The download could not be filed into the library.',
  'DL-010': 'That song is already in your library.',
  'DL-011': 'Only your own downloads can be cancelled.',
  'DL-012': 'That download was interrupted by a server restart.',
  'DL-013': 'Too many requests — wait a minute and try again.',
  'DL-014': 'That download job was not found.',
  'DL-015': 'Downloaded; the library scan or shared-playlist add is still pending.',
  'DL-016': 'That download timed out.',
  'DL-018': 'The download queue is full. Wait for some to finish.',
  'GEN-000': 'Something unexpected happened.'
};
function AppError(code, detail, message) {
  this.code = code;
  this.message = message || ERROR_TEXT[code] || ERROR_TEXT['GEN-000'];
  this.detail = detail || ''; this.time = new Date();
}
function logError(err) {
  diagnostics.unshift({ code: err.code, message: err.message, detail: err.detail,
    time: err.time.toISOString(), host: serverHost() });
  diagnostics = diagnostics.slice(0, 50);
  store.set('diagnostics', diagnostics);
}
function errorDetailsText(err) {
  return 'Code: ' + err.code + '\nMessage: ' + err.message +
    '\nTime: ' + err.time.toLocaleString() + '\nServer: ' + serverHost() +
    (err.detail ? '\nDetail: ' + err.detail : '');
}
function showError(err, retryFn) {
  logError(err);
  openSheet(
    '<h3><span style="color:var(--accent)">' + err.code + '</span></h3>' +
    '<p style="line-height:1.55;margin:0 0 18px">' + esc(err.message) + '</p>' +
    (retryFn ? '<button class="btn" id="errRetry" style="width:100%;margin-bottom:10px">Try again</button>' : '') +
    '<button class="btn ghost" id="errCopy" style="width:100%">Copy details</button>',
    function (panel) {
      var r = $('#errRetry', panel);
      if (r) r.onclick = function () { closeSheet(); retryFn(); };
      $('#errCopy', panel).onclick = function () { copyText(errorDetailsText(err)); toast('Details copied'); };
    });
}
function copyText(text) {
  if (navigator.clipboard && navigator.clipboard.writeText) {
    navigator.clipboard.writeText(text).catch(function () { fallbackCopy(text); });
  } else fallbackCopy(text);
}
function fallbackCopy(text) {
  var ta = document.createElement('textarea');
  ta.value = text; ta.style.position = 'fixed'; ta.style.opacity = '0';
  document.body.appendChild(ta); ta.select();
  try { document.execCommand('copy'); } catch (e) {}
  ta.remove();
}
var toastTimer = 0;
function toast(msg) {
  var t = $('#toast'); t.textContent = msg; t.hidden = false;
  clearTimeout(toastTimer);
  toastTimer = setTimeout(function () { t.hidden = true; }, 2400);
}

/* ---------------- Subsonic API ---------------- */
var CFG = window.PLAYER_CONFIG || {};
var PARTNER_LABEL = CFG.partnerName || 'your partner';
var SHARED_HEADING = CFG.partnerName ? 'Shared with ' + CFG.partnerName + ' ♡' : 'Shared playlists ♡';
var DISCOVERY_LABEL = CFG.discoveryLabel || 'Discovery';
var DEFAULT_SERVER = CFG.defaultServer || window.location.origin;
function serverHost() {
  try { return new URL(session ? session.server : DEFAULT_SERVER).host; }
  catch (e) { return window.location.host; }
}
/* Same-origin proxy: when the server is the default, API calls go to
   /rest/... on this site and nginx forwards them to Navidrome — no CORS. */
function apiBase() {
  if (!session) return '';
  var s = session.server.replace(/\/+$/, '');
  return s === DEFAULT_SERVER ? '' : s;
}
function authParams() {
  return 'u=' + encodeURIComponent(session.username) +
    '&t=' + session.token + '&s=' + session.salt +
    '&v=1.16.1&c=NavidromeWebPlayer&f=json';
}
function apiUrl(method, params) {
  var q = authParams();
  if (params) for (var k in params) {
    var v = params[k];
    if (Array.isArray(v)) v.forEach(function (x) { q += '&' + k + '=' + encodeURIComponent(x); });
    else if (v != null) q += '&' + k + '=' + encodeURIComponent(v);
  }
  return apiBase() + '/rest/' + method + '?' + q;
}
function api(method, params, opts) {
  opts = opts || {};
  var attempt = function () {
    var ctrl = ('AbortController' in window) ? new AbortController() : null;
    var timer = ctrl && setTimeout(function () { ctrl.abort(); }, opts.timeout || 30000);
    return fetch(apiUrl(method, params), ctrl ? { signal: ctrl.signal } : {})
      .then(function (resp) {
        if (timer) clearTimeout(timer);
        if (!resp.ok) throw new AppError('SRV-001', 'HTTP ' + resp.status + ' on ' + method);
        return resp.json();
      })
      .then(function (json) {
        var r = json && json['subsonic-response'];
        if (!r) throw new AppError('SRV-008', 'Malformed response on ' + method);
        if (r.status !== 'ok') {
          var e = r.error || {};
          if (e.code === 40) throw new AppError('AUTH-002', e.message || '');
          throw new AppError(opts.areaCode || 'SRV-008', (e.message || '') + ' (code ' + e.code + ')');
        }
        return r;
      })
      .catch(function (err) {
        if (timer) clearTimeout(timer);
        if (err instanceof AppError) throw err;
        if (!navigator.onLine) throw new AppError('NET-003', String(err && err.message || err));
        throw new AppError('SRV-001', String(err && err.name === 'AbortError'
          ? 'Timed out on ' + method : (err && err.message || err)));
      });
  };
  return attempt().catch(function (err) {
    /* one automatic retry for read endpoints, like the Android app */
    if (!opts.noRetry && (err.code === 'SRV-001')) {
      return new Promise(function (res) { setTimeout(res, 1500); }).then(attempt);
    }
    throw err;
  });
}
function coverUrl(id, size) {
  if (!id) return null;
  if (artOverrides[id]) return artOverrides[id];
  return apiBase() + '/rest/getCoverArt?id=' + encodeURIComponent(id) +
    '&size=' + (size || 400) + '&' + authParams();
}
var UNDECODABLE = ['alac','m4a','ape','wma','dsf','dff','aiff','aif','shn','tta','wv','mpc','tak','mka'];
/* Auto quality (Android v3.0 parity): lossless on Wi-Fi/ethernet,
   MP3 256k otherwise. navigator.connection is missing on iOS Safari,
   so unknown networks stay compressed — the safe iPhone default. */
function effectiveQuality() {
  if (settings.quality !== 'auto') return settings.quality;
  var c = navigator.connection || {};
  return (c.type === 'wifi' || c.type === 'ethernet') ? 'original' : 'mp3_256';
}
function streamPlan(song, forceMp3) {
  var suffix = (song.suffix || '').toLowerCase();
  var q = effectiveQuality();
  if (forceMp3) return { format: 'mp3', maxBitRate: 320 };
  if (q === 'original' && UNDECODABLE.indexOf(suffix) < 0) return null; /* raw file */
  if (q === 'original') return { format: 'mp3', maxBitRate: 320 };
  var br = q === 'mp3_192' ? 192 : q === 'mp3_320' ? 320 : 256;
  if (suffix === 'mp3' && song.bitRate && song.bitRate <= br) return null;
  return { format: 'mp3', maxBitRate: br };
}
function streamUrl(song, forceMp3, offsetSec) {
  var params = { id: song.id };
  var plan = streamPlan(song, forceMp3);
  if (plan) { params.format = plan.format; params.maxBitRate = plan.maxBitRate; }
  /* Transcoded streams report duration=Infinity and often expose no
     seekable range, so a mid-track start/seek asks Navidrome to begin
     the transcode at timeOffset instead of seeking the element. */
  if (plan && offsetSec > 0) params.timeOffset = Math.floor(offsetSec);
  return apiUrl('stream', params);
}

/* ---------------- data ---------------- */
var cache = { songs: null, songsAt: 0, playlists: null, starred: null };
function normSong(s) {
  return {
    id: s.id, title: s.title || 'Unknown', artist: s.artist || s.displayArtist || 'Unknown artist',
    album: s.album || '', albumId: s.albumId, artistId: s.artistId,
    coverArt: s.coverArt || s.albumId || s.artistId, duration: s.duration || 0,
    genre: s.genre || (s.genres && s.genres[0] && s.genres[0].name) || '',
    bpm: s.bpm || 0, playCount: s.playCount || 0, starred: !!s.starred,
    suffix: s.suffix || '', bitRate: s.bitRate || 0, track: s.track || 0,
    year: s.year || 0, musicBrainzId: s.musicBrainzId || '',
    created: s.created || ''
  };
}
function allSongs(force) {
  if (!force && cache.songs && Date.now() - cache.songsAt < 5 * 60 * 1000)
    return Promise.resolve(cache.songs);
  return api('search3', { query: '', songCount: 10000, albumCount: 0, artistCount: 0 })
    .then(function (r) {
      var songs = ((r.searchResult3 || {}).song || []).map(normSong);
      cache.songs = songs; cache.songsAt = Date.now();
      return songs;
    });
}
function allAlbums() {
  var out = [];
  var page = function (offset) {
    return api('getAlbumList2', { type: 'alphabeticalByName', size: 500, offset: offset })
      .then(function (r) {
        var albums = (r.albumList2 && r.albumList2.album) || [];
        out = out.concat(albums);
        return albums.length === 500 ? page(offset + 500) : out;
      });
  };
  return page(0);
}
function getPlaylists() {
  return api('getPlaylists').then(function (r) {
    cache.playlists = (r.playlists && r.playlists.playlist) || [];
    return cache.playlists;
  });
}
function getPlaylist(id) {
  return api('getPlaylist', { id: id }, { areaCode: 'PLST-005' }).then(function (r) {
    var p = r.playlist || {};
    p.songs = (p.entry || p.song || []).map(normSong);
    return p;
  });
}
function getStarred() {
  return api('getStarred2').then(function (r) {
    var s = r.starred2 || {};
    cache.starred = (s.song || []).map(normSong);
    return cache.starred;
  }).catch(function () {
    return api('getStarred').then(function (r) {
      var s = r.starred || {};
      cache.starred = (s.song || []).map(normSong);
      return cache.starred;
    });
  });
}
function setStarred(song, on) {
  song.starred = on;
  return api(on ? 'star' : 'unstar', { id: song.id }, { noRetry: true })
    .catch(function (e) { song.starred = !on; throw e; });
}


/* ---------------- shared playlists / covers / order / radio ----------------
   Backend: the relay process serves /shared/v1/* (shared-api.js),
   proxied same-origin by nginx. Auth = the same Subsonic token/salt
   the player already holds, sent as headers; the server verifies it
   against Navidrome. Only available on the default server (same
   origin); a custom server gets a clear note instead of CORS errors. */
var sharedState = { playlists: null, covers: {}, order: [], favorites: [],
  radio: null, loaded: false, available: true };
function sharedAvailable() { return !!session && apiBase() === ''; }
function sharedFetch(path, opts) {
  opts = opts || {};
  if (!sharedAvailable()) {
    if (opts.dl) {
      var ncErr = new AppError('DL-001');
      ncErr.notConfigured = true;
      return Promise.reject(ncErr);
    }
    return Promise.reject(new AppError('PLST-005',
      'Shared playlists need the player server (same site as this web player)'));
  }
  var headers = {
    'X-Navidrome-User': session.username,
    'X-Navidrome-Token': session.token,
    'X-Navidrome-Salt': session.salt
  };
  var init = { method: opts.method || 'GET', headers: headers };
  var ctrl = window.AbortController ? new AbortController() : null;
  var timer = ctrl ? setTimeout(function () { ctrl.abort(); },
    opts.timeout || (opts.body !== undefined ? 120000 : 30000)) : null;
  if (ctrl) init.signal = ctrl.signal;
  if (opts.json !== undefined) {
    headers['Content-Type'] = 'application/json';
    init.body = JSON.stringify(opts.json);
  } else if (opts.body !== undefined) {
    headers['Content-Type'] = opts.contentType || 'image/jpeg';
    init.body = opts.body;
  }
  return fetch('/shared/v1' + path, init).then(function (resp) {
    if (timer) clearTimeout(timer);
    return resp.json().catch(function () { return {}; }).then(function (json) {
      if (!resp.ok) {
        var msg = json && json.error && json.error.message;
        var serverCode = json && json.error && json.error.code;
        if (opts.dl) {
          /* Downloader errors keep their DL-xxx code + plain message.
             A bare 404/501 with no DL code = old relay without the
             download routes = DL-001 not configured (calm state). */
          var dlErr;
          if (serverCode && /^DL-/.test(serverCode)) {
            dlErr = new AppError(serverCode, '', msg || undefined);
            dlErr.notConfigured = serverCode === 'DL-001';
            dlErr.confirmKind = serverCode === 'DL-004' ? 'lowQuality'
              : serverCode === 'DL-010' ? 'duplicate' : null;
          } else if (resp.status === 404 || resp.status === 501) {
            dlErr = new AppError('DL-001', '', msg || undefined);
            dlErr.notConfigured = true;
          } else if (resp.status === 401 || resp.status === 403) {
            dlErr = new AppError(opts.dl,
              'Login rejected (HTTP ' + resp.status + ')',
              'The server rejected the login. Check your Navidrome login.');
          } else {
            dlErr = new AppError(opts.dl, 'HTTP ' + resp.status, msg || undefined);
          }
          throw dlErr;
        }
        throw new AppError(resp.status === 401 ? 'AUTH-002' : 'PLST-005',
          msg || ('Shared server HTTP ' + resp.status));
      }
      return json;
    });
  }).catch(function (err) {
    if (timer) clearTimeout(timer);
    if (err instanceof AppError) throw err;
    if (opts.dl)
      throw new AppError(opts.dl, String(err && err.name === 'AbortError'
        ? 'Timed out' : (err && err.message || err)));
    if (err && err.name === 'AbortError')
      throw new AppError('NET-003', 'Shared server took too long to respond');
    throw new AppError('NET-003', String(err && err.message || err));
  });
}
function loadSharedMeta(force) {
  if (!sharedAvailable()) { sharedState.available = false; return Promise.resolve(sharedState); }
  if (sharedState.loaded && !force) return Promise.resolve(sharedState);
  return Promise.all([
    sharedFetch('/shared-playlists'),
    sharedFetch('/playlist-covers'),
    sharedFetch('/order')
  ]).then(function (res) {
    sharedState.playlists = res[0].playlists || [];
    sharedState.covers = res[1].covers || {};
    sharedState.order = res[2].order || [];
    sharedState.favorites = res[2].favorites || [];
    sharedState.loaded = true;
    sharedState.available = true;
    return sharedState;
  }).catch(function () {
    sharedState.available = false;
    return sharedState;
  });
}
function loadRadio() {
  if (sharedState.radio) return Promise.resolve(sharedState.radio);
  return sharedFetch('/radio').then(function (r) {
    sharedState.radio = r.stations || [];
    return sharedState.radio;
  });
}
/* Cover <img> loads can't send headers, so auth rides in the query
   string exactly like Subsonic coverArt URLs already do. */
function sharedCoverSrc(coverUrl) {
  if (!coverUrl) return null;
  // Auth rides in the query string, so only ever append it to a
  // same-origin path. A server-supplied absolute URL to another host
  // must not receive the Subsonic token/salt.
  try {
    var u = new URL(coverUrl, window.location.origin);
    if (u.origin !== window.location.origin) return null;
    coverUrl = u.pathname + u.search;
  } catch (e) { return null; }
  return coverUrl + (coverUrl.indexOf('?') >= 0 ? '&' : '?') + authParams();
}
function customPlaylistCoverSrc(playlistId) {
  var meta = sharedState.covers[playlistId];
  return meta ? sharedCoverSrc(meta.coverUrl) : null;
}
function songMeta(song) {
  return { id: song.id, title: song.title, artist: song.artist, album: song.album,
    albumId: song.albumId, artistId: song.artistId, coverArt: song.coverArt,
    duration: song.duration, genre: song.genre, suffix: song.suffix,
    bitRate: song.bitRate, track: song.track, year: song.year };
}
function isFavorite(key) { return sharedState.favorites.indexOf(key) >= 0; }
function saveOrder() {
  return sharedFetch('/order', { method: 'PUT',
    json: { order: sharedState.order, favorites: sharedState.favorites } })
    .catch(function (e) { showError(e); });
}
function toggleFavorite(key) {
  var i = sharedState.favorites.indexOf(key);
  if (i >= 0) sharedState.favorites.splice(i, 1);
  else sharedState.favorites.push(key);
  return saveOrder();
}
/* Favorites first, then the user's saved order, then anything new. */
function sortByUserOrder(items, keyOf) {
  var orderIndex = {};
  sharedState.order.forEach(function (k, i) { orderIndex[k] = i; });
  return items.slice().sort(function (a, b) {
    var ka = keyOf(a), kb = keyOf(b);
    var fa = isFavorite(ka) ? 0 : 1, fb = isFavorite(kb) ? 0 : 1;
    if (fa !== fb) return fa - fb;
    var oa = orderIndex[ka] != null ? orderIndex[ka] : 1e9;
    var ob = orderIndex[kb] != null ? orderIndex[kb] : 1e9;
    return oa - ob;
  });
}

/* ---------------- Add music downloader (v13) ----------------
   Relay /shared/v1/download/* (DOWNLOAD_API.md): Soulseek search/pick
   FLAC-first + YouTube fallback, jobs with added-by, optional add to a
   shared playlist. DL-xxx errors show plainly; DL-001 = downloader
   not configured on this server (calm self-host state); DL-004 /
   DL-010 ask for confirmation, then resend with the allow flag. */
var dlState = {
  query: '', searching: false, result: null, jobs: [],
  jobsLoaded: false, notConfigured: false, status: null,
  error: null, starting: {}, cancelling: {},
  sharedPlaylistId: null, pollTimer: 0, confirm: null, statusChecked: false
};
function dlIsLink(text) {
  var t = String(text || '').trim().toLowerCase();
  return t.indexOf('http://') === 0 || t.indexOf('https://') === 0 ||
    t.indexOf('www.') === 0 || t.indexOf('youtube.com/') >= 0 ||
    t.indexOf('youtu.be/') >= 0 || t.indexOf('open.spotify.com/') >= 0 ||
    t.indexOf('music.apple.com/') >= 0;
}
function dlLinkKind(text) {
  var t = String(text || '').trim().toLowerCase();
  if (t.indexOf('youtube.com') >= 0 || t.indexOf('youtu.be') >= 0) return 'YouTube';
  if (t.indexOf('spotify.com') >= 0) return 'Spotify';
  if (t.indexOf('music.apple.com') >= 0) return 'Apple Music';
  return dlIsLink(t) ? 'link' : null;
}
function dlFmtSize(bytes) {
  bytes = Number(bytes);
  if (!bytes || bytes <= 0) return null;
  var mb = bytes / (1024 * 1024);
  if (mb >= 1024) return (mb / 1024).toFixed(1) + ' GB';
  if (mb >= 10) return Math.round(mb) + ' MB';
  if (mb >= 1) return mb.toFixed(1) + ' MB';
  return Math.round(bytes / 1024) + ' KB';
}
function dlNormCandidate(r) {
  if (!r) return null;
  var format = String(r.format || r.suffix || '').toLowerCase() || null;
  return {
    id: r.resultId || r.id || r.candidateId || r.filename || '',
    title: r.titleGuess || r.title || r.filename || 'Unknown title',
    artist: r.artistGuess || r.artist || null,
    album: r.album || null,
    filename: r.filename || null,
    format: format,
    lossless: !!r.lossless || ['flac','alac','wav','aiff','aif','ape','wv'].indexOf(format) >= 0,
    bitRateKbps: r.bitrateKbps || r.bitRateKbps || r.bitRate || null,
    durationSec: r.durationSec || r.duration || null,
    sizeBytes: r.sizeBytes || r.size || null,
    peer: r.username || r.peerUsername || r.peer || null,
    score: (typeof r.score === 'number') ? r.score : null,
    inLibrary: !!(r.alreadyInLibrary || r.inLibrary),
    belowQualityFloor: !!r.belowQualityFloor,
    qualityOk: (r.qualityOk === undefined) ? null : r.qualityOk
  };
}
function dlSortCandidates(list) {
  function rank(c) {
    if (c.format === 'flac') return 0;
    if (c.lossless) return 1;
    if (c.format === 'opus' || c.format === 'ogg') return 2;
    if (c.format === 'mp3' || c.format === 'aac' || c.format === 'm4a') return 3;
    return 4;
  }
  return list.slice().sort(function (a, b) {
    return rank(a) - rank(b) ||
      (b.bitRateKbps || 0) - (a.bitRateKbps || 0) ||
      (b.score || 0) - (a.score || 0) ||
      (b.sizeBytes || 0) - (a.sizeBytes || 0);
  });
}
/* Groups for the picker: server groups win (likely = first), else
   likely = score >= 70, else the FLAC-first top handful. */
function dlGroups(resp) {
  var groups = [];
  if (resp && Array.isArray(resp.groups) && resp.groups.length) {
    resp.groups.forEach(function (g, i) {
      var cs = (g.results || []).map(dlNormCandidate).filter(Boolean);
      if (!cs.length) return;
      var label = [g.artistGuess, g.titleGuess].filter(Boolean).join(' — ') ||
        g.label || (i === 0 ? 'Likely match' : 'Other results');
      groups.push({ label: label, likely: i === 0, candidates: dlSortCandidates(cs) });
    });
    if (groups.length) return groups;
  }
  var all = ((resp && resp.results) || []).map(dlNormCandidate).filter(Boolean);
  if (!all.length) return [];
  var likely = all.filter(function (c) { return c.score != null && c.score >= 70; });
  var rest;
  if (likely.length) {
    rest = all.filter(function (c) { return likely.indexOf(c) < 0; });
  } else {
    likely = dlSortCandidates(all).slice(0, 5);
    rest = all.filter(function (c) { return likely.indexOf(c) < 0; });
  }
  groups.push({ label: 'Likely match', likely: true, candidates: dlSortCandidates(likely) });
  if (rest.length)
    groups.push({ label: 'Other results', likely: false, candidates: dlSortCandidates(rest) });
  return groups;
}
function dlCandidateMeta(c) {
  return [
    c.format ? c.format.toUpperCase() : null,
    c.bitRateKbps ? c.bitRateKbps + ' kbps' : null,
    c.durationSec ? fmtTime(c.durationSec) : null,
    dlFmtSize(c.sizeBytes),
    c.peer ? 'from ' + c.peer : null
  ].filter(Boolean).join(' · ');
}
function dlNormJob(j) {
  if (!j || !j.id) return null;
  var prog = j.progress || {};
  var percent = (typeof prog.percent === 'number') ? prog.percent
    : (typeof j.percent === 'number' ? j.percent : null);
  return {
    id: j.id,
    title: j.title || j.filename || 'Download',
    artist: j.artist || null,
    album: j.album || null,
    status: String(j.status || 'queued').toLowerCase(),
    percent: percent,
    downloadedBytes: prog.bytesTransferred || j.downloadedBytes || null,
    totalBytes: prog.totalBytes || j.totalBytes || null,
    speedBps: prog.speedBps || j.speedBps || null,
    source: j.source || null,
    peer: j.peerUsername || j.peer || null,
    addedBy: j.addedBy || j.requestedBy || null,
    playlistAdd: j.playlistAdd || null,
    errorCode: j.error && j.error.code ? j.error.code : null,
    errorMessage: j.error && j.error.message ? j.error.message : null,
    warnings: (j.warnings || []).map(function (w) {
      return [w.code, w.message].filter(Boolean).join(' — ');
    }).filter(Boolean)
  };
}
function dlJobActive(job) {
  return ['queued','downloading','filing','scanning'].indexOf(job.status) >= 0 ||
    job.playlistAdd === 'pending';
}
function dlJobStatusLabel(job) {
  return {
    queued: 'Waiting', downloading: 'Downloading', filing: 'Adding to library',
    scanning: 'Scanning library', completed: 'In library',
    failed: 'Failed', cancelled: 'Cancelled'
  }[job.status] || job.status;
}
function dlHandleError(err) {
  if (err && err.notConfigured) {
    dlState.notConfigured = true;
    dlState.error = null;
  } else {
    dlState.error = err;
  }
}
function dlFetchStatus() {
  return sharedFetch('/download/status', { dl: 'DL-001' }).then(function (r) {
    dlState.status = r;
    dlState.notConfigured = !r.enabled;
    return r;
  }).catch(function (err) { dlHandleError(err); return null; });
}
function dlFetchJobs() {
  return sharedFetch('/download/jobs', { dl: 'DL-003' }).then(function (r) {
    var hadActive = dlState.jobs.some(dlJobActive);
    dlState.jobs = (r.jobs || []).map(dlNormJob).filter(Boolean);
    dlState.jobsLoaded = true;
    dlState.notConfigured = false;
    if (hadActive && !dlState.jobs.some(dlJobActive) &&
        dlState.jobs.some(function (j) { return j.status === 'completed'; })) {
      /* Landed in the library — Home Recently Added picks it up on
         next render; nothing else to do here. */
    }
    dlRenderJobs();
    return dlState.jobs;
  }).catch(function (err) {
    if (!dlState.jobsLoaded) dlHandleError(err);
    dlState.jobsLoaded = true;
    dlRenderJobs();
    return dlState.jobs;
  });
}
function dlSearch(input) {
  var query = String(input || '').trim();
  if (!query || dlState.searching) return Promise.resolve(null);
  dlState.query = query;
  dlState.searching = true;
  dlState.error = null;
  dlRenderResults();
  var body = dlIsLink(query) ? { link: query } : { query: query };
  /* Soulseek search collects responses server-side for up to ~30 s. */
  return sharedFetch('/download/search',
    { method: 'POST', json: body, dl: 'DL-003', timeout: 75000 })
    .then(function (r) {
      dlState.searching = false;
      dlState.notConfigured = false;
      dlState.result = {
        searchId: r.searchId || null,
        metadata: r.metadata || null,
        alreadyInLibrary: !!r.alreadyInLibrary,
        libraryMatches: r.libraryMatches || [],
        youtubeAvailable: r.youtubeAvailable !== false,
        qualityFloorKbps: r.qualityFloorKbps || null,
        groups: dlGroups(r)
      };
      dlRenderResults();
      return dlState.result;
    }).catch(function (err) {
      dlState.searching = false;
      dlHandleError(err);
      dlRenderResults();
      return null;
    });
}
function dlStart(candidate, opts) {
  opts = opts || {};
  if (!candidate || dlState.starting[candidate.id]) return Promise.resolve(null);
  if (candidate.inLibrary && !opts.allowDuplicate) {
    dlState.confirm = { kind: 'duplicate', code: 'DL-010', candidate: candidate,
      message: '“' + candidate.title + '” is already in your library. Download another copy anyway?' };
    dlRenderResults();
    return Promise.resolve(null);
  }
  if (candidate.belowQualityFloor && !opts.allowLowQuality) {
    dlState.confirm = { kind: 'lowQuality', code: 'DL-004', candidate: candidate,
      message: 'This file is below the quality floor' +
        (candidate.bitRateKbps ? ' (' + candidate.bitRateKbps + ' kbps)' : '') +
        '. Download it anyway?' };
    dlRenderResults();
    return Promise.resolve(null);
  }
  dlState.starting[candidate.id] = true;
  dlState.error = null;
  dlRenderResults();
  var body = {
    resultId: candidate.id,
    allowLowQuality: !!opts.allowLowQuality,
    allowDuplicate: !!opts.allowDuplicate,
    title: candidate.title
  };
  if (candidate.artist) body.artist = candidate.artist;
  if (candidate.album) body.album = candidate.album;
  if (dlState.sharedPlaylistId) body.addToSharedPlaylistId = dlState.sharedPlaylistId;
  return sharedFetch('/download/start', { method: 'POST', json: body, dl: 'DL-007' })
    .then(function (r) {
      delete dlState.starting[candidate.id];
      toast('Downloading ' + candidate.title + '…');
      dlRenderResults();
      return dlFetchJobs().then(function () { return r.job || null; });
    }).catch(function (err) {
      delete dlState.starting[candidate.id];
      if (err && err.confirmKind) {
        dlState.confirm = { kind: err.confirmKind, code: err.code,
          candidate: candidate, message: err.message };
      } else dlHandleError(err);
      dlRenderResults();
      return null;
    });
}
function dlStartYoutube(opts) {
  opts = opts || {};
  var query = String(dlState.query || '').trim();
  if (!query || dlState.starting.youtube) return Promise.resolve(null);
  dlState.starting.youtube = true;
  dlState.error = null;
  dlRenderResults();
  var meta = dlState.result && dlState.result.metadata;
  var body = { source: 'youtube', allowDuplicate: !!opts.allowDuplicate };
  if (dlIsLink(query)) body.link = query; else body.query = query;
  if (meta) {
    if (meta.title) body.title = meta.title;
    if (meta.artist) body.artist = meta.artist;
    if (meta.album) body.album = meta.album;
  }
  if (dlState.sharedPlaylistId) body.addToSharedPlaylistId = dlState.sharedPlaylistId;
  return sharedFetch('/download/start', { method: 'POST', json: body, dl: 'DL-006' })
    .then(function (r) {
      delete dlState.starting.youtube;
      toast('Downloading from YouTube…');
      dlRenderResults();
      return dlFetchJobs().then(function () { return r.job || null; });
    }).catch(function (err) {
      delete dlState.starting.youtube;
      if (err && err.confirmKind) {
        dlState.confirm = { kind: err.confirmKind, code: err.code,
          youtube: true, message: err.message };
      } else dlHandleError(err);
      dlRenderResults();
      return null;
    });
}
function dlCancel(job) {
  if (!job || dlState.cancelling[job.id]) return Promise.resolve(null);
  dlState.cancelling[job.id] = true;
  dlRenderJobs();
  return sharedFetch('/download/cancel',
    { method: 'POST', json: { jobId: job.id }, dl: 'DL-011' })
    .then(function () {
      delete dlState.cancelling[job.id];
      toast('Download cancelled');
      return dlFetchJobs();
    }).catch(function (err) {
      delete dlState.cancelling[job.id];
      dlHandleError(err);
      dlRenderJobs();
      dlRenderResults();
      return null;
    });
}
function dlConfirmPending() {
  var pending = dlState.confirm;
  dlState.confirm = null;
  if (!pending) return;
  if (pending.youtube) dlStartYoutube({ allowDuplicate: true });
  else if (pending.candidate) dlStart(pending.candidate, {
    allowLowQuality: pending.kind === 'lowQuality',
    allowDuplicate: pending.kind === 'duplicate'
  });
}
function dlStopPolling() {
  if (dlState.pollTimer) { clearInterval(dlState.pollTimer); dlState.pollTimer = 0; }
}
function dlStartPolling() {
  dlStopPolling();
  dlState.pollTimer = setInterval(function () {
    var top = view.stack[view.stack.length - 1];
    if (!top || top.kind !== 'addMusic') { dlStopPolling(); return; }
    dlFetchJobs();
  }, 3000);
}


/* ---------------- moods (same heuristics as Android Moods.kt) ---------------- */
var MOODS = [
  { id:'energetic', title:'Energetic', tag:'Fast and loud', sym:'⚡', a:'#ff512f', b:'#dd2476',
    genres:{punk:4,metal:4,hardcore:4,rock:3,dance:3,edm:3,electronic:2,'hip-hop':2,'hip hop':2,rap:2,'drum and bass':4,dnb:4,house:2,techno:3,pop:1}, bpm:[120,200] },
  { id:'calm', title:'Calm', tag:'Slow down', sym:'❀', a:'#43cea2', b:'#185a9d',
    genres:{ambient:4,'lo-fi':4,lofi:4,jazz:3,acoustic:3,folk:2,classical:3,piano:3,chill:4,downtempo:4,bossa:3,singer:1,dream:2,'new age':3}, bpm:[40,95] },
  { id:'happy', title:'Happy', tag:'Feel-good picks', sym:'☀', a:'#f7971e', b:'#ffd200',
    genres:{pop:3,funk:3,soul:2,disco:3,ska:3,indie:1,latin:2,reggae:2,dance:2,'j-pop':2,'k-pop':2}, bpm:[95,135] },
  { id:'melancholy', title:'Melancholy', tag:'Beautifully sad', sym:'☾', a:'#355c7d', b:'#6c5b7b',
    genres:{sad:4,slowcore:4,'dream pop':3,shoegaze:3,indie:2,folk:2,acoustic:2,emo:3,singer:2,alternative:1,ambient:1}, bpm:[40,105] },
  { id:'focus', title:'Focus', tag:'Lock in', sym:'◎', a:'#11998e', b:'#38ef7d',
    genres:{ambient:4,'lo-fi':4,lofi:4,classical:3,jazz:3,instrumental:4,piano:3,'post-rock':3,downtempo:3,chill:2,soundtrack:2,score:2}, bpm:[40,110] },
  { id:'workout', title:'Workout', tag:'Push harder', sym:'▲', a:'#232526', b:'#ff416c',
    genres:{metal:4,phonk:4,'hip-hop':3,'hip hop':3,rap:3,dance:3,edm:3,rock:3,punk:3,'drum and bass':4,trap:3,techno:2}, bpm:[125,200] },
  { id:'night_drive', title:'Night Drive', tag:'Cruise mode', sym:'✦', a:'#0f2027', b:'#8e2de2',
    genres:{synthwave:5,retrowave:5,chillwave:4,vaporwave:4,darkwave:4,synth:3,electronic:2,indie:1,dream:2,'lo-fi':1,lofi:1,wave:2}, bpm:[85,130] },
  { id:'party', title:'Party', tag:'Turn it up', sym:'✺', a:'#8e2de2', b:'#ff6a00',
    genres:{dance:4,pop:3,'hip-hop':3,'hip hop':3,rap:2,latin:3,reggaeton:4,funk:3,disco:3,house:3,edm:3,'r&b':1,soul:1}, bpm:[105,145] }
];
function moodScore(mood, song) {
  var s = 0, genre = (song.genre || '').toLowerCase();
  if (genre) for (var k in mood.genres) if (genre.indexOf(k) >= 0) s += mood.genres[k];
  if (song.bpm > 0) {
    if (song.bpm >= mood.bpm[0] && song.bpm <= mood.bpm[1]) s += 3;
    else if (song.bpm < mood.bpm[0] - 25 || song.bpm > mood.bpm[1] + 25) s -= 3;
    else s -= 1;
  }
  if (['calm','focus','melancholy'].indexOf(mood.id) >= 0 && song.duration >= 300) s += 1;
  if (['energetic','workout','party'].indexOf(mood.id) >= 0 && song.duration >= 60 && song.duration <= 240) s += 1;
  if (song.starred) s += 1;
  if (song.playCount >= 5) s += 1;
  return s;
}
function moodQueue(mood, songs, count) {
  count = count || 40;
  var seen = {}, scored = [];
  songs.forEach(function (song) {
    if (seen[song.id]) return; seen[song.id] = 1;
    scored.push({ song: song, s: moodScore(mood, song) });
  });
  var matches = scored.filter(function (x) { return x.s > 0; });
  var pool = matches.length >= Math.min(count, 10) ? matches : scored;
  return shuffle(pool.map(function (x) { return { song: x.song, k: x.s * 10 + Math.random() * 25 }; })
    .sort(function (a, b) { return b.k - a.k; })
    .slice(0, count).map(function (x) { return x.song; }));
}

/* ---------------- player engine ---------------- */
var audio = $('#audio');

/* ---------------- volume (Dec 24, 2026) ----------------
   One volume state (settings.volume/muted, persisted in localStorage)
   driving every slider: mini player, full player, Listen Together
   panel, and the ↑/↓/M keyboard shortcuts. Volume is local only —
   never broadcast to the Listen Together session.
   iOS note: on iPhone, audio.volume is effectively read-only (the
   hardware buttons own the level; setting it is silently ignored).
   We detect that (the value doesn't take), keep the slider showing
   the chosen level instead of snapping back, still honor mute via
   audio.muted, and show a "use your phone's volume buttons" note. */
var volumeUnsupported = false;
function volumePct() { return Math.round(settings.volume * 100); }
function volumeIcon() {
  if (settings.muted || settings.volume === 0) return '🔇';
  return settings.volume < 0.5 ? '🔈' : '🔊';
}
function applyVolume() {
  /* sleepFade (v11) multiplies the persisted volume during the sleep
     timer's final fade; settings.volume itself is never rewritten. */
  var target = settings.volume * (typeof sleepFade === 'number' ? sleepFade : 1);
  try { audio.volume = target; } catch (e) {}
  try { audio.muted = settings.muted; } catch (e) {}
  if (Math.abs((audio.volume || 0) - target) > 0.02)
    volumeUnsupported = true; /* iOS: hardware buttons own the level */
}
function syncVolumeUI() {
  var pct = volumePct();
  document.querySelectorAll('[data-vol-slider]').forEach(function (sl) {
    if (+sl.value !== pct) sl.value = pct;
    sl.style.setProperty('--vol-pct', pct + '%');
    sl.setAttribute('aria-valuetext', pct + '%');
  });
  document.querySelectorAll('[data-vol-mute]').forEach(function (b) {
    b.textContent = volumeIcon();
    b.setAttribute('aria-label', settings.muted ? 'Unmute' : 'Mute');
    b.setAttribute('aria-pressed', settings.muted ? 'true' : 'false');
  });
  document.querySelectorAll('[data-vol-pct]').forEach(function (n) {
    n.textContent = settings.muted ? 'Muted' : pct + '%';
  });
  document.querySelectorAll('[data-vol-note]').forEach(function (n) {
    n.hidden = !volumeUnsupported;
  });
}
function setVolume(v) {
  v = Number(v);
  if (!isFinite(v)) return;
  /* Touching the volume during the sleep fade means you're awake. */
  if (sleepActive() && sleepFade < 1) cancelSleepTimer(false);
  settings.volume = Math.min(1, Math.max(0, v));
  if (settings.volume > 0) settings.muted = false;
  saveSettings();
  applyVolume();
  syncVolumeUI();
}
function adjustVolume(delta) { /* keyboard ↑/↓ */
  setVolume((settings.muted ? 0 : settings.volume) + delta);
  toast(settings.muted || settings.volume === 0
    ? 'Muted' : 'Volume ' + volumePct() + '%');
}
function toggleMute() {
  if (sleepActive() && sleepFade < 1) cancelSleepTimer(false);
  if (settings.muted || settings.volume === 0) {
    settings.muted = false;
    if (settings.volume === 0) settings.volume = 0.5;
  } else {
    settings.muted = true;
  }
  saveSettings();
  applyVolume();
  syncVolumeUI();
}
/* Shared slider markup: mini player, full player, LT panel. Every
   instance carries the same data-* hooks so syncVolumeUI keeps them
   all in step no matter which one was dragged. */
function volumeRowHtml(cls, sliderId) {
  var pct = volumePct();
  return '<div class="vol-wrap ' + (cls || '') + '"><div class="vol-row">' +
    '<button class="vol-mute" data-vol-mute aria-label="' +
    (settings.muted ? 'Unmute' : 'Mute') + '" aria-pressed="' +
    (settings.muted ? 'true' : 'false') + '">' + volumeIcon() + '</button>' +
    '<input type="range" class="vol-slider" data-vol-slider' +
    (sliderId ? ' id="' + sliderId + '"' : '') +
    ' min="0" max="100" step="1" value="' + pct + '"' +
    ' style="--vol-pct:' + pct + '%" aria-label="Volume"' +
    ' aria-valuetext="' + pct + '%">' +
    '<span class="vol-pct" data-vol-pct>' +
    (settings.muted ? 'Muted' : pct + '%') + '</span></div>' +
    '<div class="vol-note" data-vol-note' + (volumeUnsupported ? '' : ' hidden') +
    '>Volume is set by your phone’s buttons on this device</div></div>';
}
function bindVolume(scope) {
  (scope || document).querySelectorAll('[data-vol-slider]').forEach(function (sl) {
    if (sl.dataset.volBound) return;
    sl.dataset.volBound = '1';
    sl.addEventListener('input', function () { setVolume(sl.value / 100); });
    /* dragging the slider must not open the player / toggle panels */
    ['pointerdown', 'click'].forEach(function (ev) {
      sl.addEventListener(ev, function (e) { e.stopPropagation(); });
    });
  });
  (scope || document).querySelectorAll('[data-vol-mute]').forEach(function (b) {
    if (b.dataset.volBound) return;
    b.dataset.volBound = '1';
    b.addEventListener('click', function (e) {
      e.stopPropagation(); toggleMute();
    });
  });
}
var player = {
  queue: [], index: -1, shuffle: false, repeat: 'off', /* off|all|one */
  order: [], /* play order of queue indices when shuffled */
  source: '', startedAt: 0, scrobbled: false, retries: 0, resumeAt: 0,
  forceTranscode: false, retryTimer: 0,
  streamOffset: 0, /* seconds into the track where this stream began (timeOffset) */
  intentPlaying: false, /* user/host wants playback (vs paused on purpose) */
  consecutiveFailures: 0, progressSince: 0, lastProgressAt: 0, lastProgressPos: 0
};
function positionSec() { return player.streamOffset + (audio.currentTime || 0); }
function currentSong() { return player.index >= 0 ? player.queue[player.index] : null; }
/* Transcoded streams often report duration=Infinity; fall back to the
   track's metadata duration so times/seek/scrobble stay sane. */
function trackDuration() {
  var d = audio.duration;
  if (isFinite(d) && d > 0) return d;
  var s = currentSong();
  return (s && s.duration) || 0;
}
function isPlaying() { return !audio.paused && !audio.ended && !!currentSong(); }
/* Seek within the loaded stream when the browser exposes a seekable
   range covering the target; otherwise reload the transcode at
   timeOffset (the Infinity-duration case). */
function seekToPosition(target, opts) {
  opts = opts || {};
  if (!currentSong() || isRadioSong(currentSong())) return; /* live radio: no seek */
  if (!opts.fromSync) {
    if (LT.sleepPaused) LT.sleepPaused = false; /* seeking = awake */
    if (sleepActive() && sleepFade < 1) cancelSleepTimer(false);
    if (!opts.noDuet) duetAction('seek', currentSong());
  }
  var dur = trackDuration();
  target = Math.max(0, dur > 0 ? Math.min(target, Math.max(0, dur - 0.25)) : target);
  var rel = target - player.streamOffset;
  var canSeek = rel >= 0 && isFinite(audio.duration) && audio.duration > 0;
  if (!canSeek && rel >= 0 && audio.seekable && audio.seekable.length) {
    try { canSeek = rel <= audio.seekable.end(audio.seekable.length - 1) + 1; }
    catch (e) { canSeek = false; }
  }
  if (canSeek) {
    try { audio.currentTime = rel; } catch (e) { canSeek = false; }
  }
  if (!canSeek) {
    startTrack(player.index, player.intentPlaying, target,
      { preserveRetryState: true, fromSync: !!opts.fromSync });
    return;
  }
  updateProgressUI();
  if (ltInSession() && !opts.fromSync) ltBroadcast('seeked');
}
/* Free Radio: a station becomes a one-item queue whose pseudo-song
   carries .radio; startTrack streams the station URL directly.
   Live radio has no duration/seek/scrobble — the UI shows LIVE. */
function radioSong(station) {
  return { id: 'radio:' + station.id, title: station.name,
    artist: station.provider + ' · Live radio', album: station.genre || '',
    albumId: null, artistId: null, coverArt: '', duration: 0, genre: station.genre || '',
    bpm: 0, playCount: 0, starred: false, suffix: station.format || 'mp3',
    bitRate: 0, track: 0, year: 0, musicBrainzId: '', radio: station };
}
function isRadioSong(song) { return !!(song && song.radio); }
function playRadio(station) {
  var cur = currentSong();
  if (cur && isRadioSong(cur) && cur.radio.id === station.id && !audio.paused) {
    togglePlay();
    return;
  }
  deactivateSmartRadio();
  if (LT.sleepPaused) LT.sleepPaused = false;
  player.queue = [radioSong(station)];
  player.source = 'Free Radio';
  player.shuffle = false;
  player.repeat = 'off'; /* a one-item live queue must not inherit repeat-one */
  player.order = [0];
  duetAction('pick', player.queue[0]);
  startTrack(0, true, 0, { action: 'put on ' + station.name + ' radio' });
  toast('📻 ' + station.name + ' — live');
}
/* Rebuild the shuffle play order around the current index. The order
   must always be a permutation of queue indices containing player.index;
   every queue replacement / remote adoption goes through here so a stale
   order can never replay or skip songs. */
function rebuildShuffleOrder() {
  var rest = player.queue.map(function (_, i) { return i; })
    .filter(function (i) { return i !== player.index; });
  player.order = player.index >= 0
    ? [player.index].concat(shuffle(rest)) : shuffle(rest);
}
function shuffleOrderValid() {
  if (!player.shuffle) return true;
  if (player.order.length !== player.queue.length) return false;
  var seen = {};
  for (var i = 0; i < player.order.length; i++) {
    var v = player.order[i];
    if (v < 0 || v >= player.queue.length || seen[v]) return false;
    seen[v] = 1;
  }
  return player.index < 0 || !!seen[player.index];
}
function playQueue(songs, startIndex, source) {
  if (ltGuard()) return;
  if (!songs.length) return;
  if (!source || source.indexOf('Smart Radio') !== 0) deactivateSmartRadio();
  if (LT.sleepPaused) LT.sleepPaused = false; /* picking music = awake */
  if (sleepActive() && sleepFade < 1) cancelSleepTimer(false);
  player.queue = songs.slice();
  player.source = source || '';
  /* Repeat-one is a per-queue choice: it must never carry into a newly
     picked album/playlist/station, or the first song loops forever
     ("sometimes a song repeats a lot"). Repeat-all and shuffle persist
     like other players; Smart Radio owns its order, so both go off. */
  if (source && source.indexOf('Smart Radio') === 0) {
    player.shuffle = false;
    player.repeat = 'off';
  } else if (player.repeat === 'one') {
    player.repeat = 'off';
  }
  player.index = startIndex || 0;
  if (player.shuffle) rebuildShuffleOrder();
  else player.order = player.queue.map(function (_, i) { return i; });
  var picked = songs[startIndex || 0];
  duetAction('pick', picked);
  startTrack(startIndex || 0, true, 0,
    { action: picked ? 'started “' + picked.title + '”' : null });
}
function startTrack(index, autoplay, resumeAt, opts) {
  if (index < 0 || index >= player.queue.length) return;
  opts = opts || {};
  audio.playbackRate = 1;
  clearTimeout(player.retryTimer);
  player.intentPlaying = !!autoplay;
  player.index = index;
  if (!opts.preserveRetryState) {
    player.retries = 0;
    player.scrobbled = false;
    player.startedAt = Date.now() - Math.max(0, resumeAt || 0) * 1000;
    player.forceTranscode = !!opts.forceTranscode;
  }
  var song = currentSong();
  resumeAt = Math.max(0, resumeAt || 0);
  if (isRadioSong(song)) {
    player.streamOffset = 0;
    audio.src = song.radio.streamUrl;
  } else if (resumeAt > 0 && streamPlan(song, player.forceTranscode)) {
    player.streamOffset = resumeAt;
    audio.src = streamUrl(song, player.forceTranscode, resumeAt);
  } else {
    player.streamOffset = 0;
    audio.src = streamUrl(song, player.forceTranscode);
    if (resumeAt) {
      /* Enforce the resume seek on metadata AND canplay: a single
         currentTime set before the element knows its seekable range can
         silently land at 0, restarting the song on every error retry. */
      var seekTries = 0;
      var onMeta = function () {
        seekTries++;
        if (audio.currentTime < resumeAt - 2) {
          try { audio.currentTime = resumeAt; } catch (e) {}
        }
        if (seekTries >= 2 || audio.currentTime >= resumeAt - 2) {
          audio.removeEventListener('loadedmetadata', onMeta);
          audio.removeEventListener('canplay', onMeta);
        }
      };
      audio.addEventListener('loadedmetadata', onMeta);
      audio.addEventListener('canplay', onMeta);
    }
  }
  player.lastProgressAt = Date.now();
  player.lastProgressPos = resumeAt;
  if (autoplay) audio.play().catch(function () { /* iOS needs the tap; UI shows play */
    if (ltInSession() && !opts.fromSync) setTimeout(function () { ltBroadcast(); }, 60);
    if (isGuest() && opts.fromSync) { LT.needsTap = true; updateListenUI(); }
  });
  updateMediaSession();
  if (ltInSession() && !opts.fromSync) ltBroadcast(opts.action || null, autoplay, resumeAt || 0);
  duetHeartbeat(false); /* join / track change (throttled inside) */
  smartRefillCheck();
  renderMini(); renderPlayerDynamic(); markPlayingRows();
  document.body.classList.toggle('paused', !isPlaying());
}
function nextIndex(auto) {
  if (!player.queue.length) return -1;
  if (auto && player.repeat === 'one') return player.index;
  if (player.shuffle && !shuffleOrderValid()) rebuildShuffleOrder();
  if (player.shuffle) {
    var pos = player.order.indexOf(player.index);
    if (pos >= 0 && pos + 1 < player.order.length) return player.order[pos + 1];
    if (player.repeat === 'all' || !auto) {
      player.order = shuffle(player.queue.map(function (_, i) { return i; }));
      return player.order[0] === player.index && player.order.length > 1 ? player.order[1] : player.order[0];
    }
    return -1;
  }
  if (player.index + 1 < player.queue.length) return player.index + 1;
  if (player.repeat === 'all' || !auto) return 0;
  return -1;
}
/* Next track after a playback failure: never the failed track itself
   (repeat-one included) and never wrap to the queue start unless
   repeat-all is on — wrapping made a failing queue cycle forever. */
function errorNextIndex() {
  if (player.queue.length < 2) return -1;
  if (player.shuffle) {
    if (!shuffleOrderValid()) rebuildShuffleOrder();
    var pos = player.order.indexOf(player.index);
    if (pos >= 0 && pos + 1 < player.order.length) return player.order[pos + 1];
    return player.repeat === 'all' ? player.order[0] : -1;
  }
  if (player.index + 1 < player.queue.length) return player.index + 1;
  return player.repeat === 'all' ? 0 : -1;
}
function playNext(auto) {
  if (isRadioSong(currentSong()) && !auto) {
    startTrack(player.index, true, 0, { action: 'restarted the radio stream' });
    return;
  }
  /* Natural track end: the host advances (both advancing = double
     skip). If the host dropped, a guest advances so music continues.
     Manual skip is shared control — anyone may. */
  if (auto && isGuest() && ltHostPresent()) return;
  var n = nextIndex(auto);
  if (n < 0) { player.intentPlaying = false; audio.pause();
    if (ltInSession()) ltBroadcast('paused');
    renderMini(); renderPlayerDynamic(); return; }
  if (auto && player.repeat === 'one') {
    player.scrobbled = false;
    player.startedAt = Date.now();
    player.retries = 0;
    player.intentPlaying = true;
    seekToPosition(0, { noDuet: true });
    audio.play().catch(function(){});
    if (ltInSession()) ltBroadcast();
    return;
  }
  var nx = player.queue[n];
  if (!auto) {
    if (LT.sleepPaused) LT.sleepPaused = false;
    if (sleepActive() && sleepFade < 1) cancelSleepTimer(false);
    duetAction('skip', nx);
  }
  startTrack(n, true, 0, { action: auto ? null : 'skipped to “' + (nx ? nx.title : '') + '”' });
}
function playPrev() {
  if (ltGuard()) return;
  if (isRadioSong(currentSong())) {
    startTrack(player.index, true, 0, { action: 'restarted the radio stream' });
    return;
  }
  if (positionSec() > 3) { seekToPosition(0); return; }
  var p;
  if (player.shuffle) {
    if (!shuffleOrderValid()) rebuildShuffleOrder();
    var pos = player.order.indexOf(player.index);
    p = pos > 0 ? player.order[pos - 1] : player.order[player.order.length - 1];
  } else p = player.index - 1 < 0 ? player.queue.length - 1 : player.index - 1;
  var pv = player.queue[p];
  if (LT.sleepPaused) LT.sleepPaused = false;
  if (sleepActive() && sleepFade < 1) cancelSleepTimer(false);
  duetAction('skip', pv);
  startTrack(p, true, 0, { action: 'went back to “' + (pv ? pv.title : '') + '”' });
}
function togglePlay() {
  if (ltGuard()) return;
  if (!currentSong()) return;
  if (audio.paused && LT.sleepPaused) {
    /* Sleep timer paused only this device; pressing play resyncs. */
    LT.sleepPaused = false;
    duetAction('play', currentSong());
    if (isGuest() && LT.lastState) { ltApplyState(LT.lastState, LT.lastServerTime); return; }
    player.intentPlaying = true;
    audio.play().catch(function () {});
    if (ltInSession()) ltBroadcast('pressed play', true);
    duetHeartbeat(true);
    return;
  }
  if (audio.paused) {
    if (sleepActive() && sleepFade < 1) cancelSleepTimer(false);
    duetAction('play', currentSong());
    player.intentPlaying = true;
    if (isRadioSong(currentSong())) {
      startTrack(player.index, true, 0, { action: 'pressed play' });
      return;
    }
    if (!audio.src || audio.error) {
      player.retries = 0; player.consecutiveFailures = 0;
      startTrack(player.index, true, player.resumeAt, { forceTranscode: !!audio.error });
      return;
    }
    audio.play().catch(function () {});
    if (ltInSession()) ltBroadcast('pressed play', true);
  } else {
    player.intentPlaying = false;
    clearTimeout(player.retryTimer); /* pause cancels a pending retry */
    audio.pause();
    duetAction('pause', currentSong());
    if (ltInSession()) ltBroadcast('paused', false);
    duetHeartbeat(true);
  }
}
function setShuffle(on) {
  if (ltGuard()) return;
  if (on && smartRadio.active) {
    toast('✦ Smart Radio keeps its own order');
    renderPlayerDynamic();
    return;
  }
  player.shuffle = on;
  if (on) rebuildShuffleOrder();
  renderPlayerDynamic();
  if (ltInSession()) ltBroadcast(on ? 'turned shuffle on' : 'turned shuffle off');
}
/* Insert after the current track. Queue indices after the insert shift
   by one, so shuffle-order entries at/after the insert point must be
   renumbered first — the old code inserted a duplicate index, which
   played the new song twice and skipped the shifted one. */
function insertPlayNext(song) {
  var at = player.index + 1;
  var wasValid = shuffleOrderValid(); /* before the splice shifts indices */
  player.queue.splice(at, 0, song);
  if (player.shuffle) {
    if (!wasValid) {
      rebuildShuffleOrder();
      /* still honour "next": move the inserted index after current */
      player.order.splice(player.order.indexOf(at), 1);
      player.order.splice(player.order.indexOf(player.index) + 1, 0, at);
      return;
    }
    player.order = player.order.map(function (v) { return v >= at ? v + 1 : v; });
    player.order.splice(player.order.indexOf(player.index) + 1, 0, at);
  }
}
function playNextSong(song) {
  if (ltGuard()) return;
  if (!currentSong()) { playQueue([song], 0, 'Queue'); toast('Playing ' + song.title); return; }
  insertPlayNext(song);
  duetAction('play_next', song);
  toast('Playing next: ' + song.title);
  ltBroadcastSoon('queued “' + song.title + '” next');
  renderQueueSheet();
}
function addToQueue(song) {
  if (ltGuard()) return;
  if (!currentSong()) { playQueue([song], 0, 'Queue'); toast('Playing ' + song.title); return; }
  var orderWasValid = shuffleOrderValid();
  player.queue.push(song);
  if (player.shuffle) {
    if (orderWasValid) player.order.push(player.queue.length - 1);
    else rebuildShuffleOrder();
  }
  duetAction('queue', song);
  toast('Added to queue: ' + song.title);
  ltBroadcastSoon('added “' + song.title + '” to the queue');
  renderQueueSheet();
}
function updateMediaSession() {
  var song = currentSong();
  if (!song || !('mediaSession' in navigator)) return;
  try {
    navigator.mediaSession.metadata = new MediaMetadata({
      title: song.title, artist: song.artist, album: song.album,
      artwork: [{ src: (isRadioSong(song) && song.radio.artUrl) ||
        coverUrl(song.coverArt, 512) || placeholderArt(song.album || song.title),
        sizes: '512x512', type: 'image/jpeg' }]
    });
    navigator.mediaSession.setActionHandler('play', function () { togglePlay(); });
    navigator.mediaSession.setActionHandler('pause', function () { togglePlay(); });
    navigator.mediaSession.setActionHandler('nexttrack', function () { playNext(false); });
    navigator.mediaSession.setActionHandler('previoustrack', function () { playPrev(); });
    navigator.mediaSession.setActionHandler('seekto', function (d) {
      if (d.seekTime != null) seekToPosition(d.seekTime);
    });
  } catch (e) {}
}
audio.addEventListener('play', function () {
  document.body.classList.remove('paused');
  renderMini(); renderPlayerDynamic(); markPlayingRows();
  if (isGuest() && LT.needsTap) { LT.needsTap = false; updateListenUI(); }
});
audio.addEventListener('pause', function () {
  document.body.classList.add('paused');
  renderMini(); renderPlayerDynamic();
});
audio.addEventListener('ended', function () {
  maybeScrobble(true);
  if (sleepTimer.mode === 'track') { expireSleepTimer(); return; }
  playNext(true);
});
audio.addEventListener('timeupdate', function () {
  updateProgressUI();
  maybeScrobble(false);
});
/* Playback recovery (Android v3.4 parity, browser limits): ~72s
   backoff ladder resuming at the failure position, immediate retry
   when connectivity returns, then skip to the next track instead of
   dying; PLAY-004 only after a bounded run of consecutive failures.
   Guests never skip — the host owns the queue; they keep retrying
   the host's track and resync on heartbeat. iOS may still suspend
   timers/audio in the background; that part is the OS, not fixable
   from a web page. */
var RETRY_DELAYS = [1500, 3000, 6000, 12000, 20000, 30000];
function scheduleRecovery(mediaCode) {
  if (!currentSong() || !audio.src) return;
  player.resumeAt = positionSec();
  /* An error in the last seconds must not retry the tail (or a
     timeOffset past the end) over and over: treat it as track end. */
  var dur = trackDuration();
  if (dur > 0 && player.resumeAt >= dur - 2 && !isRadioSong(currentSong()) &&
      player.repeat !== 'one' && !isGuest()) {
    player.retries = 0;
    playNext(true);
    return;
  }
  if (dur > 0) player.resumeAt = Math.min(player.resumeAt, Math.max(0, dur - 2));
  if (!player.intentPlaying && !isGuest()) return;
  if (mediaCode === 4 || player.retries >= 2) player.forceTranscode = true;
  if (player.retries < RETRY_DELAYS.length) {
    var delay = mediaCode === 4 && player.retries === 0 ? 400
      : RETRY_DELAYS[player.retries];
    player.retries++;
    var idx = player.index, songId = currentSong().id, resume = player.resumeAt;
    clearTimeout(player.retryTimer);
    player.retryTimer = setTimeout(function () {
      if (player.index === idx && currentSong() && currentSong().id === songId &&
          (player.intentPlaying || isGuest()))
        startTrack(idx, true, resume, { preserveRetryState: true, fromSync: isGuest() });
    }, delay);
    return;
  }
  /* ladder exhausted */
  var failed = currentSong();
  if (isRadioSong(failed)) {
    player.retries = RETRY_DELAYS.length - 1; /* keep retrying the live stream */
    scheduleRecovery(mediaCode);
    return;
  }
  logError(new AppError('PLAY-004',
    'Media error ' + (mediaCode || '?') + ' · ' + failed.title +
    ' (retries exhausted)'));
  if (isGuest()) {
    player.retries = RETRY_DELAYS.length - 1; /* keep trying every 30s */
    scheduleRecovery(mediaCode);
    return;
  }
  player.consecutiveFailures++;
  var n = errorNextIndex();
  if (player.consecutiveFailures >= 14 || n < 0 ||
      (n === player.index && player.queue.length < 2)) {
    player.intentPlaying = false;
    showError(new AppError('PLAY-004',
      'Media error ' + (mediaCode || '?') + ' · ' + failed.title), function () {
      player.retries = 0; player.consecutiveFailures = 0;
      startTrack(player.index, true, player.resumeAt, { forceTranscode: true });
    });
    return;
  }
  toast('Couldn’t play ' + failed.title + ' — skipping');
  startTrack(n, true);
}
audio.addEventListener('error', function () {
  scheduleRecovery(audio.error ? audio.error.code : 0);
});
window.addEventListener('online', function () {
  /* connectivity is back: cut any backoff short */
  if (player.retryTimer && currentSong() && (player.intentPlaying || isGuest())) {
    clearTimeout(player.retryTimer);
    startTrack(player.index, true, player.resumeAt,
      { preserveRetryState: true, fromSync: isGuest() });
  }
});
/* Keep-warm: a silent ping each minute while playing keeps DNS/TCP/TLS
   warm so the next track transition doesn't go cold (Android v3.4). */
setInterval(function () {
  if (session && isPlaying()) api('ping', null, { noRetry: true }).catch(function () {});
}, 60000);
/* Watchdog: position frozen while playback is wanted (stalled stream
   that never fires 'error') joins the same recovery ladder; a healthy
   10s of progress clears the consecutive-failure count. */
setInterval(function () {
  if (!currentSong() || !player.intentPlaying) return;
  var pos = positionSec();
  if (!audio.paused && !audio.ended && Math.abs(pos - player.lastProgressPos) > 0.5) {
    player.lastProgressPos = pos;
    player.lastProgressAt = Date.now();
    if (!player.progressSince) player.progressSince = Date.now();
    if (Date.now() - player.progressSince > 10000) {
      player.consecutiveFailures = 0;
      player.retries = 0;
    }
    return;
  }
  player.progressSince = 0;
  if (audio.paused && !audio.ended && !player.retryTimer &&
      audio.readyState >= 2 && !isGuest()) {
    audio.play().catch(function () {}); /* OS interrupted us; resume */
    return;
  }
  if (!audio.paused && !audio.ended && !player.retryTimer &&
      player.lastProgressAt && Date.now() - player.lastProgressAt > 30000 &&
      audio.readyState < 3) {
    player.lastProgressAt = Date.now();
    scheduleRecovery(2);
  }
}, 5000);
/* Smooth progress (timeupdate alone is ~4Hz; the theme ball/seek thumb
   should glide like Android). */
setInterval(function () { if (currentSong()) updateProgressUI(); }, 250);
function maybeScrobble(ended) {
  if (!settings.scrobble || player.scrobbled || !currentSong() ||
      isRadioSong(currentSong())) return;
  var dur = trackDuration();
  var pos = ended ? dur : positionSec();
  if (dur >= 30 && pos >= Math.min(dur / 2, 240)) {
    player.scrobbled = true;
    api('scrobble', { id: currentSong().id,
      time: Math.floor(player.startedAt), submission: true }, { noRetry: true })
      .catch(function () {});
  }
}

/* ---------------- Listen Together (synced group listening) ----------------
   Relay: wss://<player-origin>/sync, JSON. Only track
   IDs/metadata cross the relay — each client streams from Navidrome
   with its own login. Display name = Navidrome username.
   Lobby-first: public sessions are listed and joinable mid-session;
   private sessions are code-only. Sync math lives in listen-sync.js. */
var LT_URL = CFG.ltUrl || ((window.location.protocol === 'https:' ? 'wss://' : 'ws://') + window.location.host + '/sync');
var LT = {
  ws: null, role: null, code: null, hostToken: null, members: [],
  isPrivate: false, privateChoice: false, codeDraft: '',
  status: 'idle', /* idle|connecting|in|reconnecting */
  pending: null, /* {kind:'create',isPrivate} | {kind:'join',code} */
  failedPending: null, /* pending action kept for the Retry button */
  connectError: '', connectTimer: 0, connectTimeoutMs: 10000,
  pendingSentWs: null, /* socket the pending action was sent on */
  awaiting: false, /* a create/join/rejoin reply is outstanding */
  savedShuffle: null, savedRepeat: null, /* guest's own, restored on leave */
  offsetSample: null, pingTimer: 0, heartbeatTimer: 0, broadcastTimer: 0,
  reconnectTimer: 0, reconnectDelay: 1000, intentionalClose: false,
  stableTimer: 0, stableMs: 15000, /* backoff resets only after this long up */
  lobbyOpen: false, lobbyTimer: 0, sessions: [], sessionsLoaded: false,
  needsTap: false, lastState: null, lastServerTime: 0, endedMsg: '',
  sleepPaused: false, /* sleep timer paused this device only (v11) */
  lastSeq: 0, applying: false, suppressUntil: 0,
  panelSig: '', openCallbacks: []
};
function isGuest() { return LT.role === 'guest'; }
function isHost() { return LT.role === 'host'; }
function ltInSession() { return !!LT.role; }
/* Shared control (v3.6): guests drive playback too — skip, pause,
   seek, pick a song, Play next, Add to queue. Kept as a no-op so the
   old guard call sites stay harmless. */
function ltGuard() { return false; }
function ltHostPresent() {
  return LT.members.some(function (m) { return m.role === 'host'; });
}
function ltHostName() {
  var h = LT.members.filter(function (m) { return m.role === 'host'; })[0];
  return h ? h.name : '';
}
function ltStatusText() {
  if (LT.status === 'reconnecting') return 'Reconnecting to your session…';
  if (isHost()) return 'Hosting ' + LT.code + ' · ' + LT.members.length +
    (LT.members.length === 1 ? ' listener' : ' listeners') + ' — tap to manage';
  if (isGuest()) return 'Listening with ' + (ltHostName() || 'your host') + ' ♡ — you both control playback';
  if (LT.pending) return 'Connecting…';
  return 'See who’s listening and join in, mid-song ♡';
}
function ltSave() {
  try {
    sessionStorage.setItem('npw.lt', JSON.stringify({
      role: LT.role, code: LT.code, hostToken: LT.hostToken,
      isPrivate: LT.isPrivate, at: Date.now()
    }));
  } catch (e) {}
}
function ltClearSaved() { try { sessionStorage.removeItem('npw.lt'); } catch (e) {} }

function ltSend(obj) {
  if (LT.ws && LT.ws.readyState === 1) {
    try { LT.ws.send(JSON.stringify(obj)); return true; } catch (e) {}
  }
  return false;
}
function ltPing() { ltSend({ type: 'ping', t0: Date.now() }); }
function ltRequestList() { ltSend({ type: 'list' }); }

/* Connect/handshake budget: a create/join must never sit on
   "Connecting to the sync relay…" forever. The timer covers socket
   connect + reply (including reconnect attempts in between); on
   expiry a pending create/join fails with a clear error + Retry,
   while an in-session rejoin/lobby attempt just drops the socket so
   the normal reconnect backoff takes over. */
function ltArmConnectTimeout() {
  if (LT.connectTimer) return; /* total budget, not per attempt */
  LT.connectTimer = setTimeout(function () {
    LT.connectTimer = 0;
    if (LT.pending) {
      LT.failedPending = LT.pending;
      LT.pending = null; LT.awaiting = false; LT.pendingSentWs = null;
      LT.status = 'idle';
      LT.connectError = 'Could not reach the Listen Together server. ' +
        'Check your connection and try again.';
      ltCloseSocket();
      updateListenUI();
    } else if (LT.ws && (LT.awaiting || LT.ws.readyState === 0)) {
      try { LT.ws.close(); } catch (e) {} /* onclose -> backoff */
    }
  }, LT.connectTimeoutMs || 10000);
}
function ltClearConnectTimeout() {
  clearTimeout(LT.connectTimer); LT.connectTimer = 0;
}
function ltRetryPending() {
  if (!LT.failedPending || ltInSession() || LT.pending) return;
  LT.pending = LT.failedPending;
  LT.failedPending = null; LT.connectError = '';
  LT.status = 'connecting';
  ltArmConnectTimeout();
  ltConnect();
  updateListenUI();
}

function ltConnect(onOpen) {
  if (onOpen) LT.openCallbacks.push(onOpen);
  if (LT.ws && LT.ws.readyState === 1) {
    /* Socket already open (the lobby opened it): a pending
       create/join must be sent NOW. The old code early-returned
       here without sending, so Start/Join hung on "Connecting…"
       forever and nothing ever reached the relay. */
    if (LT.pending) { ltArmConnectTimeout(); ltSendPending(); }
    else if (LT.lobbyOpen && !ltInSession()) ltRequestList();
    var cbs = LT.openCallbacks; LT.openCallbacks = [];
    cbs.forEach(function (f) { f(); });
    return;
  }
  if (LT.ws && LT.ws.readyState === 0) { /* connecting */
    ltArmConnectTimeout();
    return;
  }
  LT.intentionalClose = false;
  if (!ltInSession() && !LT.pending) LT.status = 'connecting';
  var ws;
  try { ws = new WebSocket(LT_URL); } catch (e) { ltScheduleReconnect(); return; }
  LT.ws = ws;
  ltArmConnectTimeout();
  ws.onopen = function () {
    /* Backoff resets only once this socket has stayed up a while.
       Resetting on open (the old code) meant a socket that died ~1s
       after every connect retried at 1s forever — the Dec 24 host
       loop hammered the relay until the join limit kicked him out. */
    clearTimeout(LT.stableTimer);
    LT.stableTimer = setTimeout(function () {
      if (LT.ws === ws && ws.readyState === 1) LT.reconnectDelay = 1000;
    }, LT.stableMs || 15000);
    /* a few quick pings so the clock-offset estimate settles fast */
    ltPing();
    setTimeout(ltPing, 250); setTimeout(ltPing, 600);
    clearInterval(LT.pingTimer);
    LT.pingTimer = setInterval(ltPing, 10000);
    if (ltInSession()) {
      /* reconnect / page-reload restore: host rejoins with its token,
         guest simply joins again with the code */
      LT.awaiting = true;
      LT.pendingSentWs = ws;
      ltArmConnectTimeout();
      if (isHost()) ltSend({ type: 'rejoin', code: LT.code, hostToken: LT.hostToken, name: session.username });
      else ltSend({ type: 'join', code: LT.code, name: session.username });
    } else if (LT.pending) {
      ltSendPending(); /* connect timer keeps running for the reply */
    } else {
      LT.status = 'idle';
      ltClearConnectTimeout();
    }
    if (LT.lobbyOpen && !ltInSession() && !LT.pending) ltRequestList();
    var cbs = LT.openCallbacks; LT.openCallbacks = [];
    cbs.forEach(function (f) { f(); });
    updateListenUI();
  };
  ws.onmessage = function (ev) {
    var msg;
    try { msg = JSON.parse(ev.data); } catch (e) { return; }
    ltHandle(msg);
  };
  ws.onerror = function () { try { ws.close(); } catch (e) {} };
  ws.onclose = function () {
    clearTimeout(LT.stableTimer); LT.stableTimer = 0;
    if (LT.ws === ws) LT.ws = null;
    LT.pendingSentWs = null;
    /* A pending create/join keeps its total 10s budget across
       reconnect attempts; anything else gets a fresh budget on the
       next attempt. */
    if (!LT.pending) ltClearConnectTimeout();
    clearInterval(LT.pingTimer);
    if (LT.intentionalClose) { LT.intentionalClose = false; return; }
    if (ltInSession()) {
      LT.status = 'reconnecting';
      ltScheduleReconnect();
    } else if (LT.pending || LT.lobbyOpen) {
      ltScheduleReconnect();
    } else {
      LT.status = 'idle';
    }
    updateListenUI();
  };
}
function ltScheduleReconnect() {
  if (LT.reconnectTimer) return;
  var delay = LT.reconnectDelay;
  LT.reconnectDelay = Math.min(LT.reconnectDelay * 2, 10000);
  LT.reconnectTimer = setTimeout(function () {
    LT.reconnectTimer = 0;
    if (ltInSession() || LT.pending || LT.lobbyOpen) ltConnect();
  }, delay);
}
function ltCloseSocket() {
  LT.intentionalClose = true;
  clearTimeout(LT.stableTimer); LT.stableTimer = 0;
  clearTimeout(LT.reconnectTimer); LT.reconnectTimer = 0;
  if (LT.ws) { try { LT.ws.close(); } catch (e) {} LT.ws = null; }
}
function ltSendPending() {
  if (!LT.pending || !session) return;
  if (LT.awaiting && LT.pendingSentWs === LT.ws) return; /* already sent */
  var sent = LT.pending.kind === 'create'
    ? ltSend({ type: 'create', name: session.username, private: !!LT.pending.isPrivate })
    : ltSend({ type: 'join', code: LT.pending.code, name: session.username });
  LT.awaiting = sent;
  LT.pendingSentWs = sent ? LT.ws : null;
  if (sent) ltArmConnectTimeout();
}

/* Transient relay errors (rate limit, relay hiccup, oversized) mean
   "try again", not "your session is over". The relay sends a `code`;
   the message regex covers older relays without one. */
function ltIsTransientError(msg) {
  if (msg && (msg.code === 'rate_limited' || msg.code === 'server_error' ||
      msg.code === 'too_large' || msg.code === 'invalid_state')) return true;
  return /too many|slow down|server error|too large|try again/i
    .test((msg && msg.message) || '');
}
function ltHandle(msg) {
  switch (msg.type) {
    case 'pong': {
      var now = Date.now();
      LT.offsetSample = ListenSync.betterSample(LT.offsetSample,
        ListenSync.offsetFromPong(msg.t0, now, msg.serverTime), now);
      break;
    }
    case 'sessions':
      LT.sessions = (msg.sessions || []).filter(function (s) { return !s.private; });
      LT.sessionsLoaded = true;
      renderLobbySessions();
      break;
    case 'created':
    case 'joined': {
      var wasReconnect = ltInSession() && LT.status === 'reconnecting';
      LT.role = msg.type === 'created' ? 'host' : (msg.role || 'guest');
      LT.code = msg.code || LT.code;
      if (msg.hostToken) LT.hostToken = msg.hostToken;
      if (typeof msg.private === 'boolean') LT.isPrivate = msg.private;
      LT.members = msg.members || LT.members;
      LT.pending = null; LT.awaiting = false; LT.pendingSentWs = null;
      LT.failedPending = null; LT.connectError = '';
      ltClearConnectTimeout();
      LT.status = 'in'; LT.endedMsg = '';
      ltSave();
      ltStartHeartbeat();
      if (typeof msg.seq === 'number') LT.lastSeq = Math.max(LT.lastSeq, msg.seq);
      if (isHost()) {
        /* Rejoin: if a guest changed the music while we were away,
           their newer state wins over our stale local queue. */
        if (wasReconnect && msg.state && msg.state.queue && msg.state.queue.length)
          ltApplyState(msg.state, msg.serverTime);
        else ltBroadcast();
        if (!wasReconnect) toast('Session started — code ' + LT.code + ' ♡');
      } else {
        if (msg.state) ltApplyState(msg.state, msg.serverTime);
        if (!wasReconnect) {
          toast('Listening with ' + (ltHostName() || 'your host') + ' ♡');
          if (msg.state && msg.state.queue && msg.state.queue.length) openPlayer();
        }
      }
      updateListenUI(); renderMini(); renderPlayerDynamic();
      duetHeartbeat(true); /* joined: start counting together time */
      break;
    }
    case 'members':
      LT.members = msg.members || [];
      updateListenUI();
      duetHeartbeat(true);
      break;
    case 'state': {
      if (!ltInSession()) break;
      if (typeof msg.seq === 'number') {
        if (msg.seq <= LT.lastSeq) break; /* stale / already applied */
        LT.lastSeq = msg.seq;
      }
      ltApplyState(msg.state, msg.serverTime);
      if (msg.action && msg.from && msg.from.name &&
          (!session || msg.from.name !== session.username))
        toast('♡ ' + msg.from.name + ' ' + msg.action);
      break;
    }
    case 'state-ack':
      if (typeof msg.seq === 'number') LT.lastSeq = Math.max(LT.lastSeq, msg.seq);
      break;
    case 'ended':
      ltSessionEnded(msg.reason);
      break;
    case 'error': {
      var message = msg.message || 'Something went wrong';
      if (LT.pending) {
        /* keep the action so the panel can offer Retry */
        LT.failedPending = LT.pending;
        LT.pending = null; LT.awaiting = false; LT.pendingSentWs = null;
        ltClearConnectTimeout();
        LT.status = 'idle';
        LT.connectError = message;
        toast(message);
      } else if (ltInSession() && LT.awaiting && ltIsTransientError(msg)) {
        /* Rate-limited / relay hiccup while rejoining: the session
           may well still exist — reconnect with backoff instead of
           declaring it over. (Dec 24: this branch used to end the
           host's session when the join limit tripped.) */
        LT.awaiting = false; LT.pendingSentWs = null;
        LT.status = 'reconnecting';
        ltClearConnectTimeout();
        if (LT.ws && LT.ws.readyState === 1) {
          try { LT.ws.close(); } catch (e) {} /* onclose -> backoff */
        } else {
          ltScheduleReconnect();
        }
      } else if (ltInSession() && LT.awaiting) {
        /* rejoin definitively failed (session not found / full) */
        ltSessionEnded(message);
      } else {
        /* in-session, not awaiting (e.g. invalid state): never fatal */
        toast(message);
      }
      updateListenUI();
      break;
    }
  }
}

/* ---- shared control: anyone in the session broadcasts actions ---- */
function ltBroadcast(action, playingOverride, posOverride, kind) {
  if (!ltInSession() || LT.applying || !player.queue.length) return;
  if (LT.sleepPaused) return; /* local sleep pause never reaches the partner */
  /* Window the synced queue around the current track (Dec 24 fix):
     a whole-library queue is ~354KB of JSON, over the relay's
     message cap — broadcasting it killed the host socket, which
     reconnected and re-broadcast in a ~1s loop until kicked out.
     Only 200 tracks cross the relay (40 behind, the rest ahead);
     the local queue keeps everything. Applies to ANY member
     broadcasting (shared control), not just the host.
     Payload guard: if metadata is pathological enough that even the
     window is huge, shrink the window until it fits comfortably
     under the relay cap — a smaller queue beats a dead socket. */
  var maxTracks = ListenSync.MAX_SYNC_QUEUE;
  var msg = null;
  for (;;) {
    var win = ListenSync.windowQueue(player.queue, player.index, maxTracks,
      Math.min(ListenSync.SYNC_PREV, Math.floor(maxTracks / 5)));
    msg = { type: 'state', kind: kind || 'action',
      action: action || undefined, baseSeq: LT.lastSeq, state: {
      queue: win.queue.map(ListenSync.relayTrack),
      index: win.index,
      playing: playingOverride != null ? !!playingOverride : player.intentPlaying,
      positionSec: posOverride != null ? posOverride : positionSec(),
      shuffle: player.shuffle, repeat: player.repeat
    } };
    var bytes = 0;
    try { bytes = unescape(encodeURIComponent(JSON.stringify(msg))).length; }
    catch (e) { bytes = JSON.stringify(msg).length; }
    if (bytes <= 192 * 1024 || maxTracks <= 10) break;
    maxTracks = Math.max(10, Math.floor(maxTracks / 2));
  }
  ltSend(msg);
}
function ltBroadcastSoon(action) { /* coalesce queue-mutation bursts */
  if (!ltInSession()) return;
  clearTimeout(LT.broadcastTimer);
  LT.broadcastTimer = setTimeout(function () { ltBroadcast(action); }, 200);
}
function ltStartHeartbeat() {
  clearInterval(LT.heartbeatTimer);
  /* Host heartbeat anchors guest drift correction; the relay drops it
     if a guest action landed after our last seen seq. */
  if (isHost()) LT.heartbeatTimer = setInterval(function () {
    ltBroadcast(null, null, null, 'heartbeat');
  }, 5000);
}

/* ---- guest side ---- */
function ltGuestPlay() {
  if (audio.ended) return; /* host will advance; heartbeat resyncs */
  var p = audio.play();
  if (p && p.catch) p.catch(function () {
    /* iOS Safari: no user gesture yet — offer the tap */
    LT.needsTap = true;
    updateListenUI();
  });
}
function ltApplyState(state, serverTime) {
  if (LT.sleepPaused) {
    /* Remember where the session is for resync on wake; don't apply. */
    LT.lastState = state || LT.lastState;
    LT.lastServerTime = serverTime || LT.lastServerTime;
    updateListenUI();
    return;
  }
  LT.applying = true;
  try { ltApplyStateInner(state, serverTime); }
  finally { LT.applying = false; LT.suppressUntil = Date.now() + 800; }
}
function ltApplyStateInner(state, serverTime) {
  if (!state || !state.queue || !state.queue.length ||
      state.index < 0 || state.index >= state.queue.length) {
    LT.lastState = state || null;
    LT.lastServerTime = serverTime || 0;
    updateListenUI(); /* waiting for the host to play something */
    return;
  }
  LT.lastState = state;
  LT.lastServerTime = serverTime || (state.serverTime || 0);
  var offset = LT.offsetSample ? LT.offsetSample.offset : 0;
  var target = ListenSync.targetPosition(state, LT.lastServerTime || null, offset, Date.now());
  var cur = currentSong();
  var queueChanged = ListenSync.queueSignature(state.queue) !==
    ListenSync.queueSignature(player.queue);
  var trackChanged = !cur || cur.id !== state.queue[state.index].id ||
    player.index !== state.index;
  if (queueChanged || trackChanged) {
    if (queueChanged) deactivateSmartRadio(); /* partner is driving now */
    var sameTrack = !!(cur && state.queue[state.index] &&
      cur.id === state.queue[state.index].id && !isRadioSong(cur));
    var known = {};
    player.queue.forEach(function (s) { known[s.id] = s; });
    player.queue = state.queue.map(function (t) {
      var old = known[t.id] || {};
      return {
        id: t.id, title: t.title || 'Unknown', artist: t.artist || 'Unknown artist',
        album: t.album || '', albumId: old.albumId, artistId: old.artistId,
        coverArt: t.coverArt || old.coverArt || '', duration: t.duration || old.duration || 0,
        genre: old.genre || '', bpm: 0, playCount: 0, starred: !!old.starred,
        suffix: old.suffix || '', bitRate: old.bitRate || 0, track: old.track || 0,
        year: old.year || 0, musicBrainzId: old.musicBrainzId || '',
        radio: t.radioStream ? { id: String(t.id).replace(/^radio:/, ''),
          name: t.title || 'Radio', provider: 'Free Radio', genre: t.album || '',
          streamUrl: t.radioStream, artUrl: t.radioArt || null,
          emoji: '📻', colors: ['#2a2636', '#f5a8c4'] } : (old.radio || null)
      };
    });
    player.shuffle = !!state.shuffle;
    player.repeat = state.repeat || 'off';
    player.source = 'Listen Together';
    player.index = state.index;
    if (player.shuffle) rebuildShuffleOrder();
    if (sameTrack && audio.src) {
      /* Only the synced window shifted around the song already playing:
         keep the stream, just drift-correct. Reloading here replayed
         the tail / rebuffered on every window shift. */
      var drift2 = target - positionSec();
      if (Math.abs(drift2) > 1.5) seekToPosition(target, { fromSync: true });
      player.intentPlaying = !!state.playing;
      if (state.playing && audio.paused) ltGuestPlay();
      else if (!state.playing && !audio.paused) audio.pause();
      renderMini(); renderPlayerDynamic();
    } else {
      startTrack(state.index, false, target, { fromSync: true });
      player.intentPlaying = !!state.playing;
      if (state.playing) ltGuestPlay(); else audio.pause();
    }
  } else {
    if (typeof state.shuffle === 'boolean' &&
        state.shuffle !== player.shuffle) {
      player.shuffle = state.shuffle;
      if (player.shuffle) rebuildShuffleOrder();
    }
    if (state.repeat) player.repeat = state.repeat;
    var drift = target - positionSec();
    /* live radio: both sides hear the same broadcast; never seek it */
    var decision = isRadioSong(currentSong())
      ? { action: 'none', rate: 1 }
      : ListenSync.driftDecision(drift, !!state.playing);
    if (decision.action === 'seek') seekToPosition(target, { fromSync: true });
    audio.playbackRate = decision.rate;
    player.intentPlaying = !!state.playing;
    if (state.playing && audio.paused) ltGuestPlay();
    if (!state.playing && !audio.paused) audio.pause();
    renderMini(); renderPlayerDynamic();
  }
  updateListenUI();
}
function ltTapToSync() {
  LT.needsTap = false;
  if (LT.lastState) ltApplyState(LT.lastState, LT.lastServerTime);
  else ltGuestPlay();
  updateListenUI();
}
/* iOS: prime the audio element inside the join tap so the async
   play() after joining is allowed. Only when nothing is loaded. */
function ltPrimeAudio() {
  if (!audio.paused || audio.src) return;
  try {
    audio.src = 'data:audio/wav;base64,UklGRiQAAABXQVZFZm10IBAAAAABAAEAQB8AAIA+AAACABAAZGF0YQAAAAA=';
    var p = audio.play();
    if (p && p.catch) p.catch(function () {});
  } catch (e) {}
}

/* ---- create / join / leave ---- */
function ltCreate(isPrivate) {
  if (!session || ltInSession() || LT.pending) return;
  LT.endedMsg = ''; LT.connectError = ''; LT.failedPending = null;
  LT.isPrivate = !!isPrivate;
  LT.pending = { kind: 'create', isPrivate: !!isPrivate };
  LT.status = 'connecting';
  ltArmConnectTimeout();
  ltConnect();
  updateListenUI();
}
function ltJoin(code) {
  if (LT.savedShuffle === null) {
    LT.savedShuffle = player.shuffle;
    LT.savedRepeat = player.repeat;
  }
  code = ListenSync.normalizeCode(code);
  if (!session || ltInSession() || LT.pending) return;
  if (!code) { toast('Enter a join code'); return; }
  LT.endedMsg = ''; LT.connectError = ''; LT.failedPending = null;
  LT.pending = { kind: 'join', code: code };
  LT.status = 'connecting';
  ltArmConnectTimeout();
  ltConnect();
  updateListenUI();
}
function ltClearSession() {
  /* A guest adopted the host's shuffle/repeat; give them their own back
     so a host's repeat-one cannot keep looping after the session. */
  if (LT.savedShuffle !== null) {
    player.shuffle = LT.savedShuffle;
    player.repeat = LT.savedRepeat || 'off';
    LT.savedShuffle = null;
    LT.savedRepeat = null;
    if (player.shuffle) rebuildShuffleOrder();
  }
  LT.role = null; LT.code = null; LT.hostToken = null; LT.members = [];
  LT.pending = null; LT.awaiting = false; LT.needsTap = false;
  LT.failedPending = null; LT.connectError = ''; LT.pendingSentWs = null;
  ltClearConnectTimeout();
  LT.lastState = null; LT.status = 'idle'; LT.panelSig = ''; LT.lastSeq = 0;
  LT.sleepPaused = false;
  duetState.lastSig = ''; duetState.lastSentAt = 0;
  clearInterval(LT.heartbeatTimer);
  audio.playbackRate = 1;
  ltClearSaved();
}
function ltLeave(silent) {
  var wasIn = ltInSession() || LT.pending;
  if (wasIn) ltSend({ type: 'leave' });
  ltClearSession();
  if (!silent && wasIn) toast('Left the session');
  if (LT.lobbyOpen) { ltConnect(); ltRequestList(); }
  else ltCloseSocket();
  updateListenUI(); renderMini(); renderPlayerDynamic();
}
function ltSessionEnded(reason) {
  var wasGuest = isGuest();
  ltClearSession();
  if (wasGuest) { player.intentPlaying = false; audio.pause(); }
  LT.endedMsg = reason && /host/i.test(reason)
    ? 'The host ended the session.'
    : 'The session ended.' + (reason ? ' (' + reason + ')' : '');
  toast('♡ ' + LT.endedMsg);
  if (LT.lobbyOpen) { ltConnect(); ltRequestList(); }
  else ltCloseSocket();
  updateListenUI(); renderMini(); renderPlayerDynamic();
}

/* ---- lobby polling (only while the Listen Together screen is open) ---- */
function ltStartLobby() {
  LT.lobbyOpen = true;
  ltConnect();
  if (!ltInSession()) ltRequestList();
  clearInterval(LT.lobbyTimer);
  LT.lobbyTimer = setInterval(function () {
    if (!LT.lobbyOpen || ltInSession()) return;
    if (LT.ws && LT.ws.readyState === 1) ltRequestList();
    else ltConnect();
  }, 5000);
}
function ltStopLobby() {
  if (!LT.lobbyOpen) return;
  LT.lobbyOpen = false;
  clearInterval(LT.lobbyTimer);
  if (!ltInSession() && !LT.pending) { ltCloseSocket(); LT.status = 'idle'; }
}

/* ---- UI ---- */
function renderListen(app) {
  app.innerHTML = backBtn() +
    '<h1>Listen Together</h1>' +
    '<p class="sub">Same song, same moment — wherever you both are ♡</p>' +
    '<div id="ltPanel"></div>' +
    '<button class="lt-home duet-home" id="duetBtn"><div class="big">Duet Stats ♡</div>' +
    '<div class="small">Your together time, top tracks, and who queues &amp; skips</div>' +
    '<div class="hearts">♡</div></button>' +
    '<div id="ltLobbyWrap">' +
      '<h2><span class="lt-dot"></span>Listening now</h2>' +
      '<div id="ltSessions"><div class="spinner"></div></div>' +
      '<h2>Start a session</h2>' +
      '<div class="card lt-panel" style="margin-top:0">' +
        '<div class="role">Host the music</div>' +
        '<div class="hint">Whatever you play, everyone who joins hears it in sync. ' +
        'Your session shows in the list above so they can tap to join mid-song.</div>' +
        '<div class="set-row" style="padding:14px 0 4px"><span class="meta">' +
        '<span class="t">Private (code only)</span><br>' +
        '<span class="s">Hide from the list — joining needs the code</span></span>' +
        '<button class="switch' + (LT.privateChoice ? ' on' : '') +
        '" id="ltPrivate" aria-label="Private session"></button></div>' +
        '<div class="lt-actions"><button class="btn" id="ltStart">Start session</button></div>' +
      '</div>' +
      '<h2>Join with a code</h2>' +
      '<div class="card lt-panel" style="margin-top:0">' +
        '<div class="field"><label>Session code</label>' +
        '<input id="ltCode" class="lt-code-input" placeholder="ABC123" ' +
        'autocomplete="off" autocapitalize="characters" maxlength="12" value="' +
        esc(LT.codeDraft) + '"></div>' +
        '<div class="lt-actions"><button class="btn" id="ltJoinBtn">Join session</button></div>' +
      '</div>' +
    '</div>';
  bindBack(app);
  $('#duetBtn', app).onclick = function () { pushView({ kind: 'duet' }); };
  LT.panelSig = '';
  $('#ltPrivate', app).onclick = function () {
    LT.privateChoice = !LT.privateChoice;
    this.classList.toggle('on', LT.privateChoice);
  };
  $('#ltStart', app).onclick = function () { ltCreate(LT.privateChoice); };
  var codeInput = $('#ltCode', app);
  codeInput.addEventListener('input', function () {
    LT.codeDraft = codeInput.value;
  });
  $('#ltJoinBtn', app).onclick = function () {
    ltPrimeAudio(); /* inside the tap, for iOS */
    ltJoin(codeInput.value);
  };
  ltStartLobby();
  renderLobbySessions();
  updateListenUI();
}
function renderLobbySessions() {
  var host = $('#ltSessions');
  if (!host) return;
  if (!LT.sessionsLoaded) {
    host.innerHTML = '<div class="spinner"></div>';
    return;
  }
  if (!LT.sessions.length) {
    host.innerHTML = '<div class="empty">No one’s listening yet.<br>' +
      'Start a session below and they can join you here ♡</div>';
    return;
  }
  host.innerHTML = LT.sessions.map(function (s, i) {
    var mine = LT.code && s.code === LT.code;
    var np = s.nowPlaying
      ? (s.playing ? '♪ ' : '❚❚ ') + s.nowPlaying.title +
        (s.nowPlaying.artist ? ' — ' + s.nowPlaying.artist : '')
      : 'Nothing playing yet';
    return '<button class="lt-session' + (mine ? ' mine' : '') + '" data-lt-join="' + i + '">' +
      '<span class="lt-eq' + (s.playing ? '' : ' paused') + '"><i></i><i></i><i></i></span>' +
      '<span class="meta"><span class="host">' + esc(s.host || 'Someone') +
      (mine ? ' (you)' : '') + '</span><br>' +
      '<span class="np">' + esc(np) + '</span><br>' +
      '<span class="who">' + esc((s.members || []).join(', ')) + '</span></span>' +
      '<span class="lt-join">' + (mine ? 'Hosting' : 'Join ♡') + '</span></button>';
  }).join('');
  host.querySelectorAll('[data-lt-join]').forEach(function (b) {
    b.onclick = function () {
      var s = LT.sessions[+b.dataset.ltJoin];
      if (!s || (LT.code && s.code === LT.code)) return;
      ltPrimeAudio(); /* inside the tap, for iOS */
      ltJoin(s.code);
    };
  });
}
function ltPanelHtml() {
  if (LT.pending) {
    return '<div class="card lt-panel"><div class="role">' +
      (LT.pending.kind === 'join' ? 'Joining session…' : 'Starting session…') +
      '</div><div class="hint">Connecting to the sync relay…</div></div>';
  }
  if (LT.connectError && !ltInSession()) {
    return '<div class="card lt-panel"><div class="role">Couldn’t connect</div>' +
      '<div class="hint">' + esc(LT.connectError) + '</div>' +
      '<div class="lt-actions"><button class="btn" id="ltRetry">Retry</button></div></div>';
  }
  if (!ltInSession()) {
    return LT.endedMsg
      ? '<div class="card lt-panel"><div class="role">♡ Session ended</div>' +
        '<div class="hint">' + esc(LT.endedMsg) + '</div></div>'
      : '';
  }
  var members = LT.members.map(function (m) {
    return '<span class="lt-member">' + esc(m.name) +
      (m.role === 'host' ? '<span class="badge">Host</span>' : '') + '</span>';
  }).join('');
  var status = LT.status === 'reconnecting'
    ? '<div class="lt-status">Connection dropped — reconnecting…</div>' : '';
  if (isHost()) {
    return '<div class="card lt-panel">' +
      '<div class="role"><span class="lt-dot"></span>Hosting' +
      (LT.isPrivate ? ' · private' : '') + '</div>' +
      '<div class="hint">' + (currentSong()
        ? 'Everyone here hears the same music, in sync — and anyone can change it ♡'
        : 'Play something — everyone who joins hears it in sync, and can change it too ♡') + '</div>' +
      '<div class="lt-code-label">Join code</div>' +
      '<div class="lt-code">' + esc(LT.code || '') + '</div>' +
      '<div class="lt-members">' + members + '</div>' + status +
      volumeRowHtml('lt-vol', 'ltVol') +
      '<div class="lt-actions">' +
      '<button class="btn ghost" id="ltCopy">Copy code</button>' +
      '<button class="btn" id="ltLeave">End session</button></div></div>';
  }
  var nowPlaying = LT.lastState && LT.lastState.queue && LT.lastState.queue[LT.lastState.index];
  return '<div class="card lt-panel">' +
    '<div class="role"><span class="lt-dot"></span>Listening with ' +
    esc(ltHostName() || 'your host') + ' ♡</div>' +
    '<div class="hint">' + (nowPlaying
      ? '♪ ' + esc(nowPlaying.title) + (nowPlaying.artist ? ' — ' + esc(nowPlaying.artist) : '')
      : 'Waiting for ' + esc(ltHostName() || 'the host') + ' to play something…') +
    '<br>You both control playback — skip, queue, pick songs. Code ' + esc(LT.code || '') + '</div>' +
    '<div class="lt-members">' + members + '</div>' + status +
    (LT.needsTap ? '<button class="btn lt-tap" id="ltTap">Tap to sync ♡</button>' : '') +
    volumeRowHtml('lt-vol', 'ltVol') +
    '<div class="lt-actions"><button class="btn" id="ltLeave">Leave session</button></div></div>';
}
function updateListenUI() {
  document.body.classList.toggle('lt-in', ltInSession() || !!LT.pending);
  /* persistent banner */
  var banner = $('#ltBanner');
  if ((ltInSession() || LT.pending) && session) {
    if (!banner) {
      banner = el('<div id="ltBanner"></div>');
      document.body.appendChild(banner);
    }
    var txt;
    if (LT.needsTap) txt = '♡ Tap to sync';
    else if (LT.status === 'reconnecting') txt = '♡ Reconnecting…';
    else if (LT.pending) txt = '♡ Connecting…';
    else if (isHost()) txt = '♡ Hosting ' + LT.code + ' · ' + LT.members.length +
      (LT.members.length === 1 ? ' listener' : ' listeners');
    else txt = '♡ Listening with ' + (ltHostName() || 'your host');
    banner.innerHTML = '<span class="lt-dot"></span><span class="txt">' + esc(txt) +
      '</span><button class="leave" id="ltBannerLeave">Leave</button>';
    banner.onclick = function (e) {
      if (e.target.closest('#ltBannerLeave')) { e.stopPropagation(); ltLeave(false); return; }
      if (LT.needsTap) { ltTapToSync(); return; }
      if (!view.stack.length || view.stack[view.stack.length - 1].kind !== 'listen')
        pushView({ kind: 'listen' });
    };
  } else if (banner) {
    banner.remove();
  }
  /* Home card status */
  var home = $('#ltHomeStatus');
  if (home) home.textContent = ltStatusText();
  /* lobby vs in-session */
  var wrap = $('#ltLobbyWrap');
  if (wrap) wrap.hidden = ltInSession() || !!LT.pending;
  /* panel (rebuild only when something visible changed, so the
     volume slider isn't yanked mid-drag by heartbeats) */
  var panel = $('#ltPanel');
  if (panel) {
    var npId = LT.lastState && LT.lastState.queue && LT.lastState.queue[LT.lastState.index]
      ? LT.lastState.queue[LT.lastState.index].id : '';
    var sig = [LT.role, LT.code, LT.status, LT.needsTap, LT.endedMsg, npId,
      LT.pending && LT.pending.kind, LT.connectError,
      LT.failedPending && LT.failedPending.kind,
      LT.members.map(function (m) { return m.name + ':' + m.role; }).join(','),
      !!currentSong()].join('|');
    if (sig !== LT.panelSig) {
      LT.panelSig = sig;
      panel.innerHTML = ltPanelHtml();
      var copy = $('#ltCopy', panel);
      if (copy) copy.onclick = function () { copyText(LT.code); toast('Code copied ♡'); };
      var leave = $('#ltLeave', panel);
      if (leave) leave.onclick = function () { ltLeave(false); };
      var retry = $('#ltRetry', panel);
      if (retry) retry.onclick = ltRetryPending;
      var tap = $('#ltTap', panel);
      if (tap) tap.onclick = ltTapToSync;
      bindVolume(panel); /* shared slider: syncs mini/full/keyboard */
    }
  }
}
function ltInit() {
  document.addEventListener('visibilitychange', function () {
    if (document.hidden || !ltInSession()) return;
    if (!LT.ws || LT.ws.readyState > 1) {
      clearTimeout(LT.reconnectTimer); LT.reconnectTimer = 0;
      LT.reconnectDelay = 1000;
      ltConnect();
    } else {
      ltPing();
      if (isGuest() && LT.lastState) ltApplyState(LT.lastState, LT.lastServerTime);
      if (isHost()) ltBroadcast();
    }
  });
  window.addEventListener('online', function () {
    if (ltInSession() && (!LT.ws || LT.ws.readyState > 1)) ltConnect();
  });
  /* restore a session across a page reload (iOS kills pages often) */
  if (!session) { ltClearSaved(); return; }
  var saved = null;
  try { saved = JSON.parse(sessionStorage.getItem('npw.lt') || 'null'); } catch (e) {}
  if (saved && saved.code && Date.now() - saved.at < 6 * 60 * 60 * 1000) {
    LT.role = saved.role === 'host' ? 'host' : 'guest';
    LT.code = saved.code;
    LT.hostToken = saved.hostToken || null;
    LT.isPrivate = !!saved.isPrivate;
    LT.status = 'reconnecting';
    ltConnect();
    updateListenUI();
  } else if (saved) {
    ltClearSaved();
  }
}

/* ---------------- sleep timer (v11) ----------------
   Local only, always: it never broadcasts a pause to a Listen
   Together session. Deadline-timestamp based, so page visibility /
   timer throttling cannot stretch it — the tick, timeupdate, and
   visibilitychange all re-check the same deadline. The final up to
   30s fade audio.volume via sleepFade, a multiplier on top of the
   persisted settings.volume/muted (which are never rewritten by the
   fade); volume is restored the moment the timer ends or is
   cancelled, so the next play starts at the user's level.
   Listen Together behavior (labelled in the sheet): when the timer
   ends in a session, THIS device pauses and stops applying/broadcasting
   session state (LT.sleepPaused) — the partner keeps listening,
   untouched. Pressing play again resyncs (guest: reapplies the
   session state; host: resumes and broadcasts). */
var SLEEP_CHOICES = [5, 10, 15, 30, 45, 60];
var sleepTimer = { mode: null, minutes: 0, deadline: 0, trackId: null, tickTimer: 0 };
var sleepFade = 1;
function sleepActive() { return !!sleepTimer.mode; }
function sleepFadeFor(remainingMs) {
  if (remainingMs >= 30000) return 1;
  if (remainingMs <= 0) return 0;
  return remainingMs / 30000;
}
function sleepRemainingMs(now) {
  if (!sleepActive()) return 0;
  if (sleepTimer.mode === 'track') {
    var dur = trackDuration();
    if (!dur || isRadioSong(currentSong())) return Infinity;
    return Math.max(0, (dur - positionSec()) * 1000);
  }
  return Math.max(0, sleepTimer.deadline - (now || Date.now()));
}
function sleepStatusText() {
  if (!sleepActive()) return 'Off';
  var rem = sleepRemainingMs();
  var clock = isFinite(rem) ? fmtTime(Math.ceil(rem / 1000)) : '—';
  return sleepTimer.mode === 'track'
    ? 'End of track · ' + clock + ' left'
    : clock + ' left';
}
function clearSleepState() {
  sleepTimer.mode = null;
  sleepTimer.minutes = 0;
  sleepTimer.deadline = 0;
  sleepTimer.trackId = null;
  clearInterval(sleepTimer.tickTimer);
  sleepTimer.tickTimer = 0;
  sleepFade = 1;
  document.body.classList.remove('sleep-dim', 'sleep-fading');
  applyVolume();
  updateSleepUI();
}
function cancelSleepTimer(quiet) {
  if (!sleepActive()) return;
  clearSleepState();
  if (!quiet) toast('🌙 Sleep timer off');
}
function setSleepTimer(choice) {
  if (!choice) { cancelSleepTimer(false); return true; }
  if (choice === 'track') {
    var song = currentSong();
    if (!song || isRadioSong(song) || !trackDuration()) {
      toast('End of track needs a song playing (not live radio)');
      return false;
    }
    sleepTimer.mode = 'track';
    sleepTimer.trackId = song.id;
    sleepTimer.minutes = 0;
    sleepTimer.deadline = 0;
  } else {
    var minutes = Number(choice);
    if (!isFinite(minutes) || minutes <= 0) return false;
    sleepTimer.mode = 'minutes';
    sleepTimer.minutes = minutes;
    sleepTimer.deadline = Date.now() + minutes * 60000;
    sleepTimer.trackId = null;
  }
  sleepFade = 1;
  applyVolume();
  clearInterval(sleepTimer.tickTimer);
  sleepTimer.tickTimer = setInterval(sleepCheck, 500);
  sleepCheck();
  updateSleepUI();
  toast(sleepTimer.mode === 'track'
    ? '🌙 Pausing at the end of this track'
    : '🌙 Sleep timer: ' + sleepTimer.minutes + ' min');
  return true;
}
function expireSleepTimer() {
  if (!sleepActive()) return;
  var wasInSession = ltInSession();
  sleepTimer.mode = null;
  clearInterval(sleepTimer.tickTimer);
  sleepTimer.tickTimer = 0;
  player.intentPlaying = false;
  clearTimeout(player.retryTimer);
  audio.pause();
  if (wasInSession) LT.sleepPaused = true; /* partner keeps listening */
  sleepFade = 1;
  document.body.classList.remove('sleep-dim', 'sleep-fading');
  applyVolume();
  updateSleepUI();
  renderMini();
  renderPlayerDynamic();
  updateListenUI();
  duetHeartbeat(true); /* playing:false — together time stops here */
  toast(wasInSession
    ? '🌙 Sleep timer: paused here only — your partner keeps listening'
    : '🌙 Sleep timer: paused');
}
function sleepCheck() {
  if (!sleepActive()) return;
  /* End-of-track follows the current track if the user skips. */
  if (sleepTimer.mode === 'track' && currentSong() &&
      sleepTimer.trackId !== currentSong().id) {
    sleepTimer.trackId = currentSong().id;
  }
  var rem = sleepRemainingMs();
  if (rem <= 0) { expireSleepTimer(); return; }
  var fade = sleepFadeFor(rem);
  if (Math.abs(fade - sleepFade) > 0.005) {
    sleepFade = fade;
    applyVolume();
  }
  document.body.classList.toggle('sleep-dim', !!settings.sleepDim);
  document.body.classList.toggle('sleep-fading', rem < 30000);
  updateSleepUI();
}
function updateSleepUI() {
  document.querySelectorAll('[data-sleep-status]').forEach(function (n) {
    n.textContent = sleepActive() ? '🌙 ' + sleepStatusText() : '';
  });
  var chip = $('#btnSleep');
  if (chip) {
    chip.textContent = sleepActive() ? '🌙 ' + sleepStatusText() : '🌙 Sleep';
    chip.classList.toggle('on', sleepActive());
    chip.setAttribute('aria-pressed', sleepActive() ? 'true' : 'false');
  }
  var sub = $('#sleepSettingSub');
  if (sub) sub.textContent = sleepActive()
    ? sleepStatusText() + ' — tap to change or cancel'
    : 'Fade out and pause after a while';
}
function sleepSheetHtml() {
  var song = currentSong();
  var trackOk = !!song && !isRadioSong(song) && trackDuration() > 0;
  var html = '<h3>🌙 Sleep timer</h3>' +
    '<p class="sub" data-sleep-status>' +
    (sleepActive() ? '🌙 ' + esc(sleepStatusText()) : '') + '</p>' +
    '<button class="menu-item" data-sleep="0" aria-pressed="' +
    (!sleepActive()) + '"><span class="ic">' + (!sleepActive() ? '●' : '○') +
    '</span>Off</button>' +
    SLEEP_CHOICES.map(function (m) {
      var on = sleepTimer.mode === 'minutes' && sleepTimer.minutes === m;
      return '<button class="menu-item" data-sleep="' + m + '" aria-pressed="' + on +
        '"><span class="ic">' + (on ? '●' : '○') + '</span>' + m + ' minutes</button>';
    }).join('') +
    '<button class="menu-item" data-sleep="track" aria-pressed="' +
    (sleepTimer.mode === 'track') + '"' + (trackOk ? '' : ' disabled style="opacity:.45"') +
    '><span class="ic">' + (sleepTimer.mode === 'track' ? '●' : '○') +
    '</span>End of track' + (trackOk ? '' : ' (needs a song, not live radio)') + '</button>' +
    '<div class="set-row" style="padding:14px 8px 4px"><span class="meta">' +
    '<span class="t">Dim the player</span><br>' +
    '<span class="s">Darken the theme while the timer runs</span></span>' +
    '<button class="switch' + (settings.sleepDim ? ' on' : '') +
    '" id="sleepDimToggle" aria-label="Dim the player while the sleep timer runs" ' +
    'aria-pressed="' + !!settings.sleepDim + '"></button></div>' +
    '<p class="sub" style="margin-top:12px;line-height:1.5">The music fades out over ' +
    'the last 30 seconds, then pauses. Your volume setting is kept for next time.' +
    (ltInSession()
      ? '<br>♡ In Listen Together this pauses <b>only this device</b> — your partner ' +
        'keeps listening, and you resync when you press play.'
      : '') + '</p>';
  return html;
}
function openSleepSheet() {
  openSheet(sleepSheetHtml(), function (panel) {
    panel.querySelectorAll('[data-sleep]').forEach(function (b) {
      b.onclick = function () {
        var v = b.dataset.sleep;
        if (setSleepTimer(v === 'track' ? 'track' : Number(v))) closeSheet();
      };
    });
    var dim = $('#sleepDimToggle', panel);
    if (dim) dim.onclick = function () {
      settings.sleepDim = !settings.sleepDim;
      saveSettings();
      dim.classList.toggle('on', settings.sleepDim);
      dim.setAttribute('aria-pressed', settings.sleepDim ? 'true' : 'false');
      if (sleepActive()) sleepCheck();
      else document.body.classList.remove('sleep-dim');
    };
  });
}

/* ---------------- Duet Stats client (v11) ----------------
   Heartbeats + own-action reports to the relay's /duet/* API while
   in a Listen Together session with 2+ members. Only this user's
   own actions are reported (remote state application never reports,
   so there is no feedback loop). Fire-and-forget: stats must never
   break playback. */
var duetState = { lastSentAt: 0, lastSig: '' };
function duetMembers() {
  if (!ltInSession() || !session || !LT.code) return null;
  var names = [];
  LT.members.forEach(function (m) {
    if (m.name && names.indexOf(m.name) < 0) names.push(m.name);
  });
  if (names.indexOf(session.username) < 0) names.push(session.username);
  return names.length >= 2 ? names : null;
}
function duetPlaying() {
  return !!(player.intentPlaying && currentSong() && !LT.sleepPaused);
}
function duetHeartbeat(force) {
  var members = duetMembers();
  if (!members || !sharedAvailable()) return Promise.resolve(false);
  var song = currentSong();
  var sig = LT.code + '|' + members.join(',') + '|' +
    (song ? song.id : '') + '|' + duetPlaying();
  var now = Date.now();
  if (!force && sig === duetState.lastSig &&
      now - duetState.lastSentAt < 25000) return Promise.resolve(false);
  if (!force && now - duetState.lastSentAt < 2000) return Promise.resolve(false);
  if (force && sig === duetState.lastSig && now - duetState.lastSentAt < 4000) {
    return Promise.resolve(false);
  }
  duetState.lastSentAt = now;
  duetState.lastSig = sig;
  return sharedFetch('/duet/heartbeat', { method: 'POST', json: {
    sessionCode: LT.code,
    members: members,
    playing: duetPlaying(),
    track: song ? { id: song.id, title: song.title, artist: song.artist } : null
  } }).then(function () { return true; }).catch(function () { return false; });
}
function duetAction(action, track) {
  var members = duetMembers();
  if (!members || !sharedAvailable()) return Promise.resolve(false);
  var body = { sessionCode: LT.code, members: members, action: action };
  if (track) body.track = { id: track.id, title: track.title, artist: track.artist };
  return sharedFetch('/duet/action', { method: 'POST', json: body })
    .then(function () { return true; }).catch(function () { return false; });
}
function fmtTogether(sec) {
  sec = Math.max(0, Math.round(Number(sec) || 0));
  if (sec < 60) return sec + 's';
  var m = Math.floor(sec / 60);
  if (m < 60) return m + 'm';
  return Math.floor(m / 60) + 'h ' + (m % 60) + 'm';
}
var DUET_ACTION_LABELS = [
  ['queue', 'queued'], ['playNext', 'play-next'], ['skip', 'skips'],
  ['pick', 'picked'], ['play', 'pressed play'], ['pause', 'paused'],
  ['seek', 'seeked']
];
function duetCardHtml(rec, isGroup) {
  var title = isGroup ? rec.users.join(' + ') : 'You + ' + rec.other;
  var last = rec.lastTogetherAt
    ? new Date(rec.lastTogetherAt).toLocaleDateString(undefined,
        { month: 'short', day: 'numeric', year: 'numeric' })
    : '—';
  var tracks = (rec.topTracks || []).length
    ? '<div class="duet-sub">Top together tracks</div><ol class="duet-tracks">' +
      rec.topTracks.slice(0, 5).map(function (t) {
        return '<li><span class="t">' + esc(t.title) + '</span> ' +
          '<span class="s">' + esc(t.artist) + ' · ' + fmtTogether(t.seconds) +
          ' · ' + t.plays + (t.plays === 1 ? ' play' : ' plays') + '</span></li>';
      }).join('') + '</ol>'
    : '';
  var actionRows = rec.users.map(function (user) {
    var a = (rec.actions && rec.actions[user]) || {};
    var bits = DUET_ACTION_LABELS
      .filter(function (pair) { return a[pair[0]] > 0; })
      .map(function (pair) { return a[pair[0]] + ' ' + pair[1]; });
    return '<div class="duet-actions"><b>' + esc(user) + '</b>: ' +
      (bits.length ? esc(bits.join(' · ')) : 'no actions counted yet') + '</div>';
  }).join('');
  return '<div class="card duet-card"><div class="duet-head">' +
    '<span class="duet-title">♡ ' + esc(title) + '</span>' +
    '<span class="duet-time">' + fmtTogether(rec.secondsTogether) + '</span></div>' +
    '<div class="duet-meta">' + rec.sessions +
    (rec.sessions === 1 ? ' session' : ' sessions') +
    ' together · last ' + esc(last) + '</div>' +
    tracks + actionRows + '</div>';
}
function renderDuet(app) {
  app.innerHTML = backBtn() +
    '<h1>Duet Stats ♡</h1>' +
    '<p class="sub" style="line-height:1.55">How long you’ve listened together, ' +
    'your top together tracks, and who queues and skips. Counting only happens ' +
    'during Listen Together, only the people in a session see their own pair ' +
    'stats, and there’s no public leaderboard. Turning counting off stops ' +
    'future counting for every pair and group that includes you.</p>' +
    '<div id="duetBody"><div class="spinner"></div></div>';
  bindBack(app);
  var body = $('#duetBody', app);
  if (!sharedAvailable()) {
    body.innerHTML = '<div class="empty">Duet Stats needs the player server ' +
      '(the same site as this web player), like shared playlists.</div>';
    return;
  }
  var load = function () {
    body.innerHTML = '<div class="spinner"></div>';
    sharedFetch('/duet/stats').then(function (st) {
      var html = '<div class="card"><div class="set-row"><span class="meta">' +
        '<span class="t">Count our listening together</span><br>' +
        '<span class="s">' + (st.enabled
          ? 'On — together time, top tracks and actions are counted'
          : 'Off — nothing new is counted for pairs/groups including you') +
        '</span></span>' +
        '<button class="switch' + (st.enabled ? ' on' : '') + '" id="duetToggle" ' +
        'aria-label="Count our listening together" aria-pressed="' + !!st.enabled +
        '"></button></div></div>';
      if (!st.pairs.length && !st.groups.length) {
        html += '<div class="empty">No together time counted yet.<br>' +
          'Start a Listen Together session and your first duet will show up here ♡</div>';
      } else {
        html += '<div class="card duet-total"><div class="duet-time">' +
          fmtTogether(st.totals.secondsTogether) + '</div>' +
          '<div class="duet-meta">together across all your pairs · ' +
          st.totals.sessions + (st.totals.sessions === 1 ? ' session' : ' sessions') +
          '</div></div>';
        html += '<div class="duet-grid">' +
          st.pairs.map(function (p) { return duetCardHtml(p, false); }).join('') +
          st.groups.map(function (g) { return duetCardHtml(g, true); }).join('') +
          '</div>';
      }
      body.innerHTML = html;
      var toggle = $('#duetToggle', body);
      if (toggle) toggle.onclick = function () {
        toggle.disabled = true;
        sharedFetch('/duet/settings', { method: 'PUT', json: { enabled: !st.enabled } })
          .then(function () {
            toast(st.enabled ? 'Duet counting off' : 'Duet counting on ♡');
            load();
          })
          .catch(function (e) { toggle.disabled = false; showError(e); });
      };
    }).catch(function (e) {
      body.innerHTML = '<div class="card err-box">Couldn’t load Duet Stats. ' +
        esc(e.message || '') + '<br><br>' +
        '<button class="btn small" id="duetRetry">Try again</button></div>';
      var retry = $('#duetRetry', body);
      if (retry) retry.onclick = load;
    });
  };
  load();
}


/* ---------------- karaoke lyrics (v11) ----------------
   Synced lyrics (OpenSubsonic structuredLyrics with per-line start
   times, or LRC timestamps in plain lyrics) get a big karaoke mode:
   current line glowing in theme colors, auto-scroll, tap a line to
   seek. Unsynced lyrics stay plain readable text — no fake sync.
   No lyrics = a plain empty state. */
var lyricsState = {
  open: false, songId: null, lines: [], synced: false,
  active: -1, loading: false, req: 0, manualScrollUntil: 0
};
function prefersReducedMotion() {
  try {
    return !!(window.matchMedia &&
      window.matchMedia('(prefers-reduced-motion: reduce)').matches);
  } catch (e) { return false; }
}
function parseLrc(text) {
  var lines = [];
  String(text || '').split(/\r?\n/).forEach(function (raw) {
    var stamps = [];
    var rest = raw.replace(/\[(\d+):(\d+(?:\.\d+)?)\]/g, function (_, m, s) {
      stamps.push(Number(m) * 60 + Number(s));
      return '';
    }).trim();
    if (stamps.length) {
      stamps.forEach(function (start) { lines.push({ start: start, text: rest }); });
    } else if (/^\[[a-zA-Z#]+:/.test(raw.trim())) {
      /* LRC metadata tag ([ti:], [ar:], [offset:]…) — not a lyric */
    } else if (rest) {
      lines.push({ start: null, text: rest });
    } else if (lines.length) {
      lines.push({ start: null, text: '' }); /* stanza break */
    }
  });
  var synced = lines.some(function (l) { return l.start != null; });
  if (synced) {
    lines = lines.filter(function (l) { return l.start != null; })
      .sort(function (a, b) { return a.start - b.start; });
  }
  return { synced: synced, lines: lines };
}
function lyricsFromStructured(list) {
  if (!Array.isArray(list)) return null;
  var entry = null;
  for (var i = 0; i < list.length; i++) {
    if (list[i] && Array.isArray(list[i].line) && list[i].line.length) {
      entry = list[i];
      break;
    }
  }
  if (!entry) return null;
  var lines = entry.line.map(function (l) {
    return {
      start: typeof l.start === 'number' && isFinite(l.start) ? l.start / 1000 : null,
      text: String(l.value == null ? '' : l.value)
    };
  });
  var synced = !!entry.synced &&
    lines.some(function (l) { return l.start != null; });
  if (synced) {
    lines = lines.filter(function (l) { return l.start != null; })
      .sort(function (a, b) { return a.start - b.start; });
  } else {
    lines = lines.map(function (l) { return { start: null, text: l.text }; });
  }
  return { synced: synced, lines: lines };
}
function currentLyricIndex(lines, posSec) {
  var lo = 0, hi = lines.length - 1, ans = -1;
  while (lo <= hi) {
    var mid = (lo + hi) >> 1;
    if (lines[mid].start != null && lines[mid].start <= posSec) {
      ans = mid;
      lo = mid + 1;
    } else {
      hi = mid - 1;
    }
  }
  return ans;
}
function toggleLyrics(song) {
  if (!song || isRadioSong(song)) return;
  if (lyricsState.open && lyricsState.songId === song.id) {
    closeLyrics();
    return;
  }
  lyricsState.open = true;
  fetchLyrics(song);
}
function closeLyrics() {
  lyricsState.open = false;
  lyricsState.active = -1;
  var box = $('#lyricsBox');
  if (box) box.innerHTML = '';
  var btn = $('#btnLyrics');
  if (btn) btn.textContent = '♪ Lyrics';
}
function fetchLyrics(song) {
  var req = ++lyricsState.req;
  lyricsState.songId = song.id;
  lyricsState.loading = true;
  lyricsState.lines = [];
  lyricsState.synced = false;
  lyricsState.active = -1;
  renderLyricsBox();
  var done = function (parsed) {
    if (req !== lyricsState.req || !lyricsState.open) return;
    lyricsState.loading = false;
    lyricsState.lines = parsed ? parsed.lines : [];
    lyricsState.synced = !!(parsed && parsed.synced);
    renderLyricsBox();
  };
  var plainFallback = function () {
    api('getLyrics', { artist: song.artist, title: song.title })
      .then(function (r) {
        var v = r.lyrics && r.lyrics.value;
        done(v ? parseLrc(v) : null);
      })
      .catch(function () { done(null); });
  };
  api('getLyricsBySongId', { id: song.id }).then(function (r) {
    var parsed = lyricsFromStructured(
      r.lyricsList && r.lyricsList.structuredLyrics);
    if (parsed && parsed.lines.length) done(parsed);
    else plainFallback();
  }).catch(plainFallback);
}
function renderLyricsBox() {
  var box = $('#lyricsBox');
  if (!box || !lyricsState.open) return;
  var btn = $('#btnLyrics');
  if (btn) btn.textContent = '♪ Hide lyrics';
  if (lyricsState.loading) {
    box.innerHTML = '<div class="spinner"></div>';
    return;
  }
  if (!lyricsState.lines.length) {
    box.innerHTML = '<div class="empty">No lyrics for this song.</div>';
    return;
  }
  var synced = lyricsState.synced;
  box.innerHTML = '<div class="card karaoke' + (synced ? ' synced' : ' plain') +
    '" id="karaokeBox" aria-label="Lyrics">' +
    '<div class="karaoke-head">' +
    (synced ? '♪ Synced lyrics — tap a line to jump there'
            : '♪ Lyrics (not synced)') + '</div>' +
    lyricsState.lines.map(function (l, i) {
      if (synced) {
        return '<button class="karaoke-line" data-line="' + i +
          '" aria-label="Seek to ' + fmtTime(l.start) + '">' +
          esc(l.text || '♪') + '</button>';
      }
      return l.text
        ? '<div class="karaoke-line plain">' + esc(l.text) + '</div>'
        : '<div class="karaoke-break"></div>';
    }).join('') + '</div>';
  var kb = $('#karaokeBox', box);
  if (kb) {
    var manual = function () {
      lyricsState.manualScrollUntil = Date.now() + 6000;
    };
    kb.addEventListener('wheel', manual, { passive: true });
    kb.addEventListener('touchmove', manual, { passive: true });
  }
  box.querySelectorAll('[data-line]').forEach(function (b) {
    b.onclick = function () {
      var line = lyricsState.lines[+b.dataset.line];
      if (!line || line.start == null) return;
      lyricsState.manualScrollUntil = 0;
      seekToPosition(line.start);
      updateKaraoke(true);
    };
  });
  updateKaraoke(true);
}
function updateKaraoke(force) {
  if (!lyricsState.open || lyricsState.loading) return;
  var song = currentSong();
  if (song && lyricsState.songId !== song.id) {
    if (!isRadioSong(song)) fetchLyrics(song);
    return;
  }
  if (!lyricsState.synced) return;
  var idx = currentLyricIndex(lyricsState.lines, positionSec());
  if (idx === lyricsState.active && !force) return;
  lyricsState.active = idx;
  var box = $('#karaokeBox');
  if (!box) return;
  var activeEl = null;
  box.querySelectorAll('[data-line]').forEach(function (n) {
    var i = +n.dataset.line;
    n.classList.toggle('active', i === idx);
    n.classList.toggle('past', idx >= 0 && i < idx);
    if (i === idx) {
      n.setAttribute('aria-current', 'true');
      activeEl = n;
    } else {
      n.removeAttribute('aria-current');
    }
  });
  if (activeEl && Date.now() > lyricsState.manualScrollUntil &&
      activeEl.scrollIntoView) {
    try {
      activeEl.scrollIntoView({
        block: 'center',
        behavior: prefersReducedMotion() ? 'auto' : 'smooth'
      });
    } catch (e) { /* older engines: no scroll, highlight still moves */ }
  }
}

/* ---------------- Smart Radio (v11) ----------------
   Endless similar tracks from your own library: genre / BPM /
   artist affinity / starred / play counts / duration, steered by
   thumbs up/down (persisted locally — thumbs are never broadcast).
   Starts from a song, an artist, or the Home tile; refills the
   queue near the end, avoids repeats within the session, and in
   Listen Together broadcasts the resulting queue like any queue
   change. Playing anything else (Moods, radio, a playlist…)
   exits Smart Radio; the queue itself is left alone. */
var smartPrefs = store.get('smartRadioPrefs', { songs: {}, artists: {}, genres: {} });
if (!smartPrefs || typeof smartPrefs !== 'object') {
  smartPrefs = { songs: {}, artists: {}, genres: {} };
}
['songs', 'artists', 'genres'].forEach(function (k) {
  if (!smartPrefs[k] || typeof smartPrefs[k] !== 'object') smartPrefs[k] = {};
});
var smartRadio = {
  active: false, label: '', seed: null, seedSongId: null,
  played: {}, refilling: false, generation: 0
};
function smartProfile(song) {
  return {
    artist: song.artist || '', artistId: song.artistId || '',
    genre: song.genre || '', bpm: song.bpm || 0,
    duration: song.duration || 0, title: song.title || ''
  };
}
function genreTokens(genre) {
  return String(genre || '').toLowerCase().split(/[^a-z0-9]+/)
    .filter(function (t) { return t.length > 2; });
}
function smartScore(seed, song, prefs) {
  prefs = prefs || smartPrefs;
  var score = 0;
  if (seed.artistId && song.artistId && seed.artistId === song.artistId) score += 42;
  else if (seed.artist && song.artist &&
      seed.artist.toLowerCase() === song.artist.toLowerCase()) score += 42;
  var seedGenre = String(seed.genre || '').toLowerCase();
  var songGenre = String(song.genre || '').toLowerCase();
  if (seedGenre && songGenre && seedGenre === songGenre) score += 30;
  else if (seedGenre && songGenre) {
    var tokens = genreTokens(songGenre);
    var overlap = genreTokens(seedGenre)
      .filter(function (t) { return tokens.indexOf(t) >= 0; }).length;
    score += Math.min(21, overlap * 7);
  }
  if (seed.bpm > 0 && song.bpm > 0) {
    var diff = Math.abs(seed.bpm - song.bpm);
    if (diff <= 5) score += 20;
    else if (diff <= 15) score += 12;
    else if (diff <= 30) score += 5;
    else if (diff > 50) score -= 10;
  }
  if (seed.duration > 0 && song.duration > 0) {
    var ratio = Math.abs(song.duration - seed.duration) / seed.duration;
    if (ratio <= 0.15) score += 6;
    else if (ratio <= 0.35) score += 3;
  }
  if (song.duration > 600) score -= 4; /* endless radio: skip epics */
  if (song.starred) score += 8;
  if (song.playCount > 0) {
    score += Math.min(10, Math.log(song.playCount + 1) / Math.LN2 * 2.5);
  }
  score += (prefs.songs[song.id] || 0) * 70;
  score += (prefs.artists[String(song.artist || '').toLowerCase()] || 0) * 9;
  score += (prefs.genres[songGenre] || 0) * 7;
  return score;
}
function smartPick(songs, seed, opts) {
  opts = opts || {};
  var count = opts.count || 20;
  var exclude = opts.exclude || {};
  var prefs = opts.prefs || smartPrefs;
  var rng = opts.rng || Math.random;
  var seen = {};
  var scored = [];
  (songs || []).forEach(function (song) {
    if (!song || !song.id || seen[song.id] || exclude[song.id]) return;
    seen[song.id] = 1;
    var s = smartScore(seed, song, prefs);
    if (opts.altSeed) s = s * 0.65 + smartScore(opts.altSeed, song, prefs) * 0.35;
    scored.push({ song: song, s: s, k: s + rng() * 18 });
  });
  var liked = scored.filter(function (x) {
    return (prefs.songs[x.song.id] || 0) >= 0;
  });
  var pool = liked.length >= Math.min(count, 5) ? liked : scored;
  pool.sort(function (a, b) { return b.k - a.k; });
  var maxPerArtist = count <= 10 ? 2 : 3;
  var perArtist = {};
  var picks = [];
  pool.forEach(function (x) {
    if (picks.length >= count) return;
    var artist = String(x.song.artist || '').toLowerCase();
    if ((perArtist[artist] || 0) >= maxPerArtist) return;
    perArtist[artist] = (perArtist[artist] || 0) + 1;
    picks.push(x.song);
  });
  if (picks.length < count) { /* small library: relax diversity */
    pool.forEach(function (x) {
      if (picks.length < count && picks.indexOf(x.song) < 0) picks.push(x.song);
    });
  }
  return picks;
}
function saveSmartPrefs() {
  ['songs', 'artists', 'genres'].forEach(function (k) {
    var keys = Object.keys(smartPrefs[k]);
    if (keys.length > 500) {
      keys.sort(function (a, b) {
        return Math.abs(smartPrefs[k][a]) - Math.abs(smartPrefs[k][b]);
      });
      keys.slice(0, keys.length - 500).forEach(function (key) {
        delete smartPrefs[k][key];
      });
    }
  });
  store.set('smartRadioPrefs', smartPrefs);
}
function deactivateSmartRadio() {
  smartRadio.generation++; /* also cancels a pending start/refill */
  if (!smartRadio.active) return;
  smartRadio.active = false;
  smartRadio.label = '';
  smartRadio.seed = null;
  smartRadio.played = {};
}
function startSmartRadio(seedSong, label, seedProfile) {
  var gen = ++smartRadio.generation;
  toast('✦ Smart Radio: ' + label + '…');
  return allSongs().then(function (songs) {
    if (gen !== smartRadio.generation) return; /* user played something else */
    if (!songs.length) { toast('No songs in the library yet'); return; }
    var seed = seedProfile || smartProfile(seedSong);
    var exclude = {};
    if (seedSong) exclude[seedSong.id] = 1;
    var picks = smartPick(songs, seed, { count: 24, exclude: exclude });
    var queue = seedSong ? [seedSong].concat(picks) : picks;
    if (!queue.length) { toast('Nothing similar found'); return; }
    smartRadio.active = true;
    smartRadio.label = label;
    smartRadio.seed = seed;
    smartRadio.seedSongId = seedSong ? seedSong.id : null;
    smartRadio.played = {};
    queue.forEach(function (s) { smartRadio.played[s.id] = 1; });
    smartRadio.refilling = false;
    playQueue(queue, 0, 'Smart Radio · ' + label);
    openPlayer();
  }).catch(function (e) { showError(e); });
}
function startSmartRadioFromSong(song) {
  if (!song || isRadioSong(song)) return;
  startSmartRadio(song, song.title + ' — ' + song.artist);
}
function startSmartRadioFromArtist(artistName, artistId) {
  var gen = ++smartRadio.generation;
  toast('✦ Smart Radio: ' + artistName + '…');
  allSongs().then(function (songs) {
    if (gen !== smartRadio.generation) return;
    var mine = songs.filter(function (s) {
      return (artistId && s.artistId === artistId) ||
        s.artist.toLowerCase() === String(artistName).toLowerCase();
    });
    if (!mine.length) { toast('No songs found for ' + artistName); return; }
    var seedSong = mine.slice().sort(function (a, b) {
      return ((b.starred ? 1 : 0) - (a.starred ? 1 : 0)) ||
        (b.playCount - a.playCount);
    })[0];
    smartRadio.generation = gen - 1; /* startSmartRadio bumps it again */
    startSmartRadio(seedSong, artistName);
  }).catch(function (e) { showError(e); });
}
function startSmartRadioHome() {
  var cur = currentSong();
  if (cur && !isRadioSong(cur)) { startSmartRadioFromSong(cur); return; }
  var gen = ++smartRadio.generation;
  toast('✦ Smart Radio…');
  allSongs().then(function (songs) {
    if (gen !== smartRadio.generation || !songs.length) {
      if (!songs.length) toast('No songs in the library yet');
      return;
    }
    var favorites = songs.filter(function (s) {
      return s.starred || s.playCount >= 5;
    });
    var pool = favorites.length ? favorites : songs;
    var seedSong = pool[Math.floor(Math.random() * pool.length)];
    smartRadio.generation = gen - 1;
    startSmartRadio(seedSong, seedSong.title + ' — ' + seedSong.artist);
  }).catch(function (e) { showError(e); });
}
function smartRefillCheck() {
  if (!smartRadio.active || smartRadio.refilling) return;
  if (player.queue.length - 1 - player.index > 5) return;
  smartRadio.refilling = true;
  var gen = smartRadio.generation;
  var done = function () { smartRadio.refilling = false; };
  allSongs().then(function (songs) {
    if (gen !== smartRadio.generation || !smartRadio.active) return;
    var exclude = {};
    player.queue.forEach(function (s) { exclude[s.id] = 1; });
    Object.keys(smartRadio.played).forEach(function (id) { exclude[id] = 1; });
    var cur = currentSong();
    var picks = smartPick(songs, smartRadio.seed, {
      count: 20, exclude: exclude,
      altSeed: cur && !isRadioSong(cur) ? smartProfile(cur) : null
    });
    if (picks.length < 5) {
      /* Pool exhausted: repeats allowed again, except what's queued. */
      var queuedOnly = {};
      player.queue.forEach(function (s) { queuedOnly[s.id] = 1; });
      picks = smartPick(songs, smartRadio.seed,
        { count: 20, exclude: queuedOnly });
      smartRadio.played = {};
      player.queue.forEach(function (s) { smartRadio.played[s.id] = 1; });
    }
    if (!picks.length) return;
    if (!player.shuffle && player.index > 80) {
      var prune = player.index - 40;
      player.queue.splice(0, prune);
      player.index -= prune;
    }
    var wasDry = player.intentPlaying && audio.ended &&
      player.index >= player.queue.length - 1;
    picks.forEach(function (s) {
      smartRadio.played[s.id] = 1;
      player.queue.push(s);
      if (player.shuffle) player.order.push(player.queue.length - 1);
    });
    renderQueueSheet();
    if (wasDry && player.index + 1 < player.queue.length) {
      startTrack(player.index + 1, true, 0);
    } else if (ltInSession()) {
      ltBroadcastSoon(); /* resulting queue, no toast spam */
    }
  }).catch(function () {}).then(done, done);
}
function smartThumb(dir) {
  var song = currentSong();
  if (!song || isRadioSong(song)) return;
  smartPrefs.songs[song.id] = dir;
  var artistKey = String(song.artist || '').toLowerCase();
  var genreKey = String(song.genre || '').toLowerCase();
  if (artistKey) {
    smartPrefs.artists[artistKey] =
      Math.max(-5, Math.min(5, (smartPrefs.artists[artistKey] || 0) + dir));
  }
  if (genreKey) {
    smartPrefs.genres[genreKey] =
      Math.max(-5, Math.min(5, (smartPrefs.genres[genreKey] || 0) + dir));
  }
  saveSmartPrefs();
  document.querySelectorAll('[data-smart-thumb]').forEach(function (b) {
    var on = Number(b.dataset.smartThumb) === dir;
    b.classList.toggle('on', on);
    b.setAttribute('aria-pressed', on ? 'true' : 'false');
  });
  if (dir > 0) {
    toast('👍 More like this in Smart Radio');
  } else {
    toast('👎 Less like this in Smart Radio');
    if (smartRadio.active && player.index + 1 < player.queue.length) {
      playNext(false);
    } else if (smartRadio.active) {
      smartRefillCheck();
    }
  }
}
function smartBarHtml() {
  if (!smartRadio.active) return '';
  var song = currentSong();
  var pref = song ? (smartPrefs.songs[song.id] || 0) : 0;
  return '<div class="smart-bar" role="status">' +
    '<span class="smart-label">✦ Smart Radio · ' + esc(smartRadio.label) + '</span>' +
    '<button class="chip' + (pref > 0 ? ' on' : '') + '" data-smart-thumb="1" ' +
    'aria-label="Thumbs up — more like this" aria-pressed="' + (pref > 0) + '">👍</button>' +
    '<button class="chip' + (pref < 0 ? ' on' : '') + '" data-smart-thumb="-1" ' +
    'aria-label="Thumbs down — less like this" aria-pressed="' + (pref < 0) + '">👎</button>' +
    '<button class="chip" id="smartExit">Exit</button></div>';
}


/* ---------------- shell ---------------- */
var TABS = [
  ['home', '⌂', 'Home'], ['library', '▤', 'Library'],
  ['discovery', '✦', 'Discovery'], ['search', '⌕', 'Search'], ['settings', '⚙', 'Settings']
];
var view = { tab: settings.lastTab || 'home', stack: [] };
var backdropAnim = null, sceneAnim = null;

function applyTheme() {
  var th = PlayerThemes.applyPalette(settings.theme);
  if (backdropAnim) backdropAnim.playing = isPlaying();
  if (!settings.style) settings.style = th[4];
  if (backdropAnim) backdropAnim.setPainter(PlayerThemes.BACKDROPS[settings.theme]);
  if (sceneAnim) sceneAnim.setPainter(PlayerThemes.SCENES[settings.style]);
  renderMini();
}
function renderTabbar() {
  var bar = $('#tabbar');
  bar.hidden = !session;
  bar.innerHTML = TABS.map(function (t) {
    return '<button data-tab="' + t[0] + '" class="' + (view.tab === t[0] && !view.stack.length ? 'on' : '') +
      '"><span class="ic">' + t[1] + '</span>' + t[2] + '</button>';
  }).join('');
  bar.querySelectorAll('button').forEach(function (b) {
    b.onclick = function () { goTab(b.dataset.tab); };
  });
}
function goTab(tab) {
  view.tab = tab; view.stack = [];
  settings.lastTab = tab; saveSettings();
  render();
  $('#app').scrollTop = 0;
}
function pushView(v) { view.stack.push(v); render(); $('#app').scrollTop = 0; }
function popView() { view.stack.pop(); render(); }
function greeting() {
  var h = new Date().getHours();
  return h < 5 ? 'Up late' : h < 12 ? 'Good morning' : h < 18 ? 'Good afternoon' : 'Good evening';
}
/* Generated placeholder so missing/broken cover art is never a blank
   hole: gradient (hue from the name) + initial letter, as an SVG data URI. */
function placeholderArt(label) {
  label = String(label || '♪').trim() || '♪';
  var h = 0;
  for (var i = 0; i < label.length; i++) h = (h * 31 + label.charCodeAt(i)) % 360;
  var initial = label.replace(/^[^A-Za-z0-9À-ÿ]+/, '').charAt(0).toUpperCase() || '♪';
  var svg = '<svg xmlns="http://www.w3.org/2000/svg" width="400" height="400">' +
    '<defs><linearGradient id="g" x1="0" y1="0" x2="1" y2="1">' +
    '<stop offset="0" stop-color="hsl(' + h + ',62%,46%)"/>' +
    '<stop offset="1" stop-color="hsl(' + ((h + 55) % 360) + ',62%,30%)"/>' +
    '</linearGradient></defs><rect width="400" height="400" fill="url(#g)"/>' +
    '<circle cx="330" cy="60" r="130" fill="rgba(255,255,255,.16)"/>' +
    '<text x="200" y="248" font-family="system-ui,sans-serif" font-size="190" ' +
    'font-weight="800" fill="rgba(255,255,255,.92)" text-anchor="middle">' +
    esc(initial) + '</text></svg>';
  return 'data:image/svg+xml;charset=utf-8,' + encodeURIComponent(svg);
}
function artImg(id, size, cls, label) {
  var url = coverUrl(id, size || 300);
  return '<img class="art ' + (cls || '') + '" loading="lazy" alt="" data-label="' +
    esc(label || '') + '" src="' + esc(url || placeholderArt(label)) + '">';
}
/* Any cover that 404s (or a playlist cover the server can't render)
   falls back instead of vanishing: playlists try their first track's
   art, everything else gets the generated placeholder. */
var playlistArtCache = {};
function resolvePlaylistArt(img, playlistId, label) {
  if (playlistArtCache[playlistId]) {
    img.src = playlistArtCache[playlistId];
    return;
  }
  getPlaylist(playlistId).then(function (p) {
    var first = (p.songs || []).filter(function (s) { return s.coverArt; })[0];
    var url = first ? coverUrl(first.coverArt, 300) : null;
    playlistArtCache[playlistId] = url || placeholderArt(label || p.name);
    if (img.isConnected) img.src = playlistArtCache[playlistId];
  }).catch(function () {
    if (img.isConnected) img.src = placeholderArt(label);
  });
}
document.addEventListener('error', function (e) {
  var img = e.target;
  if (!img || img.tagName !== 'IMG' || img.dataset.artFallback) return;
  if (!img.classList.contains('art') && !img.classList.contains('main-art')) return;
  img.dataset.artFallback = '1';
  var pl = img.dataset.playlistId;
  if (pl && !playlistArtCache[pl]) resolvePlaylistArt(img, pl, img.dataset.label);
  else img.src = placeholderArt(img.dataset.label);
}, true);
function playlistArtImg(p, size) {
  var custom = customPlaylistCoverSrc(p.id);
  if (custom) {
    return '<img class="art" loading="lazy" alt="" data-label="' + esc(p.name || '') +
      '" data-playlist-id="' + esc(p.id) + '" src="' + esc(custom) + '">';
  }
  var url = coverUrl(p.coverArt, size || 300);
  return '<img class="art" loading="lazy" alt="" data-label="' + esc(p.name || '') +
    '" data-playlist-id="' + esc(p.id) + '" src="' +
    esc(url || placeholderArt(p.name)) + '"' +
    (url ? '' : ' data-needs-playlist-art="1"') + '>';
}
/* Playlists with no coverArt of their own get their first track's art. */
function fillPlaylistArt(scope) {
  (scope || document).querySelectorAll('img[data-needs-playlist-art]').forEach(function (img) {
    img.removeAttribute('data-needs-playlist-art');
    img.dataset.artFallback = '1';
    resolvePlaylistArt(img, img.dataset.playlistId, img.dataset.label);
  });
}
function sharedArtImg(p, firstSong) {
  var src = sharedCoverSrc(p.coverUrl) ||
    (firstSong && firstSong.coverArt ? coverUrl(firstSong.coverArt, 300) : null) ||
    placeholderArt(p.name);
  return '<img class="art" loading="lazy" alt="" data-label="' + esc(p.name || '') +
    '" src="' + esc(src) + '">';
}
function songRow(song, opts) {
  opts = opts || {};
  var cur = currentSong();
  var playing = cur && cur.id === song.id;
  var row = el('<button class="song-row' + (playing ? ' playing' : '') + '" data-song-id="' + esc(song.id) + '">' +
    artImg(song.coverArt, 120, '', song.album || song.title) +
    '<span class="meta"><span class="t">' + esc(song.title) + '</span><br>' +
    '<span class="s">' + esc(song.artist) + (song.album ? ' · ' + esc(song.album) : '') +
    (opts.addedBy ? ' · <span class="who-added">added by ' + esc(opts.addedBy) + '</span>' : '') +
    '</span></span>' +
    (playing ? '<span class="eq"><i></i><i></i><i></i></span>' : '') +
    (opts.drag ? '<span class="drag-handle" data-drag="1" role="button" aria-label="Drag to reorder">≡</span>' : '') +
    '<span class="dur">' + (isRadioSong(song) ? 'LIVE' : fmtTime(song.duration)) + '</span>' +
    '<span class="icon-btn" data-menu="1" role="button" aria-label="Song options">⋯</span></button>');
  row.onclick = function (e) {
    if (e.target.closest('[data-drag]')) { e.stopPropagation(); return; }
    if (e.target.closest('[data-menu]')) { e.stopPropagation(); songMenu(song, opts); return; }
    if (opts.onTap) opts.onTap(song);
  };
  return row;
}
function markPlayingRows() {
  var cur = currentSong();
  document.querySelectorAll('.song-row').forEach(function (r) {
    r.classList.toggle('playing', !!cur && r.dataset.songId === cur.id);
  });
}
function songList(songs, source, opts) {
  opts = opts || {};
  var wrap = el('<div class="song-list"></div>');
  songs.forEach(function (song, i) {
    wrap.appendChild(songRow(song, Object.assign({}, opts, {
      onTap: function () { playQueue(songs, i, source); }
    })));
  });
  return wrap;
}
function sortSongs(songs, mode) {
  var a = songs.slice();
  switch (mode) {
    case 'title_asc': a.sort(function (x, y) { return x.title.localeCompare(y.title); }); break;
    case 'title_desc': a.sort(function (x, y) { return y.title.localeCompare(x.title); }); break;
    case 'artist': a.sort(function (x, y) { return x.artist.localeCompare(y.artist) || x.title.localeCompare(y.title); }); break;
    case 'album': a.sort(function (x, y) { return x.album.localeCompare(y.album) || x.track - y.track; }); break;
    case 'duration_asc': a.sort(function (x, y) { return x.duration - y.duration; }); break;
    case 'duration_desc': a.sort(function (x, y) { return y.duration - x.duration; }); break;
    case 'random': a = shuffle(a); break;
  }
  return a;
}
var SORTS = [['default','Default order'],['title_asc','Title A–Z'],['title_desc','Title Z–A'],
  ['artist','Artist'],['album','Album'],['duration_asc','Shortest first'],['duration_desc','Longest first']];
function sortBar(key, songs, source, rerender, displayedSongs) {
  var mode = settings.sort[key] || 'default';
  var bar = el('<div class="list-head">' +
    '<button class="chip" data-act="sort">⇅ Sort: ' +
      esc((SORTS.filter(function (s) { return s[0] === mode; })[0] || SORTS[0])[1]) + '</button>' +
    '<button class="chip" data-act="random">⚄ Randomize</button>' +
    '<span class="spacer"></span>' +
    '<button class="chip" data-act="playall">▶ Play all</button>' +
    '<button class="chip" data-act="shuffleall">⇄ Shuffle</button></div>');
  var current = displayedSongs || sortSongs(songs, mode);
  bar.querySelector('[data-act=sort]').onclick = function () {
    openSheet('<h3>Sort songs</h3>' + SORTS.map(function (s) {
      return '<button class="menu-item" data-sort="' + s[0] + '"><span class="ic">' +
        (s[0] === mode ? '●' : '○') + '</span>' + s[1] + '</button>';
    }).join(''), function (panel) {
      panel.querySelectorAll('[data-sort]').forEach(function (b) {
        b.onclick = function () {
          settings.sort[key] = b.dataset.sort; saveSettings(); closeSheet(); rerender();
        };
      });
    });
  };
  bar.querySelector('[data-act=random]').onclick = function () {
    rerender(sortSongs(songs, 'random'));
    toast('Random order');
  };
  bar.querySelector('[data-act=playall]').onclick = function () { playQueue(current, 0, source); };
  bar.querySelector('[data-act=shuffleall]').onclick = function () {
    playQueue(shuffle(current), 0, source);
  };
  return { bar: bar, songs: current };
}

/* ---------------- sheets & menus ---------------- */
function openSheet(html, bind) {
  var sheet = $('#sheet');
  sheet.innerHTML = '<div class="panel"><div class="grab"></div>' + html + '</div>';
  sheet.hidden = false;
  sheet.onclick = function (e) { if (e.target === sheet) closeSheet(); };
  if (bind) bind(sheet.querySelector('.panel'));
}
function closeSheet() { $('#sheet').hidden = true; $('#sheet').innerHTML = ''; }
function songMenu(song, opts) {
  opts = opts || {};
  if (isRadioSong(song)) {
    openSheet('<h3>📻 ' + esc(song.title) + '</h3><p class="sub">' +
      esc(song.artist) + (song.album ? ' · ' + esc(song.album) : '') + '</p>' +
      '<button class="menu-item" data-act="toggle"><span class="ic">' +
      (isPlaying() ? '❚❚' : '▶') + '</span>' + (isPlaying() ? 'Pause radio' : 'Play radio') +
      '</button>' +
      '<button class="menu-item" data-act="stations"><span class="ic">📻</span>All radio stations</button>',
      function (panel) {
        panel.querySelector('[data-act=toggle]').onclick = function () {
          closeSheet(); togglePlay();
        };
        panel.querySelector('[data-act=stations]').onclick = function () {
          closeSheet(); closePlayer(); libraryTab = 'radio'; goTab('library');
        };
      });
    return;
  }
  var items = [
    ['▶', 'Play', function () { playQueue([song], 0, 'Song'); }],
    ['⏭', 'Play next', function () { playNextSong(song); }],
    ['☰', 'Add to queue', function () { addToQueue(song); }],
    ['＋', 'Add to playlist…', function () { addToPlaylistSheet([song]); }]
  ];
  items.push([song.starred ? '♥' : '♡', song.starred ? 'Remove from Liked' : 'Like', function () {
    setStarred(song, !song.starred).then(function () {
      toast(song.starred ? 'Added to Liked Songs' : 'Removed from Liked Songs');
      renderPlayerDynamic();
    }).catch(function (e) { showError(e); });
  }]);
  items.push(['✦', 'More like this', function () { moreLikeThis(song); }]);
  items.push(['📻', 'Smart Radio from this song', function () {
    startSmartRadioFromSong(song); }]);
  if (song.artist) items.push(['♫', 'Smart Radio from ' + song.artist, function () {
    startSmartRadioFromArtist(song.artist, song.artistId); }]);
  items.push(['🖼', 'Artwork…', function () { artworkSheet(song); }]);
  if (opts.onRemove) items.push(['🗑', 'Remove from playlist', opts.onRemove, 'danger']);
  if (song.albumId) items.push(['▤', 'Go to album', function () {
    pushView({ kind: 'album', id: song.albumId }); }]);
  if (song.artistId) items.push(['♫', 'Go to artist', function () {
    pushView({ kind: 'artist', id: song.artistId }); }]);
  openSheet('<h3>' + esc(song.title) + '</h3><p class="sub">' + esc(song.artist) + '</p>' +
    items.map(function (it, i) {
      return '<button class="menu-item ' + (it[3] || '') + '" data-i="' + i +
        '"><span class="ic">' + it[0] + '</span>' + it[1] + '</button>';
    }).join(''), function (panel) {
      panel.querySelectorAll('[data-i]').forEach(function (b) {
        b.onclick = function () { closeSheet(); items[+b.dataset.i][2](); };
      });
    });
}
/* Add one song, a whole album, or a whole artist to a playlist:
   shared playlists (with the partner) first, then your own, plus create
   either kind on the spot. `songs` is always an array. */
function addToPlaylistSheet(songs, label) {
  songs = (Array.isArray(songs) ? songs : [songs]).filter(function (x) { return x && !isRadioSong(x); });
  if (!songs.length) { toast('Nothing to add'); return; }
  var what = label || (songs.length === 1 ? songs[0].title : songs.length + ' songs');
  openSheet('<div class="spinner"></div>');
  Promise.all([getPlaylists().catch(function () { return []; }), loadSharedMeta(true)])
    .then(function (res) {
      var playlists = sortByUserOrder(res[0], function (p) { return p.id; });
      var shared = sortByUserOrder(sharedState.playlists || [],
        function (p) { return 'shared:' + p.id; });
      var html = '<h3>Add to playlist</h3><p class="sub">' + esc(what) + '</p>' +
        '<button class="menu-item" data-new="own"><span class="ic">＋</span>New playlist…</button>' +
        '<button class="menu-item" data-new="shared"><span class="ic">♡</span>New shared playlist…</button>';
      if (shared.length) {
        html += '<p class="sub" style="margin-top:14px">' + esc(SHARED_HEADING.replace(' ♡','')) + '</p>' +
          shared.map(function (p) {
            return '<button class="menu-item" data-shared="' + esc(p.id) + '">' +
              '<span class="ic">♡</span>' + esc(p.name) +
              '<span class="sub" style="margin-left:auto">' + (p.songCount || 0) + ' songs</span></button>';
          }).join('');
      }
      if (playlists.length) {
        html += '<p class="sub" style="margin-top:14px">Your playlists</p>' +
          playlists.map(function (p) {
            return '<button class="menu-item" data-id="' + esc(p.id) + '">' +
              '<span class="ic">☰</span>' + esc(p.name) +
              '<span class="sub" style="margin-left:auto">' + (p.songCount || 0) + ' songs</span></button>';
          }).join('');
      }
      openSheet(html, function (panel) {
        panel.querySelector('[data-new="own"]').onclick = function () {
          createPlaylistSheet(false, songs);
        };
        panel.querySelector('[data-new="shared"]').onclick = function () {
          createPlaylistSheet(true, songs);
        };
        panel.querySelectorAll('[data-shared]').forEach(function (b) {
          b.onclick = function () {
            closeSheet();
            sharedFetch('/shared-playlists/' + b.dataset.shared + '/songs',
              { method: 'POST', json: { songs: songs.map(songMeta) } })
              .then(function (r) {
                toast(r.added ? 'Added to shared playlist ♡' : 'Already in that playlist');
                loadSharedMeta(true);
              }).catch(function (e) { showError(e); });
          };
        });
        panel.querySelectorAll('[data-id]').forEach(function (b) {
          b.onclick = function () {
            closeSheet();
            api('updatePlaylist',
              { playlistId: b.dataset.id, songIdToAdd: songs.map(function (x) { return x.id; }) },
              { noRetry: true, areaCode: 'PLST-005' })
              .then(function () { toast('Added to playlist'); })
              .catch(function (e) { showError(e); });
          };
        });
      });
    }).catch(function (e) { closeSheet(); showError(e); });
}
function createPlaylistSheet(isShared, songs) {
  promptSheet(isShared ? 'New shared playlist' : 'New playlist',
    isShared ? 'Playlist name (' + PARTNER_LABEL + ' can add songs too)' : 'Playlist name',
    function (name) {
      if (isShared) {
        sharedFetch('/shared-playlists', { method: 'POST',
          json: { name: name, songs: (songs || []).map(songMeta) } })
          .then(function (r) {
            toast('Shared playlist created ♡');
            return loadSharedMeta(true).then(function () {
              if (!songs || !songs.length)
                pushView({ kind: 'sharedPlaylist', id: r.playlist.id });
              else render();
            });
          }).catch(function (e) { showError(e); });
      } else {
        api('createPlaylist', { name: name }, { noRetry: true, areaCode: 'PLST-005' })
          .then(function (r) {
            var p = r.playlist;
            if (p && p.id && songs && songs.length)
              return api('updatePlaylist',
                { playlistId: p.id, songIdToAdd: songs.map(function (x) { return x.id; }) },
                { noRetry: true, areaCode: 'PLST-005' });
          })
          .then(function () { toast('Playlist created'); render(); })
          .catch(function (e) { showError(e); });
      }
    });
}
/* Custom cover upload for a shared playlist (sharedId) or a regular
   Navidrome playlist (playlistId). The browser center-crops/resizes
   to 512px JPEG first; the server re-checks and re-encodes anyway,
   so Android uploads land in the same shape. */
function coverUploadSheet(opts) {
  var hasCover = opts.hasCover;
  openSheet('<h3>Playlist cover</h3><p class="sub">' + esc(opts.name || '') +
    ' — shown for both of you, everywhere this playlist appears.</p>' +
    '<button class="menu-item" data-act="upload"><span class="ic">🖼</span>' +
    (hasCover ? 'Change cover image…' : 'Upload cover image…') + '</button>' +
    (hasCover ? '<button class="menu-item danger" data-act="remove">' +
      '<span class="ic">↺</span>Remove custom cover</button>' : '') +
    '<input type="file" id="coverFile" accept="image/*" hidden>',
    function (panel) {
      var file = $('#coverFile', panel);
      panel.querySelector('[data-act=upload]').onclick = function () { file.click(); };
      file.onchange = function () {
        var f = file.files[0];
        if (!f) return;
        resizeImageFile(f, 512).then(function (blob) {
          var path = opts.sharedId
            ? '/shared-playlists/' + opts.sharedId + '/cover'
            : '/playlist-covers/' + encodeURIComponent(opts.playlistId);
          return sharedFetch(path, { method: 'PUT', body: blob, contentType: 'image/jpeg' });
        }).then(function () {
          closeSheet();
          toast('Cover updated ♡');
          return loadSharedMeta(true);
        }).then(function () { render(); })
          .catch(function (e) { closeSheet(); showError(e); });
      };
      var remove = panel.querySelector('[data-act=remove]');
      if (remove) remove.onclick = function () {
        var path = opts.sharedId
          ? '/shared-playlists/' + opts.sharedId + '/cover'
          : '/playlist-covers/' + encodeURIComponent(opts.playlistId);
        sharedFetch(path, { method: 'DELETE' }).then(function () {
          closeSheet();
          toast('Custom cover removed');
          return loadSharedMeta(true);
        }).then(function () { render(); })
          .catch(function (e) { closeSheet(); showError(e); });
      };
    });
}
function resizeImageFile(file, size) {
  return new Promise(function (resolve, reject) {
    var reader = new FileReader();
    reader.onerror = reject;
    reader.onload = function () {
      var img = new Image();
      img.onerror = reject;
      img.onload = function () {
        var side = Math.min(img.width, img.height);
        var out = Math.min(size, side);
        var cv = document.createElement('canvas');
        cv.width = cv.height = out;
        cv.getContext('2d').drawImage(img,
          (img.width - side) / 2, (img.height - side) / 2, side, side, 0, 0, out, out);
        if (cv.toBlob) cv.toBlob(function (b) { b ? resolve(b) : reject(new Error('image encode failed')); }, 'image/jpeg', 0.85);
        else {
          var bin = atob(cv.toDataURL('image/jpeg', 0.85).split(',')[1]);
          var arr = new Uint8Array(bin.length);
          for (var i = 0; i < bin.length; i++) arr[i] = bin.charCodeAt(i);
          resolve(new Blob([arr], { type: 'image/jpeg' }));
        }
      };
      img.src = reader.result;
    };
    reader.readAsDataURL(file);
  });
}
/* Pointer drag-reorder (mouse + touch) for a list of rows carrying
   [data-drag] handles and data-key attributes. Live DOM reorder while
   dragging; onDone(keysInNewOrder) fires once on release. */
function bindDragList(container, itemSelector, onDone) {
  if (!container) return;
  container.querySelectorAll('[data-drag]').forEach(function (handle) {
    handle.addEventListener('pointerdown', function (e) {
      var item = handle.closest(itemSelector);
      if (!item) return;
      e.preventDefault();
      e.stopPropagation();
      var rect = item.getBoundingClientRect();
      var offsetY = e.clientY - rect.top;
      var moved = false;
      item.classList.add('dragging');
      try { handle.setPointerCapture(e.pointerId); } catch (err) {}
      var move = function (ev) {
        moved = true;
        item.style.transform = '';
        var siblings = Array.prototype.slice.call(
          container.querySelectorAll(itemSelector + ':not(.dragging)'));
        var after = null;
        for (var i = 0; i < siblings.length; i++) {
          var r = siblings[i].getBoundingClientRect();
          if (ev.clientY < r.top + r.height / 2) { after = siblings[i]; break; }
        }
        if (after) container.insertBefore(item, after);
        else container.appendChild(item);
        var now = item.getBoundingClientRect();
        item.style.transform = 'translateY(' + (ev.clientY - offsetY - now.top) + 'px)';
      };
      var up = function () {
        handle.removeEventListener('pointermove', move);
        handle.removeEventListener('pointerup', up);
        handle.removeEventListener('pointercancel', up);
        item.style.transform = '';
        item.classList.remove('dragging');
        if (moved) {
          var keys = Array.prototype.slice.call(container.querySelectorAll(itemSelector))
            .map(function (n) { return n.dataset.key; }).filter(Boolean);
          onDone(keys);
        }
      };
      handle.addEventListener('pointermove', move);
      handle.addEventListener('pointerup', up);
      handle.addEventListener('pointercancel', up);
    });
  });
}
function promptSheet(title, label, onOk, initial) {
  openSheet('<h3>' + esc(title) + '</h3><div class="field"><label>' + esc(label) + '</label>' +
    '<input id="promptInput" value="' + esc(initial || '') + '" autocomplete="off"></div>' +
    '<button class="btn" id="promptOk" style="width:100%">Save</button>',
    function (panel) {
      var input = $('#promptInput', panel);
      setTimeout(function () { input.focus(); }, 60);
      $('#promptOk', panel).onclick = function () {
        var v = input.value.trim();
        if (!v) return;
        closeSheet(); onOk(v);
      };
    });
}
function confirmSheet(title, body, okLabel, onOk) {
  openSheet('<h3>' + esc(title) + '</h3><p style="line-height:1.55">' + esc(body) + '</p>' +
    '<button class="btn" id="confirmOk" style="width:100%;margin-bottom:10px;background:#e63b2e;color:#fff">' +
    esc(okLabel) + '</button><button class="btn ghost" id="confirmCancel" style="width:100%">Cancel</button>',
    function (panel) {
      $('#confirmOk', panel).onclick = function () { closeSheet(); onOk(); };
      $('#confirmCancel', panel).onclick = closeSheet;
    });
}
function artworkSheet(song) {
  var key = song.coverArt || song.albumId || song.id;
  openSheet('<h3>Artwork</h3><p class="sub">' + esc(song.album || song.title) + ' · ' + esc(song.artist) + '</p>' +
    '<button class="menu-item" data-act="search"><span class="ic">⌕</span>Search artwork online</button>' +
    '<button class="menu-item" data-act="upload"><span class="ic">＋</span>Add your own image</button>' +
    (artOverrides[key] ? '<button class="menu-item danger" data-act="reset"><span class="ic">↺</span>Remove custom artwork</button>' : '') +
    '<input type="file" id="artFile" accept="image/*" hidden>',
    function (panel) {
      panel.querySelector('[data-act=search]').onclick = function () {
        panel.innerHTML = '<div class="grab"></div><h3>Searching artwork…</h3><div class="spinner"></div>';
        searchArtwork(song).then(function (url) {
          if (!url) throw new AppError('ART-006', song.artist + ' — ' + song.album);
          artOverrides[key] = url; store.set('artOverrides', artOverrides);
          closeSheet(); toast('Artwork updated'); render(); renderMini(); renderPlayerDynamic();
        }).catch(function (e) { closeSheet(); showError(e); });
      };
      var file = $('#artFile', panel);
      panel.querySelector('[data-act=upload]').onclick = function () { file.click(); };
      file.onchange = function () {
        var f = file.files[0]; if (!f) return;
        var reader = new FileReader();
        reader.onload = function () {
          var img = new Image();
          img.onload = function () {
            var cv = document.createElement('canvas');
            var s = Math.min(600, img.width, img.height);
            cv.width = cv.height = s;
            var ctx = cv.getContext('2d');
            var side = Math.min(img.width, img.height);
            ctx.drawImage(img, (img.width - side) / 2, (img.height - side) / 2, side, side, 0, 0, s, s);
            artOverrides[key] = cv.toDataURL('image/jpeg', 0.85);
            store.set('artOverrides', artOverrides);
            closeSheet(); toast('Artwork updated'); render(); renderMini(); renderPlayerDynamic();
          };
          img.src = reader.result;
        };
        reader.readAsDataURL(f);
      };
      var reset = panel.querySelector('[data-act=reset]');
      if (reset) reset.onclick = function () {
        delete artOverrides[key]; store.set('artOverrides', artOverrides);
        closeSheet(); toast('Custom artwork removed'); render(); renderMini();
      };
    });
}
function searchArtwork(song) {
  var tryItunes = function () {
    var q = encodeURIComponent(song.artist + ' ' + (song.album || song.title));
    return fetch('https://itunes.apple.com/search?term=' + q + '&entity=album&limit=3')
      .then(function (r) { return r.json(); })
      .then(function (j) {
        var res = j.results && j.results[0];
        return res && res.artworkUrl100
          ? res.artworkUrl100.replace('100x100bb', '600x600bb') : null;
      });
  };
  if (song.musicBrainzId) {
    var caa = 'https://coverartarchive.org/release/' + encodeURIComponent(song.musicBrainzId) + '/front';
    return fetch(caa, { method: 'HEAD' })
      .then(function (r) { return r.ok ? caa : tryItunes(); })
      .catch(tryItunes);
  }
  return tryItunes();
}
function moreLikeThis(song) {
  if (ltGuard()) return;
  toast('Finding more like this…');
  var jobs = [];
  if (song.genre) jobs.push(api('getRandomSongs', { size: 30, genre: song.genre })
    .then(function (r) { return ((r.randomSongs || {}).song || []).map(normSong); })
    .catch(function () { return []; }));
  if (song.artistId) jobs.push(api('getArtist', { id: song.artistId })
    .then(function (r) {
      var albums = ((r.artist || {}).album || []).slice(0, 4);
      return Promise.all(albums.map(function (a) {
        return api('getAlbum', { id: a.id })
          .then(function (rr) { return ((rr.album || {}).song || []).map(normSong); })
          .catch(function () { return []; });
      })).then(function (lists) { return [].concat.apply([], lists); });
    }).catch(function () { return []; }));
  Promise.all(jobs).then(function (lists) {
    var seen = {}, pool = [];
    [].concat.apply([], lists).forEach(function (s) {
      if (s.id !== song.id && !seen[s.id]) { seen[s.id] = 1; pool.push(s); }
    });
    if (!pool.length) { toast('Nothing similar found'); return; }
    playQueue([song].concat(shuffle(pool).slice(0, 39)), 0, 'More like this');
    openPlayer();
  }).catch(function (e) { showError(e); });
}

/* ---------------- views ---------------- */
function render() {
  renderTabbar();
  document.body.classList.toggle('logged-out', !session);
  document.body.classList.toggle('no-mini', !currentSong());
  var app = $('#app');
  if (!session) { renderLogin(app); return; }
  var top = view.stack[view.stack.length - 1];
  if (!top || top.kind !== 'listen') ltStopLobby();
  if (!top || top.kind !== 'addMusic') { dlStopPolling(); dlState.statusChecked = false; }
  if (top) {
    if (top.kind === 'listen') return renderListen(app);
    if (top.kind === 'duet') return renderDuet(app);
    if (top.kind === 'addMusic') return renderAddMusic(app);
    if (top.kind === 'album') return renderAlbum(app, top.id);
    if (top.kind === 'artist') return renderArtist(app, top.id);
    if (top.kind === 'playlist') return renderPlaylist(app, top.id);
    if (top.kind === 'sharedPlaylist') return renderSharedPlaylist(app, top.id);
    if (top.kind === 'themes') return renderThemes(app);
    if (top.kind === 'styles') return renderStyles(app);
    if (top.kind === 'diagnostics') return renderDiagnostics(app);
    if (top.kind === 'server') return renderServerSettings(app);
  }
  ({ home: renderHome, library: renderLibrary, discovery: renderDiscovery,
     search: renderSearch, settings: renderSettings }[view.tab] || renderHome)(app);
}
function backBtn() {
  return '<button class="icon-btn" id="backBtn" aria-label="Back">‹</button>';
}
function bindBack(app) { var b = $('#backBtn', app); if (b) b.onclick = popView; }
function loading(app, title) {
  app.innerHTML = (title ? '<h1>' + esc(title) + '</h1>' : '') + '<div class="spinner"></div>';
}
function viewError(app, err) {
  logError(err);
  app.innerHTML = '<div class="card err-box"><span class="code">' + err.code + '</span><br>' +
    esc(err.message) + '<br><br><button class="btn small" id="retryBtn">Try again</button> ' +
    '<button class="btn small ghost" id="copyBtn">Copy details</button></div>';
  $('#retryBtn', app).onclick = render;
  $('#copyBtn', app).onclick = function () { copyText(errorDetailsText(err)); toast('Details copied'); };
}

function renderLogin(app) {
  app.innerHTML =
    '<div class="login-wrap"><div class="login-logo">♫</div>' +
    '<h1>Navidrome Player</h1><p class="sub" style="text-align:center">Your music, your server, all the themes.</p>' +
    '<form class="card login-card" id="loginForm">' +
    '<div class="field"><label>Server</label><input id="liServer" type="url" autocomplete="url" value="' +
      esc(store.get('lastServer', DEFAULT_SERVER)) + '"></div>' +
    '<div class="field"><label>Username</label><input id="liUser" autocomplete="username" autocapitalize="none" value="' +
      esc(store.get('lastUser', '')) + '"></div>' +
    '<div class="field"><label>Password</label><input id="liPass" type="password" autocomplete="current-password"></div>' +
    '<button class="btn" type="submit" id="liBtn">Log in</button>' +
    '<p class="sub" style="margin:14px 0 0;text-align:center">Your password stays on this device — only a token is stored.</p>' +
    '</form></div>';
  $('#loginForm', app).onsubmit = function (e) {
    e.preventDefault();
    var server = $('#liServer', app).value.trim().replace(/\/+$/, '');
    var username = $('#liUser', app).value.trim();
    var password = $('#liPass', app).value;
    if (!server || !username || !password) { toast('Fill in server, username and password'); return; }
    var btn = $('#liBtn', app); btn.disabled = true; btn.textContent = 'Logging in…';
    var saltBytes = new Uint8Array(12);
    if (window.crypto && crypto.getRandomValues) crypto.getRandomValues(saltBytes);
    else for (var si = 0; si < saltBytes.length; si++) saltBytes[si] = Math.floor(Math.random() * 256);
    var salt = Array.prototype.map.call(saltBytes, function (b) {
      return ('0' + b.toString(16)).slice(-2);
    }).join('');
    session = { server: server, username: username, salt: salt, token: md5hex(password + salt) };
    api('ping', null, { noRetry: true }).then(function () {
      store.set('session', session);
      store.set('lastServer', server); store.set('lastUser', username);
      cache = { songs: null, songsAt: 0, playlists: null, starred: null };
      toast('Welcome, ' + username);
      goTab('home');
    }).catch(function (err) {
      session = null;
      btn.disabled = false; btn.textContent = 'Log in';
      showError(err);
    });
  };
}

/* ---- Add music screen ---- */
function dlCandidateHtml(c, groupLabel, index) {
  var meta = dlCandidateMeta(c);
  return '<button class="dl-row" data-dl-candidate="' + esc(groupLabel) + ':' + index + '">' +
    '<span class="dl-fmt' + (c.format === 'flac' ? ' flac' : '') + '">' +
      esc((c.format || '?').toUpperCase().slice(0, 4)) + '</span>' +
    '<span class="meta"><span class="t">' + esc(c.title) + '</span>' +
    '<span class="s">' + esc(c.artist || 'Unknown artist') +
      (c.album ? ' · ' + esc(c.album) : '') + '</span>' +
    (meta ? '<span class="s">' + esc(meta) + '</span>' : '') +
    (c.belowQualityFloor ? '<span class="dl-warn">Below quality floor</span>' : '') +
    (c.inLibrary ? '<span class="dl-badge">✓ Already in library</span>' : '') +
    '</span>' +
    '<span class="dl-action">' +
      (dlState.starting[c.id] ? '<span class="dl-spin"></span>'
        : c.inLibrary ? '✓' : '⬇') + '</span></button>';
}
function dlResultsHtml() {
  var html = '';
  if (dlState.error) {
    html += '<div class="card err-box"><span class="code">' + esc(dlState.error.code) +
      '</span><br>' + esc(dlState.error.message) +
      '<br><br><button class="btn small ghost" id="dlErrDismiss">Dismiss</button></div>';
  }
  if (dlState.confirm) {
    html += '<div class="card dl-confirm"><span class="code">' + esc(dlState.confirm.code) +
      '</span><p>' + esc(dlState.confirm.message) + '</p>' +
      '<button class="btn small" id="dlConfirmYes">Download anyway</button> ' +
      '<button class="btn small ghost" id="dlConfirmNo">Cancel</button></div>';
  }
  if (dlState.searching) {
    html += '<div class="spinner"></div><p class="sub" style="text-align:center">' +
      (dlIsLink(dlState.query)
        ? 'Reading that ' + esc(dlLinkKind(dlState.query) || 'link') + '…'
        : 'Searching Soulseek… this can take up to ~30 seconds') + '</p>';
    return html;
  }
  var result = dlState.result;
  if (!result) {
    if (!dlState.jobs.length)
      html += '<div class="empty">Type a song or artist, or paste a link from ' +
        'YouTube, Spotify or Apple Music. Pick a result and it lands in ' +
        'your library — FLAC first.</div>';
    return html;
  }
  var meta = result.metadata;
  if (meta || result.alreadyInLibrary) {
    html += '<div class="card dl-resolved">' +
      (meta && meta.coverUrl
        ? '<img class="art" alt="" src="' + esc(meta.coverUrl) + '">'
        : '') +
      '<div class="meta"><div class="t">' +
        esc(meta ? [meta.artist, meta.title].filter(Boolean).join(' — ') : 'That link') +
        '</div>' +
        (meta && meta.album ? '<div class="s">' + esc(meta.album) + '</div>' : '') +
        (result.alreadyInLibrary
          ? '<span class="dl-badge">✓ Already in library</span>' +
            result.libraryMatches.slice(0, 3).map(function (m) {
              return '<div class="s">In library: ' +
                esc([m.artist, m.title].filter(Boolean).join(' — ')) + '</div>';
            }).join('')
          : '') +
      '</div></div>';
  }
  var total = result.groups.reduce(function (n, g) { return n + g.candidates.length; }, 0);
  if (!total) {
    html += '<div class="empty">No Soulseek results for that. Try different ' +
      'words, or use the YouTube fallback below.</div>';
  }
  result.groups.forEach(function (g) {
    html += '<h2>' + esc(g.likely
      ? (g.label === 'Likely match' ? 'Likely match · FLAC first'
        : 'Likely match · ' + g.label)
      : g.label) + '</h2><div class="dl-list">' +
      g.candidates.map(function (c, i) { return dlCandidateHtml(c, g.label, i); }).join('') +
      '</div>';
  });
  var youtubeOff = dlState.status && dlState.status.youtube &&
    dlState.status.youtube.enabled === false;
  if (!youtubeOff && result.youtubeAvailable) {
    html += '<button class="btn ghost dl-youtube" id="dlYoutube" ' +
      (dlState.starting.youtube ? 'disabled' : '') + '>' +
      (dlState.starting.youtube ? 'Starting YouTube download…'
        : '⬇ Download from YouTube instead') + '</button>' +
      '<p class="sub">YouTube audio is compressed — Soulseek FLAC sounds ' +
      'better when it exists.</p>';
  }
  return html;
}
function dlJobsHtml() {
  if (!dlState.jobs.length) {
    return dlState.jobsLoaded ? '' : '<div class="spinner"></div>';
  }
  return '<h2>Downloads</h2>' + dlState.jobs.map(function (job) {
    var sub = [
      job.artist,
      job.addedBy ? 'added by ' + job.addedBy : null,
      job.source ? job.source.charAt(0).toUpperCase() + job.source.slice(1) : null,
      job.peer ? 'from ' + job.peer : null
    ].filter(Boolean).join(' · ');
    var detail = '';
    if (dlJobActive(job)) {
      var bits = [
        (job.percent != null) ? Math.round(job.percent) + '%' : null,
        [dlFmtSize(job.downloadedBytes), dlFmtSize(job.totalBytes)]
          .filter(Boolean).join(' of ') || null,
        job.speedBps ? dlFmtSize(job.speedBps) + '/s' : null
      ].filter(Boolean).join(' · ');
      detail = '<div class="dl-progress"><i style="width:' +
        (job.percent != null ? Math.max(0, Math.min(100, job.percent)) : 12) +
        '%"></i></div>' +
        (bits ? '<div class="s">' + esc(bits) + '</div>' : '');
    }
    var notes = '';
    job.warnings.forEach(function (w) {
      notes += '<div class="dl-warn">' + esc(w) + '</div>';
    });
    if (job.playlistAdd === 'pending')
      notes += '<div class="s">Adding to shared playlist…</div>';
    else if (job.playlistAdd === 'added')
      notes += '<div class="dl-added">Added to shared playlist ♡</div>';
    else if (job.playlistAdd === 'failed')
      notes += '<div class="dl-warn">DL-015 — in the library, but the ' +
        'shared-playlist add failed.</div>';
    if (job.status === 'failed')
      notes += '<div class="dl-failed">' + esc(job.errorCode || 'DL-007') + ' — ' +
        esc(job.errorMessage || 'That download failed. Pick another result or try YouTube.') +
        '</div>';
    return '<div class="card dl-job"><div class="dl-job-head">' +
      '<div class="meta"><div class="t">' + esc(job.title) + '</div>' +
      (sub ? '<div class="s">' + esc(sub) + '</div>' : '') + '</div>' +
      '<span class="dl-status' + (job.status === 'failed' ? ' failed'
        : job.status === 'completed' ? ' done' : '') + '">' +
        esc(dlJobStatusLabel(job)) + '</span>' +
      (dlJobActive(job)
        ? '<button class="chip" data-dl-cancel="' + esc(job.id) + '"' +
          (dlState.cancelling[job.id] ? ' disabled' : '') + '>Cancel</button>'
        : '') +
      '</div>' + detail + notes + '</div>';
  }).join('');
}
function dlBindResults(host) {
  if (!host) return;
  var dismiss = $('#dlErrDismiss', host);
  if (dismiss) dismiss.onclick = function () {
    dlState.error = null; dlRenderResults();
  };
  var yes = $('#dlConfirmYes', host);
  if (yes) yes.onclick = dlConfirmPending;
  var no = $('#dlConfirmNo', host);
  if (no) no.onclick = function () { dlState.confirm = null; dlRenderResults(); };
  var yt = $('#dlYoutube', host);
  if (yt) yt.onclick = function () { dlStartYoutube(); };
  host.querySelectorAll('[data-dl-candidate]').forEach(function (row) {
    row.onclick = function () {
      var parts = row.dataset.dlCandidate.split(':');
      var index = Number(parts.pop());
      var label = parts.join(':');
      var group = dlState.result && dlState.result.groups.filter(function (g) {
        return g.label === label;
      })[0];
      var candidate = group && group.candidates[index];
      if (candidate) dlStart(candidate);
    };
  });
}
function dlBindJobs(host) {
  if (!host) return;
  host.querySelectorAll('[data-dl-cancel]').forEach(function (b) {
    b.onclick = function () {
      var job = dlState.jobs.filter(function (j) { return j.id === b.dataset.dlCancel; })[0];
      if (job) dlCancel(job);
    };
  });
}
function dlRenderResults() {
  var host = document.querySelector('#dlResults');
  if (!host) return;
  if (dlState.notConfigured) { render(); return; }
  host.innerHTML = dlResultsHtml();
  dlBindResults(host);
}
function dlRenderJobs() {
  var host = document.querySelector('#dlJobs');
  if (!host) return;
  if (dlState.notConfigured) { render(); return; }
  host.innerHTML = dlJobsHtml();
  dlBindJobs(host);
  var homeStatus = document.querySelector('#addMusicStatus');
  if (homeStatus) homeStatus.textContent = dlHomeStatusText();
}
function dlHomeStatusText() {
  var active = dlState.jobs.filter(dlJobActive).length;
  if (active) return 'Downloading ' + active + (active === 1 ? ' song…' : ' songs…');
  if (dlState.notConfigured) return 'Downloader not set up on this server';
  return 'Search a song or paste a link — FLAC first';
}
function renderAddMusic(app) {
  var shared = sharedState.playlists || [];
  var chips = '';
  if (shared.length) {
    chips = '<div class="dl-shared"><span class="s">♡ Also add to:</span>' +
      '<button class="chip' + (!dlState.sharedPlaylistId ? ' on' : '') +
        '" data-dl-shared="">Just the library</button>' +
      shared.map(function (p) {
        return '<button class="chip' +
          (dlState.sharedPlaylistId === p.id ? ' on' : '') +
          '" data-dl-shared="' + esc(p.id) + '">' + esc(p.name) + '</button>';
      }).join('') + '</div>';
  }
  app.innerHTML = backBtn() + '<h1>Add music</h1>' +
    '<p class="sub">Search a song or artist, or paste a YouTube / Spotify / Apple link</p>' +
    (dlState.notConfigured
      ? '<div class="card dl-notconfigured"><div class="dl-nc-icon">♫</div>' +
        '<h3>Downloader not configured on this server</h3>' +
        '<p class="sub">This server doesn\'t have the Add music downloader ' +
        'set up yet (DL-001). Everything else — your library, playlists, ' +
        'Listen Together — keeps working as normal. The server owner can ' +
        'enable it on the relay.</p></div>'
      : '<form class="search-box dl-search" id="dlForm"><span>⌕</span>' +
        '<input id="dlInput" type="search" autocomplete="off" ' +
        'placeholder="Song, artist, or paste a link…" value="' +
        esc(dlState.query) + '">' +
        '<button class="btn small" type="submit" id="dlSearchBtn"' +
        (dlState.searching ? ' disabled' : '') + '>Search</button></form>' +
        chips +
        '<div id="dlResults">' + dlResultsHtml() + '</div>' +
        '<div id="dlJobs">' + dlJobsHtml() + '</div>');
  bindBack(app);
  if (dlState.notConfigured) return;
  var form = $('#dlForm', app);
  if (form) form.onsubmit = function (e) {
    e.preventDefault();
    dlSearch($('#dlInput', app).value);
  };
  app.querySelectorAll('[data-dl-shared]').forEach(function (b) {
    b.onclick = function () {
      dlState.sharedPlaylistId = b.dataset.dlShared || null;
      renderAddMusic(app);
    };
  });
  dlBindResults($('#dlResults', app));
  dlBindJobs($('#dlJobs', app));
  loadSharedMeta().then(function () {
    var top = view.stack[view.stack.length - 1];
    if (top && top.kind === 'addMusic' &&
        (sharedState.playlists || []).length !== shared.length)
      renderAddMusic(app);
  }).catch(function () {});
  if (!dlState.statusChecked) {
    dlState.statusChecked = true;
    dlFetchStatus().then(function () {
      var top = view.stack[view.stack.length - 1];
      if (top && top.kind === 'addMusic') renderAddMusic(app);
    });
  }
  dlFetchJobs();
  dlStartPolling();
}

function renderHome(app) {
  app.innerHTML = '<h1>' + greeting() + ', ' + esc(session.username) + '</h1>' +
    '<p class="sub">What will you listen to today?</p>' +
    '<button class="surprise" id="surpriseBtn"><div class="big">Surprise me</div>' +
    '<div class="small">Tap for a random mix · hold for a random album</div>' +
    '<div class="spark">✦</div></button>' +
    '<button class="lt-home" id="ltHomeBtn"><div class="big">Listen Together</div>' +
    '<div class="small" id="ltHomeStatus">' + esc(ltStatusText()) + '</div>' +
    '<div class="hearts">♡♡</div></button>' +
    '<button class="lt-home radio-home" id="radioHomeBtn"><div class="big">📻 Free Radio</div>' +
    '<div class="small" id="radioHomeStatus">' +
    (isRadioSong(currentSong()) ? 'Now playing: ' + esc(currentSong().title)
      : 'SomaFM, KEXP, Nightride & more — free stations') + '</div>' +
    '<div class="hearts">♪</div></button>' +
    '<button class="lt-home smart-home" id="smartHomeBtn"><div class="big">✦ Smart Radio</div>' +
    '<div class="small">' + (smartRadio.active
      ? 'On now · ' + esc(smartRadio.label) + ' — tap to restart from this song'
      : 'Endless similar tracks from your own library') + '</div>' +
    '<div class="hearts">✦</div></button>' +
    '<button class="lt-home addmusic-home" id="addMusicBtn"><div class="big">＋ Add music</div>' +
    '<div class="small" id="addMusicStatus">' + esc(dlHomeStatusText()) + '</div>' +
    '<div class="hearts">⬇</div></button>' +
    '<div id="homeShared"></div>' +
    '<h2>Moods</h2><div class="row-scroll" id="moodRow">' +
    MOODS.map(function (m) {
      return '<button class="mood-card" data-mood="' + m.id + '" style="background:linear-gradient(135deg,' +
        m.a + ',' + m.b + ')"><div class="sym">' + m.sym + '</div><div class="name">' + m.title +
        '</div><div class="tag">' + m.tag + '</div></button>';
    }).join('') + '</div>' +
    '<div id="homeDiscovery"></div><div id="homeRecent"></div><div id="homeQuick"></div>';
  var holdTimer = 0, held = false;
  var sBtn = $('#surpriseBtn', app);
  sBtn.addEventListener('pointerdown', function () {
    held = false;
    holdTimer = setTimeout(function () { held = true; surpriseAlbum(); }, 550);
  });
  ['pointerup', 'pointerleave', 'pointercancel'].forEach(function (ev) {
    sBtn.addEventListener(ev, function () { clearTimeout(holdTimer); });
  });
  sBtn.onclick = function () { if (!held) surpriseMix(); };
  $('#ltHomeBtn', app).onclick = function () { pushView({ kind: 'listen' }); };
  $('#radioHomeBtn', app).onclick = function () { libraryTab = 'radio'; goTab('library'); };
  $('#smartHomeBtn', app).onclick = startSmartRadioHome;
  $('#addMusicBtn', app).onclick = function () { pushView({ kind: 'addMusic' }); };
  /* Shared playlists with the partner, right on Home */
  loadSharedMeta().then(function () {
    var host = $('#homeShared', app);
    if (!host) return;
    var shared = sortByUserOrder(sharedState.playlists || [],
      function (p) { return 'shared:' + p.id; });
    host.innerHTML = '<h2>' + esc(SHARED_HEADING) + '</h2>' +
      (shared.length
        ? '<div class="row-scroll">' + shared.map(function (p) {
            return '<button class="tile" data-shared="' + esc(p.id) + '">' + sharedArtImg(p) +
              '<div class="t">' + esc(p.name) + '</div><div class="s">' +
              (p.songCount || 0) + ' songs · shared</div></button>';
          }).join('') +
          '<button class="tile new-tile" id="homeNewShared"><div class="new-plus">＋</div>' +
          '<div class="t">New shared</div><div class="s">playlist</div></button></div>'
        : '<button class="btn ghost" id="homeNewShared">♡ New shared playlist</button>' +
          '<p class="sub" style="margin-top:8px">Make a playlist you and ' + esc(PARTNER_LABEL) + ' both add songs to.</p>');
    host.querySelectorAll('[data-shared]').forEach(function (b) {
      b.onclick = function () { pushView({ kind: 'sharedPlaylist', id: b.dataset.shared }); };
    });
    var nb = $('#homeNewShared', host);
    if (nb) nb.onclick = function () { createPlaylistSheet(true, []); };
  }).catch(function () {});
  app.querySelectorAll('[data-mood]').forEach(function (b) {
    b.onclick = function () {
      var mood = MOODS.filter(function (m) { return m.id === b.dataset.mood; })[0];
      toast(mood.title + ' queue…');
      allSongs().then(function (songs) {
        var q = moodQueue(mood, songs, 40);
        if (!q.length) { toast('No songs found for ' + mood.title); return; }
        playQueue(q, 0, mood.title);
        openPlayer();
      }).catch(function (e) { showError(e); });
    };
  });
  /* Discovery row */
  getPlaylists().then(function (playlists) {
    var soul = playlists.filter(function (p) {
      return /comfort zone|fresh picks|deep cuts/i.test(p.name);
    });
    var host = $('#homeDiscovery', app);
    if (!host || !soul.length) return;
    host.innerHTML = '<h2>' + esc(DISCOVERY_LABEL) + '</h2><div class="row-scroll">' +
      soul.map(function (p) {
        return '<button class="tile" data-pl="' + esc(p.id) + '">' + playlistArtImg(p, 300) +
          '<div class="t">' + esc(p.name) + '</div><div class="s">' + (p.songCount || 0) + ' songs</div></button>';
      }).join('') + '</div>';
    host.querySelectorAll('[data-pl]').forEach(function (b) {
      b.onclick = function () { pushView({ kind: 'playlist', id: b.dataset.pl }); };
    });
    fillPlaylistArt(host);
  }).catch(function () {});
  /* Quick picks + recently added */
  api('getAlbumList2', { type: 'random', size: 12 }).then(function (r) {
    var albums = (r.albumList2 && r.albumList2.album) || [];
    var host = $('#homeQuick', app);
    if (!host || !albums.length) return;
    host.innerHTML = '<h2>Quick picks</h2><div class="row-scroll">' +
      albums.map(function (a) {
        return '<button class="tile" data-al="' + esc(a.id) + '">' + artImg(a.coverArt || a.id, 300, '', a.name) +
          '<div class="t">' + esc(a.name) + '</div><div class="s">' + esc(a.artist || '') + '</div></button>';
      }).join('') + '</div>';
    host.querySelectorAll('[data-al]').forEach(function (b) {
      b.onclick = function () { pushView({ kind: 'album', id: b.dataset.al }); };
    });
  }).catch(function () {});
  /* Recently added: newest albums (tap plays the album) + newest
     songs from them (tap plays the recently-added queue). Calm rows,
     same tiles/song-rows as the rest of Home. */
  api('getAlbumList2', { type: 'newest', size: 12 }).then(function (r) {
    var albums = (r.albumList2 && r.albumList2.album) || [];
    if (!albums.length)
      return api('getAlbumList2', { type: 'recent', size: 12 }).then(function (rr) {
        return (rr.albumList2 && rr.albumList2.album) || [];
      });
    return albums;
  }).then(function (albums) {
    var host = $('#homeRecent', app);
    if (!host || !albums.length) return;
    host.innerHTML = '<h2>Recently added</h2><div class="row-scroll">' +
      albums.map(function (a) {
        return '<button class="tile" data-ra-album="' + esc(a.id) + '">' +
          artImg(a.coverArt || a.id, 300, '', a.name) +
          '<div class="t">' + esc(a.name) + '</div><div class="s">' +
          esc(a.artist || '') + '</div></button>';
      }).join('') + '</div><div id="homeRecentSongs"></div>';
    host.querySelectorAll('[data-ra-album]').forEach(function (b) {
      b.onclick = function () {
        var album = albums.filter(function (a) { return a.id === b.dataset.raAlbum; })[0];
        api('getAlbum', { id: b.dataset.raAlbum }).then(function (rr) {
          var songs = ((rr.album || {}).song || []).map(normSong);
          if (songs.length) {
            playQueue(songs, 0, album ? album.name : 'Recently added');
            openPlayer();
          } else toast('That album has no songs yet');
        }).catch(function (e) { showError(e); });
      };
    });
    return Promise.all(albums.slice(0, 6).map(function (a) {
      return api('getAlbum', { id: a.id }).then(function (rr) {
        return ((rr.album || {}).song || []).map(normSong);
      }).catch(function () { return []; });
    })).then(function (perAlbum) {
      var seen = {}, songs = [];
      perAlbum.forEach(function (list) {
        list.forEach(function (song) {
          if (song.id && !seen[song.id]) { seen[song.id] = 1; songs.push(song); }
        });
      });
      if (songs.some(function (song) { return song.created; }))
        songs.sort(function (a, b) {
          return String(b.created).localeCompare(String(a.created));
        });
      songs = songs.slice(0, 12);
      var songHost = $('#homeRecentSongs', app);
      if (!songHost || !songs.length) return;
      songHost.appendChild(songList(songs, 'Recently added'));
    });
  }).catch(function () {});
}
function surpriseMix() {
  toast('Surprise mix…');
  api('getRandomSongs', { size: 30 }).then(function (r) {
    var songs = ((r.randomSongs || {}).song || []).map(normSong);
    if (!songs.length) { toast('No songs found'); return; }
    playQueue(songs, 0, 'Surprise me');
    openPlayer();
  }).catch(function (e) { showError(e); });
}
function surpriseAlbum() {
  toast('Random album…');
  api('getAlbumList2', { type: 'random', size: 1 }).then(function (r) {
    var a = ((r.albumList2 || {}).album || [])[0];
    if (!a) { toast('No albums found'); return null; }
    return api('getAlbum', { id: a.id }).then(function (rr) {
      var songs = ((rr.album || {}).song || []).map(normSong);
      if (songs.length) { playQueue(songs, 0, a.name); openPlayer(); }
    });
  }).catch(function (e) { showError(e); });
}

var libraryTab = 'songs';
function renderLibrary(app) {
  var tabs = [['songs','Songs'],['albums','Albums'],['artists','Artists'],
              ['playlists','Playlists'],['radio','📻 Radio'],['liked','Liked']];
  app.innerHTML = '<h1>Library</h1><div class="seg">' + tabs.map(function (t) {
    return '<button class="chip' + (libraryTab === t[0] ? ' on' : '') + '" data-lt="' + t[0] + '">' + t[1] + '</button>';
  }).join('') + '</div><div id="libBody"><div class="spinner"></div></div>';
  app.querySelectorAll('[data-lt]').forEach(function (b) {
    b.onclick = function () { libraryTab = b.dataset.lt; renderLibrary(app); };
  });
  var body = $('#libBody', app);
  if (libraryTab === 'songs') {
    allSongs().then(function (songs) {
      var draw = function (override) {
        var sb = sortBar('songs', songs, 'Songs', draw, override);
        body.innerHTML = '';
        body.appendChild(sb.bar);
        body.appendChild(songList(override || sb.songs, 'Songs'));
      };
      draw();
    }).catch(function (e) { viewError(body, e); });
  } else if (libraryTab === 'albums') {
    allAlbums().then(function (albums) {
      body.innerHTML = '<div class="grid">' + albums.map(function (a) {
        return '<button class="tile" data-al="' + esc(a.id) + '">' + artImg(a.coverArt || a.id, 300, '', a.name) +
          '<div class="t">' + esc(a.name) + '</div><div class="s">' + esc(a.artist || '') + '</div></button>';
      }).join('') + '</div>';
      body.querySelectorAll('[data-al]').forEach(function (b) {
        b.onclick = function () { pushView({ kind: 'album', id: b.dataset.al }); };
      });
    }).catch(function (e) { viewError(body, e); });
  } else if (libraryTab === 'artists') {
    api('getArtists').then(function (r) {
      var idx = (r.artists && r.artists.index) || [];
      var artists = [];
      idx.forEach(function (g) { (g.artist || []).forEach(function (a) { artists.push(a); }); });
      body.innerHTML = artists.map(function (a) {
        return '<button class="song-row" data-ar="' + esc(a.id) + '">' + artImg(a.coverArt || a.id, 120, '', a.name) +
          '<span class="meta"><span class="t">' + esc(a.name) + '</span><br>' +
          '<span class="s">' + (a.albumCount || 0) + (a.albumCount === 1 ? ' album' : ' albums') +
          '</span></span><span class="dur">›</span></button>';
      }).join('') || '<div class="empty">No artists found.</div>';
      body.querySelectorAll('[data-ar]').forEach(function (b) {
        b.onclick = function () { pushView({ kind: 'artist', id: b.dataset.ar }); };
      });
    }).catch(function (e) { viewError(body, e); });
  } else if (libraryTab === 'playlists') {
    Promise.all([getPlaylists(), loadSharedMeta(true)]).then(function (res) {
      var playlists = sortByUserOrder(res[0], function (p) { return p.id; });
      var shared = sortByUserOrder(sharedState.playlists || [],
        function (p) { return 'shared:' + p.id; });
      body.innerHTML =
        '<div class="pl-actions">' +
        '<button class="btn" id="newPl">＋ New playlist</button>' +
        '<button class="btn ghost" id="newSharedPl">♡ New shared playlist</button></div>' +
        '<p class="sub">Drag ≡ to reorder — your order is saved on the server. ' +
        'Tap ★ to pin favorites to the top.</p>' +
        '<h2>Shared with the partner ♡</h2><div id="sharedPlList">' +
        (shared.length ? shared.map(function (p) {
          var key = 'shared:' + p.id;
          return '<div class="song-row pl-row" data-key="' + esc(key) + '" data-shared="' + esc(p.id) + '">' +
            sharedArtImg(p) +
            '<span class="meta"><span class="t">' + esc(p.name) + '</span><br>' +
            '<span class="s">' + (p.songCount || 0) + ' songs · shared · by ' +
            esc(p.createdBy || '') + '</span></span>' +
            '<button class="fav-btn' + (isFavorite(key) ? ' on' : '') + '" data-fav="' + esc(key) +
            '" aria-label="Favorite">★</button>' +
            '<span class="drag-handle" data-drag="1" role="button" aria-label="Drag to reorder">≡</span></div>';
        }).join('')
          : '<div class="empty">No shared playlists yet.<br>Tap “New shared playlist” — ' +
            'you and ' + esc(PARTNER_LABEL) + ' can both add songs.</div>') +
        '</div><h2>Your playlists</h2><div id="ownPlList">' +
        (playlists.length ? playlists.map(function (p) {
          return '<div class="song-row pl-row" data-key="' + esc(p.id) + '" data-pl="' + esc(p.id) + '">' +
            playlistArtImg(p, 120) +
            '<span class="meta"><span class="t">' + esc(p.name) + '</span><br>' +
            '<span class="s">' + (p.songCount || 0) + ' songs' +
            (p.owner ? ' · by ' + esc(p.owner) : '') + '</span></span>' +
            '<button class="fav-btn' + (isFavorite(p.id) ? ' on' : '') + '" data-fav="' + esc(p.id) +
            '" aria-label="Favorite">★</button>' +
            '<span class="drag-handle" data-drag="1" role="button" aria-label="Drag to reorder">≡</span></div>';
        }).join('')
          : '<div class="empty">No playlists yet. Tap “New playlist”, or use ' +
            '“Add to playlist…” in any song’s ⋯ menu.</div>') +
        '</div>';
      $('#newPl', body).onclick = function () { createPlaylistSheet(false, []); };
      $('#newSharedPl', body).onclick = function () { createPlaylistSheet(true, []); };
      body.querySelectorAll('[data-shared]').forEach(function (row) {
        row.onclick = function (e) {
          if (e.target.closest('[data-drag]') || e.target.closest('[data-fav]')) return;
          pushView({ kind: 'sharedPlaylist', id: row.dataset.shared });
        };
      });
      body.querySelectorAll('[data-pl]').forEach(function (row) {
        row.onclick = function (e) {
          if (e.target.closest('[data-drag]') || e.target.closest('[data-fav]')) return;
          pushView({ kind: 'playlist', id: row.dataset.pl });
        };
      });
      body.querySelectorAll('[data-fav]').forEach(function (b) {
        b.onclick = function (e) {
          e.stopPropagation();
          toggleFavorite(b.dataset.fav).then(function () { render(); });
        };
      });
      var persistOrder = function () {
        var keys = [];
        body.querySelectorAll('#sharedPlList .pl-row, #ownPlList .pl-row')
          .forEach(function (row) { keys.push(row.dataset.key); });
        sharedState.order = keys;
        saveOrder().then(function () { toast('Playlist order saved'); });
      };
      bindDragList($('#sharedPlList', body), '.pl-row', persistOrder);
      bindDragList($('#ownPlList', body), '.pl-row', persistOrder);
      fillPlaylistArt(body);
    }).catch(function (e) { viewError(body, e); });
  } else if (libraryTab === 'radio') {
    renderRadio(body);
  } else if (libraryTab === 'liked') {
    getStarred().then(function (songs) {
      if (!songs.length) {
        body.innerHTML = '<div class="empty">No liked songs yet.<br>Tap the heart on any song.</div>';
        return;
      }
      var draw = function (override) {
        var sb = sortBar('liked', songs, 'Liked Songs', draw, override);
        body.innerHTML = '';
        body.appendChild(sb.bar);
        body.appendChild(songList(override || sb.songs, 'Liked Songs'));
      };
      draw();
    }).catch(function (e) { viewError(body, e); });
  }
}

function renderDiscovery(app) {
  app.innerHTML = '<h1>Discovery</h1><p class="sub">Fresh picks from your library.</p>' +
    '<div id="discBody"><div class="spinner"></div></div>';
  var body = $('#discBody', app);
  Promise.all([
    getPlaylists().catch(function () { return []; }),
    api('getAlbumList2', { type: 'frequent', size: 12 }).catch(function () { return null; }),
    api('getRandomSongs', { size: 20 }).catch(function () { return null; })
  ]).then(function (res) {
    var playlists = res[0].filter(function (p) {
      return /comfort zone|fresh picks|deep cuts/i.test(p.name);
    });
    var albums = res[1] ? ((res[1].albumList2 || {}).album || []) : [];
    var songs = res[2] ? ((res[2].randomSongs || {}).song || []).map(normSong) : [];
    body.innerHTML = '';
    if (playlists.length) {
      body.appendChild(el('<h2>' + esc(DISCOVERY_LABEL) + '</h2>'));
      var row = el('<div class="row-scroll">' + playlists.map(function (p) {
        return '<button class="tile" data-pl="' + esc(p.id) + '">' + playlistArtImg(p, 300) +
          '<div class="t">' + esc(p.name) + '</div><div class="s">' + (p.songCount || 0) + ' songs</div></button>';
      }).join('') + '</div>');
      row.querySelectorAll('[data-pl]').forEach(function (b) {
        b.onclick = function () { pushView({ kind: 'playlist', id: b.dataset.pl }); };
      });
      body.appendChild(row);
      fillPlaylistArt(row);
    }
    if (albums.length) {
      body.appendChild(el('<h2>Most played albums</h2>'));
      var row2 = el('<div class="row-scroll">' + albums.map(function (a) {
        return '<button class="tile" data-al="' + esc(a.id) + '">' + artImg(a.coverArt || a.id, 300, '', a.name) +
          '<div class="t">' + esc(a.name) + '</div><div class="s">' + esc(a.artist || '') + '</div></button>';
      }).join('') + '</div>');
      row2.querySelectorAll('[data-al]').forEach(function (b) {
        b.onclick = function () { pushView({ kind: 'album', id: b.dataset.al }); };
      });
      body.appendChild(row2);
    }
    if (songs.length) {
      body.appendChild(el('<h2>Shuffle the library</h2>'));
      body.appendChild(songList(songs, 'Discovery'));
    }
    if (!body.children.length)
      body.innerHTML = '<div class="empty">Nothing to discover right now.</div>';
  });
}

function renderSearch(app) {
  app.innerHTML = '<h1>Search</h1>' +
    '<div class="search-box"><span>⌕</span><input id="searchInput" placeholder="Songs, albums, artists…" ' +
    'autocomplete="off" autocapitalize="none"></div><div id="searchBody">' +
    '<div class="empty">Search your whole library.</div></div>';
  var input = $('#searchInput', app), body = $('#searchBody', app), timer = 0, seq = 0;
  input.addEventListener('input', function () {
    clearTimeout(timer);
    var q = input.value.trim();
    if (q.length < 2) { body.innerHTML = '<div class="empty">Search your whole library.</div>'; return; }
    timer = setTimeout(function () {
      var my = ++seq;
      body.innerHTML = '<div class="spinner"></div>';
      api('search3', { query: q, songCount: 60, albumCount: 24, artistCount: 24 })
        .then(function (r) {
          if (my !== seq) return;
          var res = r.searchResult3 || {};
          var songs = (res.song || []).map(normSong);
          var albums = res.album || [], artists = res.artist || [];
          body.innerHTML = '';
          if (artists.length) {
            body.appendChild(el('<h2>Artists</h2>'));
            artists.forEach(function (a) {
              var row = el('<button class="song-row">' + artImg(a.coverArt || a.id, 120, '', a.name) +
                '<span class="meta"><span class="t">' + esc(a.name) + '</span><br>' +
                '<span class="s">' + (a.albumCount || 0) + ' albums</span></span><span class="dur">›</span></button>');
              row.onclick = function () { pushView({ kind: 'artist', id: a.id }); };
              body.appendChild(row);
            });
          }
          if (albums.length) {
            body.appendChild(el('<h2>Albums</h2>'));
            var row = el('<div class="row-scroll">' + albums.map(function (a) {
              return '<button class="tile" data-al="' + esc(a.id) + '">' + artImg(a.coverArt || a.id, 300, '', a.name) +
                '<div class="t">' + esc(a.name) + '</div><div class="s">' + esc(a.artist || '') + '</div></button>';
            }).join('') + '</div>');
            row.querySelectorAll('[data-al]').forEach(function (b) {
              b.onclick = function () { pushView({ kind: 'album', id: b.dataset.al }); };
            });
            body.appendChild(row);
          }
          if (songs.length) {
            body.appendChild(el('<h2>Songs</h2>'));
            body.appendChild(songList(songs, 'Search'));
          }
          if (!songs.length && !albums.length && !artists.length)
            body.innerHTML = '<div class="empty">No results for “' + esc(q) + '”.</div>';
        })
        .catch(function (e) { if (my === seq) viewError(body, e); });
    }, 320);
  });
}

function detailShell(app, headHtml) {
  app.innerHTML = backBtn() + headHtml + '<div id="detailBody"><div class="spinner"></div></div>';
  bindBack(app);
  return $('#detailBody', app);
}
function renderAlbum(app, id) {
  var body = detailShell(app, '');
  api('getAlbum', { id: id }).then(function (r) {
    var a = r.album || {};
    var songs = (a.song || []).map(normSong);
    app.innerHTML = backBtn() +
      '<div class="detail-head">' + artImg(a.coverArt || a.id, 400, '', a.name) +
      '<div><div class="t">' + esc(a.name) + '</div><div class="s">' + esc(a.artist || '') +
      (a.year ? ' · ' + a.year : '') + '<br>' + songs.length + ' songs' +
      (a.genre ? ' · ' + esc(a.genre) : '') + '</div></div></div>' +
      '<div class="detail-actions"><button class="btn" id="playAll">▶ Play</button>' +
      '<button class="btn ghost" id="shuffleAll">⇄ Shuffle</button>' +
      '<button class="btn ghost" id="albumToPl">＋ Playlist</button>' +
      '<button class="btn ghost" id="albumMenu">⋯</button></div><div id="detailBody"></div>';
    bindBack(app);
    $('#playAll', app).onclick = function () { playQueue(songs, 0, a.name); openPlayer(); };
    $('#shuffleAll', app).onclick = function () { playQueue(shuffle(songs), 0, a.name); openPlayer(); };
    $('#albumToPl', app).onclick = function () {
      addToPlaylistSheet(songs, 'Whole album: ' + a.name + ' (' + songs.length + ' songs)');
    };
    $('#albumMenu', app).onclick = function () {
      if (!songs.length) return;
      openSheet('<h3>' + esc(a.name) + '</h3>' +
        '<button class="menu-item" data-act="next"><span class="ic">⏭</span>Play album next</button>' +
        '<button class="menu-item" data-act="queue"><span class="ic">☰</span>Add album to queue</button>' +
        '<button class="menu-item" data-act="playlist"><span class="ic">＋</span>Add album to playlist…</button>' +
        '<button class="menu-item" data-act="art"><span class="ic">🖼</span>Artwork…</button>',
        function (panel) {
          panel.querySelector('[data-act=next]').onclick = function () {
            closeSheet();
            if (!currentSong()) { playQueue(songs, 0, a.name); return; }
            songs.slice().reverse().forEach(function (s) { playNextSongSilent(s); });
            duetAction('play_next', songs[0]);
            toast('Album playing next');
          };
          panel.querySelector('[data-act=queue]').onclick = function () {
            closeSheet();
            songs.forEach(function (s) { addToQueueSilent(s); });
            duetAction('queue', songs[0]);
            toast('Album added to queue');
          };
          panel.querySelector('[data-act=playlist]').onclick = function () {
            closeSheet();
            addToPlaylistSheet(songs, 'Whole album: ' + a.name + ' (' + songs.length + ' songs)');
          };
          panel.querySelector('[data-act=art]').onclick = function () {
            closeSheet(); artworkSheet(songs[0]);
          };
        });
    };
    var draw = function (override) {
      var sb = sortBar('album:' + id, songs, a.name, draw, override);
      var host = $('#detailBody', app);
      host.innerHTML = '';
      host.appendChild(sb.bar);
      host.appendChild(songList(override || sb.songs, a.name));
    };
    draw();
  }).catch(function (e) { viewError(body, e); });
}
function playNextSongSilent(song) {
  insertPlayNext(song);
  ltBroadcastSoon();
}
function addToQueueSilent(song) {
  if (!currentSong()) { playQueue([song], 0, 'Queue'); return; }
  var orderWasValid = shuffleOrderValid();
  player.queue.push(song);
  if (player.shuffle) {
    if (orderWasValid) player.order.push(player.queue.length - 1);
    else rebuildShuffleOrder();
  }
  ltBroadcastSoon();
}
function renderArtist(app, id) {
  var body = detailShell(app, '');
  api('getArtist', { id: id }).then(function (r) {
    var a = r.artist || {};
    var albums = a.album || [];
    app.innerHTML = backBtn() +
      '<div class="detail-head">' + artImg(a.coverArt || a.id, 400, '', a.name) +
      '<div><div class="t">' + esc(a.name) + '</div><div class="s">' +
      albums.length + (albums.length === 1 ? ' album' : ' albums') + '</div></div></div>' +
      '<div class="detail-actions"><button class="btn" id="playArtist">▶ Play artist</button>' +
      '<button class="btn ghost" id="shuffleArtist">⇄ Artist Shuffle</button>' +
      '<button class="btn ghost" id="smartArtist">✦ Smart Radio</button>' +
      '<button class="btn ghost" id="artistToPl">＋ Playlist</button></div>' +
      '<h2>Albums</h2><div class="grid">' + albums.map(function (al) {
        return '<button class="tile" data-al="' + esc(al.id) + '">' + artImg(al.coverArt || al.id, 300, '', al.name) +
          '<div class="t">' + esc(al.name) + '</div><div class="s">' + (al.year || '') + '</div></button>';
      }).join('') + '</div>';
    bindBack(app);
    app.querySelectorAll('[data-al]').forEach(function (b) {
      b.onclick = function () { pushView({ kind: 'album', id: b.dataset.al }); };
    });
    var loadSongs = function () {
      return Promise.all(albums.map(function (al) {
        return api('getAlbum', { id: al.id })
          .then(function (rr) { return ((rr.album || {}).song || []).map(normSong); })
          .catch(function () { return []; });
      })).then(function (lists) { return [].concat.apply([], lists); });
    };
    $('#playArtist', app).onclick = function () {
      toast('Loading ' + a.name + '…');
      loadSongs().then(function (songs) {
        if (songs.length) { playQueue(songs, 0, a.name); openPlayer(); }
      }).catch(function (e) { showError(e); });
    };
    $('#shuffleArtist', app).onclick = function () {
      toast('Artist Shuffle: loading all of ' + a.name + '…');
      loadSongs().then(function (songs) {
        if (songs.length) {
          toast('Shuffling ' + songs.length + ' songs by ' + a.name);
          playQueue(shuffle(songs), 0, a.name + ' · Artist Shuffle');
          openPlayer();
        } else toast('No songs found for ' + a.name);
      }).catch(function (e) { showError(e); });
    };
    $('#smartArtist', app).onclick = function () {
      startSmartRadioFromArtist(a.name, id);
    };
    $('#artistToPl', app).onclick = function () {
      toast('Loading all of ' + a.name + '…');
      loadSongs().then(function (songs) {
        if (songs.length)
          addToPlaylistSheet(songs, 'All of ' + a.name + ' (' + songs.length + ' songs)');
        else toast('No songs found for ' + a.name);
      }).catch(function (e) { showError(e); });
    };
  }).catch(function (e) { viewError(body, e); });
}
function renderPlaylist(app, id) {
  var body = detailShell(app, '');
  getPlaylist(id).then(function (p) {
    var songs = p.songs;
    app.innerHTML = backBtn() +
      '<div class="detail-head">' + playlistArtImg(p, 400) +
      '<div><div class="t">' + esc(p.name) + '</div><div class="s">' +
      songs.length + ' songs' + (p.owner ? ' · by ' + esc(p.owner) : '') + '</div></div></div>' +
      '<div class="detail-actions"><button class="btn" id="playAll">▶ Play</button>' +
      '<button class="btn ghost" id="shuffleAll">⇄ Shuffle</button>' +
      '<button class="btn ghost" id="plMenu">⋯</button></div><div id="detailBody"></div>';
    bindBack(app);
    fillPlaylistArt(app);
    $('#playAll', app).onclick = function () { playQueue(songs, 0, p.name); openPlayer(); };
    $('#shuffleAll', app).onclick = function () { playQueue(shuffle(songs), 0, p.name); openPlayer(); };
    $('#plMenu', app).onclick = function () {
      openSheet('<h3>' + esc(p.name) + '</h3>' +
        '<button class="menu-item" data-act="next"><span class="ic">⏭</span>Play next</button>' +
        '<button class="menu-item" data-act="queue"><span class="ic">☰</span>Add to queue</button>' +
        '<button class="menu-item" data-act="cover"><span class="ic">🖼</span>Playlist cover…</button>' +
        '<button class="menu-item" data-act="fav"><span class="ic">★</span>' +
        (isFavorite(id) ? 'Unfavorite (unpin)' : 'Favorite (pin to top)') + '</button>' +
        '<button class="menu-item" data-act="rename"><span class="ic">✎</span>Rename playlist</button>' +
        '<button class="menu-item danger" data-act="delete"><span class="ic">🗑</span>Delete playlist</button>',
        function (panel) {
          panel.querySelector('[data-act=next]').onclick = function () {
            closeSheet();
            if (!currentSong()) { playQueue(songs, 0, p.name); return; }
            songs.slice().reverse().forEach(function (x) { playNextSongSilent(x); });
            duetAction('play_next', songs[0]);
            toast('Playlist playing next');
          };
          panel.querySelector('[data-act=queue]').onclick = function () {
            closeSheet();
            songs.forEach(function (x) { addToQueueSilent(x); });
            duetAction('queue', songs[0]);
            toast('Playlist added to queue');
          };
          panel.querySelector('[data-act=cover]').onclick = function () {
            closeSheet();
            coverUploadSheet({ playlistId: id, name: p.name,
              hasCover: !!sharedState.covers[id] });
          };
          panel.querySelector('[data-act=fav]').onclick = function () {
            closeSheet();
            toggleFavorite(id).then(function () {
              toast(isFavorite(id) ? 'Pinned to top ★' : 'Unpinned');
            });
          };
          panel.querySelector('[data-act=rename]').onclick = function () {
            closeSheet();
            promptSheet('Rename playlist', 'Playlist name', function (name) {
              api('updatePlaylist', { playlistId: id, name: name },
                { noRetry: true, areaCode: 'PLST-005' })
                .then(function () { toast('Renamed'); render(); })
                .catch(function (e) { showError(e); });
            }, p.name);
          };
          panel.querySelector('[data-act=delete]').onclick = function () {
            closeSheet();
            confirmSheet('Delete playlist?', '“' + p.name + '” will be deleted from the server.',
              'Delete', function () {
                api('deletePlaylist', { id: id }, { noRetry: true, areaCode: 'PLST-005' })
                  .then(function () { toast('Playlist deleted'); popView(); })
                  .catch(function (e) { showError(e); });
              });
          };
        });
    };
    var draw = function (override) {
      var host = $('#detailBody', app);
      if (!songs.length) {
        host.innerHTML = '<div class="empty">This playlist is empty.</div>';
        return;
      }
      var sb = sortBar('playlist:' + id, songs, p.name, draw, override);
      var shown = override || sb.songs;
      host.innerHTML = '';
      host.appendChild(sb.bar);
      var list = el('<div></div>');
      shown.forEach(function (song, i) {
        list.appendChild(songRow(song, {
          onTap: function () { playQueue(shown, i, p.name); },
          onRemove: function () {
            var realIndex = songs.indexOf(song);
            api('updatePlaylist', { playlistId: id, songIndexToRemove: realIndex },
              { noRetry: true, areaCode: 'PLST-005' })
              .then(function () { toast('Removed from playlist'); render(); })
              .catch(function (e) { showError(e); });
          }
        }));
      });
      host.appendChild(list);
    };
    draw();
  }).catch(function (e) { viewError(body, e); });
}

/* ---------------- Free Radio ---------------- */
function stationArtImg(station) {
  if (station.artUrl) {
    return '<img class="art" loading="lazy" alt="" data-label="' + esc(station.name) +
      '" src="' + esc(station.artUrl) + '">';
  }
  var colors = station.colors || ['#2a2636', '#f5a8c4'];
  return '<span class="station-art" style="background:linear-gradient(135deg,' +
    esc(colors[0]) + ',' + esc(colors[1]) + ')">' + esc(station.emoji || '📻') + '</span>';
}
function renderRadio(body) {
  body.innerHTML = '<p class="sub">Free live stations — tap to play. ' +
    'Playing radio during Listen Together puts it on for everyone ♡</p>' +
    '<div class="spinner"></div>';
  loadRadio().then(function (stations) {
    var cur = currentSong();
    body.innerHTML = '<p class="sub">Free live stations — tap to play. ' +
      'Playing radio during Listen Together puts it on for everyone ♡</p>' +
      stations.map(function (st) {
        var playing = cur && isRadioSong(cur) && cur.radio.id === st.id;
        return '<div class="song-row radio-row' + (playing ? ' playing' : '') +
          '" data-station="' + esc(st.id) + '">' + stationArtImg(st) +
          '<span class="meta"><span class="t">' + esc(st.name) + '</span><br>' +
          '<span class="s">' + esc(st.provider) + ' · ' + esc(st.genre) +
          (st.description ? ' — ' + esc(st.description) : '') + '</span></span>' +
          (playing ? '<span class="eq"><i></i><i></i><i></i></span>' : '') +
          '<button class="play-fab radio-play" data-play="' + esc(st.id) +
          '" aria-label="Play or pause ' + esc(st.name) + '">' +
          (playing && isPlaying() ? '❚❚' : '▶') + '</button></div>';
      }).join('');
    body.querySelectorAll('[data-station]').forEach(function (row) {
      row.onclick = function () {
        var st = stations.filter(function (x) { return x.id === row.dataset.station; })[0];
        if (!st) return;
        var c = currentSong();
        if (c && isRadioSong(c) && c.radio.id === st.id) togglePlay();
        else playRadio(st);
        setTimeout(function () { if (libraryTab === 'radio') render(); }, 350);
      };
    });
  }).catch(function (e) { viewError(body, e); });
}

/* ---------------- shared playlist detail ---------------- */
function renderSharedPlaylist(app, id) {
  var body = detailShell(app, '');
  Promise.all([sharedFetch('/shared-playlists/' + id), loadSharedMeta()])
    .then(function (res) {
      var p = res[0].playlist;
      var songs = (p.songs || []).map(function (x) {
        var song = normSong(x);
        song.entryId = x.entryId;
        song.addedBy = x.addedBy;
        return song;
      });
      var key = 'shared:' + id;
      app.innerHTML = backBtn() +
        '<div class="detail-head">' + sharedArtImg(p, songs[0]) +
        '<div><div class="t">' + esc(p.name) + '</div><div class="s">' +
        songs.length + ' songs · ' + esc(SHARED_HEADING) + ' · by ' + esc(p.createdBy || '') +
        '</div></div></div>' +
        '<div class="detail-actions"><button class="btn" id="playAll">▶ Play</button>' +
        '<button class="btn ghost" id="shuffleAll">⇄ Shuffle</button>' +
        '<button class="btn ghost" id="addSongs">＋ Add songs</button>' +
        '<button class="btn ghost" id="plMenu">⋯</button></div>' +
        '<p class="sub">Both of you can add, remove and reorder — drag ≡ to reorder songs.</p>' +
        '<div id="detailBody"></div>';
      bindBack(app);
      $('#playAll', app).onclick = function () {
        if (songs.length) { playQueue(songs, 0, p.name); openPlayer(); }
      };
      $('#shuffleAll', app).onclick = function () {
        if (songs.length) { playQueue(shuffle(songs), 0, p.name); openPlayer(); }
      };
      $('#addSongs', app).onclick = function () { addSongsToSharedSheet(p); };
      $('#plMenu', app).onclick = function () {
        openSheet('<h3>' + esc(p.name) + '</h3>' +
          '<button class="menu-item" data-act="next"><span class="ic">⏭</span>Play next</button>' +
          '<button class="menu-item" data-act="queue"><span class="ic">☰</span>Add to queue</button>' +
          '<button class="menu-item" data-act="cover"><span class="ic">🖼</span>Playlist cover…</button>' +
          '<button class="menu-item" data-act="fav"><span class="ic">★</span>' +
          (isFavorite(key) ? 'Unfavorite (unpin)' : 'Favorite (pin to top)') + '</button>' +
          '<button class="menu-item" data-act="rename"><span class="ic">✎</span>Rename playlist</button>' +
          '<button class="menu-item danger" data-act="delete"><span class="ic">🗑</span>Delete shared playlist</button>',
          function (panel) {
            panel.querySelector('[data-act=next]').onclick = function () {
              closeSheet();
              if (!currentSong()) { playQueue(songs, 0, p.name); return; }
              songs.slice().reverse().forEach(function (x) { playNextSongSilent(x); });
              toast('Playlist playing next');
            };
            panel.querySelector('[data-act=queue]').onclick = function () {
              closeSheet();
              songs.forEach(function (x) { addToQueueSilent(x); });
              toast('Playlist added to queue');
            };
            panel.querySelector('[data-act=cover]').onclick = function () {
              closeSheet();
              coverUploadSheet({ sharedId: id, name: p.name, hasCover: !!p.coverUrl });
            };
            panel.querySelector('[data-act=fav]').onclick = function () {
              closeSheet();
              toggleFavorite(key).then(function () {
                toast(isFavorite(key) ? 'Pinned to top ★' : 'Unpinned');
              });
            };
            panel.querySelector('[data-act=rename]').onclick = function () {
              closeSheet();
              promptSheet('Rename shared playlist', 'Playlist name', function (name) {
                sharedFetch('/shared-playlists/' + id, { method: 'PATCH', json: { name: name } })
                  .then(function () {
                    toast('Renamed');
                    return loadSharedMeta(true);
                  }).then(function () { render(); })
                  .catch(function (e) { showError(e); });
              }, p.name);
            };
            panel.querySelector('[data-act=delete]').onclick = function () {
              closeSheet();
              confirmSheet('Delete shared playlist?',
                '“' + p.name + '” will be deleted for both of you.', 'Delete', function () {
                  sharedFetch('/shared-playlists/' + id, { method: 'DELETE' })
                    .then(function () {
                      toast('Shared playlist deleted');
                      return loadSharedMeta(true);
                    }).then(function () { popView(); })
                    .catch(function (e) { showError(e); });
                });
            };
          });
      };
      var host = $('#detailBody', app);
      if (!songs.length) {
        host.innerHTML = '<div class="empty">No songs yet.<br>' +
          'Tap “＋ Add songs”, or use “Add to playlist…” in any song’s ⋯ menu.</div>';
        return;
      }
      var list = el('<div class="shared-song-list"></div>');
      songs.forEach(function (song, i) {
        var row = songRow(song, {
          addedBy: song.addedBy, drag: true,
          onTap: function () { playQueue(songs, i, p.name); },
          onRemove: function () {
            sharedFetch('/shared-playlists/' + id + '/songs/' + song.entryId,
              { method: 'DELETE' })
              .then(function () {
                toast('Removed from shared playlist');
                return loadSharedMeta(true);
              }).then(function () { render(); })
              .catch(function (e) { showError(e); });
          }
        });
        row.dataset.key = song.entryId;
        list.appendChild(row);
      });
      host.appendChild(list);
      bindDragList(list, '.song-row', function (entryIds) {
        sharedFetch('/shared-playlists/' + id + '/order',
          { method: 'PUT', json: { entryIds: entryIds } })
          .then(function () { toast('Song order saved'); render(); })
          .catch(function (e) { showError(e); render(); });
      });
    }).catch(function (e) { viewError(body, e); });
}
function addSongsToSharedSheet(playlist) {
  openSheet('<h3>Add songs to ' + esc(playlist.name) + '</h3>' +
    '<div class="search-box"><span>⌕</span><input id="addSongInput" ' +
    'placeholder="Search songs, artists, albums…" autocomplete="off"></div>' +
    '<div id="addSongResults"><div class="empty">Type to search your library.</div></div>',
    function (panel) {
      var input = $('#addSongInput', panel);
      var results = $('#addSongResults', panel);
      var timer = 0;
      setTimeout(function () { input.focus(); }, 60);
      input.addEventListener('input', function () {
        clearTimeout(timer);
        var q = input.value.trim().toLowerCase();
        if (q.length < 2) {
          results.innerHTML = '<div class="empty">Type to search your library.</div>';
          return;
        }
        timer = setTimeout(function () {
          results.innerHTML = '<div class="spinner"></div>';
          allSongs().then(function (songs) {
            var hits = songs.filter(function (x) {
              return (x.title + ' ' + x.artist + ' ' + x.album).toLowerCase().indexOf(q) >= 0;
            }).slice(0, 40);
            if (!hits.length) {
              results.innerHTML = '<div class="empty">No matches.</div>';
              return;
            }
            results.innerHTML = '';
            hits.forEach(function (song) {
              var row = songRow(song, { onTap: function () {
                sharedFetch('/shared-playlists/' + playlist.id + '/songs',
                  { method: 'POST', json: { songs: [songMeta(song)] } })
                  .then(function (r) {
                    toast(r.added ? 'Added ♡ ' + song.title : 'Already in the playlist');
                    loadSharedMeta(true);
                  }).catch(function (e) { showError(e); });
              } });
              results.appendChild(row);
            });
          }).catch(function (e) { results.innerHTML = ''; showError(e); });
        }, 300);
      });
    });
}

function renderSettings(app) {
  var th = PlayerThemes.themeById[settings.theme];
  var qualityLabel = { auto: 'Auto · lossless on Wi-Fi, MP3 256k on data',
    mp3_192: 'Compressed · MP3 192k', mp3_256: 'Compressed · MP3 256k',
    mp3_320: 'Compressed · MP3 320k', original: 'Original quality' }[settings.quality];
  app.innerHTML = '<h1>Settings</h1>' +
    '<h2>Look</h2><div class="card">' +
    '<button class="set-row" id="setTheme"><span class="meta"><span class="t">Theme</span><br>' +
    '<span class="s">' + esc(th ? PlayerThemes.themeDisplayName(th[0]) : settings.theme) + ' · 40 animated themes</span></span><span>›</span></button>' +
    '<button class="set-row" id="setStyle"><span class="meta"><span class="t">Player style</span><br>' +
    '<span class="s">' + esc(PlayerThemes.styleDisplayName(settings.style)) + '</span></span><span>›</span></button>' +
    '</div>' +
    '<h2>Playback</h2><div class="card">' +
    '<button class="set-row" id="setQuality"><span class="meta"><span class="t">Streaming quality</span><br>' +
    '<span class="s">' + esc(qualityLabel) + ' — compressed is best on iPhone</span></span><span>›</span></button>' +
    '<div class="set-row"><span class="meta"><span class="t">Scrobble plays</span><br>' +
    '<span class="s">Report listens to the server after half the song</span></span>' +
    '<button class="switch' + (settings.scrobble ? ' on' : '') + '" id="setScrobble" aria-label="Scrobble"></button></div>' +
    '<button class="set-row" id="setSleep"><span class="meta"><span class="t">🌙 Sleep timer</span><br>' +
    '<span class="s" id="sleepSettingSub">' + (sleepActive()
      ? esc(sleepStatusText()) + ' — tap to change or cancel'
      : 'Fade out and pause after a while') + '</span></span><span>›</span></button>' +
    '</div>' +
    '<h2>Together</h2><div class="card">' +
    '<button class="set-row" id="setDuet"><span class="meta"><span class="t">♡ Duet Stats</span><br>' +
    '<span class="s">Together time, top tracks, who queues &amp; skips — counting can be turned off</span></span><span>›</span></button>' +
    '</div>' +
    '<h2>Server</h2><div class="card">' +
    '<button class="set-row" id="setServer"><span class="meta"><span class="t">' + esc(serverHost()) + '</span><br>' +
    '<span class="s">Logged in as ' + esc(session.username) + '</span></span><span>›</span></button>' +
    '<button class="set-row" id="setDiag"><span class="meta"><span class="t">Diagnostics</span><br>' +
    '<span class="s">' + diagnostics.length + ' recorded ' +
    (diagnostics.length === 1 ? 'error' : 'errors') + ' with codes</span></span><span>›</span></button>' +
    '</div>' +
    '<h2>About</h2><div class="card"><div class="set-row"><span class="meta">' +
    '<span class="t">Navidrome Player · Web v13</span><br><span class="s">40 animated themes, shared playlists, Free Radio, Moods, ' +
    'sleep timer, Duet Stats, karaoke lyrics, Smart Radio, ' +
    'Surprise me. Add to Home Screen for the full-screen app. Offline downloads and CarPlay ' +
    'are Android-only — the browser can’t do them.</span></span></div>' +
    '<button class="set-row" id="checkUpdate"><span class="meta"><span class="t">Check for updates</span><br>' +
    '<span class="s">New versions also appear on their own — tap the banner to refresh</span></span>' +
    '<span>›</span></button></div>';
  $('#setTheme', app).onclick = function () { pushView({ kind: 'themes' }); };
  $('#setStyle', app).onclick = function () { pushView({ kind: 'styles' }); };
  $('#setServer', app).onclick = function () { pushView({ kind: 'server' }); };
  $('#setDiag', app).onclick = function () { pushView({ kind: 'diagnostics' }); };
  $('#checkUpdate', app).onclick = checkForWebUpdate;
  $('#setSleep', app).onclick = openSleepSheet;
  $('#setDuet', app).onclick = function () { pushView({ kind: 'duet' }); };
  $('#setScrobble', app).onclick = function () {
    settings.scrobble = !settings.scrobble; saveSettings(); render();
  };
  $('#setQuality', app).onclick = function () {
    var opts = [['auto','Auto','Lossless on Wi-Fi, MP3 256k on mobile data'],
      ['mp3_192','Compressed · MP3 192k','Lightest on data'],
      ['mp3_256','Compressed · MP3 256k','Recommended for iPhone'],
      ['mp3_320','Compressed · MP3 320k','Best compressed quality'],
      ['original','Original quality','Raw files — FLAC may not play in Safari']];
    openSheet('<h3>Streaming quality</h3>' + opts.map(function (o) {
      return '<button class="menu-item" data-q="' + o[0] + '"><span class="ic">' +
        (settings.quality === o[0] ? '●' : '○') + '</span><span>' + o[1] +
        '<br><span class="sub">' + o[2] + '</span></span></button>';
    }).join(''), function (panel) {
      panel.querySelectorAll('[data-q]').forEach(function (b) {
        b.onclick = function () {
          settings.quality = b.dataset.q; saveSettings(); closeSheet(); render();
          toast('Quality applies to the next song');
        };
      });
    });
  };
}
function renderThemes(app) {
  app.innerHTML = backBtn() + '<h1>Themes</h1><p class="sub">Animated is good. All 40 — including the Chiikawa pals and ten Ghibli-inspired scenes ♡</p>' +
    '<div class="theme-grid">' + PlayerThemes.THEMES.map(function (t) {
      return '<button class="theme-card' + (settings.theme === t[0] ? ' on' : '') + '" data-theme="' + t[0] + '">' +
        '<canvas width="300" height="172" data-preview="' + t[0] + '"></canvas>' +
        '<div class="cap"><div class="t">' + esc(PlayerThemes.themeDisplayName(t[0])) + '</div><div class="s">' + esc(t[2]) + '</div></div></button>';
    }).join('') + '</div>';
  bindBack(app);
  /* frozen preview frames */
  app.querySelectorAll('[data-preview]').forEach(function (cv) {
    var painter = PlayerThemes.BACKDROPS[cv.dataset.preview];
    if (painter) painter(cv.getContext('2d'), cv.width, cv.height, 4.2, true);
  });
  app.querySelectorAll('[data-theme]').forEach(function (b) {
    b.onclick = function () {
      settings.theme = b.dataset.theme;
      settings.style = PlayerThemes.themeById[settings.theme][4];
      saveSettings(); applyTheme(); render();
      toast(PlayerThemes.themeDisplayName(settings.theme) + ' theme');
    };
  });
}
function renderStyles(app) {
  app.innerHTML = backBtn() + '<h1>Player style</h1>' +
    '<p class="sub">Each theme pairs with its own style — mix and match if you like.</p>' +
    '<div class="card">' + PlayerThemes.STYLES.map(function (s) {
      return '<button class="set-row" data-style="' + s[0] + '"><span class="meta"><span class="t">' +
        esc(PlayerThemes.styleDisplayName(s[0])) + '</span></span>' + (settings.style === s[0] ? '<span style="color:var(--accent)">●</span>' : '') +
        '</button>';
    }).join('') + '</div>';
  bindBack(app);
  app.querySelectorAll('[data-style]').forEach(function (b) {
    b.onclick = function () {
      settings.style = b.dataset.style; saveSettings(); applyTheme(); render();
      toast(PlayerThemes.styleDisplayName(settings.style) + ' player');
    };
  });
}
function renderDiagnostics(app) {
  app.innerHTML = backBtn() + '<h1>Diagnostics</h1>' +
    '<p class="sub">Recent errors with codes — copy one and send it to Muse.</p>' +
    (diagnostics.length
      ? '<div class="card">' + diagnostics.map(function (d, i) {
          return '<div class="diag-item"><span class="code">' + esc(d.code) + '</span> · ' +
            esc(d.message) + '<br><span class="when">' +
            esc(new Date(d.time).toLocaleString()) + ' · ' + esc(d.host) +
            (d.detail ? ' · ' + esc(d.detail) : '') + '</span><br>' +
            '<button class="chip" data-copy="' + i + '" style="margin-top:8px">Copy details</button></div>';
        }).join('') + '</div>' +
        '<div class="detail-actions"><button class="btn ghost" id="clearDiag">Clear diagnostics</button></div>'
      : '<div class="empty">No errors recorded. Nice.</div>');
  bindBack(app);
  app.querySelectorAll('[data-copy]').forEach(function (b) {
    b.onclick = function () {
      var d = diagnostics[+b.dataset.copy];
      copyText('Code: ' + d.code + '\nMessage: ' + d.message + '\nTime: ' +
        new Date(d.time).toLocaleString() + '\nServer: ' + d.host +
        (d.detail ? '\nDetail: ' + d.detail : ''));
      toast('Details copied');
    };
  });
  var clear = $('#clearDiag', app);
  if (clear) clear.onclick = function () {
    diagnostics = []; store.set('diagnostics', diagnostics); render();
  };
}
function renderServerSettings(app) {
  app.innerHTML = backBtn() + '<h1>Server</h1><div class="card">' +
    '<div class="set-row"><span class="meta"><span class="t">' + esc(session.server) + '</span><br>' +
    '<span class="s">Logged in as ' + esc(session.username) + '</span></span></div>' +
    '<button class="set-row" id="testConn"><span class="meta"><span class="t">Test connection</span></span></button>' +
    '<button class="set-row" id="logout"><span class="meta"><span class="t" style="color:#ff6a5a">Log out</span></span></button>' +
    '</div>';
  bindBack(app);
  $('#testConn', app).onclick = function () {
    toast('Pinging server…');
    api('ping', null, { noRetry: true })
      .then(function () { toast('Server is up ✓'); })
      .catch(function (e) { showError(e); });
  };
  $('#logout', app).onclick = function () {
    confirmSheet('Log out?', 'You’ll need your password to log back in.', 'Log out', function () {
      ltLeave(true);
      cancelSleepTimer(true);
      deactivateSmartRadio();
      closeLyrics();
      audio.pause(); audio.removeAttribute('src');
      player.queue = []; player.index = -1;
      session = null; store.del('session');
      cache = { songs: null, songsAt: 0, playlists: null, starred: null };
      sharedState = { playlists: null, covers: {}, order: [], favorites: [],
        radio: sharedState.radio, loaded: false, available: true };
      closePlayer(); renderMini(); goTab('home');
    });
  };
}

/* ---------------- mini player + player overlay ---------------- */
function renderMini() {
  var mini = $('#miniplayer'), song = currentSong();
  document.body.classList.toggle('no-mini', !song);
  if (!song) { mini.hidden = true; mini.innerHTML = ''; return; }
  var th = PlayerThemes.themeById[settings.theme];
  mini.hidden = false;
  mini.innerHTML = '<div class="inner">' +
    (isRadioSong(song) ? stationArtImg(song.radio)
      : artImg(song.coverArt, 120, '', song.album || song.title)) +
    '<div class="meta"><div class="t">' + esc(song.title) + '</div>' +
    '<div class="s">' + esc(song.artist) +
    (sleepActive() ? ' · <span data-sleep-status>🌙 ' + esc(sleepStatusText()) + '</span>' : '') +
    (smartRadio.active ? ' · ✦ Smart Radio' : '') + '</div></div>' +
    '<span class="thumb-glyph">' + (th ? th[5] : '●') + '</span>' +
    (isGuest() ? '<span class="thumb-glyph" aria-label="Listening together">♡</span>' : '') +
    '<button class="play-fab" id="miniPlay" aria-label="Play or pause">' +
    (isPlaying() ? '❚❚' : '▶') + '</button>' +
    '<button class="icon-btn" id="miniNext" aria-label="Next">⏭</button></div>' +
    volumeRowHtml('mini-vol') +
    '<div class="prog"><i id="miniProg"></i></div>';
  mini.onclick = function (e) {
    if (e.target.closest('#miniPlay')) { e.stopPropagation(); togglePlay(); return; }
    if (e.target.closest('#miniNext')) { e.stopPropagation(); playNext(false); return; }
    if (e.target.closest('.vol-wrap')) { e.stopPropagation(); return; }
    openPlayer();
  };
  bindVolume(mini);
  updateProgressUI();
}
var playerOpen = false;
function openPlayer() {
  if (!currentSong()) return;
  playerOpen = true;
  var ov = $('#playerOverlay');
  ov.hidden = false;
  ov.scrollTop = 0;
  ov.onscroll = function () { positionSceneArt(); };
  renderPlayerFull();
  if (backdropAnim) backdropAnim.setActive(false); // hidden under overlay: don't paint it
  if (sceneAnim) { sceneAnim.setActive(true); sceneAnim.resize(); positionSceneArt(); }
}
function closePlayer() {
  playerOpen = false;
  $('#playerOverlay').hidden = true;
  if (sceneAnim) sceneAnim.setActive(false);
  if (backdropAnim && !document.hidden) backdropAnim.setActive(true);
}
function artShapeClass() {
  var shape = '';
  if (settings.style === 'vinyl') shape = 'circle ';
  if (settings.style === 'aqua_gel') shape = 'gel ';
  if (settings.style === 'pixel_frame') shape = 'pixel ';
  return shape + 'stage-' + settings.style;
}
function renderPlayerFull() {
  var song = currentSong();
  if (!song) return;
  var ov = $('#playerOverlay');
  ov.innerHTML = '<canvas id="playerScene"></canvas><div class="player-inner">' +
    '<div class="player-top"><button class="icon-btn" id="playerClose" aria-label="Close player">⌄</button>' +
    '<div class="from">' + esc(player.source || 'Now playing') + '</div>' +
    '<button class="icon-btn" id="playerMenu" aria-label="Song options">⋯</button></div>' +
    '<div class="art-stage ' + artShapeClass() + (isPlaying() ? ' playing' : '') + '" id="artStage">' +
    '<img class="main-art" id="playerArt" alt="" data-label="' + esc(song.album || song.title) +
    '" src="' + esc((isRadioSong(song) && song.radio.artUrl) ||
      coverUrl(song.coverArt, 600) || placeholderArt(song.album || song.title)) + '">' +
    '</div>' +
    '<div class="player-title"><div class="t">' + esc(song.title) + '</div>' +
    '<div class="s">' + esc(song.artist) + (song.album ? ' · ' + esc(song.album) : '') + '</div></div>' +
    '<div class="seek-wrap"><div class="seek' +
    '" id="seekBar"><div class="track">' +
    '<div class="fill" id="seekFill"></div><div class="thumb" id="seekThumb"></div></div></div>' +
    '<div class="seek-times"><span id="timePos">' +
    (isRadioSong(song) ? '● LIVE' : '0:00') + '</span><span id="timeDur">' +
    (isRadioSong(song) ? 'radio' : fmtTime(song.duration)) + '</span></div></div>' +
    '<div class="transport">' +
    '<button class="icon-btn' + (player.shuffle ? ' on' : '') + '" id="btnShuffle" aria-label="Shuffle">⇄</button>' +
    '<button class="icon-btn" id="btnPrev" aria-label="Previous">⏮</button>' +
    '<button class="play-fab" id="btnPlay" aria-label="Play or pause">' + (isPlaying() ? '❚❚' : '▶') + '</button>' +
    '<button class="icon-btn" id="btnNext" aria-label="Next">⏭</button>' +
    '<button class="icon-btn' + (player.repeat !== 'off' ? ' on' : '') + '" id="btnRepeat" aria-label="Repeat">' +
    (player.repeat === 'one' ? '↻¹' : '↻') + '</button></div>' +
    volumeRowHtml('player-vol') +
    smartBarHtml() +
    (ltInSession() ? '<div class="lt-host-note"><span class="heart">♡</span> ' +
      (LT.sleepPaused
        ? '🌙 Sleep timer paused this device — press play to resync ♡'
        : 'Listening together — you both control playback') + '</div>' : '') +
    '<div class="player-actions">' +
    (isRadioSong(song)
      ? '<button class="chip" id="btnStations">📻 All stations</button>'
      : '<button class="chip" id="btnLike">' + (song.starred ? '♥ Liked' : '♡ Like') + '</button>' +
        '<button class="chip" id="btnMore">✦ More like this</button>' +
        '<button class="chip" id="btnAddPl">＋ Playlist</button>') +
    '<button class="chip" id="btnQueue">☰ Queue</button>' +
    '<button class="chip' + (sleepActive() ? ' on' : '') + '" id="btnSleep" aria-pressed="' +
    sleepActive() + '">' + (sleepActive() ? '🌙 ' + esc(sleepStatusText()) : '🌙 Sleep') + '</button>' +
    (isRadioSong(song) ? '' : '<button class="chip" id="btnLyrics">' +
      (lyricsState.open && lyricsState.songId === song.id ? '♪ Hide lyrics' : '♪ Lyrics') +
      '</button>') +
    '</div>' +
    '<div id="lyricsBox"></div></div>';
  var canvas = $('#playerScene', ov);
  if (sceneAnim) { sceneAnim.canvas = canvas; sceneAnim.ctx = canvas.getContext('2d'); }
  else sceneAnim = new PlayerThemes.Animator(canvas, PlayerThemes.SCENES[settings.style]);
  window.__animators = [backdropAnim, sceneAnim].filter(Boolean);
  /* position before setPainter: under prefers-reduced-motion the
     Animator paints synchronously inside setPainter, and the scene
     must already know where the artwork square is */
  positionSceneArt();
  sceneAnim.setPainter(PlayerThemes.SCENES[settings.style]);
  positionSceneArt();
  $('#playerClose', ov).onclick = closePlayer;
  $('#playerMenu', ov).onclick = function () { songMenu(song); };
  $('#btnPlay', ov).onclick = togglePlay;
  $('#btnNext', ov).onclick = function () { playNext(false); };
  $('#btnPrev', ov).onclick = playPrev;
  $('#btnShuffle', ov).onclick = function () { setShuffle(!player.shuffle); };
  $('#btnRepeat', ov).onclick = function () {
    player.repeat = player.repeat === 'off' ? 'all' : player.repeat === 'all' ? 'one' : 'off';
    renderPlayerDynamic();
    toast('Repeat ' + player.repeat);
    if (ltInSession()) ltBroadcast('set repeat to ' + player.repeat);
  };
  var btnLike = $('#btnLike', ov);
  if (btnLike) btnLike.onclick = function () {
    setStarred(song, !song.starred).then(renderPlayerDynamic)
      .catch(function (e) { showError(e); });
  };
  var btnMore = $('#btnMore', ov);
  if (btnMore) btnMore.onclick = function () { moreLikeThis(song); };
  var btnAddPl = $('#btnAddPl', ov);
  if (btnAddPl) btnAddPl.onclick = function () { addToPlaylistSheet([song]); };
  var btnStations = $('#btnStations', ov);
  if (btnStations) btnStations.onclick = function () {
    closePlayer(); libraryTab = 'radio'; goTab('library');
  };
  $('#btnQueue', ov).onclick = openQueueSheet;
  var btnSleep = $('#btnSleep', ov);
  if (btnSleep) btnSleep.onclick = openSleepSheet;
  ov.querySelectorAll('[data-smart-thumb]').forEach(function (b) {
    b.onclick = function () { smartThumb(Number(b.dataset.smartThumb)); };
  });
  var smartExit = $('#smartExit', ov);
  if (smartExit) smartExit.onclick = function () {
    deactivateSmartRadio();
    toast('Smart Radio off — queue kept');
    renderPlayerFull();
    renderMini();
  };
  var btnLyrics = $('#btnLyrics', ov);
  if (btnLyrics) btnLyrics.onclick = function () { toggleLyrics(song); };
  if (lyricsState.open && !isRadioSong(song)) {
    if (lyricsState.songId !== song.id) fetchLyrics(song);
    else renderLyricsBox();
  }
  var art = $('#playerArt', ov);
  art.onclick = function () {
    if (settings.style === 'aqua_gel') rippleArt(art);
  };
  bindSeek($('#seekBar', ov));
  bindVolume(ov);
  updateProgressUI();
}
function rippleArt(img) {
  img.animate([
    { transform: 'scale(1)', filter: 'brightness(1)' },
    { transform: 'scale(1.035)', filter: 'brightness(1.18)' },
    { transform: 'scale(1)', filter: 'brightness(1)' }
  ], { duration: 620, easing: 'ease-out' });
}
function positionSceneArt() {
  if (!sceneAnim) return;
  var stage = $('#artStage');
  if (!stage) return;
  var r = stage.getBoundingClientRect();
  sceneAnim.art = { x: r.left, y: r.top, s: r.width };
  sceneAnim.playing = isPlaying();
}
function renderPlayerDynamic() {
  if (sceneAnim) sceneAnim.playing = isPlaying();
  if (backdropAnim) backdropAnim.playing = isPlaying();
  if (!playerOpen) return;
  var song = currentSong();
  if (!song) { closePlayer(); return; }
  var art = $('#playerArt');
  var playBtn = $('#btnPlay');
  if (!art || art.dataset.songId !== song.id) {
    renderPlayerFull();
    var a = $('#playerArt');
    if (a) a.dataset.songId = song.id;
    return;
  }
  var play = $('#btnPlay'); if (play) play.textContent = isPlaying() ? '❚❚' : '▶';
  var sh = $('#btnShuffle'); if (sh) sh.classList.toggle('on', player.shuffle);
  var rp = $('#btnRepeat');
  if (rp) { rp.classList.toggle('on', player.repeat !== 'off');
    rp.textContent = player.repeat === 'one' ? '↻¹' : '↻'; }
  var like = $('#btnLike');
  if (like) like.textContent = song.starred ? '♥ Liked' : '♡ Like';
  var stage = $('#artStage');
  if (stage) stage.classList.toggle('playing', isPlaying());
  positionSceneArt();
}
function updateProgressUI() {
  sleepCheck(); /* deadline-based; also runs on timeupdate in background */
  updateKaraoke(false);
  var dur = trackDuration();
  var pos = positionSec();
  var radio = isRadioSong(currentSong());
  var f = radio ? 1 : (dur > 0 ? Math.min(1, pos / dur) : 0);
  var mini = $('#miniProg');
  if (mini) mini.style.width = (f * 100) + '%';
  if (!playerOpen) return;
  var fill = $('#seekFill'), thumb = $('#seekThumb');
  var th = PlayerThemes.themeById[settings.theme];
  if (fill) fill.style.width = (f * 100) + '%';
  if (thumb) { thumb.style.left = (f * 100) + '%'; thumb.textContent = th ? th[5] : '●'; }
  var tp = $('#timePos'), td = $('#timeDur');
  if (tp) tp.textContent = radio ? '● LIVE' : fmtTime(pos);
  if (td) td.textContent = radio ? 'radio' : (dur ? fmtTime(dur) : td.textContent);
  if (sceneAnim) sceneAnim.progress = f;
}
function bindSeek(bar) {
  if (!bar || isRadioSong(currentSong())) return; /* live radio: no seek */
  var scrubbing = false, scrubFrac = null;
  var fracOf = function (e) {
    var r = bar.getBoundingClientRect();
    return Math.min(1, Math.max(0, (e.clientX - r.left) / r.width));
  };
  var preview = function (f) {
    var fill = $('#seekFill'), thumb = $('#seekThumb'), tp = $('#timePos');
    if (fill) fill.style.width = (f * 100) + '%';
    if (thumb) thumb.style.left = (f * 100) + '%';
    if (tp) tp.textContent = fmtTime(f * trackDuration());
    if (sceneAnim) sceneAnim.progress = f;
  };
  bar.addEventListener('pointerdown', function (e) {
    scrubbing = true; bar.setPointerCapture(e.pointerId);
    scrubFrac = fracOf(e); preview(scrubFrac);
  });
  bar.addEventListener('pointermove', function (e) {
    if (scrubbing) { scrubFrac = fracOf(e); preview(scrubFrac); }
  });
  ['pointerup', 'pointercancel'].forEach(function (ev) {
    bar.addEventListener(ev, function () {
      if (!scrubbing) return;
      scrubbing = false;
      var dur = trackDuration();
      if (dur > 0 && scrubFrac != null) seekToPosition(scrubFrac * dur);
      scrubFrac = null;
    });
  });
}
function loadLyrics(song) { toggleLyrics(song); } /* v11 karaoke */
function openQueueSheet() {
  openSheet('<h3>Queue</h3>' +
    (ltInSession() ? '<p class="sub">♡ Listening together — you both control playback</p>' : '') +
    '<div class="queue-list" id="queueList"></div>');
  renderQueueSheet();
}
function renderQueueSheet() {
  var host = $('#queueList');
  if (!host) return;
  if (!player.queue.length) { host.innerHTML = '<div class="empty">Queue is empty.</div>'; return; }
  host.innerHTML = '';
  player.queue.forEach(function (song, i) {
    var row = songRow(song, { onTap: function () {
      if (LT.sleepPaused) LT.sleepPaused = false;
      duetAction('pick', song);
      startTrack(i, true, 0, { action: 'picked “' + song.title + '”' }); } });
    if (i === player.index) row.classList.add('playing');
    host.appendChild(row);
  });
}

/* ---------------- web updates (service worker) ----------------
   The web equivalent of Android's in-app updater: a new deploy's
   service worker installs in the background, then a banner offers a
   one-tap refresh. Checks run on launch, when the app returns to the
   foreground, hourly, and from Settings. */
var swReg = null, swRefreshing = false;
function showUpdateBanner() {
  if ($('#updateBanner')) return;
  var b = el('<div id="updateBanner"><span class="txt">✦ Update available</span>' +
    '<button class="leave" id="updateRefresh">Refresh</button>' +
    '<button class="leave" id="updateLater">Later</button></div>');
  document.body.appendChild(b);
  $('#updateRefresh', b).onclick = function () {
    swRefreshing = true;
    location.reload();
  };
  $('#updateLater', b).onclick = function () { b.remove(); };
}
function checkForWebUpdate() {
  if (!swReg) { toast('Updates check themselves — reopen the app'); return; }
  toast('Checking for updates…');
  var had = !!$('#updateBanner');
  swReg.update().then(function () {
    setTimeout(function () {
      if (!had && !$('#updateBanner')) toast('You’re up to date (Web v13)');
    }, 1600);
  }).catch(function () { toast('Couldn’t check — are you online?'); });
}
function initServiceWorker() {
  if (!('serviceWorker' in navigator)) return;
  navigator.serviceWorker.register('sw.js').then(function (reg) {
    swReg = reg;
    reg.addEventListener('updatefound', function () {
      var nw = reg.installing;
      if (!nw) return;
      nw.addEventListener('statechange', function () {
        if (nw.state === 'installed' && navigator.serviceWorker.controller)
          showUpdateBanner();
      });
    });
    setInterval(function () { reg.update().catch(function () {}); }, 3600000);
    document.addEventListener('visibilitychange', function () {
      if (!document.hidden) reg.update().catch(function () {});
    });
  }).catch(function () {});
}

/* ---------------- init ---------------- */
function init() {
  applyVolume(); /* persisted volume/mute, before anything plays */
  backdropAnim = new PlayerThemes.Animator($('#backdrop'),
    PlayerThemes.BACKDROPS[settings.theme]);
  window.__animators = [backdropAnim];
  applyTheme();
  backdropAnim.start();
  render();
  renderMini();
  ltInit();
  initServiceWorker();
  /* Duet heartbeat every 30s while in a session (join/track-change
     heartbeats fire from ltHandle/startTrack). */
  setInterval(function () { duetHeartbeat(false); }, 30000);
  document.addEventListener('visibilitychange', function () {
    if (!document.hidden) { sleepCheck(); duetHeartbeat(false); }
  });
  window.addEventListener('resize', function () { positionSceneArt(); });
  /* Desktop keyboard shortcuts: space/K play-pause, arrows seek,
     shift+arrows skip, up/down volume, M mute. Shared control applies. */
  document.addEventListener('keydown', function (e) {
    if (e.metaKey || e.ctrlKey || e.altKey) return;
    var t = e.target;
    if (t && (t.tagName === 'INPUT' || t.tagName === 'TEXTAREA' ||
        t.tagName === 'SELECT' || t.isContentEditable)) return;
    if (!$('#sheet').hidden) return;
    var k = e.key;
    if (k === ' ' || k === 'k' || k === 'K') {
      if (!currentSong()) return;
      e.preventDefault(); togglePlay();
    } else if (k === 'ArrowRight' && currentSong()) {
      e.preventDefault();
      if (e.shiftKey) playNext(false); else seekToPosition(positionSec() + 10);
    } else if (k === 'ArrowLeft' && currentSong()) {
      e.preventDefault();
      if (e.shiftKey) playPrev(); else seekToPosition(positionSec() - 10);
    } else if (k === 'ArrowUp') {
      e.preventDefault(); adjustVolume(0.1);
    } else if (k === 'ArrowDown') {
      e.preventDefault(); adjustVolume(-0.1);
    } else if (k === 'm' || k === 'M') {
      e.preventDefault(); toggleMute();
      toast(settings.muted ? 'Muted' : 'Volume ' + volumePct() + '%');
    }
  });
  document.addEventListener('visibilitychange', function () {
    if (!document.hidden) { backdropAnim.start(); if (playerOpen && sceneAnim) sceneAnim.start(); }
  });
  if (session) loadSharedMeta().then(function () { render(); });
  /* verify stored session quietly */
  if (session) {
    api('ping', null, { noRetry: true }).catch(function (err) {
      if (err.code === 'AUTH-002') {
        session = null; store.del('session'); render();
        toast('Session expired — log in again');
      }
    });
  }
}
init();
})();
