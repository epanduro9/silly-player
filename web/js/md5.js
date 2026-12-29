/* MD5 (RFC 1321) — needed for Subsonic token auth: t = md5(password + salt).
   crypto.subtle has no MD5, so this is a compact self-contained version.
   Verified against RFC test vectors in tests (see README). */
(function (global) {
  'use strict';
  var S = [7,12,17,22,7,12,17,22,7,12,17,22,7,12,17,22,
           5,9,14,20,5,9,14,20,5,9,14,20,5,9,14,20,
           4,11,16,23,4,11,16,23,4,11,16,23,4,11,16,23,
           6,10,15,21,6,10,15,21,6,10,15,21,6,10,15,21];
  var K = [];
  for (var i = 0; i < 64; i++) K[i] = Math.floor(Math.abs(Math.sin(i + 1)) * 4294967296);
  function rotl(x, c) { return (x << c) | (x >>> (32 - c)); }
  function md5(input) {
    // UTF-8 encode
    var str = unescape(encodeURIComponent(input));
    var bytes = [];
    for (var i = 0; i < str.length; i++) bytes.push(str.charCodeAt(i) & 0xff);
    var bitLen = bytes.length * 8;
    bytes.push(0x80);
    while (bytes.length % 64 !== 56) bytes.push(0);
    // 64-bit little-endian bit length (inputs here are tiny; high word 0)
    for (var j = 0; j < 8; j++) bytes.push(j < 4 ? (bitLen >>> (8 * j)) & 0xff : 0);
    var a0 = 0x67452301, b0 = 0xefcdab89, c0 = 0x98badcfe, d0 = 0x10325476;
    for (var chunk = 0; chunk < bytes.length; chunk += 64) {
      var M = [];
      for (var w = 0; w < 16; w++) {
        var o = chunk + w * 4;
        M[w] = bytes[o] | (bytes[o + 1] << 8) | (bytes[o + 2] << 16) | (bytes[o + 3] << 24);
      }
      var A = a0, B = b0, C = c0, D = d0;
      for (var t = 0; t < 64; t++) {
        var F, g;
        if (t < 16)      { F = (B & C) | (~B & D);          g = t; }
        else if (t < 32) { F = (D & B) | (~D & C);          g = (5 * t + 1) % 16; }
        else if (t < 48) { F = B ^ C ^ D;                   g = (3 * t + 5) % 16; }
        else             { F = C ^ (B | ~D);                g = (7 * t) % 16; }
        F = (F + A + K[t] + M[g]) | 0;
        A = D; D = C; C = B;
        B = (B + rotl(F, S[t])) | 0;
      }
      a0 = (a0 + A) | 0; b0 = (b0 + B) | 0; c0 = (c0 + C) | 0; d0 = (d0 + D) | 0;
    }
    function hex(n) {
      var out = '';
      for (var j = 0; j < 4; j++) {
        var b = (n >>> (8 * j)) & 0xff;
        out += (b < 16 ? '0' : '') + b.toString(16);
      }
      return out;
    }
    return hex(a0) + hex(b0) + hex(c0) + hex(d0);
  }
  global.md5hex = md5;
  if (typeof module !== 'undefined' && module.exports) module.exports = md5;
})(typeof window !== 'undefined' ? window : globalThis);
