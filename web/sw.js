/* App-shell cache only — no audio/API caching promises.
   Bump CACHE + the ?v= asset strings in index.html on every deploy;
   the page shows an "Update available — Refresh" banner when a new
   worker installs (web equivalent of Android's in-app updater). */
var CACHE = 'navidrome-web-v13';
var SHELL = ['./', 'index.html', 'css/app.css?v=13', 'css/listen.css?v=13', 'js/config.js?v=13', 'js/md5.js?v=13',
  'js/themes.js?v=13', 'js/listen-sync.js?v=13', 'js/app.js?v=13',
  'manifest.webmanifest', 'icons/icon-192.png', 'icons/icon-512.png'];
self.addEventListener('install', function (e) {
  e.waitUntil(caches.open(CACHE).then(function (c) { return c.addAll(SHELL); })
    .then(function () { return self.skipWaiting(); }));
});
self.addEventListener('activate', function (e) {
  e.waitUntil(caches.keys().then(function (keys) {
    return Promise.all(keys.filter(function (k) { return k !== CACHE; })
      .map(function (k) { return caches.delete(k); }));
  }).then(function () { return self.clients.claim(); }));
});
self.addEventListener('fetch', function (e) {
  var url = new URL(e.request.url);
  /* Never intercept/cache API, streams, the sync relay, the shared
     playlist API, or Android update APKs (a 23MB APK in the shell
     cache helps no one). */
  if (e.request.method !== 'GET' ||
      url.origin !== self.location.origin ||
      url.pathname.indexOf('/rest/') >= 0 ||
      url.pathname.indexOf('/shared/') >= 0 ||
      url.pathname.indexOf('/updates/') >= 0 ||
      url.pathname.indexOf('/sync') >= 0 ||
      !/(?:\/|\.html|\.js|\.css|\.png|\.webmanifest)$/.test(url.pathname)) return;
  e.respondWith(
    fetch(e.request).then(function (resp) {
      if (resp.ok) {
        var copy = resp.clone();
        caches.open(CACHE).then(function (c) { c.put(e.request, copy); });
      }
      return resp;
    }).catch(function () {
      return caches.match(e.request).then(function (hit) {
        return hit || caches.match('index.html');
      });
    })
  );
});
