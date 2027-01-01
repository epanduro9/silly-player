/* 40 animated themes: 25 ported from the Android app (ui/Theme.kt palettes,
   ui/ThemeDecor.kt backdrops, ui/PlayerStyles.kt player scenes) plus
   5 character-inspired themes (Dec 24, 2026): Chiikawa, Hachiware,
   Usagi, Momonga, Cinnamoroll, and 10 Ghibli-inspired themes
   (Dec 29, 2026) from the owner's approved mockups — original
   colors/motifs/scenes drawn in code, no copied artwork or logos.
   the owner's rule: "animated is good" — every theme moves.
   Painters draw on a full-screen canvas behind the UI (backdrop) and on
   the player-overlay canvas (scene). ~30fps cap, paused when hidden,
   single static frame under prefers-reduced-motion. */
(function (global) {
'use strict';

/* id, name, desc, palette [bg,surface,card,accent,accent2,onAccent,text,muted,light],
   matching player style, seek-thumb glyph */
var THEMES = [
 ['pastel_dream','Pastel Dream','Dark charcoal with pink & lavender',['#1e1b26','#2a2636','#322d42','#f5a8c4','#c3b2f5','#2a1a22','#f2edf7','#a89fb8',0],'vinyl','✦'],
 ['cotton_candy','Cotton Candy','Light with soft pink & baby blue',['#fff8fa','#ffffff','#fdeef3','#e5568c','#8fb8f5','#ffffff','#3a2e35','#75636d',1],'vinyl','♥'],
 ['midnight','Midnight','Deep navy with electric blue accents',['#0b1226','#131c38','#1a2547','#4d8dff','#7dd3fc','#06101f','#e8eefb','#8b98b8',0],'vinyl','☾'],
 ['matcha','Matcha','Soft cream with sage green accents',['#f7f5ea','#ffffff','#edf2e2','#4f7d3a','#a8c686','#ffffff','#2f3327','#646b5c',1],'vinyl','❧'],
 ['sunset','Sunset','Warm brown with orange & coral accents',['#2b1a12','#3a241a','#4a2e20','#ff8a4c','#ffb37a','#2b150c','#fdf0e4','#c09a80',0],'vinyl','☀'],
 ['tva','TVA','Warm brown, burnt orange & cream',['#3b2314','#4a2e1b','#5a3a22','#e8712a','#f5e6c8','#2b1808','#f5e6c8','#c8a882',0],'tva_monitor','●'],
 ['ocean','Ocean','Deep teal waves, bubbles & aqua glow',['#07304a','#0a3d59','#0e4e6b','#5eead4','#38bdf8','#04303a','#f2fbff','#a8d8e8',0],'ocean_bubble','○'],
 ['snow','Snow','Icy blue-white, frosted glass & snowflakes',['#e3f0fb','#ffffff','#cfe4f6','#2563c4','#7fb2e5','#ffffff','#16324f','#3f5f84',1],'snow_globe','●'],
 ['nature','Nature','Forest green & cream with leaf motifs',['#1e4d2e','#265c38','#2f6b3e','#8bd17c','#f3e9cf','#14301d','#f7f0dc','#cfe3bc',0],'nature_wreath','❧'],
 ['cloud','Cloud','Pastel sky, fluffy clouds & a little rainbow',['#d9eefb','#ffffff','#ffffff','#4a86c8','#f7b8d0','#ffffff','#1b2a4a','#46607f',1],'cloud_rest','☁'],
 ['frutiger_aero','Frutiger Aero','Glossy aqua glass, droplets, fish & grass',['#cdeff7','#e8fbff','#bdebf5','#0a7fa8','#5fbf4d','#ffffff','#083b57','#3d6a82',1],'frutiger_aquarium','○'],
 ['galaxy','Galaxy','Indigo nebula, twinkling stars & gold',['#14102e','#1e1842','#2a2158','#f2c879','#b79ced','#2a1a08','#f4f0ff','#a79bc8',0],'galaxy_planet','★'],
 ['sakura','Sakura','Blush cream, blossom branches & falling petals',['#fdf3f0','#ffffff','#fbe9e4','#c44a68','#f4c6d4','#ffffff','#4a2e2a','#7f6259',1],'sakura_blossom','✿'],
 ['vaporwave','Vaporwave','Neon grid, striped sun & chrome palms',['#1b0533','#2a0a4a','#34125c','#ff2e9a','#00e5ff','#2a0a1e','#f5efff','#b79ce0',0],'vaporwave_ride','◆'],
 ['rainy_day','Rainy Day','Rain-streaked window, droplets & warm lamp glow',['#26313d','#313e4c','#3a4a5a','#f2b25c','#9fb6c9','#2a1a08','#f2f5f8','#a8b8c6',0],'rainy_glass','💧'],
 ['cozy_cafe','Cozy Café','Cream & caramel, string lights & steaming coffee',['#f7efe3','#fffaf2','#f3e4d0','#96602f','#d9a05b','#ffffff','#4a3220','#7d6249',1],'cafe_cup','●'],
 ['pixel_arcade','Pixel Arcade','8-bit navy, pixel stars, hearts & grass',['#0a0a2e','#14143c','#1b1b4a','#ff4fa3','#2ee6e6','#2a0a1e','#f5f5ff','#9aa3d9',0],'pixel_frame','■'],
 ['v8_engine','V8 Engine','Charcoal & chrome, tachometer & exhaust flames',['#17181c','#212228','#2a2c33','#e63b2e','#f2a93b','#ffffff','#f2f3f5','#9ba1ad',0],'v8_tach','▲'],
 ['command_center','Command Center','Mission-control HUD, radar & system monitors',['#0c1418','#122027','#182a33','#35d0f5','#3ddc84','#06222b','#e6f4f8','#84a3b0',0],'command_hud','◎'],
 ['aqua','Aqua','Glossy gel buttons, pinstripes & brushed metal',['#e8eef4','#f4f8fc','#dce9f5','#1777bd','#7ed3f7','#ffffff','#2b3440','#57687a',1],'aqua_gel','○'],
 ['metro','Metro','Flat bold tiles, huge type & live-tile flips',['#101014','#1a1a20','#22222b','#00a8e8','#e83e8c','#06121f','#ffffff','#9a9aa8',0],'metro_tiles','■'],
 ['aurora','Aurora','Flowing aurora ribbons & twinkling stars',['#0a1622','#10222f','#16303f','#3ddc9e','#9b6bff','#06231a','#eaf6f2','#8fb3ad',0],'aurora_orb','✦'],
 ['mountain_river','Mountain River','Snow-capped peaks, pine valley & turquoise river',['#dff2f7','#ffffff','#e4f3ec','#0a7d8c','#2e7d5b','#ffffff','#17352e','#4a6a60',1],'river_falls','💧'],
 ['on_the_moon','On the Moon','Black sky, lunar grey & Earth blue',['#0a0a0e','#16161d','#202028','#4fa8e8','#c9cdd6','#06121f','#f2f3f7','#9aa0ae',0],'earthrise','●'],
 ['moonlight','Moonlight','Indigo night, moon gold & lavender clouds',['#141733','#1d2147','#272c59','#f2d98c','#b7a8e8','#2a2008','#f5f2e8','#a8a4c8',0],'moon_phases','☾'],
 ['chiikawa','Chiikawa','Cream & blush pink, tiny ears & paw prints',['#fff6ee','#fffdf9','#ffe9ee','#d64a80','#8fd0c5','#ffffff','#4a3436','#6e4f56',1],'chiikawa_meadow','♥'],
 ['hachiware','Hachiware','White & sky blue, starry cat-ear calm',['#eef4fd','#ffffff','#dcebfb','#3a6cc2','#f2c879','#ffffff','#26324a','#4a6284',1],'hachiware_stars','★'],
 ['usagi','Usagi','Sunny cream & carrot orange, bouncy energy',['#fff8e6','#fffdf4','#ffefc4','#c47a08','#f28b5e','#ffffff','#4a3a1e','#6e5c34',1],'usagi_bounce','⚡'],
 ['momonga','Momonga','Lavender dusk, gliding squirrel & acorns',['#f3eefc','#fdfaff','#e6dcf7','#7556c4','#f2a8c4','#ffffff','#3a2e52','#5d4f88',1],'momonga_glide','✦'],
 ['cinnamoroll','Cinnamoroll','Sky blue & white, cinnamon swirls & clouds',['#e8f4fd','#ffffff','#d8ecfb','#2f7fc4','#f2c48d','#ffffff','#2e4256','#40637f',1],'cinnamoroll_cafe','☁'],
 ['totoro_forest','Totoro Forest','Camphor hollow, soot sprites & god rays',['#1d3a24','#274a2e','#2f5a38','#9ed67e','#e8c872','#14301d','#f2f7e8','#b9cfa8',0],'totoro_hollow','●'],
 ['spirited_bathhouse','Spirited Bathhouse','Lantern-lit bathhouse, steam & embers',['#431a12','#57241a','#6b2f1e','#f2a93b','#e4572e','#2b1508','#fff3e0','#e8bc96',0],'bathhouse_lanterns','◆'],
 ['howl_castle',"Howl's Moving Castle",'Walking castle over lavender hills',['#dfe4f7','#f4f2fb','#e6e0f5','#4a5cc0','#e88bb0','#ffffff','#2e3352','#5d6288',1],'howl_turret','★'],
 ['kiki_delivery',"Kiki's Delivery",'Coastal bakery, gulls & delivery flights',['#fbeedd','#fffaf2','#f7dfc8','#b82e2e','#2e6f8e','#ffffff','#4a2c22','#75503e',1],'kiki_bakery','🎀'],
 ['ponyo_ocean','Ponyo Ocean','Curling waves, fish & a red ribbon of current',['#0a4d80','#0f5f96','#14638f','#ff8a5c','#7dd3fc','#40160a','#f2fbff','#bfe3f5',0],'ponyo_wave','○'],
 ['laputa_sky','Laputa Sky Castle','Floating islands over a sea of clouds',['#101c30','#182842','#21365a','#64d8cb','#f2d98c','#06231f','#eaf4ff','#a8c2de',0],'laputa_island','✦'],
 ['mononoke_forest','Princess Mononoke Forest','Misty ancient forest & kodama spirits',['#dce8d8','#f2f6ec','#cfe0c8','#2e633f','#8a6d3b','#ffffff','#24382a','#415c4a',1],'mononoke_kodama','❧'],
 ['arrietty_garden','Arrietty Garden','Giant clover, dewdrops & borrower props',['#f7f0d4','#fffdf0','#efe6bc','#4f6a16','#e88bb0','#ffffff','#3d4423','#565e38',1],'arrietty_clover','✿'],
 ['whisper_heart','Whisper of the Heart','Antique-shop window, violin & sunset town',['#3d2817','#4f3520','#614228','#e8a84c','#c96f4a','#2b1808','#fbeedd','#dcb98f',0],'whisper_window','♪'],
 ['wind_rises','The Wind Rises','Golden sky, biplane & paper planes',['#f7e3b8','#fff8e6','#f2d9a0','#8a5514','#5e8a6b','#ffffff','#4a3418','#6e5028',1],'wind_flight','✈']
];
var STYLES = [
 ['vinyl','Vinyl'],['square','Square'],['tva_monitor','TVA Monitor'],['tva_tempad','TVA TemPad'],
 ['ocean_bubble','Ocean Bubble'],['snow_globe','Snow Globe'],['nature_wreath','Nature Wreath'],
 ['cloud_rest','Cloud Rest'],['frutiger_aquarium','Frutiger Aquarium'],['galaxy_planet','Galaxy Planet'],
 ['sakura_blossom','Sakura Blossom'],['vaporwave_ride','Vaporwave Ride'],['rainy_glass','Rainy Glass'],
 ['cafe_cup','Café Cup'],['pixel_frame','Pixel Frame'],['v8_tach','V8 Tach'],['command_hud','Command HUD'],
 ['aqua_gel','Aqua Gel'],['metro_tiles','Metro Tiles'],['aurora_orb','Aurora Orb'],
 ['river_falls','River Falls'],['earthrise','Earthrise'],['moon_phases','Moon Phases'],
 ['chiikawa_meadow','Chiikawa Meadow'],['hachiware_stars','Hachiware Stars'],
 ['usagi_bounce','Usagi Bounce'],['momonga_glide','Momonga Glide'],
 ['cinnamoroll_cafe','Cinnamoroll Café'],
 ['totoro_hollow','Totoro Hollow'],['bathhouse_lanterns','Bathhouse Lanterns'],
 ['howl_turret','Howl Turret'],['kiki_bakery','Kiki Bakery'],
 ['ponyo_wave','Ponyo Wave'],['laputa_island','Laputa Island'],
 ['mononoke_kodama','Mononoke Kodama'],['arrietty_clover','Arrietty Clover'],
 ['whisper_window','Whisper Window'],['wind_flight','Wind Flight']
];
var themeById = {}, styleName = {};
THEMES.forEach(function (t) { themeById[t[0]] = t; });
STYLES.forEach(function (s) { styleName[s[0]] = s[1]; });
/* Display-name map by build variant: public renames the character/
   film-inspired themes; a personal deployment (js/config.js) keeps
   the names above. Ids never change — only labels — so saved
   settings survive a rename and painters are untouched. */
var NAME_VARIANT = (global.PLAYER_CONFIG && global.PLAYER_CONFIG.nameVariant) || 'public';
var THEME_NAME_MAP = { personal: {}, public: {
  chiikawa: 'Tiny Bear', hachiware: 'Blue Cat Pal', usagi: 'Bunny Pal',
  momonga: 'Flying Squirrel', cinnamoroll: 'Cinnamon Pup',
  totoro_forest: 'Camphor Forest', spirited_bathhouse: 'Lantern Bathhouse',
  howl_castle: 'Wandering Castle', kiki_delivery: 'Seaside Bakery',
  ponyo_ocean: 'Red Wave Ocean', laputa_sky: 'Sky Island',
  mononoke_forest: 'Kodama Forest', arrietty_garden: 'Tiny Garden',
  whisper_heart: 'Antique Shop', wind_rises: 'Golden Sky Flight',
  tva: 'Retro Time Monitor'
} };
var STYLE_NAME_MAP = { personal: {}, public: {
  tva_monitor: 'Retro Time Monitor', tva_tempad: 'Retro Handheld',
  chiikawa_meadow: 'Tiny Bear Meadow', hachiware_stars: 'Blue Cat Stars',
  usagi_bounce: 'Bunny Bounce', momonga_glide: 'Flying Squirrel Glide',
  cinnamoroll_cafe: 'Cinnamon Pup Café', totoro_hollow: 'Camphor Hollow',
  bathhouse_lanterns: 'Lantern Bathhouse', howl_turret: 'Wandering Turret',
  kiki_bakery: 'Seaside Bakery', ponyo_wave: 'Red Wave',
  laputa_island: 'Sky Island', mononoke_kodama: 'Kodama Ring',
  arrietty_clover: 'Tiny Clover', whisper_window: 'Antique Window',
  wind_flight: 'Golden Flight'
} };
function themeDisplayName(id) {
  var m = THEME_NAME_MAP[NAME_VARIANT] || {};
  return m[id] || (themeById[id] ? themeById[id][1] : id);
}
function styleDisplayName(id) {
  var m = STYLE_NAME_MAP[NAME_VARIANT] || {};
  return m[id] || styleName[id] || id;
}

/* ---------- helpers ---------- */
function rng(seed) { var s = seed >>> 0 || 1; return function () { s = (s * 1664525 + 1013904223) >>> 0; return s / 4294967296; }; }
function seedOf(str) { var h = 2166136261; for (var i = 0; i < str.length; i++) { h ^= str.charCodeAt(i); h = Math.imul(h, 16777619); } return h >>> 0; }
var cache = {};
function pts(key, n, seed) {
  if (!cache[key]) { var r = rng(seed), a = []; for (var i = 0; i < n; i++) a.push([r(), r(), r(), r()]); cache[key] = a; }
  return cache[key];
}
function grad(ctx, w, h, stops) {
  var g = ctx.createLinearGradient(0, 0, 0, h);
  stops.forEach(function (s) { g.addColorStop(s[0], s[1]); });
  ctx.fillStyle = g; ctx.fillRect(0, 0, w, h);
}
function circle(ctx, x, y, r, fill) { ctx.beginPath(); ctx.arc(x, y, r, 0, 6.2832); ctx.fillStyle = fill; ctx.fill(); }
function glow(ctx, x, y, r, color, alpha) {
  var g = ctx.createRadialGradient(x, y, 0, x, y, r);
  g.addColorStop(0, color);
  g.addColorStop(0.55, rgba(color, 0.45));
  g.addColorStop(1, rgba(color, 0));
  ctx.save(); ctx.globalAlpha = alpha; ctx.fillStyle = g;
  ctx.fillRect(x - r, y - r, r * 2, r * 2); ctx.restore();
}
function stars(ctx, w, h, t, n, color, seed) {
  var p = pts('stars' + seed, n, seed);
  for (var i = 0; i < n; i++) {
    var tw = 0.3 + 0.7 * Math.abs(Math.sin(t * (0.6 + p[i][2]) + p[i][3] * 9));
    ctx.globalAlpha = tw * 0.72; circle(ctx, p[i][0] * w, p[i][1] * h, 0.7 + p[i][2] * 1.3, color);
  }
  ctx.globalAlpha = 1;
}
function driftSparkles(c, w, h, t, seed, n) {
  var p = pts('dsp' + seed, n, seed);
  for (var i = 0; i < n; i++) {
    var x = ((p[i][0] + t * 0.006) % 1.1 - 0.05) * w;
    var y = (0.06 + p[i][1] * 0.8) * h + Math.sin(t * 0.9 + i * 2.2) * 9;
    var tw = 0.35 + 0.65 * Math.abs(Math.sin(t * 1.6 + p[i][3] * 12));
    sparkle4(c, x, y, 5 + p[i][2] * 7, i % 2 ? '#f5a8c4' : '#e8dcff', 0.75 * tw, t * 0.7 + i);
  }
}
function fall(ctx, w, h, t, n, seed, draw) {
  var p = pts('fall' + seed, n, seed);
  for (var i = 0; i < n; i++) {
    var speed = 0.02 + p[i][2] * 0.05;
    var y = ((p[i][1] + t * speed) % 1) * (h + 40) - 20;
    var x = p[i][0] * w + Math.sin(t * (0.7 + p[i][3]) + p[i][2] * 12) * (14 + p[i][3] * 26);
    draw(x, y, p[i], t);
  }
}
function rise(ctx, w, h, t, n, seed, draw) {
  var p = pts('rise' + seed, n, seed);
  for (var i = 0; i < n; i++) {
    var speed = 0.015 + p[i][2] * 0.045;
    var y = h - (((p[i][1] + t * speed) % 1) * (h + 40) - 20);
    var x = p[i][0] * w + Math.sin(t * (0.8 + p[i][3]) + p[i][2] * 12) * 12;
    draw(x, y, p[i], t);
  }
}
function bubble(ctx, x, y, r, stroke) {
  ctx.beginPath(); ctx.arc(x, y, r, 0, 6.2832);
  ctx.strokeStyle = stroke; ctx.lineWidth = 1.2; ctx.stroke();
  ctx.beginPath(); ctx.arc(x - r * 0.35, y - r * 0.35, r * 0.28, 0, 6.2832);
  ctx.fillStyle = 'rgba(255,255,255,.55)'; ctx.fill();
}
function cloud(ctx, x, y, s, fill, alpha) {
  ctx.save(); ctx.globalAlpha = alpha; ctx.translate(x, y);
  ctx.beginPath();
  ctx.moveTo(-s * 1.28, s * 0.30);
  ctx.quadraticCurveTo(-s * 1.38, -s * 0.08, -s * 1.02, -s * 0.20);
  ctx.quadraticCurveTo(-s * 0.92, -s * 0.58, -s * 0.48, -s * 0.52);
  ctx.quadraticCurveTo(-s * 0.28, -s * 0.86, s * 0.14, -s * 0.74);
  ctx.quadraticCurveTo(s * 0.58, -s * 0.84, s * 0.78, -s * 0.42);
  ctx.quadraticCurveTo(s * 1.30, -s * 0.34, s * 1.30, s * 0.10);
  ctx.quadraticCurveTo(s * 1.30, s * 0.34, s * 0.92, s * 0.34);
  ctx.quadraticCurveTo(0, s * 0.52, -s * 0.92, s * 0.34);
  ctx.quadraticCurveTo(-s * 1.28, s * 0.34, -s * 1.28, s * 0.30);
  ctx.closePath();
  ctx.fillStyle = fill; ctx.fill();
  ctx.clip();
  var sh = ctx.createLinearGradient(0, -s * 0.85, 0, s * 0.5);
  sh.addColorStop(0, 'rgba(255,255,255,.38)');
  sh.addColorStop(0.55, 'rgba(255,255,255,0)');
  sh.addColorStop(1, 'rgba(70,100,140,.20)');
  ctx.fillStyle = sh; ctx.fillRect(-s * 1.4, -s * 0.9, s * 2.8, s * 1.5);
  ctx.restore();
}
function leafShape(ctx, x, y, s, rot, fill, alpha) {
  ctx.save(); ctx.translate(x, y); ctx.rotate(rot); ctx.globalAlpha = alpha;
  ctx.fillStyle = fill; ctx.beginPath();
  ctx.moveTo(0, -s);
  ctx.quadraticCurveTo(s * 0.66, -s * 0.28, 0, s);
  ctx.quadraticCurveTo(-s * 0.66, -s * 0.28, 0, -s);
  ctx.fill();
  ctx.strokeStyle = 'rgba(255,255,255,.4)'; ctx.lineWidth = Math.max(1, s * 0.09);
  ctx.beginPath(); ctx.moveTo(0, -s * 0.82); ctx.lineTo(0, s * 0.82); ctx.stroke();
  ctx.restore();
}
function pine(ctx, x, y, s, fill) {
  ctx.fillStyle = fill;
  for (var i = 0; i < 3; i++) {
    var wdt = s * (0.62 - i * 0.16), top = y - s * (0.45 + i * 0.3);
    ctx.beginPath(); ctx.moveTo(x - wdt / 2, top + s * 0.42); ctx.lineTo(x, top); ctx.lineTo(x + wdt / 2, top + s * 0.42); ctx.closePath(); ctx.fill();
  }
  ctx.fillRect(x - s * 0.035, y - s * 0.06, s * 0.07, s * 0.1);
}
function crescent(ctx, x, y, r, fill, cutFill) {
  circle(ctx, x, y, r, fill);
  circle(ctx, x + r * 0.42, y - r * 0.18, r * 0.86, cutFill);
}
function heart(ctx, x, y, s, fill, alpha) {
  ctx.save(); ctx.globalAlpha = alpha; ctx.fillStyle = fill; ctx.beginPath();
  ctx.moveTo(x, y + s * 0.9);
  ctx.bezierCurveTo(x - s * 1.3, y, x - s * 0.7, y - s, x, y - s * 0.35);
  ctx.bezierCurveTo(x + s * 0.7, y - s, x + s * 1.3, y, x, y + s * 0.9);
  ctx.fill(); ctx.restore();
}
function fish(ctx, x, y, s, dir, body, fin, t, phase) {
  var wag = Math.sin(t * 6 + phase) * 0.35;
  ctx.save(); ctx.translate(x, y); ctx.scale(dir, 1);
  ctx.fillStyle = fin;
  ctx.beginPath(); ctx.moveTo(-s * 0.7, 0);
  ctx.lineTo(-s * 1.25, -s * (0.55 + wag * 0.3)); ctx.lineTo(-s * 1.25, s * (0.55 - wag * 0.3));
  ctx.closePath(); ctx.fill();
  var g = ctx.createLinearGradient(0, -s * 0.6, 0, s * 0.6);
  g.addColorStop(0, body); g.addColorStop(1, fin);
  ctx.fillStyle = g;
  ctx.beginPath(); ctx.ellipse(0, 0, s, s * 0.58, 0, 0, 6.2832); ctx.fill();
  ctx.fillStyle = 'rgba(255,255,255,.35)';
  ctx.beginPath(); ctx.ellipse(s * 0.15, -s * 0.22, s * 0.55, s * 0.2, -0.3, 0, 6.2832); ctx.fill();
  circle(ctx, s * 0.55, -s * 0.12, s * 0.11, '#10303c');
  circle(ctx, s * 0.58, -s * 0.16, s * 0.04, '#fff');
  ctx.restore();
}
function auroraRibbons(ctx, w, h, t, colors, baseY, amp) {
  colors.forEach(function (col, k) {
    var thick = amp * (1.9 - k * 0.25);
    function waveY(x) {
      return baseY + k * amp * 1.15 + Math.sin(x / w * 5.2 + t * 0.35 + k * 1.7) * amp
            + Math.sin(x / w * 11 + t * 0.6 + k) * amp * 0.35;
    }
    ctx.save();
    ctx.beginPath();
    for (var x = 0; x <= w; x += 14) { var y = waveY(x); x === 0 ? ctx.moveTo(x, y) : ctx.lineTo(x, y); }
    for (var x2 = w; x2 >= 0; x2 -= 14) ctx.lineTo(x2, waveY(x2) + thick);
    ctx.closePath();
    var g = ctx.createLinearGradient(0, baseY - amp, 0, baseY + thick + amp * 1.6);
    g.addColorStop(0, rgba(col, 0));
    g.addColorStop(0.35, rgba(col, 0.21 - k * 0.035));
    g.addColorStop(0.75, rgba(col, 0.10 - k * 0.02));
    g.addColorStop(1, rgba(col, 0));
    ctx.fillStyle = g; ctx.fill();
    /* bright lower edge — the curtain hem */
    ctx.globalAlpha = 0.32 - k * 0.06; ctx.strokeStyle = col; ctx.lineWidth = 1.8;
    ctx.beginPath();
    for (var x3 = 0; x3 <= w; x3 += 14) { var y3 = waveY(x3) + thick * 0.92; x3 === 0 ? ctx.moveTo(x3, y3) : ctx.lineTo(x3, y3); }
    ctx.stroke();
    ctx.restore();
  });
}
function mountains(ctx, w, h, baseY, amp, fill, seed, snow) {
  var p = pts('mtn' + seed, 9, seed);
  ctx.fillStyle = fill; ctx.beginPath(); ctx.moveTo(0, h);
  var peaks = [];
  for (var i = 0; i <= 8; i++) {
    var x = i / 8 * w, y = baseY - (0.35 + p[i][0] * 0.65) * amp;
    peaks.push([x, y]); ctx.lineTo(x, y);
    if (i < 8) ctx.lineTo(x + w / 16, baseY - p[i][1] * amp * 0.3);
  }
  ctx.lineTo(w, h); ctx.closePath(); ctx.fill();
  if (snow) peaks.forEach(function (pk) {
    if (pk[1] < baseY - amp * 0.55) {
      ctx.fillStyle = 'rgba(255,255,255,.92)'; ctx.beginPath();
      ctx.moveTo(pk[0] - amp * 0.11, pk[1] + amp * 0.15); ctx.lineTo(pk[0], pk[1]);
      ctx.lineTo(pk[0] + amp * 0.11, pk[1] + amp * 0.15);
      ctx.lineTo(pk[0] + amp * 0.04, pk[1] + amp * 0.10); ctx.lineTo(pk[0], pk[1] + amp * 0.17);
      ctx.lineTo(pk[0] - amp * 0.04, pk[1] + amp * 0.09); ctx.closePath(); ctx.fill();
    }
  });
}

function hexRgb(hex){ var n=parseInt(hex.slice(1),16); return [n>>16&255,n>>8&255,n&255]; }
function rgba(hex,a){ var c=hexRgb(hex); return 'rgba('+c[0]+','+c[1]+','+c[2]+','+a+')'; }
/* Calm scrim over a busy backdrop so title/seek/controls stay legible.
   Dark themes darken toward the bottom; light themes lighten. */
function calmScrim(c,w,h,bgHex,light){
  var g=c.createLinearGradient(0,0,0,h);
  g.addColorStop(0,rgba(bgHex,light?0.08:0.06));
  g.addColorStop(0.42,rgba(bgHex,light?0.14:0.14));
  g.addColorStop(0.68,rgba(bgHex,light?0.34:0.34));
  g.addColorStop(1,rgba(bgHex,light?0.54:0.52));
  c.fillStyle=g; c.fillRect(0,0,w,h);
}
/* Rain bead on glass (Android drawDroplet): translucent body, bright
   lower rim, specular dot. */
function droplet(c,x,y,r,alpha){
  circle(c,x,y,r,'rgba(255,255,255,'+(0.10*alpha)+')');
  c.strokeStyle='rgba(255,255,255,'+(0.55*alpha)+')'; c.lineWidth=r*0.16+0.8; c.lineCap='round';
  c.beginPath(); c.arc(x,y,r,0.35,2.8); c.stroke();
  circle(c,x-r*0.36,y-r*0.4,r*0.26,'rgba(255,255,255,'+(0.85*alpha)+')');
}
/* Chrome palm silhouette with neon rim light (Android drawPalm). */
function palm(c,bx,by,height,lean,color,rim,t){
  var p=pts('palmfrond',7,511);
  [[2.2,rim],[0,color]].forEach(function(pass){
    var dx=pass[0], col=pass[1];
    var tx=bx+lean*height*0.35+dx, ty=by-height;
    c.strokeStyle=col; c.lineCap='round'; c.lineWidth=height*0.035+1.5;
    c.beginPath(); c.moveTo(bx+dx,by);
    c.quadraticCurveTo(bx+lean*height*0.05+dx,by-height*0.55,tx,ty); c.stroke();
    c.lineWidth=height*0.02+1.2;
    for (var i=0;i<7;i++){
      var a=(-165+i*27)*Math.PI/180 + Math.sin(t*0.9+i*1.3)*0.02;
      var len=height*(0.34+p[i][0]*0.10);
      var tipx=tx+Math.cos(a)*len, tipy=ty+Math.sin(a)*len*0.55+len*0.38;
      c.beginPath(); c.moveTo(tx,ty);
      c.quadraticCurveTo(tx+Math.cos(a)*len*0.55,ty+Math.sin(a)*len*0.55-len*0.12,tipx,tipy);
      c.stroke();
    }
    circle(c,tx-height*0.04,ty+height*0.03,height*0.035,col);
    circle(c,tx+height*0.045,ty+height*0.035,height*0.03,col);
  });
}
/* Striped vaporwave sun; stripe gaps show the sky colour at that height. */
function stripedSun(c,cx,cy,r,skyAt){
  glow(c,cx,cy,r*1.9,'#ff2e9a',0.40);
  c.save(); c.beginPath(); c.arc(cx,cy,r,0,6.2832); c.clip();
  var g=c.createLinearGradient(0,cy-r,0,cy+r);
  g.addColorStop(0,'#ffe259'); g.addColorStop(0.45,'#ff7518');
  g.addColorStop(0.78,'#ff2e9a'); g.addColorStop(1,'#b537f2');
  c.fillStyle=g; c.fillRect(cx-r,cy-r,r*2,r*2);
  var y=cy+r*0.08, gap=r*0.045;
  while (y<cy+r){ c.fillStyle=skyAt(y); c.fillRect(cx-r,y,r*2,gap); y+=gap+r*0.11; gap*=1.45; }
  c.restore();
}
/* Perspective neon grid floor (Android drawNeonGrid), calmed alphas. */
function neonGrid(c,w,h,horizon,t,speed,line,glowCol){
  c.lineCap='round';
  for (var i=-8;i<=8;i++){
    c.strokeStyle=rgba(line,0.40); c.lineWidth=1.5;
    c.beginPath(); c.moveTo(w/2+i*w*0.016,horizon); c.lineTo(w/2+i*w*0.16,h); c.stroke();
  }
  var rows=9;
  for (var j=0;j<rows;j++){
    var u=((j/rows)+(t*speed)%1)%1;
    var y=horizon+u*u*(h-horizon);
    c.strokeStyle=rgba(line,0.10+u*0.42); c.lineWidth=1+u*1.8;
    c.beginPath(); c.moveTo(0,y); c.lineTo(w,y); c.stroke();
  }
  var g=c.createLinearGradient(0,horizon,0,horizon+(h-horizon)*0.35);
  g.addColorStop(0,rgba(glowCol,0.16)); g.addColorStop(1,rgba(glowCol,0));
  c.fillStyle=g; c.fillRect(0,horizon,w,(h-horizon)*0.35);
  c.strokeStyle=rgba(glowCol,0.8); c.lineWidth=2.2;
  c.beginPath(); c.moveTo(0,horizon); c.lineTo(w,horizon); c.stroke();
}

/* ---------- backdrop painters: draw(ctx,w,h,t,playing) ---------- */
var BACKDROPS = {
pastel_dream: function (c,w,h,t) {
  grad(c,w,h,[[0,'#241f33'],[0.55,'#1e1b26'],[1,'#17141f']]);
  var p = pts('pd',7,11);
  p.forEach(function(q,i){
    var x=(q[0]+Math.sin(t*0.07+i*2)*0.05)*w, y=(q[1]+Math.cos(t*0.05+i)*0.04)*h;
    glow(c,x,y,90+q[2]*130, i%2?'#f5a8c4':'#c3b2f5', 0.17+0.06*Math.sin(t*0.8+i*2));
  });
  stars(c,w,h,t,46,'#f5e8ff',12);
  driftSparkles(c,w,h,t,13,9);
},
cotton_candy: function (c,w,h,t) {
  grad(c,w,h,[[0,'#fff0f6'],[0.5,'#fff8fa'],[1,'#eaf3ff']]);
  rise(c,w,h,t,14,21,function(x,y,q){ heart(c,x,y,7+q[2]*9, q[3]>0.5?'#f28bb4':'#8fb8f5', 0.52); });
  var p=pts('cc',6,22);
  p.forEach(function(q,i){ glow(c,q[0]*w,q[1]*h,110+q[2]*90, i%2?'#ffc4dc':'#bcd8ff', 0.30); });
  cloud(c,w*0.18,h*0.94,64,'#ffffff',0.85); cloud(c,w*0.82,h*0.96,76,'#ffffff',0.9);
},
midnight: function (c,w,h,t) {
  grad(c,w,h,[[0,'#0d1734'],[0.6,'#0b1226'],[1,'#070d1e']]);
  stars(c,w,h,t,84,'#dbeafe',31);
  var mx=w*0.8,my=h*0.16,mr=Math.min(w,h)*0.085;
  glow(c,mx,my,mr*3.2,'#f2d98c',0.27);
  crescent(c,mx,my,mr,'#f7e3a1','#0d1734');
  var ph=(t*0.045)%1.4;
  if (ph<1){ var sx=w*(0.15+ph*0.6), sy=h*(0.08+ph*0.22);
    var g=c.createLinearGradient(sx,sy,sx-90,sy-34); g.addColorStop(0,'rgba(255,255,255,.95)'); g.addColorStop(1,'rgba(255,255,255,0)');
    c.strokeStyle=g; c.lineWidth=2.4; c.beginPath(); c.moveTo(sx,sy); c.lineTo(sx-90,sy-34); c.stroke();
    circle(c,sx,sy,2.4,'#fff'); }
  mountains(c,w,h,h*0.98,h*0.16,'#0a1128',32,false);
},
matcha: function (c,w,h,t) {
  grad(c,w,h,[[0,'#fbf8ec'],[1,'#eef2dc']]);
  glow(c,w*0.82,h*0.14,Math.min(w,h)*0.30,'#ffe9a8',0.5);
  circle(c,w*0.82,h*0.14,Math.min(w,h)*0.07,'#fff3c8');
  var p=pts('ma',8,41);
  p.forEach(function(q,i){ glow(c,q[0]*w,q[1]*h,80+q[2]*110,'#bcd69a',0.26); });
  meadowHills(c,w,h,t,['rgba(168,198,134,.55)','rgba(122,168,92,.65)'],0.88);
  fall(c,w,h,t,12,42,function(x,y,q,tt){
    leafShape(c,x,y,9+q[2]*9,Math.sin(tt+q[3]*9)*1.2,q[3]>0.5?'#55853f':'#7aa85e',0.8);
  });
},
sunset: function (c,w,h,t) {
  grad(c,w,h,[[0,'#3a1c2e'],[0.45,'#7a2e2a'],[0.72,'#c65a2e'],[1,'#2b1a12']]);
  var sx=w*0.5, sy=h*0.34, sr=Math.min(w,h)*(0.235+0.010*Math.sin(t*0.9));
  glow(c,sx,sy,sr*2.1,'#ffb37a',0.42);
  var sg=c.createLinearGradient(0,sy-sr,0,sy+sr);
  sg.addColorStop(0,'#ffd9a0'); sg.addColorStop(0.55,'#ff9a4c'); sg.addColorStop(1,'#f2703c');
  circle(c,sx,sy,sr,sg);
  [0.34,0.58].forEach(function(f,i){
    c.fillStyle='rgba(122,46,58,.30)';
    var y=sy+sr*f, off=Math.sin(t*0.12+i*2)*w*0.03;
    c.beginPath(); c.ellipse(sx+off,y,sr*1.18,sr*0.055,0,0,6.2832); c.fill();
  });
  mountains(c,w,h,h*1.0,h*0.2,'#241209',51,false);
  stars(c,w,h*0.3,t,26,'#ffe8d0',52);
},
tva: function (c,w,h,t) {
  grad(c,w,h,[[0,'#4a2e1b'],[1,'#2e1a0d']]);
  c.strokeStyle='rgba(245,230,200,.045)'; c.lineWidth=1;
  for (var x=0;x<w;x+=26){ c.beginPath(); c.moveTo(x,0); c.lineTo(x,h); c.stroke(); }
  /* clock emblem */
  var cx=w/2, cy=h*0.27, r=Math.min(w,h)*0.165;
  glow(c,cx,cy,r*2,'#e8712a',0.20);
  c.strokeStyle='#e8712a'; c.lineWidth=5;
  c.beginPath(); c.arc(cx,cy,r,0,6.2832); c.stroke();
  c.lineWidth=2; c.beginPath(); c.arc(cx,cy,r*0.82,0,6.2832); c.stroke();
  for (var i=0;i<12;i++){ var a=i/12*6.2832;
    c.beginPath(); c.moveTo(cx+Math.cos(a)*r*0.88,cy+Math.sin(a)*r*0.88);
    c.lineTo(cx+Math.cos(a)*r*0.97,cy+Math.sin(a)*r*0.97); c.stroke(); }
  var ha=t*0.05, ma=t*0.6;
  c.strokeStyle='#f5e6c8'; c.lineWidth=5; c.lineCap='round';
  c.beginPath(); c.moveTo(cx,cy); c.lineTo(cx+Math.cos(ha-1.57)*r*0.5,cy+Math.sin(ha-1.57)*r*0.5); c.stroke();
  c.lineWidth=3.4; c.beginPath(); c.moveTo(cx,cy); c.lineTo(cx+Math.cos(ma-1.57)*r*0.72,cy+Math.sin(ma-1.57)*r*0.72); c.stroke();
  circle(c,cx,cy,6,'#e8712a');
  c.fillStyle='rgba(245,230,200,.5)'; c.font='700 '+Math.round(r*0.24)+'px Georgia,serif';
  c.textAlign='center'; c.fillText('T V A',cx,cy+r*1.35);
  /* hanging oval time-windows either side, gently swaying */
  [-1,1].forEach(function(side){
    var hx=cx+side*w*0.34, hy=h*0.62+Math.sin(t*0.8+side)*6;
    c.strokeStyle='rgba(46,26,13,.9)'; c.lineWidth=4;
    c.beginPath(); c.moveTo(hx,0); c.lineTo(hx,hy-h*0.085); c.stroke();
    glow(c,hx,hy,Math.min(w,h)*0.17,'#e8712a',0.30);
    c.fillStyle='#2e1a0d'; c.beginPath(); c.ellipse(hx,hy,w*0.115,h*0.085,0,0,6.2832); c.fill();
    c.fillStyle='rgba(232,113,42,.14)'; c.beginPath(); c.ellipse(hx,hy,w*0.10,h*0.072,0,0,6.2832); c.fill();
    c.strokeStyle='#e8712a'; c.lineWidth=3;
    c.beginPath(); c.ellipse(hx,hy,w*0.115,h*0.085,0,0,6.2832); c.stroke();
    c.strokeStyle='#7dff9a'; c.lineWidth=2.2;
    ecgPath(c,hx-w*0.085,hy,w*0.17,11,t+side*2); c.stroke();
  });
  glow(c,cx,h*0.97,w*0.55,'#e8712a',0.20);
},
ocean: function (c,w,h,t) {
  grad(c,w,h,[[0,'#0a4a6b'],[0.55,'#07304a'],[1,'#04263d']]);
  for (var k=0;k<4;k++){
    c.save(); c.globalAlpha=0.11-k*0.02; c.fillStyle=k%2?'#38bdf8':'#5eead4';
    c.beginPath(); c.moveTo(0,h);
    for (var x=0;x<=w;x+=12) c.lineTo(x, h*(0.62+k*0.1)+Math.sin(x/w*6.3+t*(0.7+k*0.22)+k*2)*16);
    c.lineTo(w,h); c.closePath(); c.fill(); c.restore();
  }
  for (var rk=0;rk<4;rk++){
    var rx=w*(0.14+rk*0.24)+Math.sin(t*0.4+rk*2)*14;
    var rg=c.createLinearGradient(rx,0,rx+60,h*0.7);
    rg.addColorStop(0,'rgba(190,245,255,.16)'); rg.addColorStop(1,'rgba(190,245,255,0)');
    c.fillStyle=rg; c.beginPath();
    c.moveTo(rx,0); c.lineTo(rx+36,0); c.lineTo(rx+110,h*0.7); c.lineTo(rx+30,h*0.7);
    c.closePath(); c.fill();
  }
  for (var fk=0;fk<5;fk++){
    var fq=pts('ocf',5,63)[fk], fdir=fk%2?-1:1;
    var fx=(((fq[0]+t*0.014*fdir)%1.3+1.3)%1.3-0.15)*w;
    fish(c,fx,h*(0.18+fq[1]*0.4)+Math.sin(t*1.5+fk*2)*8,15+fq[2]*13,fdir,
      'rgba(94,234,212,.55)','rgba(56,189,248,.55)',t,fk*1.8);
  }
  rise(c,w,h,t,20,61,function(x,y,q){ bubble(c,x,y,2.5+q[2]*7,'rgba(190,240,255,.7)'); });
  var p=pts('oc',5,62);
  p.forEach(function(q,i){ glow(c,q[0]*w,h*0.1,120,'#7dd3fc',0.10); });
},
snow: function (c,w,h,t) {
  grad(c,w,h,[[0,'#8fb6d9'],[0.42,'#bcd6ee'],[0.72,'#dcecf9'],[1,'#f2f8fd']]);
  auroraRibbons(c,w,h,t,['#3ddc9e','#38bdf8','#9b6bff'],h*0.30,h*0.05);
  stars(c,w,h*0.4,t,36,'#ffffff',71);
  /* icicles */
  var p=pts('ic',8,72);
  p.forEach(function(q){ var x=q[0]*w, len=12+q[2]*26;
    var g=c.createLinearGradient(0,0,0,len); g.addColorStop(0,'rgba(255,255,255,.95)'); g.addColorStop(1,'rgba(170,215,250,.25)');
    c.fillStyle=g; c.beginPath(); c.moveTo(x-5,0); c.lineTo(x+5,0); c.lineTo(x,len); c.closePath(); c.fill();
    if (Math.sin(t*2+q[3]*20)>0.86) circle(c,x,len,2,'#fff');
  });
  mountains(c,w,h,h*0.94,h*0.2,'#cfe4f6',73,true);
  var tp=pts('pine',22,74);
  tp.forEach(function(q){ pine(c,q[0]*w,h*(0.92+q[1]*0.07),30+q[2]*38,'rgba(23,50,79,.5)'); });
  fall(c,w,h,t,46,75,function(x,y,q){ c.globalAlpha=0.5+q[3]*0.5; circle(c,x,y,1+q[2]*2.6,'#fff'); c.globalAlpha=1; });
  fall(c,w,h,t*0.6,8,76,function(x,y,q,tt){
    c.save(); c.translate(x,y); c.rotate(tt*(0.4+q[3])); c.strokeStyle='rgba(255,255,255,.9)'; c.lineWidth=1.4;
    var r=5+q[2]*6; for(var i=0;i<6;i++){ var a=i*1.047; c.beginPath(); c.moveTo(0,0); c.lineTo(Math.cos(a)*r,Math.sin(a)*r); c.stroke(); }
    c.restore();
  });
},
nature: function (c,w,h,t) {
  grad(c,w,h,[[0,'#2c6b42'],[0.6,'#1e4d2e'],[1,'#12331e']]);
  var p=pts('na',7,81);
  p.forEach(function(q,i){ glow(c,q[0]*w,q[1]*h*0.7,90+q[2]*120,'#ffe9a8',0.09+0.04*Math.sin(t+i*2)); });
  var tp=pts('np',26,82);
  tp.forEach(function(q){ pine(c,q[0]*w,h*(0.94+q[1]*0.06),42+q[2]*60,'rgba(10,36,18,.62)'); });
  fall(c,w,h,t,13,83,function(x,y,q,tt){
    leafShape(c,x,y,9+q[2]*9,Math.sin(tt*0.9+q[3]*9)*1.4,
      q[3]>0.5?'#7cc46e':'#c4dc8e',0.9);
  });
  /* fireflies */
  var fp=pts('ff',22,84);
  fp.forEach(function(q,i){
    var x=(q[0]+Math.sin(t*0.24+i*2.4)*0.035)*w, y=(0.25+q[1]*0.65+Math.cos(t*0.3+i)*0.03)*h;
    var a=Math.max(0,Math.sin(t*1.4+i*2.7));
    if(a>0.25) glow(c,x,y,14,'#ffe98a',a*0.8), circle(c,x,y,1.8,'#fff6c8');
  });
},
cloud: function (c,w,h,t) {
  grad(c,w,h,[[0,'#a8d8f7'],[0.55,'#d9eefb'],[1,'#ffe3f0']]);
  /* rainbow */
  var cx=w*0.5, cy=h*0.78, R=Math.min(w,h)*0.62;
  ['#ff8fa3','#ffb37a','#ffe98a','#9be29b','#7fb2e5','#c3b2f5'].forEach(function(col,i){
    c.save(); c.globalAlpha=0.52; c.strokeStyle=col; c.lineWidth=R*0.045;
    c.beginPath(); c.arc(cx,cy,R-i*R*0.05,Math.PI,0); c.stroke(); c.restore();
  });
  var p=pts('cl',7,91);
  p.forEach(function(q,i){
    var x=((q[0]+t*(0.006+q[2]*0.01))%1.25-0.12)*w;
    cloud(c,x,(0.08+q[1]*0.75)*h,32+q[2]*46,'#ffffff',0.82);
  });
  glow(c,w*0.84,h*0.13,Math.min(w,h)*0.22,'#ffe98a',0.5);
  circle(c,w*0.84,h*0.13,Math.min(w,h)*0.07,'#fff3b0');
},
frutiger_aero: function (c,w,h,t) {
  grad(c,w,h,[[0,'#8fd8f2'],[0.4,'#cdeff7'],[0.75,'#a8e6c8'],[1,'#5fbf4d']]);
  glow(c,w*0.82,h*0.12,Math.min(w,h)*0.26,'#fff3a0',0.5);
  circle(c,w*0.82,h*0.12,Math.min(w,h)*0.075,'#fff8c8');
  var p=pts('fa',7,101);
  p.forEach(function(q,i){
    var x=((q[0]+t*(0.008+q[2]*0.008))%1.25-0.12)*w;
    cloud(c,x,(0.06+q[1]*0.3)*h,28+q[2]*40,'#ffffff',0.72);
  });
  /* glossy hills */
  [[0.86,'#7ed37e'],[0.93,'#5fbf4d']].forEach(function(hill,k){
    c.fillStyle=hill[1]; c.beginPath(); c.moveTo(0,h);
    for (var x=0;x<=w;x+=14) c.lineTo(x,h*hill[0]+Math.sin(x/w*5+k*2.2)*h*0.035);
    c.lineTo(w,h); c.closePath(); c.fill();
    c.fillStyle='rgba(255,255,255,.35)'; c.beginPath();
    c.ellipse(w*0.3,h*hill[0]+6,w*0.24,7,-0.06,0,6.2832); c.fill();
  });
  rise(c,w,h,t,12,102,function(x,y,q){ bubble(c,x,y,3+q[2]*9,'rgba(255,255,255,.8)'); });
  /* grass blades */
  var gp=pts('gr',44,103);
  c.strokeStyle='rgba(46,125,50,.55)'; c.lineWidth=2;
  gp.forEach(function(q){ var x=q[0]*w, sway=Math.sin(t*1.6+q[3]*9)*5;
    c.beginPath(); c.moveTo(x,h); c.quadraticCurveTo(x+sway*0.4,h-16-q[2]*22,x+sway,h-26-q[2]*30); c.stroke(); });
}
};

Object.assign(BACKDROPS, {
galaxy: function (c,w,h,t) {
  grad(c,w,h,[[0,'#1a1440'],[0.6,'#14102e'],[1,'#0b0820']]);
  var p=pts('gx',8,111);
  p.forEach(function(q,i){ glow(c,q[0]*w,q[1]*h,110+q[2]*170, ['#7b5cd6','#d65ca8','#3d7bd6'][i%3], 0.22); });
  /* small ringed planet, top right */
  var px2=w*0.80, py2=h*0.16, pr=Math.min(w,h)*0.075;
  glow(c,px2,py2,pr*2.4,'#b79ced',0.4);
  c.save(); c.translate(px2,py2); c.rotate(-0.32);
  c.strokeStyle='rgba(242,200,121,.85)'; c.lineWidth=pr*0.22;
  c.beginPath(); c.ellipse(0,0,pr*1.55,pr*0.46,0,Math.PI*1.05,Math.PI*1.95); c.stroke();
  c.restore();
  var pg=c.createRadialGradient(px2-pr*0.4,py2-pr*0.4,pr*0.15,px2,py2,pr);
  pg.addColorStop(0,'#e8dcff'); pg.addColorStop(0.55,'#9b7bd6'); pg.addColorStop(1,'#4a3482');
  circle(c,px2,py2,pr,pg);
  c.save(); c.translate(px2,py2); c.rotate(-0.32);
  c.strokeStyle='#f2c879'; c.lineWidth=pr*0.22;
  c.beginPath(); c.ellipse(0,0,pr*1.55,pr*0.46,0,Math.PI*0.05,Math.PI*0.95); c.stroke();
  c.restore();
  stars(c,w,h,t,108,'#ffffff',112);
  var ph=(t*0.06)%1.6;
  if (ph<1){ var sx=w*(0.1+ph*0.7), sy=h*(0.06+ph*0.3);
    var g=c.createLinearGradient(sx,sy,sx-110,sy-40); g.addColorStop(0,'rgba(255,240,200,.95)'); g.addColorStop(1,'rgba(255,240,200,0)');
    c.strokeStyle=g; c.lineWidth=2.6; c.beginPath(); c.moveTo(sx,sy); c.lineTo(sx-110,sy-40); c.stroke(); circle(c,sx,sy,2.6,'#fff2cc'); }
},
sakura: function (c,w,h,t) {
  grad(c,w,h,[[0,'#fff6f1'],[0.6,'#fdf3f0'],[1,'#fbe3e8']]);
  /* branches top corners */
  c.strokeStyle='#6b4238'; c.lineCap='round';
  [[-10,30,1],[w+10,10,-1]].forEach(function(b){
    c.lineWidth=9; c.beginPath(); c.moveTo(b[0],b[1]);
    c.quadraticCurveTo(b[0]+b[2]*w*0.22,b[1]+36,b[0]+b[2]*w*0.4,b[1]+96); c.stroke();
    c.lineWidth=5; c.beginPath(); c.moveTo(b[0]+b[2]*w*0.16,b[1]+44);
    c.quadraticCurveTo(b[0]+b[2]*w*0.3,b[1]+30,b[0]+b[2]*w*0.42,b[1]+52); c.stroke();
  });
  var bp=pts('sb',34,121);
  bp.forEach(function(q,i){
    var side=q[3]>0.5?1:-1, x=side>0? q[0]*w*0.48 : w-q[0]*w*0.48;
    var y=q[1]*h*0.26+6, r=7+q[2]*12;
    c.save(); c.globalAlpha=0.88;
    for(var pk=0;pk<5;pk++){
      var pa=pk/5*6.2832+q[3]*3;
      c.fillStyle=q[2]>0.5?'#f7b8cc':'#fadbe6';
      c.beginPath();
      c.ellipse(x+Math.cos(pa)*r*0.55,y+Math.sin(pa)*r*0.55,r*0.52,r*0.38,pa,0,6.2832);
      c.fill();
    }
    circle(c,x,y,r*0.26,'#e88ca8');
    c.restore();
  });
  fall(c,w,h,t,24,122,function(x,y,q,tt){
    c.save(); c.translate(x,y); c.rotate(Math.sin(tt+q[3]*9)*1.4);
    c.fillStyle='rgba(240,140,175,.8)';
    c.beginPath(); c.ellipse(0,0,6+q[2]*5,3.6+q[2]*3,0.5,0,6.2832); c.fill(); c.restore();
  });
},
vaporwave: function (c,w,h,t,playing) {
  /* Android backdrop composition: sun up top, palms at the edges,
     grid floor low (horizon 70%) so home content sits calmly. */
  vaporScene(c,w,h,t,playing,false);
},
rainy_day: function (c,w,h,t) {
  /* Android drawRainyBackdrop: amber bokeh, rooftops, 46 faint streaks,
     beaded droplets, a few running down the glass, vignette. */
  grad(c,w,h,[[0,'#3a4a5c'],[0.55,'#26313d'],[1,'#1c242e']]);
  var bp=pts('rd',15,141);
  bp.forEach(function(q,i){
    var flicker=0.75+0.25*Math.sin(t*(0.7+q[2]*0.9)+i*2.4);
    var x=q[0]*w, y=h*(0.3+q[1]*0.68), r=w*(0.03+q[2]*0.075);
    glow(c,x,y,r,'#f2b25c',0.30*flicker);
    circle(c,x,y,r*0.22,'rgba(255,217,160,'+(0.35*flicker)+')');
  });
  /* rooftops along the bottom */
  c.fillStyle='rgba(20,28,36,.75)'; c.beginPath();
  c.moveTo(0,h); c.lineTo(0,h*0.94);
  c.quadraticCurveTo(w*0.22,h*0.90,w*0.42,h*0.945);
  c.quadraticCurveTo(w*0.64,h*0.985,w*0.82,h*0.93);
  c.quadraticCurveTo(w*0.93,h*0.905,w,h*0.94);
  c.lineTo(w,h); c.closePath(); c.fill();
  /* rain streaks: fine and sparse, never a blizzard */
  c.lineCap='round';
  var rp=pts('rn',46,142);
  rp.forEach(function(q){
    var y=((q[1]+t*(0.55+q[2]*0.5))%1)*h, x=q[0]*w;
    var len=h*(0.028+q[3]*0.035);
    c.strokeStyle='rgba(207,226,242,'+(0.14+q[2]*0.16)+')'; c.lineWidth=1.3;
    c.beginPath(); c.moveTo(x,y); c.lineTo(x-len*0.16,y+len); c.stroke();
  });
  /* droplets beaded on the glass */
  var dp=pts('dr',40,143);
  dp.forEach(function(q){
    droplet(c,q[0]*w,q[1]*h,w*(0.006+q[2]*0.013),0.45+q[3]*0.45);
  });
  /* a few running down, leaving a wet trail of shrinking beads */
  var wp=pts('drr',6,144);
  wp.forEach(function(q,i){
    var u=(t*(0.05+q[2]*0.045)+q[1])%1;
    var y=(u*u*0.7+u*0.3)*h, x=q[0]*w+Math.sin(u*22+i*3)*w*0.004;
    var r=w*(0.010+q[3]*0.008);
    for (var k=1;k<=6;k++){
      var ty=y-k*r*2.6; if (ty<0) break;
      droplet(c,x+Math.sin(u*22-k+i*3)*w*0.003,ty,r*(1-k*0.13),0.55-k*0.07);
    }
    droplet(c,x,y,r,0.95);
  });
  /* window vignette */
  var vg=c.createRadialGradient(w/2,h/2,Math.max(w,h)*0.36,w/2,h/2,Math.max(w,h)*0.72);
  vg.addColorStop(0,'rgba(0,0,0,0)'); vg.addColorStop(1,'rgba(0,0,0,.30)');
  c.fillStyle=vg; c.fillRect(0,0,w,h);
},
cozy_cafe: function (c,w,h,t) {
  grad(c,w,h,[[0,'#fbf3e4'],[0.6,'#f7efe3'],[1,'#eeddc4']]);
  /* string lights, two swags */
  [0.05,0.15].forEach(function(top,k){
    c.strokeStyle='rgba(122,84,50,.55)'; c.lineWidth=2;
    c.beginPath();
    for (var x=0;x<=w;x+=16){ var y=h*top+Math.sin(x/w*Math.PI*2+k)*h*0.035+h*0.035; x===0?c.moveTo(x,y):c.lineTo(x,y); }
    c.stroke();
    for (var i=0;i<=10;i++){ var bx=i/10*w, by=h*top+Math.sin(bx/w*Math.PI*2+k)*h*0.035+h*0.035;
      var tw=0.75+0.25*Math.sin(t*2.2+i*1.7+k*3);
      glow(c,bx,by+12,24,'#ffca7a',0.40*tw); circle(c,bx,by+12,4.4,'#ffd9a0'); }
  });
  /* arched café window glowing behind everything */
  var wx=w/2, wy=h*0.46, ww=w*0.72, wh=h*0.52;
  glow(c,wx,wy,ww*0.85,'#ffca7a',0.30);
  c.fillStyle='rgba(255,236,205,.55)';
  c.beginPath();
  c.moveTo(wx-ww/2,wy+wh/2); c.lineTo(wx-ww/2,wy-wh*0.18);
  c.quadraticCurveTo(wx-ww/2,wy-wh/2,wx,wy-wh/2);
  c.quadraticCurveTo(wx+ww/2,wy-wh/2,wx+ww/2,wy-wh*0.18);
  c.lineTo(wx+ww/2,wy+wh/2); c.closePath(); c.fill();
  c.strokeStyle='rgba(150,100,60,.45)'; c.lineWidth=5; c.stroke();
  c.lineWidth=3;
  c.beginPath(); c.moveTo(wx,wy-wh/2); c.lineTo(wx,wy+wh/2); c.stroke();
  c.beginPath(); c.moveTo(wx-ww/2,wy+wh*0.08); c.lineTo(wx+ww/2,wy+wh*0.08); c.stroke();
  /* hanging plant in the arch + a cup on the sill */
  c.strokeStyle='rgba(122,84,50,.6)'; c.lineWidth=2;
  c.beginPath(); c.moveTo(wx+ww*0.30,wy-wh*0.44); c.lineTo(wx+ww*0.30,wy-wh*0.30); c.stroke();
  c.fillStyle='#b07a45'; c.beginPath();
  c.moveTo(wx+ww*0.30-16,wy-wh*0.30); c.lineTo(wx+ww*0.30+16,wy-wh*0.30);
  c.lineTo(wx+ww*0.30+11,wy-wh*0.30+20); c.lineTo(wx+ww*0.30-11,wy-wh*0.30+20);
  c.closePath(); c.fill();
  for(var pl=0;pl<7;pl++){
    var pa2=pl/7*6.2832;
    leafShape(c,wx+ww*0.30+Math.cos(pa2)*17,wy-wh*0.30+Math.sin(pa2)*9-4,
      11,pa2+1.57,pl%2?'#6a9a5b':'#8fbc72',0.9);
  }
  c.fillStyle='rgba(150,100,60,.55)';
  c.fillRect(wx-ww/2-8,wy+wh/2,ww+16,7);
  var p=pts('cf',6,151);
  p.forEach(function(q){ glow(c,q[0]*w,(0.4+q[1]*0.55)*h,90+q[2]*100,'#e8c9a0',0.20); });
  rise(c,w,h,t,6,152,function(x,y,q){
    c.save(); c.globalAlpha=0.12; c.strokeStyle='#b07a45'; c.lineWidth=3;
    c.beginPath(); c.moveTo(x,y);
    c.bezierCurveTo(x-9,y-16,x+9,y-30,x,y-46-q[2]*22); c.stroke(); c.restore();
  });
},
pixel_arcade: function (c,w,h,t) {
  grad(c,w,h,[[0,'#10103c'],[1,'#0a0a2e']]);
  var p=pts('px',40,161), cols=['#ff4fa3','#2ee6e6','#ffe94f','#ffffff'];
  p.forEach(function(q,i){
    if (Math.sin(t*2.4+i*2.1)>-0.35){ c.fillStyle=cols[i%4];
      var s=3+Math.floor(q[2]*3)*3, x=Math.floor(q[0]*w/6)*6, y=Math.floor(q[1]*h*0.8/6)*6;
      c.fillRect(x,y,s,s); }
  });
  /* pixel clouds */
  var cp=pts('pc',5,162);
  cp.forEach(function(q){
    var x=((q[0]+t*0.008)%1.2-0.1)*w, y=(0.08+q[1]*0.3)*h, s=9;
    c.fillStyle='rgba(160,220,255,.8)';
    [[0,1,6,2],[1,0,4,1],[2,-1,2,1]].forEach(function(r){ c.fillRect(x+r[0]*s,y+r[1]*s,r[2]*s,r[3]*s); });
  });
  rise(c,w,h,t,7,163,function(x,y,q,tt){
    var s=4+q[2]*4, hop=Math.abs(Math.sin(tt*3+q[3]*9))*6;
    c.fillStyle='#ff4fa3';
    [[1,0],[3,0],[0,1],[1,1],[2,1],[3,1],[4,1],[1,2],[2,2],[3,2],[2,3]].forEach(function(r){
      c.fillRect(x+r[0]*s,y-hop+r[1]*s,s-1,s-1); });
  });
  /* grass strip */
  c.fillStyle='#2ea84f'; c.fillRect(0,h-16,w,16);
  c.fillStyle='#3ddc6e';
  var gp=pts('pg',60,164);
  gp.forEach(function(q){ c.fillRect(q[0]*w,h-16-4-Math.floor(q[2]*3)*4,5,6+Math.floor(q[2]*3)*4); });
},
v8_engine: function (c,w,h,t,playing) {
  grad(c,w,h,[[0,'#23242a'],[0.6,'#17181c'],[1,'#0e0f12']]);
  c.strokeStyle='rgba(255,255,255,.028)'; c.lineWidth=1;
  for (var y=0;y<h;y+=5){ c.beginPath(); c.moveTo(0,y); c.lineTo(w,y); c.stroke(); }
  glow(c,w/2,h*0.34,Math.min(w,h)*0.55,'#e63b2e',0.13+0.04*Math.sin(t*3));
  /* big ghost tachometer dial behind the content */
  var tcx=w/2, tcy=h*0.36, tR=Math.min(w,h)*0.42;
  c.strokeStyle='rgba(201,204,212,.20)'; c.lineWidth=3;
  c.beginPath(); c.arc(tcx,tcy,tR,0,6.2832); c.stroke();
  c.strokeStyle='rgba(230,59,46,.45)'; c.lineWidth=7; c.lineCap='round';
  c.beginPath(); c.arc(tcx,tcy,tR,Math.PI*1.55,Math.PI*2.05); c.stroke();
  for(var ti=0;ti<=8;ti++){
    var ta=Math.PI*0.75+ti/8*Math.PI*1.5;
    c.strokeStyle=ti>=6?'rgba(255,106,90,.75)':'rgba(232,234,240,.5)';
    c.lineWidth=ti%2?2.4:4.4;
    c.beginPath();
    c.moveTo(tcx+Math.cos(ta)*tR*0.90,tcy+Math.sin(ta)*tR*0.90);
    c.lineTo(tcx+Math.cos(ta)*tR*0.99,tcy+Math.sin(ta)*tR*0.99); c.stroke();
    c.fillStyle=ti>=6?'rgba(255,106,90,.8)':'rgba(232,234,240,.55)';
    c.font='800 '+Math.round(tR*0.14)+'px system-ui,sans-serif';
    c.textAlign='center'; c.textBaseline='middle';
    c.fillText(String(ti),tcx+Math.cos(ta)*tR*0.79,tcy+Math.sin(ta)*tR*0.79);
  }
  var revA=Math.PI*0.75+(0.42+0.34*Math.abs(Math.sin(t*2.2)*Math.sin(t*0.8)))*Math.PI*1.5;
  c.strokeStyle='rgba(230,59,46,.8)'; c.lineWidth=5;
  c.beginPath(); c.moveTo(tcx-Math.cos(revA)*tR*0.12,tcy-Math.sin(revA)*tR*0.12);
  c.lineTo(tcx+Math.cos(revA)*tR*0.86,tcy+Math.sin(revA)*tR*0.86); c.stroke();
  circle(c,tcx,tcy,tR*0.07,'rgba(201,204,212,.85)');
  /* pistons pumping along the bottom */
  var n=8, bw=w/n;
  for (var i=0;i<n;i++){
    var ph=(i%2?Math.PI:0)+t*(playing?7:2.2);
    var lift=(Math.sin(ph)*0.5+0.5)*h*0.045, x=i*bw+bw/2, base=h*0.99;
    var g=c.createLinearGradient(x-bw*0.3,0,x+bw*0.3,0);
    g.addColorStop(0,'#5a5e68'); g.addColorStop(0.5,'#c9ccd4'); g.addColorStop(1,'#4a4e58');
    c.fillStyle=g; c.fillRect(x-bw*0.3,base-h*0.09-lift,bw*0.6,h*0.035);
    c.strokeStyle='#8a8e98'; c.lineWidth=6;
    c.beginPath(); c.moveTo(x,base-h*0.055-lift); c.lineTo(x+Math.sin(ph)*bw*0.16,base); c.stroke();
  }
  /* exhaust flames */
  [0.16,0.84].forEach(function(fx,k){
    for (var j=0;j<5;j++){
      var fl=0.5+0.5*Math.sin(t*(playing?16:6)+j*1.9+k*4);
      var x=w*fx+(j-3)*7, y=h*0.965;
      var g2=c.createRadialGradient(x,y,0,x,y,16+fl*22);
      g2.addColorStop(0,'rgba(255,220,150,.9)'); g2.addColorStop(0.5,'rgba(242,120,40,.55)'); g2.addColorStop(1,'rgba(230,59,46,0)');
      c.fillStyle=g2; c.beginPath(); c.ellipse(x,y-8-fl*12,9+fl*7,16+fl*22,0,0,6.2832); c.fill();
    }
  });
},
command_center: function (c,w,h,t) {
  grad(c,w,h,[[0,'#0e1a20'],[1,'#081114']]);
  c.strokeStyle='rgba(53,208,245,.055)'; c.lineWidth=1;
  for (var x=0;x<w;x+=44){ c.beginPath(); c.moveTo(x,0); c.lineTo(x,h); c.stroke(); }
  for (var y=0;y<h;y+=44){ c.beginPath(); c.moveTo(0,y); c.lineTo(w,y); c.stroke(); }
  /* radar */
  var cx=w*0.5, cy=h*0.30, R=Math.min(w,h)*0.30;
  c.strokeStyle='rgba(61,220,132,.5)';
  [1,0.66,0.33].forEach(function(f){ c.beginPath(); c.arc(cx,cy,R*f,0,6.2832); c.stroke(); });
  c.beginPath(); c.moveTo(cx-R,cy); c.lineTo(cx+R,cy); c.moveTo(cx,cy-R); c.lineTo(cx,cy+R); c.stroke();
  var a=t*0.9;
  var g=c.createConicGradient ? c.createConicGradient(a,cx,cy) : null;
  if (g){ g.addColorStop(0,'rgba(61,220,132,.5)'); g.addColorStop(0.14,'rgba(61,220,132,0)'); g.addColorStop(1,'rgba(61,220,132,0)');
    c.fillStyle=g; c.beginPath(); c.arc(cx,cy,R,0,6.2832); c.fill(); }
  c.strokeStyle='#3ddc84'; c.lineWidth=2;
  c.beginPath(); c.moveTo(cx,cy); c.lineTo(cx+Math.cos(a)*R,cy+Math.sin(a)*R); c.stroke();
  var bp=pts('blip',9,171);
  bp.forEach(function(q,i){
    var ba=q[3]*6.2832, br=R*(0.25+q[2]*0.7);
    var age=((a-ba)%6.2832+6.2832)%6.2832, al=Math.max(0,1-age/3.2);
    if (al>0.03){ c.globalAlpha=al; circle(c,cx+Math.cos(ba)*br,cy+Math.sin(ba)*br,3.4,'#3ddc84'); c.globalAlpha=1; }
  });
  /* monitor panels at the edges with scrolling readouts */
  [-1,1].forEach(function(side){
    var mx2=side<0? w*0.035 : w*0.815, mw=w*0.15;
    [0.16,0.44].forEach(function(fy,pi){
      var my=h*fy, mh=h*0.20;
      c.fillStyle='rgba(18,32,39,.75)'; c.fillRect(mx2,my,mw,mh);
      c.strokeStyle='rgba(53,208,245,.4)'; c.lineWidth=1.6; c.strokeRect(mx2,my,mw,mh);
      for(var li=0;li<6;li++){
        var lw2=mw*(0.35+0.55*Math.abs(Math.sin(t*1.3+li*2.1+pi*3+side)));
        c.fillStyle=li%3?'rgba(61,220,132,.55)':'rgba(242,169,59,.6)';
        c.fillRect(mx2+7,my+12+li*(mh-20)/6,lw2-14,4);
      }
    });
  });
  /* dotted world-ish band + status lights + waveform */
  var wp=pts('world',140,172);
  wp.forEach(function(q){
    var land=Math.sin(q[0]*22)*Math.cos(q[1]*14)+Math.sin(q[0]*7+2)>0.25;
    if (land){ c.fillStyle='rgba(61,220,132,.34)'; c.fillRect(q[0]*w,h*0.62+q[1]*h*0.14,2.4,2.4); }
  });
  c.strokeStyle='rgba(53,208,245,.5)'; c.lineWidth=2; c.beginPath();
  for (var x2=0;x2<=w;x2+=8){
    var y2=h*0.86+Math.sin(x2*0.05+t*4)*7*Math.sin(x2*0.008+t);
    x2===0?c.moveTo(x2,y2):c.lineTo(x2,y2);
  }
  c.stroke();
  for (var i2=0;i2<6;i2++){
    var on=Math.sin(t*2.4+i2*1.9)>0;
    circle(c,w*0.08+i2*26,h*0.93,4, on?['#3ddc84','#35d0f5','#f2a93b'][i2%3]:'rgba(255,255,255,.14)');
  }
},
aqua: function (c,w,h,t) {
  grad(c,w,h,[[0,'#f2f7fc'],[0.6,'#e8eef4'],[1,'#d7e6f5']]);
  c.strokeStyle='rgba(120,160,200,.12)'; c.lineWidth=1;
  for (var x=0;x<w;x+=7){ c.beginPath(); c.moveTo(x,0); c.lineTo(x,h); c.stroke(); }
  var p=pts('aq',5,181);
  p.forEach(function(q,i){
    var x=q[0]*w+Math.sin(t*0.2+i*2)*22, y=q[1]*h;
    var r=30+q[2]*54;
    var g=c.createRadialGradient(x-r*0.35,y-r*0.4,r*0.1,x,y,r);
    g.addColorStop(0,'rgba(255,255,255,.8)'); g.addColorStop(0.35,'rgba(126,211,247,.38)');
    g.addColorStop(0.8,'rgba(46,155,230,.24)'); g.addColorStop(1,'rgba(46,155,230,.05)');
    c.fillStyle=g; c.beginPath(); c.arc(x,y,r,0,6.2832); c.fill();
  });
  rise(c,w,h,t,13,182,function(x,y,q){ bubble(c,x,y,3+q[2]*8,'rgba(90,170,230,.65)'); });
  /* shimmer sweep */
  var sx=((t*0.07)%1.5-0.25)*w;
  var sg=c.createLinearGradient(sx-90,0,sx+90,0);
  sg.addColorStop(0,'rgba(255,255,255,0)'); sg.addColorStop(0.5,'rgba(255,255,255,.17)'); sg.addColorStop(1,'rgba(255,255,255,0)');
  c.fillStyle=sg; c.save(); c.translate(w/2,h/2); c.rotate(0.35); c.fillRect(-w,-h,w*2,h*2); c.restore();
},
metro: function (c,w,h,t) {
  grad(c,w,h,[[0,'#141419'],[1,'#0c0c10']]);
  var cols=['#00a8e8','#e83e8c','#8bc34a','#ff9800','#7c4dff','#00bfa5'];
  /* aligned live-tile grid, flipping in turn — flat and orderly */
  var gap=10, ts=(w-gap*5)/4;
  for(var row=0;row<7;row++)for(var colI=0;colI<4;colI++){
    var i=row*4+colI;
    var x=gap+colI*(ts+gap), y=h*0.10+row*(ts+gap);
    if(y>h-ts*0.4) continue;
    var flip=Math.abs(Math.sin(t*0.55+i*1.37));
    c.save(); c.globalAlpha=0.16+0.20*flip; c.fillStyle=cols[i%6];
    c.fillRect(x+ts*(1-flip)/2,y,ts*flip,ts); c.restore();
  }
  c.fillStyle='rgba(255,255,255,.07)';
  c.font='800 '+Math.round(Math.min(w,h)*0.34)+'px system-ui,sans-serif';
  c.textAlign='left'; c.fillText('music',w*0.04,h*0.3);
},
aurora: function (c,w,h,t) {
  grad(c,w,h,[[0,'#0d2033'],[0.55,'#0a1622'],[1,'#060f18']]);
  stars(c,w,h*0.75,t,92,'#eafff5',201);
  auroraRibbons(c,w,h,t,['#3ddc9e','#35d0f5','#9b6bff','#3ddc9e'],h*0.30,h*0.065);
  mountains(c,w,h,h*0.99,h*0.2,'#08131d',202,false);
  var tp=pts('ap',20,203);
  tp.forEach(function(q){ pine(c,q[0]*w,h*(0.95+q[1]*0.05),33+q[2]*46,'rgba(4,14,10,.78)'); });
},
mountain_river: function (c,w,h,t) {
  grad(c,w,h,[[0,'#bfe6f7'],[0.4,'#dff2f7'],[0.7,'#cdeeda'],[1,'#a8dcc8']]);
  /* sunset band */
  var g=c.createLinearGradient(0,h*0.1,0,h*0.52);
  g.addColorStop(0,'rgba(255,170,140,0)'); g.addColorStop(0.75,'rgba(255,150,130,.38)'); g.addColorStop(1,'rgba(255,190,140,0)');
  c.fillStyle=g; c.fillRect(0,h*0.1,w,h*0.42);
  glow(c,w*0.5,h*0.42,Math.min(w,h)*0.34,'#ffb98a',0.55);
  circle(c,w*0.5,h*0.42,Math.min(w,h)*0.11,'rgba(255,214,170,.95)');
  mountains(c,w,h,h*0.68,h*0.24,'#8fb4d2',211,true);
  mountains(c,w,h,h*0.82,h*0.20,'#56879a',212,true);
  /* pine banks */
  var tp=pts('mr',30,213);
  tp.forEach(function(q){
    var side=q[3]>0.5, x=side? q[0]*w*0.3 : w-q[0]*w*0.3;
    pine(c,x,h*(0.76+q[1]*0.22),30+q[2]*42,'rgba(23,69,52,.72)');
  });
  /* river */
  c.beginPath();
  c.moveTo(w*0.44,h*0.66);
  c.bezierCurveTo(w*0.56,h*0.78,w*0.34,h*0.86,w*0.4,h);
  c.lineTo(w*0.66,h);
  c.bezierCurveTo(w*0.6,h*0.86,w*0.66,h*0.76,w*0.56,h*0.66);
  c.closePath();
  var rg=c.createLinearGradient(0,h*0.66,0,h);
  rg.addColorStop(0,'#7fe3e8'); rg.addColorStop(1,'#12a5b4');
  c.fillStyle=rg; c.fill();
  /* caustics */
  c.save(); c.clip();
  c.strokeStyle='rgba(255,255,255,.45)'; c.lineWidth=1.6;
  var cp=pts('ca',17,214);
  cp.forEach(function(q,i){
    var y=h*0.68+((q[1]+t*0.045)%1)*h*0.32, x=w*(0.4+q[0]*0.24)+Math.sin(t*1.4+i)*7;
    c.beginPath(); c.ellipse(x,y,12+q[2]*22,3.4+q[2]*3,0,0,6.2832); c.stroke();
  });
  c.restore();
  /* mist */
  var mp=pts('mist',6,215);
  mp.forEach(function(q,i){
    var x=((q[0]+t*0.008)%1.25-0.12)*w;
    cloud(c,x,h*(0.6+q[1]*0.18),34+q[2]*30,'#ffffff',0.42);
  });
},
on_the_moon: function (c,w,h,t) {
  grad(c,w,h,[[0,'#050508'],[0.62,'#0a0a0e'],[1,'#14141a']]);
  stars(c,w,h*0.62,t,102,'#ffffff',221);
  earthBall(c,w*0.72,h*0.2,Math.min(w,h)*0.13,t);
  /* lunar surface */
  c.fillStyle='#3a3a42'; c.beginPath(); c.moveTo(0,h);
  for (var x=0;x<=w;x+=16) c.lineTo(x,h*0.8+Math.sin(x/w*7+1)*h*0.025+Math.sin(x/w*17)*h*0.01);
  c.lineTo(w,h); c.closePath(); c.fill();
  c.fillStyle='#2c2c33'; c.beginPath(); c.moveTo(0,h);
  for (var x2=0;x2<=w;x2+=16) c.lineTo(x2,h*0.9+Math.sin(x2/w*5+4)*h*0.02);
  c.lineTo(w,h); c.closePath(); c.fill();
  var cp=pts('crater',18,222);
  cp.forEach(function(q){
    var x=q[0]*w, y=h*(0.82+q[1]*0.16), r=8+q[2]*30;
    c.fillStyle='rgba(0,0,0,.35)'; c.beginPath(); c.ellipse(x,y,r,r*0.34,0,0,6.2832); c.fill();
    c.strokeStyle='rgba(255,255,255,.16)'; c.beginPath(); c.ellipse(x,y-2,r,r*0.34,0,Math.PI,6.2832); c.stroke();
  });
  /* footprints */
  c.fillStyle='rgba(0,0,0,.45)';
  for (var i=0;i<7;i++){
    var fx=w*0.3+i*w*0.055+(i%2?14:-6), fy=h*0.97-i*h*0.016;
    c.save(); c.translate(fx,fy); c.rotate(-0.4);
    c.beginPath(); c.ellipse(0,0,7-i*0.5,11-i*0.8,0,0,6.2832); c.fill(); c.restore();
  }
  /* lander + blinking beacon */
  var lx=w*0.16, ly=h*0.82;
  c.strokeStyle='#c9a84c'; c.lineWidth=3;
  [[-26,20],[26,20],[-14,24],[14,24]].forEach(function(l){
    c.beginPath(); c.moveTo(lx,ly); c.lineTo(lx+l[0],ly+l[1]); c.stroke(); });
  c.fillStyle='#d8b45c'; c.fillRect(lx-20,ly-22,40,24);
  c.fillStyle='#8a6f30'; c.fillRect(lx-20,ly-22,40,7);
  circle(c,lx,ly-30,7,'#e8e8ee');
  if (Math.sin(t*3.2)>0.2) glow(c,lx,ly-42,20,'#ff5040',0.85), circle(c,lx,ly-42,3,'#ff6a5a');
  /* low-gravity dust */
  var dp=pts('dust',26,223);
  dp.forEach(function(q,i){
    var x=(q[0]+Math.sin(t*0.14+i)*0.02)*w, y=(0.55+q[1]*0.4+Math.cos(t*0.18+i*2)*0.015)*h;
    c.globalAlpha=0.24; circle(c,x,y,1.4+q[2]*1.8,'#d8d8e0'); c.globalAlpha=1;
  });
},
moonlight: function (c,w,h,t) {
  grad(c,w,h,[[0,'#1d2147'],[0.6,'#141733'],[1,'#0d1029']]);
  stars(c,w,h,t,72,'#f5f2e8',231);
  moonBall(c,w*0.5,h*0.3,Math.min(w,h)*0.24,t,true);
  var p=pts('ml',5,232);
  p.forEach(function(q,i){
    var x=((q[0]+t*(0.007+q[2]*0.009))%1.3-0.15)*w;
    cloud(c,x,(0.14+q[1]*0.4)*h,34+q[2]*42,'#454b85',0.5);
  });
  mountains(c,w,h,h*1.0,h*0.13,'#0a0d24',233,false);
  var tp=pts('mlp',18,234);
  tp.forEach(function(q){ pine(c,q[0]*w,h*(0.96+q[1]*0.04),31+q[2]*42,'rgba(6,8,26,.85)'); });
}
});

function earthBall(c,x,y,r,t){
  glow(c,x,y,r*2.2,'#4fa8e8',0.5);
  var g=c.createRadialGradient(x-r*0.4,y-r*0.4,r*0.15,x,y,r);
  g.addColorStop(0,'#bfe4ff'); g.addColorStop(0.45,'#4fa8e8'); g.addColorStop(1,'#123a6e');
  circle(c,x,y,r,g);
  c.save(); c.beginPath(); c.arc(x,y,r,0,6.2832); c.clip();
  c.fillStyle='rgba(90,190,120,.85)';
  var p=pts('cont',7,241);
  p.forEach(function(q,i){
    var cx=x+(((q[0]+t*0.006)%1.3)-0.65)*r*2, cy=y+(q[1]-0.5)*r*1.5;
    c.beginPath(); c.ellipse(cx,cy,r*(0.22+q[2]*0.3),r*(0.14+q[3]*0.2),q[3]*3,0,6.2832); c.fill();
  });
  c.fillStyle='rgba(255,255,255,.75)';
  var cp=pts('ecloud',9,242);
  cp.forEach(function(q){
    var cx=x+(((q[0]+t*0.011)%1.3)-0.65)*r*2, cy=y+(q[1]-0.5)*r*1.7;
    c.beginPath(); c.ellipse(cx,cy,r*(0.2+q[2]*0.26),r*0.07,0,0,6.2832); c.fill();
  });
  var sh=c.createLinearGradient(x-r,y,x+r,y);
  sh.addColorStop(0.55,'rgba(0,0,20,0)'); sh.addColorStop(1,'rgba(0,0,20,.55)');
  c.fillStyle=sh; c.fillRect(x-r,y-r,r*2,r*2);
  c.restore();
  c.strokeStyle='rgba(160,215,255,.8)'; c.lineWidth=1.6;
  c.beginPath(); c.arc(x,y,r,0,6.2832); c.stroke();
}
function moonBall(c,x,y,r,t,halo){
  if (halo) glow(c,x,y,r*2.3,'#f2d98c',0.42+0.07*Math.sin(t*0.8));
  var g=c.createRadialGradient(x-r*0.35,y-r*0.35,r*0.2,x,y,r);
  g.addColorStop(0,'#fff8e2'); g.addColorStop(0.7,'#f2e2b0'); g.addColorStop(1,'#d9c48c');
  circle(c,x,y,r,g);
  var p=pts('mcrat',14,251);
  p.forEach(function(q){
    var a=q[3]*6.2832, d=Math.sqrt(q[0])*r*0.82;
    var cx=x+Math.cos(a)*d, cy=y+Math.sin(a)*d, cr=r*(0.05+q[2]*0.13);
    c.fillStyle='rgba(190,165,110,.5)';
    c.beginPath(); c.arc(cx,cy,cr,0,6.2832); c.fill();
    c.strokeStyle='rgba(255,252,235,.6)'; c.lineWidth=1.2;
    c.beginPath(); c.arc(cx,cy,cr,Math.PI*0.9,Math.PI*1.7); c.stroke();
  });
}
function vaporScene(c,w,h,t,playing,full){
  /* Composed like Android (v2.9 player / backdrop): striped sun halos
     the artwork, skyline flanks it, grid highway low, readability
     scrim over the title/seek/controls zone, palms frame the corners
     without crossing the buttons. */
  var stops=[[0,'#2a0a4a'],[0.34,'#8e2a7a'],[0.52,'#4a1160'],[1,'#16042b']];
  grad(c,w,h,stops);
  function skyAt(y){
    var f=Math.max(0,Math.min(1,y/h));
    for (var i=1;i<stops.length;i++){
      if (f<=stops[i][0]){
        var a=hexRgb(stops[i-1][1]), b=hexRgb(stops[i][1]);
        var u=(f-stops[i-1][0])/(stops[i][0]-stops[i-1][0]);
        return 'rgb('+a.map(function(v,k){return Math.round(v+(b[k]-v)*u);}).join(',')+')';
      }
    }
    return stops[stops.length-1][1];
  }
  var horizon=full? h*0.38 : h*0.70;
  var sp=pts('vstars',42,131);
  sp.forEach(function(q,i){
    var tw=0.3+0.7*(0.5+0.5*Math.sin(t*(1+q[2])+i*2.9));
    c.globalAlpha=0.75*tw;
    circle(c,q[0]*w,q[1]*horizon*0.85,1.1+q[2]*1.4,'#ffffff');
  });
  c.globalAlpha=1;
  var sunR=w*(full?0.21:0.19)*(1+0.015*Math.sin(t*0.8));
  var sunY=full? horizon-w*0.32 : h*0.235;
  stripedSun(c,w/2,sunY,sunR,skyAt);
  if (full){
    /* skyline towers flanking the highway gap */
    var tp=pts('sky',28,261);
    [-1,1].forEach(function(side){
      var edge=w/2+side*w*0.055;
      for (var i=0;i<7;i++){
        var q=tp[i+(side>0?14:0)];
        var bw=w*(0.045+q[0]*0.05);
        var bh=w*(0.16+q[1]*0.30)*(0.55+i*0.11);
        var x=side<0? edge-bw : edge, top=horizon-bh;
        c.fillStyle='#1b0533'; c.fillRect(x,top,bw,bh+2);
        c.strokeStyle=rgba(i%2?'#ff2e9a':'#00e5ff',0.65); c.lineWidth=1.6;
        var ex=side<0? x+bw : x;
        c.beginPath(); c.moveTo(ex,top); c.lineTo(ex,horizon); c.stroke();
        if (bh>w*0.34){
          c.strokeStyle='#1b0533'; c.lineWidth=2.4;
          c.beginPath(); c.moveTo(x+bw/2,top); c.lineTo(x+bw/2,top-w*0.05); c.stroke();
          var blink=Math.sin(t*2.6+i*1.9+side)>0.55?0.9:0.12;
          circle(c,x+bw/2,top-w*0.055,2.6,'rgba(255,46,154,'+blink+')');
        }
        var cols=Math.max(1,Math.min(4,Math.floor(bw/10)));
        var rows=Math.max(2,Math.min(13,Math.floor(bh/12)));
        for (var ci=0;ci<cols;ci++) for (var ri=0;ri<rows;ri++){
          var seed=(i+(side>0?10:0))*100+ci*17+ri;
          var hsh=((Math.sin(seed*127.1)*43758.5453)%1+1)%1;
          if (hsh<0.58) continue;
          c.fillStyle=['rgba(0,229,255,.7)','rgba(255,217,160,.75)','rgba(255,122,194,.7)'][seed%3];
          c.fillRect(x+3+ci*(bw-6)/cols, top+5+ri*(bh-8)/rows, 2.6, 3.4);
        }
        edge+=side*(bw+w*0.012);
      }
    });
  }
  neonGrid(c,w,h,horizon,t,full?(playing?0.5:0.12):0.16,'#00e5ff','#ff2e9a');
  if (full){
    /* highway edge lines converging on the vanishing point */
    [-1,1].forEach(function(side){
      c.lineCap='round';
      c.strokeStyle='rgba(255,46,154,.30)'; c.lineWidth=7;
      c.beginPath(); c.moveTo(w/2+side*w*0.012,horizon);
      c.lineTo(w/2+side*w*0.44,h); c.stroke();
      c.strokeStyle='rgba(255,46,154,.85)'; c.lineWidth=2.4;
      c.beginPath(); c.moveTo(w/2+side*w*0.012,horizon);
      c.lineTo(w/2+side*w*0.44,h); c.stroke();
    });
    /* readability scrim: title, seek and controls sit on the grid */
    var sg=c.createLinearGradient(0,h*0.24,0,h);
    sg.addColorStop(0,'rgba(22,4,43,0)');
    sg.addColorStop(0.40,'rgba(22,4,43,.42)');
    sg.addColorStop(1,'rgba(22,4,43,.60)');
    c.fillStyle=sg; c.fillRect(0,h*0.24,w,h*0.76);
    /* speed streaks rushing past at the edges */
    var stp=pts('vstreak',8,262);
    stp.forEach(function(q,i){
      var u=(t*(playing?0.9:0.3)*(0.9+q[2]*0.6)+q[1])%1;
      var side=i%2?-1:1;
      var y=horizon+u*u*(h-horizon);
      var x=w/2+side*(w*0.06+u*w*0.42);
      var len=(6+u*30)*0.45;
      c.strokeStyle=rgba(i%3?'#00e5ff':'#ff2e9a',0.45*u); c.lineWidth=2;
      c.beginPath(); c.moveTo(x,y); c.lineTo(x+side*len*0.35,y+len); c.stroke();
    });
    /* lane light trails, kept subtle under the scrim */
    [-0.13,-0.055,0.055,0.13].forEach(function(off,k){
      for (var s2=0;s2<2;s2++){
        var f=((t*(playing?0.55:0.14)+s2/2+k*0.21)%1);
        var y1=horizon+Math.pow(f,2.1)*(h-horizon);
        var y2=horizon+Math.pow(Math.min(1,f+0.045),2.1)*(h-horizon);
        c.strokeStyle=rgba(k%2?'#00e5ff':'#ff78c8',0.7);
        c.lineWidth=1.2+f*2.6; c.lineCap='round';
        c.beginPath();
        c.moveTo(w/2+off*w*(0.25+f*2.4),y1);
        c.lineTo(w/2+off*w*(0.25+Math.min(1,f+0.045)*2.4),y2);
        c.stroke();
      }
    });
    palm(c,w*0.012,h*1.01,w*0.46,0.5,'#12031f','rgba(0,229,255,.55)',t);
    palm(c,w*0.988,h*1.01,w*0.46,-0.5,'#12031f','rgba(255,46,154,.55)',t);
  } else {
    palm(c,w*0.015,h*0.72,h*0.30,0.55,'#1b0533','rgba(0,229,255,.5)',t);
    palm(c,w*0.985,h*0.72,h*0.30,-0.55,'#1b0533','rgba(255,46,154,.5)',t);
    /* calm the grid behind home content */
    var bg=c.createLinearGradient(0,h*0.55,0,h);
    bg.addColorStop(0,'rgba(22,4,43,0)'); bg.addColorStop(1,'rgba(22,4,43,.38)');
    c.fillStyle=bg; c.fillRect(0,h*0.55,w,h*0.45);
  }
}

/* ---------- player scenes: draw(ctx,w,h,t,playing,art,progress) ----------
   art = {x,y,s} artwork square (already rendered as <img> above canvas). */
function ecgPath(c,x,y,w2,amp,t){
  c.beginPath();
  for (var i=0;i<=60;i++){
    var f=i/60, ph=(f*3 - t*0.55)%1;
    var v=0;
    if (ph>0.42&&ph<0.47) v=-0.35; else if (ph>=0.47&&ph<0.52) v=1;
    else if (ph>=0.52&&ph<0.57) v=-0.55; else if (ph>=0.68&&ph<0.8) v=0.28*Math.sin((ph-0.68)/0.12*Math.PI);
    var px=x+f*w2, py=y-v*amp;
    i===0?c.moveTo(px,py):c.lineTo(px,py);
  }
}
var SCENES = {
vinyl: function(c,w,h,t,playing,art){
  var cx=art.x+art.s/2, cy=art.y+art.s/2, R=art.s*0.66;
  circle(c,cx,cy,R,'#141216');
  for (var i=0;i<7;i++){ c.strokeStyle='rgba(255,255,255,'+(0.05+0.03*Math.sin(t*2+i))+')';
    c.lineWidth=1.4; c.beginPath(); c.arc(cx,cy,R*(0.55+i*0.065),0,6.2832); c.stroke(); }
  var a=playing?t*1.9:0.6;
  c.save(); c.globalAlpha=0.12; c.fillStyle='#fff';
  c.beginPath(); c.moveTo(cx,cy); c.arc(cx,cy,R,a,a+0.42); c.closePath(); c.fill(); c.restore();
  c.strokeStyle='rgba(255,255,255,.22)'; c.lineWidth=2;
  c.beginPath(); c.arc(cx,cy,R-1,Math.PI*1.05,Math.PI*1.75); c.stroke();
  /* tonearm resting on the record */
  var pivX=cx+R*0.98, pivY=cy-R*0.92;
  var armA=playing? 2.25+0.10*Math.sin(t*0.24) : 2.05;
  var tipX=pivX+Math.cos(armA)*R*1.02, tipY=pivY+Math.sin(armA)*R*1.02;
  c.strokeStyle='#c9ccd4'; c.lineWidth=6; c.lineCap='round';
  c.beginPath(); c.moveTo(pivX,pivY); c.lineTo(tipX,tipY); c.stroke();
  c.strokeStyle='#8a8e98'; c.lineWidth=2.4;
  c.beginPath(); c.moveTo(pivX,pivY); c.lineTo(tipX,tipY); c.stroke();
  circle(c,pivX,pivY,15,'#3a3d45'); circle(c,pivX,pivY,8,'#c9ccd4');
  c.save(); c.translate(tipX,tipY); c.rotate(armA+0.5);
  c.fillStyle='#e63b2e'; roundRect(c,-6,-9,20,15,4); c.fill(); c.restore();
},
square: function(c,w,h,t,playing,art){
  glow(c,art.x+art.s/2,art.y+art.s/2,art.s*0.85,'#ffffff',0.10+0.04*Math.sin(t*1.6));
},
tva_monitor: function(c,w,h,t,playing,art){
  /* hanging CRT monitor frame + ECG line with riding ball */
  var x=art.x-16,y=art.y-16,s=art.s+32;
  c.strokeStyle='#2e1a0d'; c.lineWidth=7;
  c.beginPath(); c.moveTo(w/2,0); c.lineTo(w/2,y); c.stroke();
  c.fillStyle='#241407'; roundRect(c,x,y,s,s+54,18); c.fill();
  c.strokeStyle='#e8712a'; c.lineWidth=3; roundRect(c,x,y,s,s+54,18); c.stroke();
  c.save(); c.globalAlpha=0.08; c.fillStyle='#9fe8b0';
  for (var ly=art.y;ly<art.y+art.s;ly+=5) c.fillRect(art.x,ly,art.s,1.6);
  c.restore();
  [[x+12,y+12],[x+s-12,y+12]].forEach(function(k){
    circle(c,k[0],k[1],8,'#5a3a22'); circle(c,k[0]-2,k[1]-2,3,'#c8a882'); });
  var ey=y+s+27;
  c.strokeStyle='#7dff9a'; c.lineWidth=2.6; ecgPath(c,x+16,ey,s-32,17,t); c.stroke();
  var f=((t*0.55)%1), bx=x+16+f*(s-32);
  glow(c,bx,ey,20,'#7dff9a',0.8); circle(c,bx,ey,5,'#d8ffe0');
},
tva_tempad: function(c,w,h,t,playing,art){
  var x=art.x-18,y=art.y-34,s=art.s+36;
  c.fillStyle='#3d2c17'; roundRect(c,x,y,s,s+92,14); c.fill();
  c.strokeStyle='#c8a882'; c.lineWidth=2.4; roundRect(c,x,y,s,s+92,14); c.stroke();
  c.fillStyle='#e8712a'; c.font='700 15px Georgia,serif'; c.textAlign='center';
  c.fillText('T V A   •   1 9 7 3',w/2,y+23);
  [[x+12,y+12],[x+s-12,y+12],[x+12,y+s+80],[x+s-12,y+s+80]].forEach(function(k){
    circle(c,k[0],k[1],5,'#8a6f4d');
    c.strokeStyle='#4a3820'; c.lineWidth=1.6;
    c.beginPath(); c.moveTo(k[0]-3.4,k[1]); c.lineTo(k[0]+3.4,k[1]); c.stroke(); });
  /* spectrum bars with ball riding the tops */
  var n=18, bw=(s-36)/n, base=y+s+74;
  for (var i=0;i<n;i++){
    var v=playing? (0.3+0.7*Math.abs(Math.sin(t*3.4+i*1.31)*Math.sin(t*1.3+i))) : 0.16;
    var bh=6+v*34;
    c.fillStyle=i%3?'#a8b86a':'#e8712a';
    c.fillRect(x+18+i*bw+1.5,base-bh,bw-3,bh);
  }
  var f=((t*0.4)%1), bi=Math.min(n-1,Math.floor(f*n));
  var bv=playing?(0.3+0.7*Math.abs(Math.sin(t*3.4+bi*1.31)*Math.sin(t*1.3+bi))):0.16;
  glow(c,x+18+bi*bw+bw/2,base-8-bv*34,18,'#f5e6c8',0.85);
  circle(c,x+18+bi*bw+bw/2,base-8-bv*34,5,'#fff6dc');
},
ocean_bubble: function(c,w,h,t,playing,art){
  var cx=art.x+art.s/2, cy=art.y+art.s/2, R=art.s*0.62;
  var g=c.createRadialGradient(cx-R*0.4,cy-R*0.45,R*0.1,cx,cy,R);
  g.addColorStop(0,'rgba(255,255,255,.26)'); g.addColorStop(0.7,'rgba(120,220,245,.10)'); g.addColorStop(1,'rgba(60,180,230,.30)');
  circle(c,cx,cy,R,g);
  c.strokeStyle='rgba(190,245,255,.85)'; c.lineWidth=2.4;
  c.beginPath(); c.arc(cx,cy,R,0,6.2832); c.stroke();
  c.save(); c.globalAlpha=0.8; c.fillStyle='#fff';
  c.beginPath(); c.ellipse(cx-R*0.42,cy-R*0.5,R*0.2,R*0.1,-0.7,0,6.2832); c.fill(); c.restore();
  rise(c,w,h,t,15,301,function(x,y,q){ bubble(c,x,y,2.5+q[2]*7,'rgba(190,240,255,.75)'); });
  for (var k=0;k<3;k++){
    c.save(); c.globalAlpha=0.13; c.fillStyle='#5eead4'; c.beginPath(); c.moveTo(0,h);
    for (var x=0;x<=w;x+=12) c.lineTo(x,h*(0.86+k*0.05)+Math.sin(x/w*6.3+t*(0.8+k*0.3)+k*2)*13);
    c.lineTo(w,h); c.closePath(); c.fill(); c.restore();
  }
},
snow_globe: function(c,w,h,t,playing,art){
  var cx=art.x+art.s/2, cy=art.y+art.s/2, R=art.s*0.60;
  c.save(); c.beginPath(); c.arc(cx,cy,R,0,6.2832); c.clip();
  auroraRibbons(c,w,art.y+art.s,t,['#3ddc9e','#38bdf8','#9b6bff'],art.y+art.s*0.34,art.s*0.05);
  var tp=pts('sgp',12,311);
  tp.forEach(function(q){ pine(c,art.x+q[0]*art.s,art.y+art.s*(0.9+q[1]*0.09),26+q[2]*38,'rgba(23,50,79,.8)'); });
  fall(c,art.s,art.s,t,38,312,function(x,y,q){
    c.globalAlpha=0.55+q[3]*0.45; circle(c,art.x+x,art.y+y,1+q[2]*2.4,'#fff'); c.globalAlpha=1; });
  c.fillStyle='rgba(255,255,255,.9)';
  c.beginPath(); c.ellipse(cx,cy+R*0.94,R*0.96,R*0.24,0,0,6.2832); c.fill();
  c.restore();
  c.strokeStyle='rgba(255,255,255,.9)'; c.lineWidth=3;
  c.beginPath(); c.arc(cx,cy,R,0,6.2832); c.stroke();
  c.save(); c.globalAlpha=0.75; c.fillStyle='#fff';
  c.beginPath(); c.ellipse(cx-R*0.45,cy-R*0.55,R*0.2,R*0.09,-0.7,0,6.2832); c.fill(); c.restore();
  /* base */
  var bg=c.createLinearGradient(0,cy+R*0.82,0,cy+R*1.14);
  bg.addColorStop(0,'#9a6a3e'); bg.addColorStop(1,'#5a3a20');
  c.fillStyle=bg;
  c.beginPath();
  c.moveTo(cx-R*0.52,cy+R*0.84); c.lineTo(cx+R*0.52,cy+R*0.84);
  c.lineTo(cx+R*0.62,cy+R*1.12); c.lineTo(cx-R*0.62,cy+R*1.12);
  c.closePath(); c.fill();
  c.fillStyle='rgba(255,255,255,.28)';
  c.fillRect(cx-R*0.52,cy+R*0.84,R*1.04,6);
  /* brass plaque */
  c.fillStyle='#c9a85c'; roundRect(c,cx-R*0.20,cy+R*0.94,R*0.40,R*0.11,5); c.fill();
  c.fillStyle='rgba(90,58,32,.8)';
  c.fillRect(cx-R*0.13,cy+R*0.985,R*0.26,3);
},
nature_wreath: function(c,w,h,t,playing,art){
  var cx=art.x+art.s/2, cy=art.y+art.s/2, R=art.s*0.60;
  for (var i=0;i<38;i++){
    var a=i/38*6.2832 + Math.sin(t*0.7+i)*0.02;
    var x=cx+Math.cos(a)*R, y=cy+Math.sin(a)*R;
    leafShape(c,x,y,19,a+1.25+Math.sin(t+i*1.7)*0.14,
      i%3?'#5da85e':'#8fbc72',0.95);
    if (i%6===0){
      circle(c,cx+Math.cos(a)*(R+15),cy+Math.sin(a)*(R+15),5,'#e4572e');
      circle(c,cx+Math.cos(a)*(R+15)-1.6,cy+Math.sin(a)*(R+15)-1.6,1.8,'#ffb37a');
    }
  }
},
cloud_rest: function(c,w,h,t,playing,art){
  var cx=art.x+art.s/2;
  cloud(c,cx,art.y+art.s+8,art.s*0.32,'#ffffff',0.92);
  cloud(c,cx-art.s*0.3,art.y+art.s+20,art.s*0.22,'#ffffff',0.9);
  cloud(c,cx+art.s*0.3,art.y+art.s+20,art.s*0.22,'#ffffff',0.9);
  var p=pts('cr',4,321);
  p.forEach(function(q,i){
    var x=((q[0]+t*0.01)%1.25-0.12)*w;
    cloud(c,x,(0.1+q[1]*0.7)*h,24+q[2]*32,'#ffffff',0.55);
  });
},
frutiger_aquarium: function(c,w,h,t,playing,art){
  /* full tank: water, light rays, plants, fish school, bubbles, sand */
  var g=c.createLinearGradient(0,0,0,h);
  g.addColorStop(0,'rgba(140,225,250,.88)'); g.addColorStop(0.55,'rgba(70,190,230,.88)'); g.addColorStop(1,'rgba(30,140,200,.92)');
  c.fillStyle=g; c.fillRect(0,0,w,h);
  for (var i=0;i<5;i++){
    var x=w*(0.12+i*0.19)+Math.sin(t*0.4+i*2)*16;
    var rg=c.createLinearGradient(x,0,x+70,h*0.8);
    rg.addColorStop(0,'rgba(255,255,255,.22)'); rg.addColorStop(1,'rgba(255,255,255,0)');
    c.fillStyle=rg; c.beginPath();
    c.moveTo(x,0); c.lineTo(x+44,0); c.lineTo(x+130,h*0.82); c.lineTo(x+40,h*0.82);
    c.closePath(); c.fill();
  }
  /* sand + plants */
  c.fillStyle='#f2e2ae'; c.beginPath(); c.moveTo(0,h);
  for (var x2=0;x2<=w;x2+=16) c.lineTo(x2,h*0.94+Math.sin(x2/w*8)*6);
  c.lineTo(w,h); c.closePath(); c.fill();
  var pp=pts('plant',17,331);
  pp.forEach(function(q){
    var x=q[0]*w, ph2=h*(0.07+q[2]*0.13), sway=Math.sin(t*1.3+q[3]*9)*13;
    c.strokeStyle=q[3]>0.5?'rgba(46,160,80,.9)':'rgba(30,130,90,.9)';
    c.lineWidth=4.4; c.lineCap='round';
    c.beginPath(); c.moveTo(x,h);
    c.quadraticCurveTo(x+sway*0.4,h-ph2*0.55,x+sway,h-ph2); c.stroke();
  });
  /* fish: main cast + silver school, left-to-right, slow when paused */
  var sp=playing?1:0.32, tt=t*sp;
  var cast=[['#ff8a3c','#ff6a1a',30,0.24,0.055],['#3c7bff','#ffd94f',27,0.42,0.042],
            ['#ff5c8a','#ff8fb0',22,0.56,0.066],['#ffd94f','#ff9a3c',20,0.15,0.05],
            ['#7ee08a','#3cb85c',24,0.63,0.038],['#b48cff','#7b5cd6',21,0.34,0.06]];
  cast.forEach(function(f,i){
    var fx=((tt*f[4]+i*0.23)%1.3-0.15)*w;
    var fy=h*f[3]+Math.sin(tt*1.7+i*2.2)*14;
    fish(c,fx,fy,f[2],1,f[0],f[1],tt,i*1.9);
  });
  for (var s2=0;s2<4;s2++){
    var sx=((tt*0.075+0.1)%1.3-0.15)*w - s2*30;
    var sy=h*0.5+Math.sin(tt*2.4+s2*0.9)*10+(s2%2)*17;
    fish(c,sx,sy,12,1,'#dfe9f2','#9fb8cc',tt,s2);
  }
  /* foreground fish */
  [[0.80,0.09,36],[0.12,0.07,30]].forEach(function(fg,i){
    var fx2=((tt*fg[1]+i*0.55)%1.4-0.2)*w;
    fish(c,fx2,h*fg[0]+Math.sin(tt*1.4+i*3)*10,fg[2],1,i?'#ff7a4d':'#4db8e8',i?'#ffb37a':'#2e8fc8',tt,i*2.6);
  });
  rise(c,w,h,t,19,332,function(x,y,q){ bubble(c,x,y,2.5+q[2]*7,'rgba(255,255,255,.85)'); });
  /* glass sheen */
  var sg=c.createLinearGradient(0,0,w,h*0.5);
  sg.addColorStop(0,'rgba(255,255,255,.13)'); sg.addColorStop(0.4,'rgba(255,255,255,0)');
  c.fillStyle=sg; c.fillRect(0,0,w,h);
  /* light scrim so dark title/controls read over the water */
  var ls=c.createLinearGradient(0,h*0.42,0,h);
  ls.addColorStop(0,'rgba(232,251,255,0)'); ls.addColorStop(1,'rgba(232,251,255,.42)');
  c.fillStyle=ls; c.fillRect(0,h*0.42,w,h*0.58);
},
galaxy_planet: function(c,w,h,t,playing,art){
  var cx=art.x+art.s/2, cy=art.y+art.s/2, R=art.s*0.56;
  glow(c,cx,cy,R*2.1,'#b79ced',0.38);
  /* ring behind */
  c.save(); c.translate(cx,cy); c.rotate(-0.32);
  c.strokeStyle='rgba(242,200,121,.9)'; c.lineWidth=R*0.13;
  c.beginPath(); c.ellipse(0,0,R*1.30,R*0.38,0,Math.PI*1.02,Math.PI*1.98); c.stroke();
  c.restore();
  /* orbiting moon */
  var a=t*(playing?0.55:0.22);
  var mx=cx+Math.cos(a)*R*1.48, my=cy+Math.sin(a)*R*0.55;
  if (Math.sin(a)>-0.2){ circle(c,mx,my,R*0.14,'#e8e2f5'); circle(c,mx-R*0.04,my-R*0.03,R*0.045,'#c9bfe0'); }
  /* ring front + travelling glints */
  c.save(); c.translate(cx,cy); c.rotate(-0.32);
  var rg=c.createLinearGradient(-R*1.6,0,R*1.6,0);
  rg.addColorStop(0,'rgba(242,200,121,.25)'); rg.addColorStop(0.5,'#f2c879'); rg.addColorStop(1,'rgba(242,200,121,.25)');
  c.strokeStyle=rg; c.lineWidth=R*0.13;
  c.beginPath(); c.ellipse(0,0,R*1.30,R*0.38,0,Math.PI*0.02,Math.PI*0.98); c.stroke();
  for (var i=0;i<5;i++){
    var ga=(t*0.35+i*0.2)%1, gx=Math.cos(ga*Math.PI)*R*1.30, gy=Math.sin(ga*Math.PI)*R*0.38;
    glow(c,gx,gy,16,'#ffe9b8',0.9); circle(c,gx,gy,2.6,'#fff6dc');
  }
  c.restore();
},
sakura_blossom: function(c,w,h,t,playing,art){
  var cx=art.x+art.s/2, cy=art.y+art.s/2, R=art.s*0.60;
  c.strokeStyle='#6b4238'; c.lineCap='round'; c.lineWidth=8;
  c.beginPath(); c.moveTo(cx-R*1.25,cy-R*1.05);
  c.quadraticCurveTo(cx-R*0.4,cy-R*1.16,cx+R*0.7,cy-R*0.98); c.stroke();
  c.lineWidth=5;
  c.beginPath(); c.moveTo(cx+R*1.25,cy+R*1.0);
  c.quadraticCurveTo(cx+R*0.4,cy+R*1.14,cx-R*0.6,cy+R*1.0); c.stroke();
  var bp=pts('sbl',28,341);
  bp.forEach(function(q,i){
    var a=q[0]*6.2832, rr=R*(1.0+q[2]*0.22);
    var x=cx+Math.cos(a)*rr, y=cy+Math.sin(a)*rr*0.96;
    c.save(); c.globalAlpha=0.92;
    var fr=8+q[1]*11;
    for(var pk=0;pk<5;pk++){
      var pa=pk/5*6.2832+q[3]*3;
      c.fillStyle=i%3?'#f7b8cc':'#fadbe6';
      c.beginPath();
      c.ellipse(x+Math.cos(pa)*fr*0.55,y+Math.sin(pa)*fr*0.55,fr*0.52,fr*0.38,pa,0,6.2832);
      c.fill();
    }
    circle(c,x,y,fr*0.26,'#e88ca8'); c.restore();
  });
  fall(c,w,h,t,17,342,function(x,y,q,tt){
    c.save(); c.translate(x,y); c.rotate(Math.sin(tt+q[3]*9)*1.5);
    c.fillStyle='rgba(244,164,190,.72)';
    c.beginPath(); c.ellipse(0,0,6+q[2]*5,3.6+q[2]*3,0.5,0,6.2832); c.fill(); c.restore();
  });
},
vaporwave_ride: function(c,w,h,t,playing,art){
  vaporScene(c,w,h,t,playing,true);
  /* double neon frame around the artwork (Android VaporwaveRideArt) */
  var pulse=0.75+0.25*Math.sin(t*2.4);
  c.strokeStyle='rgba(255,46,154,'+(0.32*pulse)+')'; c.lineWidth=7;
  roundRect(c,art.x-8,art.y-8,art.s+16,art.s+16,24); c.stroke();
  c.strokeStyle='#ff2e9a'; c.lineWidth=2.4;
  roundRect(c,art.x-5,art.y-5,art.s+10,art.s+10,22); c.stroke();
  c.strokeStyle='rgba(0,229,255,.9)'; c.lineWidth=1.6;
  roundRect(c,art.x-1.5,art.y-1.5,art.s+3,art.s+3,20); c.stroke();
},
rainy_glass: function(c,w,h,t,playing,art){
  /* Art behind a rainy window: lamp glow, window frame, droplets beaded
     in the frame margin and running down the sides, fog under the art.
     (The scene canvas sits behind the <img>, so glass detail lives in
     the margin around the art, not on top of it.) Sparse fine streaks
     only in the art zone — the controls below stay calm. */
  var flicker=0.85+0.15*Math.sin(t*1.3)+0.05*Math.sin(t*4.7);
  glow(c,art.x+art.s*0.92,art.y+art.s*0.94,art.s*0.62,'#f2b25c',0.34*flicker);
  glow(c,art.x+art.s*0.08,art.y+art.s*0.06,art.s*0.4,'#9fb6c9',0.16);
  c.lineCap='round';
  var rp=pts('rgr',22,352);
  rp.forEach(function(q){
    var y=((q[1]+t*(0.5+q[2]*0.4))%1)*(art.y+art.s+36);
    var x=q[0]*w, len=18+q[3]*22;
    c.strokeStyle='rgba(207,226,242,'+(0.10+q[2]*0.10)+')'; c.lineWidth=1.2;
    c.beginPath(); c.moveTo(x,y); c.lineTo(x-len*0.16,y+len); c.stroke();
  });
  /* window frame */
  c.strokeStyle='rgba(28,36,46,.92)'; c.lineWidth=6;
  roundRect(c,art.x-7,art.y-7,art.s+14,art.s+14,24); c.stroke();
  c.strokeStyle='rgba(255,255,255,.20)'; c.lineWidth=1.2;
  roundRect(c,art.x-3.5,art.y-3.5,art.s+7,art.s+7,21); c.stroke();
  /* sill */
  c.fillStyle='rgba(28,36,46,.85)';
  roundRect(c,art.x-14,art.y+art.s+9,art.s+28,7,3.5); c.fill();
  c.fillStyle='rgba(255,255,255,.14)';
  roundRect(c,art.x-14,art.y+art.s+9,art.s+28,2.4,1.2); c.fill();
  /* droplets beaded around the frame margin */
  var dp=pts('rgd',34,351);
  dp.forEach(function(q,i){
    var side=i%4, u=q[0], off=13+q[2]*17;
    var x,y;
    if (side===0){ x=art.x+u*art.s; y=art.y-off; }
    else if (side===1){ x=art.x+u*art.s; y=art.y+art.s+off+8; }
    else if (side===2){ x=art.x-off; y=art.y+u*art.s; }
    else { x=art.x+art.s+off; y=art.y+u*art.s; }
    droplet(c,x,y,2.4+q[3]*3.4,0.5+q[2]*0.45);
  });
  /* droplets running down the side margins, wet trails behind */
  var wp=pts('rgrun',4,353);
  wp.forEach(function(q,i){
    var side=i%2?1:-1;
    var u=(t*(0.06+q[2]*0.05)+q[1])%1;
    var y=art.y+(u*u*0.7+u*0.3)*(art.s+26);
    var x=(side<0? art.x-17-q[0]*12 : art.x+art.s+17+q[0]*12)+Math.sin(u*24+i*3)*2;
    var r=3.6+q[3]*2.2;
    for (var k=1;k<=5;k++){
      var ty=y-k*r*2.6; if (ty<art.y-8) break;
      droplet(c,x,ty,r*(1-k*0.14),0.5-k*0.07);
    }
    droplet(c,x,y,r,0.95);
  });
  /* condensation fog pooling under the window */
  var fg=c.createLinearGradient(0,art.y+art.s+16,0,art.y+art.s+64);
  fg.addColorStop(0,'rgba(220,232,242,.20)'); fg.addColorStop(1,'rgba(220,232,242,0)');
  c.fillStyle=fg; c.fillRect(art.x-16,art.y+art.s+16,art.s+32,48);
},
cafe_cup: function(c,w,h,t,playing,art){
  var cx=art.x+art.s/2, baseY=art.y+art.s+16;
  /* saucer + cup beside/below art */
  c.fillStyle='#fffaf2';
  c.beginPath(); c.ellipse(cx,baseY+34,art.s*0.30,12,0,0,6.2832); c.fill();
  c.strokeStyle='rgba(176,122,69,.5)'; c.lineWidth=2;
  c.beginPath(); c.ellipse(cx,baseY+34,art.s*0.30,12,0,0,6.2832); c.stroke();
  var cupW=art.s*0.37, cupH=art.s*0.24;
  var g=c.createLinearGradient(cx-cupW/2,0,cx+cupW/2,0);
  g.addColorStop(0,'#e8d9c4'); g.addColorStop(0.4,'#fffaf2'); g.addColorStop(1,'#d9c4a4');
  c.fillStyle=g;
  c.beginPath();
  c.moveTo(cx-cupW/2,baseY); c.lineTo(cx+cupW/2,baseY);
  c.quadraticCurveTo(cx+cupW*0.42,baseY+cupH,cx,baseY+cupH);
  c.quadraticCurveTo(cx-cupW*0.42,baseY+cupH,cx-cupW/2,baseY);
  c.fill();
  c.strokeStyle='#d9c4a4'; c.lineWidth=7;
  c.beginPath(); c.arc(cx+cupW/2+9,baseY+cupH*0.45,cupH*0.34,-1.2,1.2); c.stroke();
  c.fillStyle='#8a5a34';
  c.beginPath(); c.ellipse(cx,baseY,cupW/2,9,0,0,6.2832); c.fill();
  c.fillStyle='#e8c9a0';
  c.save(); c.translate(cx,baseY); c.scale(1,0.32);
  heart(c,0,-6,11,'#e8c9a0',0.95); c.restore();
  /* coffee beans on the saucer */
  [[-0.24,30,0.5],[-0.19,38,1.2],[0.23,36,2.2]].forEach(function(bn){
    c.save(); c.translate(cx+bn[0]*art.s,baseY+bn[1]); c.rotate(bn[2]);
    c.fillStyle='#6b4238'; c.beginPath(); c.ellipse(0,0,7,5,0,0,6.2832); c.fill();
    c.strokeStyle='#3d2417'; c.lineWidth=1.6;
    c.beginPath(); c.moveTo(-6,0); c.quadraticCurveTo(0,2.4,6,0); c.stroke();
    c.restore();
  });
  /* steam */
  [-0.16,0,0.16].forEach(function(off,i){
    c.save(); c.globalAlpha=0.55; c.strokeStyle='#b07a45'; c.lineWidth=3.4; c.lineCap='round';
    var sx=cx+off*art.s, ph=t*1.6+i*2.1;
    c.beginPath(); c.moveTo(sx,baseY-8);
    c.bezierCurveTo(sx-11+Math.sin(ph)*6,baseY-30,sx+11+Math.cos(ph)*6,baseY-48,sx+Math.sin(ph*0.8)*8,baseY-70);
    c.stroke(); c.restore();
  });
},
pixel_frame: function(c,w,h,t,playing,art){
  var x=art.x-14,y=art.y-14,s=art.s+28,px=11;
  var cols=['#ff4fa3','#2ee6e6','#ffe94f','#3ddc6e'];
  for (var i=0;i<s/px;i++){
    c.fillStyle=cols[(i+Math.floor(t*0.45))%4];
    c.fillRect(x+i*px,y,px-1.5,px-1.5); c.fillRect(x+i*px,y+s-px,px-1.5,px-1.5);
    c.fillRect(x,y+i*px,px-1.5,px-1.5); c.fillRect(x+s-px,y+i*px,px-1.5,px-1.5);
  }
  /* hopping hero */
  var hx=art.x+art.s*0.5, hy=art.y+art.s+40-Math.abs(Math.sin(t*(playing?5:2)))*15, u=7.4;
  c.fillStyle='#2ea84f'; c.fillRect(art.x-14,art.y+art.s+40+10*u,art.s+28,7);
  c.fillStyle='#3ddc6e';
  for(var gi2=0;gi2<16;gi2++) c.fillRect(art.x-10+gi2*(art.s+20)/16,art.y+art.s+36+10*u,5,6);
  var hero=['.BBBB.','BBBBBB','.SSSS.','SESS ES'.replace(' ',''),'.SSSS.','..OO..','.OOOO.','O.OO.O','.P..P.','PP..PP'];
  var cmap={B:'#3c7bff',S:'#ffd9b0',E:'#222',O:'#ff8a3c',P:'#3a3a6e'};
  hero.forEach(function(row,r){ for (var col=0;col<row.length;col++){
    var ch=row[col]; if (cmap[ch]){ c.fillStyle=cmap[ch]; c.fillRect(hx-3*u+col*u,hy+r*u,u-0.6,u-0.6); } } });
  rise(c,w,h,t,5,361,function(x2,y2,q,tt){
    var s2=4+q[2]*4; c.fillStyle='#ff4fa3';
    [[1,0],[3,0],[0,1],[1,1],[2,1],[3,1],[4,1],[1,2],[2,2],[3,2],[2,3]].forEach(function(r){
      c.fillRect(x2+r[0]*s2,y2+r[1]*s2,s2-1,s2-1); });
  });
},
v8_tach: function(c,w,h,t,playing,art,progress){
  var cx=art.x+art.s/2, cy=art.y+art.s/2, R=art.s*0.60;
  var g=c.createRadialGradient(cx,cy,R*0.7,cx,cy,R*1.06);
  g.addColorStop(0,'rgba(0,0,0,0)'); g.addColorStop(0.8,'#3a3d45'); g.addColorStop(0.92,'#c9ccd4'); g.addColorStop(1,'#555963');
  circle(c,cx,cy,R*1.06,g);
  circle(c,cx,cy,R*0.94,'#141519');
  for (var i=0;i<=8;i++){
    var a=Math.PI*0.75+i/8*Math.PI*1.5;
    var red=i>=6;
    c.strokeStyle=red?'#e63b2e':'#e8eaf0'; c.lineWidth=i%2?2.4:4;
    c.beginPath();
    c.moveTo(cx+Math.cos(a)*R*0.94,cy+Math.sin(a)*R*0.94);
    c.lineTo(cx+Math.cos(a)*R*1.03,cy+Math.sin(a)*R*1.03); c.stroke();
    c.fillStyle=red?'#ff6a5a':'#e8eaf0';
    c.font='800 '+Math.round(R*0.15)+'px system-ui,sans-serif'; c.textAlign='center'; c.textBaseline='middle';
    c.fillText(String(i),cx+Math.cos(a)*R*0.845,cy+Math.sin(a)*R*0.845);
  }
  c.fillStyle='rgba(242,169,59,.9)'; c.font='700 '+Math.round(R*0.11)+'px system-ui,sans-serif';
  c.fillText('RPM ×1000',cx,cy+R*1.16);
  /* needle revs with playback + progress */
  var rev=playing? 0.45+0.4*Math.abs(Math.sin(t*2.6)*Math.sin(t*0.9)) : 0.08;
  var na=Math.PI*0.75+rev*Math.PI*1.5;
  c.strokeStyle='#e63b2e'; c.lineWidth=5; c.lineCap='round';
  c.beginPath(); c.moveTo(cx-Math.cos(na)*R*0.14,cy-Math.sin(na)*R*0.14);
  c.lineTo(cx+Math.cos(na)*R*0.98,cy+Math.sin(na)*R*0.98); c.stroke();
  circle(c,cx,cy,R*0.09,'#c9ccd4'); circle(c,cx,cy,R*0.045,'#33363e');
},
command_hud: function(c,w,h,t,playing,art){
  var cx=art.x+art.s/2, cy=art.y+art.s/2, R=art.s*0.60;
  c.strokeStyle='rgba(53,208,245,.8)'; c.lineWidth=2.4;
  c.beginPath(); c.arc(cx,cy,R,0,6.2832); c.stroke();
  c.strokeStyle='rgba(61,220,132,.6)';
  c.beginPath(); c.arc(cx,cy,R*1.09,t*0.5,t*0.5+4.2); c.stroke();
  c.beginPath(); c.arc(cx,cy,R*1.09,t*0.5+3.4,t*0.5+5.6); c.stroke();
  for (var i=0;i<48;i++){
    var a=i/48*6.2832, len=i%4?5:10;
    c.strokeStyle=i%4?'rgba(53,208,245,.5)':'rgba(53,208,245,.95)'; c.lineWidth=2;
    c.beginPath();
    c.moveTo(cx+Math.cos(a)*(R+6),cy+Math.sin(a)*(R+6));
    c.lineTo(cx+Math.cos(a)*(R+6+len),cy+Math.sin(a)*(R+6+len)); c.stroke();
  }
  var sa=t*1.1;
  var g=c.createConicGradient?c.createConicGradient(sa,cx,cy):null;
  if (g){ g.addColorStop(0,'rgba(61,220,132,.24)'); g.addColorStop(0.12,'rgba(61,220,132,0)'); g.addColorStop(1,'rgba(61,220,132,0)');
    c.fillStyle=g; c.beginPath(); c.arc(cx,cy,R,0,6.2832); c.fill(); }
  /* EQ bars flanking */
  [art.x-34,art.x+art.s+16].forEach(function(bx,side){
    for (var i2=0;i2<9;i2++){
      var v=playing?0.25+0.75*Math.abs(Math.sin(t*4.2+i2*1.4+side*2)) : 0.18;
      var bh=v*art.s*0.5;
      var segs=Math.max(1,Math.floor(bh/13));
      for(var sg2=0;sg2<segs;sg2++){
        c.fillStyle=sg2>segs-3&&i2>5?'#f2a93b':'#3ddc84';
        c.fillRect(bx,art.y+art.s-(sg2+1)*13+3,13,9);
      }
    }
  });
},
aqua_gel: function(c,w,h,t,playing,art){
  var x=art.x-15,y=art.y-15,s=art.s+30;
  var g=c.createLinearGradient(0,y,0,y+s);
  g.addColorStop(0,'rgba(255,255,255,.85)'); g.addColorStop(0.45,'rgba(126,211,247,.45)');
  g.addColorStop(0.55,'rgba(46,155,230,.4)'); g.addColorStop(1,'rgba(46,155,230,.65)');
  c.fillStyle=g; roundRect(c,x,y,s,s,26); c.fill();
  c.strokeStyle='rgba(255,255,255,.9)'; c.lineWidth=2; roundRect(c,x,y,s,s,26); c.stroke();
  c.save(); roundRect(c,x,y,s,s,26); c.clip();
  rise(c,s,s,t,10,371,function(bx,by,q){ bubble(c,x+bx,y+by,2.5+q[2]*6,'rgba(255,255,255,.85)'); });
  var sx=x+(((t*0.09)%1.6)-0.3)*s;
  var sg=c.createLinearGradient(sx-70,0,sx+70,0);
  sg.addColorStop(0,'rgba(255,255,255,0)'); sg.addColorStop(0.5,'rgba(255,255,255,.26)'); sg.addColorStop(1,'rgba(255,255,255,0)');
  c.fillStyle=sg; c.fillRect(x,y,s,s);
  c.fillStyle='rgba(255,255,255,.55)';
  c.beginPath(); c.ellipse(x+s*0.5,y+s*0.09,s*0.42,s*0.07,0,0,6.2832); c.fill();
  c.restore();
  /* dock shelf with bobbing gel orbs */
  var dy=art.y+art.s+40;
  var dg=c.createLinearGradient(0,dy,0,dy+16);
  dg.addColorStop(0,'rgba(255,255,255,.75)'); dg.addColorStop(1,'rgba(150,180,210,.35)');
  c.fillStyle=dg; roundRect(c,w*0.12,dy,w*0.76,15,8); c.fill();
  ['#2e9be6','#5fbf4d','#f27ea9','#f2a93b','#7b5cd6'].forEach(function(col,i){
    var ox=w*(0.24+i*0.13), oy=dy-15+Math.sin(t*2.2+i*1.4)*3.4, r=14;
    var og=c.createRadialGradient(ox-r*0.35,oy-r*0.4,2,ox,oy,r);
    og.addColorStop(0,'#ffffff'); og.addColorStop(0.4,col); og.addColorStop(1,col);
    circle(c,ox,oy,r,og);
    c.save(); c.globalAlpha=0.3; circle(c,ox,dy+22,r*0.8,col); c.restore();
  });
},
metro_tiles: function(c,w,h,t,playing,art){
  /* live tiles in a row under the art — side tiles fell off-screen on
     phones, where the art nearly fills the width */
  var cols=['#00a8e8','#e83e8c','#8bc34a','#ff9800'];
  var gap=10, s=(art.s-gap*3)/4, y=art.y+art.s+12;
  cols.forEach(function(col,i){
    var flip=0.30+0.70*Math.abs(Math.sin(t*0.8+i*1.13));
    var x=art.x+i*(s+gap);
    c.save(); c.globalAlpha=0.88; c.fillStyle=col;
    c.fillRect(x+s*(1-flip)/2,y,s*flip,s);
    c.fillStyle='rgba(255,255,255,.92)';
    c.font='800 '+Math.round(s*0.4)+'px system-ui,sans-serif'; c.textAlign='center'; c.textBaseline='middle';
    if (flip>0.45) c.fillText(['♪','♥','★','▶'][i],x+s/2,y+s/2+1);
    c.restore();
  });
},
aurora_orb: function(c,w,h,t,playing,art){
  var cx=art.x+art.s/2, cy=art.y+art.s/2, R=art.s*0.62;
  auroraRibbons(c,w,art.y+art.s*0.9,t,['#3ddc9e','#35d0f5','#9b6bff'],art.y+art.s*0.4,art.s*0.06);
  var g=c.createRadialGradient(cx-R*0.4,cy-R*0.45,R*0.1,cx,cy,R);
  g.addColorStop(0,'rgba(255,255,255,.30)'); g.addColorStop(0.7,'rgba(120,240,200,.07)'); g.addColorStop(1,'rgba(80,200,190,.26)');
  circle(c,cx,cy,R,g);
  c.strokeStyle='rgba(190,255,230,.85)'; c.lineWidth=2.4;
  c.beginPath(); c.arc(cx,cy,R,0,6.2832); c.stroke();
  c.save(); c.globalAlpha=0.8; c.fillStyle='#fff';
  c.beginPath(); c.ellipse(cx-R*0.42,cy-R*0.52,R*0.2,R*0.09,-0.7,0,6.2832); c.fill(); c.restore();
  stars(c,w,h,t,30,'#eafff5',381);
},
river_falls: function(c,w,h,t,playing,art){
  /* waterfall from art bottom into pool */
  var cx=art.x+art.s/2, top=art.y+art.s, poolY=top+art.s*0.26;
  var g=c.createLinearGradient(0,top,0,poolY);
  g.addColorStop(0,'rgba(190,240,250,.95)'); g.addColorStop(1,'rgba(90,200,225,.75)');
  c.fillStyle=g;
  c.beginPath();
  c.moveTo(cx-art.s*0.17,top); c.lineTo(cx+art.s*0.17,top);
  c.lineTo(cx+art.s*0.24,poolY); c.lineTo(cx-art.s*0.24,poolY);
  c.closePath(); c.fill();
  c.save(); c.clip();
  c.strokeStyle='rgba(255,255,255,.62)'; c.lineWidth=2.2;
  var fp=pts('falls',16,391);
  fp.forEach(function(q){
    var x=cx+(q[0]-0.5)*art.s*0.36, y=top+(((q[1]+t*(0.55+q[2]*0.4))%1))*(poolY-top);
    c.beginPath(); c.moveTo(x,y); c.lineTo(x,y+16+q[2]*18); c.stroke();
  });
  c.restore();
  /* pool + ripples + mist */
  var pg=c.createRadialGradient(cx,poolY,4,cx,poolY,art.s*0.52);
  pg.addColorStop(0,'rgba(160,235,240,.95)'); pg.addColorStop(1,'rgba(18,165,180,.55)');
  c.fillStyle=pg;
  c.beginPath(); c.ellipse(cx,poolY+8,art.s*0.46,art.s*0.115,0,0,6.2832); c.fill();
  for (var i=0;i<3;i++){
    var f=((t*0.5+i/3)%1);
    c.strokeStyle='rgba(255,255,255,'+(0.75*(1-f))+')'; c.lineWidth=2;
    c.beginPath(); c.ellipse(cx,poolY+8,art.s*0.14+f*art.s*0.36,(art.s*0.04+f*art.s*0.1),0,0,6.2832); c.stroke();
  }
  var mp=pts('rmist',7,392);
  mp.forEach(function(q,i){
    var x=cx+(q[0]-0.5)*art.s*0.8+Math.sin(t*0.8+i)*9;
    cloud(c,x,poolY-6-q[1]*16,15+q[2]*16,'#ffffff',0.5);
  });
  [art.x-8,art.x+art.s+8].forEach(function(px){
    pine(c,px,poolY+18,54,'rgba(23,69,52,.92)');
    pine(c,px+(px<w/2?-24:24),poolY+22,40,'rgba(23,69,52,.8)');
  });
},
earthrise: function(c,w,h,t,playing,art){
  var cx=art.x+art.s/2, cy=art.y+art.s/2, R=art.s*0.58;
  earthBall(c,cx,cy,R,t);
  /* lunar ground strip */
  c.fillStyle='#33333b'; c.beginPath(); c.moveTo(0,h);
  for (var x=0;x<=w;x+=16) c.lineTo(x,h*0.92+Math.sin(x/w*7+1)*h*0.014);
  c.lineTo(w,h); c.closePath(); c.fill();
  var cp=pts('ecrat',10,401);
  cp.forEach(function(q){
    c.fillStyle='rgba(0,0,0,.4)';
    c.beginPath(); c.ellipse(q[0]*w,h*(0.94+q[1]*0.05),10+q[2]*26,(10+q[2]*26)*0.32,0,0,6.2832); c.fill();
  });
  stars(c,w,h*0.7,t,54,'#ffffff',402);
},
moon_phases: function(c,w,h,t,playing,art,progress){
  var cx=art.x+art.s/2, cy=art.y+art.s/2, R=art.s*0.60;
  moonBall(c,cx,cy,R,t,true);
  /* phase shadow sweeps with progress: crescent -> full */
  var p=typeof progress==='number'?progress:0.5;
  if (p<0.98){
    c.save(); c.beginPath(); c.arc(cx,cy,R,0,6.2832); c.clip();
    c.fillStyle='rgba(13,16,41,.88)';
    var off=(p*2-0.15)*R*1.7;
    c.beginPath(); c.ellipse(cx-R*1.05+off,cy,R*1.02,R*1.05,0,0,6.2832); c.fill();
    c.restore();
  }
  var cp=pts('mpc',4,411);
  cp.forEach(function(q,i){
    var x=((q[0]+t*0.01)%1.3-0.15)*w;
    cloud(c,x,cy+(q[1]-0.5)*R*1.7,28+q[2]*32,'#454b85',0.48);
  });
}
};
function roundRect(c,x,y,w,h,r){
  r=Math.min(r,w/2,h/2);
  c.beginPath();
  c.moveTo(x+r,y); c.arcTo(x+w,y,x+w,y+h,r); c.arcTo(x+w,y+h,x,y+h,r);
  c.arcTo(x,y+h,x,y,r); c.arcTo(x,y,x+w,y,r); c.closePath();
}


/* ---------- character-inspired themes (Dec 24, 2026) ----------
   Original code-drawn motifs only: ear shapes, paw prints, stars,
   acorns, cinnamon spirals and each character's signature colors.
   No copied artwork, faces or logos. Calm alphas so text stays
   readable; the scene wrapper adds the scrim on top. */
function pawPrint(c,x,y,s,fill,alpha,rot){
  c.save(); c.translate(x,y); c.rotate(rot||0); c.globalAlpha=alpha; c.fillStyle=fill;
  c.beginPath(); c.ellipse(0,s*0.28,s*0.62,s*0.48,0,0,6.2832); c.fill();
  [[-0.72,-0.28,0.30],[-0.26,-0.52,0.33],[0.26,-0.52,0.33],[0.72,-0.28,0.30]].forEach(function(t){
    c.beginPath(); c.ellipse(t[0]*s,t[1]*s,t[2]*s,t[2]*s*1.25,t[0]*0.5,0,6.2832); c.fill();
  });
  c.restore();
}
function earPair(c,cx,cy,s,fill,inner,kind,wobble){
  /* kind: 'round' | 'pointy' | 'long' | 'floppy'. Soft outline so
     white ears don't vanish on cream/sky backdrops. */
  [-1,1].forEach(function(side){
    var ex=cx+side*s*0.62, ey=cy, tilt=side*(0.18+(wobble||0));
    c.save(); c.translate(ex,ey); c.rotate(tilt); c.fillStyle=fill;
    c.strokeStyle='rgba(96,66,84,.38)'; c.lineWidth=Math.max(1.6,s*0.045);
    if(kind==='long'){
      c.beginPath(); c.ellipse(0,-s*0.72,s*0.30,s*0.85,side*0.10,0,6.2832); c.fill(); c.stroke();
      c.fillStyle=inner;
      c.beginPath(); c.ellipse(0,-s*0.70,s*0.16,s*0.62,side*0.10,0,6.2832); c.fill();
    }else if(kind==='floppy'){
      c.beginPath(); c.ellipse(side*s*0.34,-s*0.08,s*0.72,s*0.30,side*0.85,0,6.2832); c.fill(); c.stroke();
      c.fillStyle=inner;
      c.beginPath(); c.ellipse(side*s*0.40,-s*0.05,s*0.48,s*0.16,side*0.85,0,6.2832); c.fill();
    }else if(kind==='pointy'){
      c.beginPath(); c.moveTo(-s*0.34,s*0.18); c.quadraticCurveTo(-s*0.30,-s*0.55,0,-s*0.78);
      c.quadraticCurveTo(s*0.30,-s*0.55,s*0.34,s*0.18); c.closePath(); c.fill(); c.stroke();
      c.fillStyle=inner;
      c.beginPath(); c.moveTo(-s*0.17,s*0.08); c.quadraticCurveTo(-s*0.14,-s*0.34,0,-s*0.50);
      c.quadraticCurveTo(s*0.14,-s*0.34,s*0.17,s*0.08); c.closePath(); c.fill();
    }else{ /* round */
      c.beginPath(); c.arc(0,-s*0.30,s*0.42,0,6.2832); c.fill(); c.stroke();
      c.fillStyle=inner;
      c.beginPath(); c.arc(0,-s*0.30,s*0.23,0,6.2832); c.fill();
    }
    c.restore();
  });
}
function sparkle4(c,x,y,s,fill,alpha,rot){
  c.save(); c.translate(x,y); c.rotate(rot||0); c.globalAlpha=alpha; c.fillStyle=fill;
  c.beginPath();
  c.moveTo(0,-s); c.quadraticCurveTo(s*0.16,-s*0.16,s,0);
  c.quadraticCurveTo(s*0.16,s*0.16,0,s);
  c.quadraticCurveTo(-s*0.16,s*0.16,-s,0);
  c.quadraticCurveTo(-s*0.16,-s*0.16,0,-s);
  c.closePath(); c.fill(); c.restore();
}
function star5(c,x,y,s,fill,alpha,rot){
  c.save(); c.translate(x,y); c.rotate(rot||0); c.globalAlpha=alpha; c.fillStyle=fill;
  c.beginPath();
  for(var i=0;i<10;i++){
    var r=i%2?s*0.45:s, a=i/10*6.2832-1.5708;
    var px=Math.cos(a)*r, py=Math.sin(a)*r;
    i===0?c.moveTo(px,py):c.lineTo(px,py);
  }
  c.closePath(); c.fill(); c.restore();
}
function spiral(c,x,y,r,stroke,lw,alpha,phase){
  c.save(); c.globalAlpha=alpha; c.strokeStyle=stroke; c.lineWidth=lw; c.lineCap='round';
  c.beginPath();
  for(var i=0;i<=60;i++){
    var f=i/60, a=(phase||0)+f*6.2832*2.2, rr=r*f;
    var px=x+Math.cos(a)*rr, py=y+Math.sin(a)*rr;
    i===0?c.moveTo(px,py):c.lineTo(px,py);
  }
  c.stroke(); c.restore();
}
function acorn(c,x,y,s,alpha,rot){
  c.save(); c.translate(x,y); c.rotate(rot||0); c.globalAlpha=alpha;
  c.fillStyle='#c98d54';
  c.beginPath(); c.ellipse(0,s*0.25,s*0.55,s*0.72,0,0,6.2832); c.fill();
  c.fillStyle='#8a5a34';
  c.beginPath(); c.ellipse(0,-s*0.28,s*0.66,s*0.34,0,Math.PI,0); c.closePath(); c.fill();
  c.strokeStyle='#8a5a34'; c.lineWidth=s*0.14; c.lineCap='round';
  c.beginPath(); c.moveTo(0,-s*0.55); c.quadraticCurveTo(s*0.16,-s*0.85,s*0.36,-s*0.92); c.stroke();
  c.fillStyle='rgba(255,255,255,.45)';
  c.beginPath(); c.ellipse(-s*0.2,s*0.18,s*0.14,s*0.3,-0.4,0,6.2832); c.fill();
  c.restore();
}
function carrot(c,x,y,s,alpha,rot){
  c.save(); c.translate(x,y); c.rotate(rot||0); c.globalAlpha=alpha;
  c.strokeStyle='#5da85e'; c.lineWidth=s*0.16; c.lineCap='round';
  [-0.5,0,0.5].forEach(function(a){
    c.beginPath(); c.moveTo(0,-s*0.55);
    c.quadraticCurveTo(Math.sin(a)*s*0.5,-s*0.95,Math.sin(a)*s*0.8,-s*1.25); c.stroke();
  });
  c.fillStyle='#f28b3e';
  c.beginPath(); c.moveTo(-s*0.48,-s*0.55);
  c.quadraticCurveTo(0,-s*0.78,s*0.48,-s*0.55);
  c.quadraticCurveTo(s*0.30,s*0.35,0,s*1.05);
  c.quadraticCurveTo(-s*0.30,s*0.35,-s*0.48,-s*0.55);
  c.closePath(); c.fill();
  c.strokeStyle='rgba(160,80,20,.5)'; c.lineWidth=s*0.09;
  [-0.2,0.22].forEach(function(fy){
    c.beginPath(); c.moveTo(-s*0.3,fy*s); c.lineTo(s*0.16,fy*s+s*0.08); c.stroke();
  });
  c.restore();
}
function meadowHills(c,w,h,t,cols,base){
  cols.forEach(function(col,k){
    c.fillStyle=col; c.beginPath(); c.moveTo(0,h);
    for(var x=0;x<=w;x+=16)
      c.lineTo(x,h*(base+k*0.055)+Math.sin(x/w*4.6+k*2.1+t*0.14)*h*0.014);
    c.lineTo(w,h); c.closePath(); c.fill();
  });
}
function driftMotifs(c,w,h,t,seed,n,draw){
  var p=pts('dm'+seed,n,seed);
  for(var i=0;i<n;i++){
    var x=((p[i][0]+t*(0.004+p[i][2]*0.007))%1.16-0.08)*w;
    var y=(0.06+p[i][1]*0.82)*h+Math.sin(t*(0.6+p[i][3])+p[i][2]*9)*10;
    draw(x,y,p[i],i);
  }
}

Object.assign(BACKDROPS, {
chiikawa: function(c,w,h,t){
  grad(c,w,h,[[0,'#fff9f0'],[0.55,'#fff3e8'],[1,'#ffe9ee']]);
  glow(c,w*0.82,h*0.14,Math.min(w,h)*0.30,'#ffd9a0',0.42);
  circle(c,w*0.82,h*0.14,Math.min(w,h)*0.075,'#fff0c0');
  driftMotifs(c,w,h,t,601,9,function(x,y,q){
    pawPrint(c,x,y,12+q[2]*15,'#ef8fb6',0.42,Math.sin(t*0.5+q[3]*9)*0.5);
  });
  fall(c,w,h,t,14,602,function(x,y,q,tt){
    heart(c,x,y,6+q[2]*7,q[3]>0.5?'#f28bb4':'#7fc9ba',0.5);
  });
  /* tiny ear pair peeking over the meadow, bottom corners */
  earPair(c,w*0.10,h*0.965,Math.min(w,h)*0.11,'#ffffff','#f7c3d4','round',Math.sin(t*1.4)*0.05);
  earPair(c,w*0.90,h*0.975,Math.min(w,h)*0.09,'#ffffff','#f7c3d4','round',Math.cos(t*1.2)*0.05);
  meadowHills(c,w,h,t,['rgba(140,210,175,.65)','rgba(110,190,175,.75)'],0.90);
},
hachiware: function(c,w,h,t){
  grad(c,w,h,[[0,'#dcebfb'],[0.55,'#eef4fd'],[1,'#fdf6e3']]);
  glow(c,w*0.84,h*0.13,Math.min(w,h)*0.20,'#f2d98c',0.4);
  crescent(c,w*0.84,h*0.13,Math.min(w,h)*0.062,'#f2d98c','#dcebfb');
  driftMotifs(c,w,h,t,611,12,function(x,y,q){
    var tw=0.55+0.45*Math.sin(t*1.8+q[3]*14);
    if(q[2]>0.45) star5(c,x,y,8+q[2]*10,'#eda93b',0.65*tw,t*0.3+q[3]*3);
    else sparkle4(c,x,y,7+q[2]*9,'#6f9fe8',0.6*tw,t*0.4);
  });
  var p=pts('hc',5,612);
  p.forEach(function(q,i){
    var x=((q[0]+t*(0.005+q[2]*0.008))%1.25-0.12)*w;
    cloud(c,x,(0.08+q[1]*0.6)*h,26+q[2]*36,'#ffffff',0.66);
  });
  earPair(c,w*0.12,h*0.985,Math.min(w,h)*0.11,'#7aa8e8','#dcebfb','pointy',Math.sin(t*1.3)*0.04);
  meadowHills(c,w,h,t,['rgba(120,168,238,.55)','rgba(96,148,224,.65)'],0.92);
},
usagi: function(c,w,h,t){
  grad(c,w,h,[[0,'#fffdf0'],[0.55,'#fff6da'],[1,'#ffe9c4']]);
  glow(c,w*0.16,h*0.13,Math.min(w,h)*0.30,'#ffe98a',0.50);
  circle(c,w*0.16,h*0.13,Math.min(w,h)*0.08,'#fff3b0');
  driftMotifs(c,w,h,t,621,8,function(x,y,q){
    carrot(c,x,y,13+q[2]*14,0.58,Math.sin(t*0.9+q[3]*9)*0.6);
  });
  fall(c,w,h,t,16,622,function(x,y,q,tt){
    sparkle4(c,x,y,5+q[2]*7,q[3]>0.5?'#eda93b':'#ef8f4d',0.58,tt*1.2+q[3]*9);
  });
  /* long ears bouncing at the bottom edge */
  var bounce=Math.abs(Math.sin(t*2.4))*h*0.012;
  earPair(c,w*0.50,h*1.005-bounce,Math.min(w,h)*0.13,'#fff6c8','#f7c3a8','long',Math.sin(t*2.4)*0.07);
  meadowHills(c,w,h,t,['rgba(240,190,70,.55)','rgba(224,150,40,.60)'],0.92);
},
momonga: function(c,w,h,t){
  grad(c,w,h,[[0,'#e6dcf7'],[0.55,'#f3eefc'],[1,'#fdeef3']]);
  crescent(c,w*0.15,h*0.13,Math.min(w,h)*0.06,'#f7e3a1','#e6dcf7');
  driftMotifs(c,w,h,t,631,9,function(x,y,q){
    if(q[2]>0.4) acorn(c,x,y,12+q[2]*13,0.66,Math.sin(t*0.7+q[3]*9)*0.7);
    else sparkle4(c,x,y,6+q[2]*8,'#9b7bd6',0.6,t*0.5+q[3]*9);
  });
  /* gliding membrane arc sweeping slowly across the top */
  var gx=((t*0.018)%1.4-0.2)*w, gy=h*0.20+Math.sin(t*0.8)*h*0.03;
  c.save(); c.globalAlpha=0.48; c.fillStyle='#b79ced';
  c.beginPath();
  c.moveTo(gx-70,gy+16);
  c.quadraticCurveTo(gx,gy-34,gx+70,gy+16);
  c.quadraticCurveTo(gx+34,gy+2,gx,gy+12);
  c.quadraticCurveTo(gx-34,gy+2,gx-70,gy+16);
  c.closePath(); c.fill(); c.restore();
  earPair(c,w*0.88,h*0.985,Math.min(w,h)*0.10,'#fdfaff','#c9b8f2','round',Math.sin(t*1.1)*0.05);
  meadowHills(c,w,h,t,['rgba(165,140,232,.52)','rgba(128,100,205,.58)'],0.92);
},
cinnamoroll: function(c,w,h,t){
  grad(c,w,h,[[0,'#bfe3fb'],[0.55,'#e8f4fd'],[1,'#fff6ea']]);
  var p=pts('cn',7,641);
  p.forEach(function(q,i){
    var x=((q[0]+t*(0.006+q[2]*0.009))%1.28-0.14)*w;
    cloud(c,x,(0.06+q[1]*0.72)*h,30+q[2]*44,'#ffffff',0.88);
  });
  driftMotifs(c,w,h,t,642,7,function(x,y,q){
    spiral(c,x,y,12+q[2]*15,'#c98d54',3.2,0.58,t*0.35+q[3]*6);
  });
  fall(c,w,h,t,12,643,function(x,y,q,tt){
    sparkle4(c,x,y,5+q[2]*6,'#5aa9e6',0.58,tt+q[3]*9);
  });
  /* long floppy ears resting on the bottom cloud bank */
  earPair(c,w*0.50,h*0.985,Math.min(w,h)*0.13,'#ffffff','#d8ecfb','floppy',Math.sin(t*1.2)*0.04);
  meadowHills(c,w,h,t,['rgba(255,255,255,.75)','rgba(216,236,251,.85)'],0.90);
}
});

/* Player scenes for the five: ears frame the artwork, motifs bob
   around it, progress fills a themed trail under the art. */
function palsScene(c,w,h,t,playing,art,progress,cfg){
  var cx=art.x+art.s/2, cy=art.y+art.s/2, R=art.s/2;
  var bob=playing?Math.sin(t*2.6)*4:Math.sin(t*1.2)*2;
  /* soft halo + dotted ring */
  glow(c,cx,cy,R*1.55,cfg.halo,0.34+0.08*Math.sin(t*1.8));
  c.save(); c.strokeStyle=cfg.ring; c.lineWidth=3.6; c.setLineDash([2,11]);
  c.lineCap='round'; c.lineDashOffset=-t*16;
  c.beginPath(); c.arc(cx,cy,R*1.13,0,6.2832); c.stroke(); c.restore();
  /* ears on top of the art frame */
  earPair(c,cx,art.y+6,art.s*0.32,cfg.ear,cfg.inner,cfg.kind,Math.sin(t*2.0)*0.045);
  /* blush cheeks at the art's lower corners */
  [-1,1].forEach(function(side){
    c.save(); c.globalAlpha=0.5; c.fillStyle=cfg.blush;
    c.beginPath(); c.ellipse(cx+side*R*0.94,cy+R*0.62,art.s*0.075,art.s*0.045,side*0.3,0,6.2832);
    c.fill(); c.restore();
  });
  /* orbiting motifs */
  for(var i=0;i<6;i++){
    var a=t*(playing?0.55:0.28)+i/6*6.2832;
    var ox=cx+Math.cos(a)*R*1.24, oy=cy+Math.sin(a)*R*1.10+bob*0.4;
    cfg.motif(c,ox,oy,art.s*0.056,i,t);
  }
  /* progress trail: paw/star dots filling under the art */
  var p=typeof progress==='number'?progress:0;
  var n=9, tw=art.s*0.92, x0=cx-tw/2, ty=art.y+art.s+34;
  for(var k=0;k<n;k++){
    var fx=x0+tw*(k/(n-1)), on=(k/(n-1))<=p;
    var lift=on?Math.abs(Math.sin(t*3+k))*3:0;
    cfg.trail(c,fx,ty-lift,art.s*0.043,on,k);
  }
}
Object.assign(SCENES, {
chiikawa_meadow: function(c,w,h,t,playing,art,progress){
  palsScene(c,w,h,t,playing,art,progress,{
    halo:'#f7c3d4', ring:'rgba(229,107,154,.55)', ear:'#ffffff', inner:'#f7c3d4',
    kind:'round', blush:'#f7a8c4',
    motif:function(c,x,y,s,i){ pawPrint(c,x,y,s,i%2?'#f2a8c4':'#8fd0c5',0.75,i); },
    trail:function(c,x,y,s,on){ pawPrint(c,x,y,s,on?'#e56b9a':'#e8d8dc',on?0.95:0.55,0); }
  });
},
hachiware_stars: function(c,w,h,t,playing,art,progress){
  palsScene(c,w,h,t,playing,art,progress,{
    halo:'#a8c8f7', ring:'rgba(74,127,214,.55)', ear:'#7aa8e8', inner:'#dcebfb',
    kind:'pointy', blush:'#f2b8c8',
    motif:function(c,x,y,s,i,tt){ star5(c,x,y,s*1.25,i%2?'#f2c879':'#8fb8f5',0.85,tt*0.6+i); },
    trail:function(c,x,y,s,on){ star5(c,x,y,s*1.3,on?'#f2a93b':'#d8e2f0',on?0.95:0.6,0); }
  });
},
usagi_bounce: function(c,w,h,t,playing,art,progress){
  palsScene(c,w,h,t,playing,art,progress,{
    halo:'#ffe98a', ring:'rgba(232,155,28,.55)', ear:'#fff6c8', inner:'#f7c3a8',
    kind:'long', blush:'#f2a86b',
    motif:function(c,x,y,s,i,tt){ carrot(c,x,y,s*1.15,0.85,Math.sin(tt*2+i*2)*0.7); },
    trail:function(c,x,y,s,on){ sparkle4(c,x,y,s*1.35,on?'#e89b1c':'#eadfc4',on?0.95:0.6,0.4); }
  });
},
momonga_glide: function(c,w,h,t,playing,art,progress){
  palsScene(c,w,h,t,playing,art,progress,{
    halo:'#c9b8f2', ring:'rgba(138,111,214,.55)', ear:'#fdfaff', inner:'#c9b8f2',
    kind:'round', blush:'#f2a8c4',
    motif:function(c,x,y,s,i,tt){
      if(i%2) acorn(c,x,y,s*1.15,0.9,Math.sin(tt+i)*0.6);
      else sparkle4(c,x,y,s*1.3,'#b79ced',0.85,tt+i);
    },
    trail:function(c,x,y,s,on){ acorn(c,x,y,s*1.2,on?0.95:0.35,0); }
  });
},
cinnamoroll_cafe: function(c,w,h,t,playing,art,progress){
  palsScene(c,w,h,t,playing,art,progress,{
    halo:'#a8d8f7', ring:'rgba(90,169,230,.55)', ear:'#ffffff', inner:'#d8ecfb',
    kind:'floppy', blush:'#f7b8d0',
    motif:function(c,x,y,s,i,tt){
      if(i%2) spiral(c,x,y,s*1.3,'#d9a05b',2.6,0.85,tt*0.8+i);
      else cloud(c,x,y,s*1.15,'#ffffff',0.9);
    },
    trail:function(c,x,y,s,on){ spiral(c,x,y,s*1.25,on?'#c98d54':'#d8e6f0',2.6,on?0.95:0.55,0); }
  });
}
});


/* ---------- Ghibli-inspired themes (Dec 29, 2026) ----------
   Ten film-inspired themes from the owner's approved mockups, drawn
   entirely in code: layered parallax backdrops, a unique player
   composition per theme, and progress built INTO each scene (soot
   sprites walking a branch, lanterns lighting up, a wave carrying
   the droplet, a paper plane flying the contrail...). Inspired-by
   colours/motifs only — no copied artwork, logos or characters.
   Calm alphas + the wrapper scrim keep title/seek/controls readable;
   the Animator eases scene speed down when paused. */
function gSoot(c,x,y,r,t,seed,alpha){
  c.save(); c.globalAlpha=alpha==null?1:alpha;
  /* fuzzy edge: short spikes all around, slowly bristling */
  c.strokeStyle='#1c1a1e'; c.lineCap='round'; c.lineWidth=Math.max(1.2,r*0.16);
  for(var i=0;i<14;i++){
    var a=i/14*6.2832+Math.sin(t*2.2+seed+i)*0.08;
    var r1=r*(0.82+0.10*Math.sin(t*3+seed*2+i*1.7));
    c.beginPath();
    c.moveTo(x+Math.cos(a)*r*0.55,y+Math.sin(a)*r*0.55);
    c.lineTo(x+Math.cos(a)*r1*1.18,y+Math.sin(a)*r1*1.18);
    c.stroke();
  }
  circle(c,x,y,r*0.82,'#232026');
  /* eyes blink on their own schedule */
  var blink=(Math.sin(t*0.9+seed*7.3)>0.965)?0.12:1;
  [-1,1].forEach(function(s){
    c.save(); c.translate(x+s*r*0.34,y-r*0.08); c.scale(1,blink);
    circle(c,0,0,r*0.30,'#fffdf4');
    circle(c,s*r*0.05,r*0.02,r*0.14,'#1c1a1e');
    circle(c,s*r*0.10,-r*0.06,r*0.045,'#fff');
    c.restore();
  });
  c.restore();
}
function gLantern(c,x,y,s,lit,t,seed){
  /* paper lantern: warm glow when lit, pale shell when not */
  if(lit>0.02) glow(c,x,y,s*2.1,'#ffb347',(0.34+0.10*Math.sin(t*2.6+seed*3))*lit);
  c.save(); c.translate(x,y);
  var g=c.createLinearGradient(0,-s,0,s);
  if(lit>0.5){ g.addColorStop(0,'#ffe3a3'); g.addColorStop(0.55,'#ffb347'); g.addColorStop(1,'#e4572e'); }
  else { g.addColorStop(0,'#e8d8c8'); g.addColorStop(1,'#b89a82'); }
  c.fillStyle=g; c.globalAlpha=0.55+0.45*lit;
  c.beginPath(); c.ellipse(0,0,s*0.78,s,0,0,6.2832); c.fill();
  c.globalAlpha=0.35+0.3*lit; c.strokeStyle='#8a4a22'; c.lineWidth=Math.max(1,s*0.07);
  [-0.55,-0.28,0,0.28,0.55].forEach(function(f){
    c.beginPath(); c.ellipse(0,f*s,s*0.78*Math.sqrt(1-f*f*0.9),s*0.16,0,0,Math.PI); c.stroke();
  });
  c.globalAlpha=1; c.fillStyle='#4a2c18';
  c.fillRect(-s*0.34,-s*1.14,s*0.68,s*0.20);
  c.fillRect(-s*0.34,s*0.94,s*0.68,s*0.20);
  c.strokeStyle='#4a2c18'; c.lineWidth=Math.max(1,s*0.08);
  c.beginPath(); c.moveTo(0,s*1.14); c.lineTo(Math.sin(t*1.8+seed)*s*0.14,s*1.55); c.stroke();
  c.restore();
}
function gKodama(c,x,y,s,t,seed,lit){
  /* little forest spirit: pale round head that rattles, stubby body */
  var rattle=lit?Math.sin(t*9+seed*4)*0.16:Math.sin(t*1.4+seed*4)*0.05;
  if(lit) glow(c,x,y-s*0.4,s*2.0,'#d8f2c8',0.30+0.12*Math.sin(t*3+seed));
  c.save(); c.translate(x,y);
  c.fillStyle=lit?'#f4f7ea':'rgba(220,232,216,.75)';
  c.beginPath(); c.ellipse(0,s*0.42,s*0.42,s*0.52,0,0,6.2832); c.fill();
  c.save(); c.translate(0,-s*0.28); c.rotate(rattle);
  c.beginPath(); c.ellipse(0,0,s*0.58,s*0.66,0,0,6.2832); c.fill();
  c.fillStyle='#2c3a2e';
  circle(c,-s*0.22,-s*0.08,s*0.11,'#2c3a2e');
  circle(c,s*0.22,-s*0.08,s*0.11,'#2c3a2e');
  c.beginPath(); c.ellipse(0,s*0.26,s*0.13,s*0.17,0,0,6.2832); c.fill();
  c.restore(); c.restore();
}
function gLeaf(c,x,y,s,rot,col,alpha){
  c.save(); c.translate(x,y); c.rotate(rot); c.globalAlpha=alpha; c.fillStyle=col;
  c.beginPath(); c.moveTo(0,-s);
  c.quadraticCurveTo(s*0.72,-s*0.25,0,s);
  c.quadraticCurveTo(-s*0.72,-s*0.25,0,-s);
  c.fill();
  c.strokeStyle='rgba(255,255,255,.35)'; c.lineWidth=Math.max(1,s*0.09);
  c.beginPath(); c.moveTo(0,-s*0.85); c.lineTo(0,s*0.85); c.stroke();
  c.restore();
}
function gFern(c,x,y,s,lean,col,alpha,t,seed){
  c.save(); c.globalAlpha=alpha; c.strokeStyle=col; c.lineCap='round';
  for(var i=-2;i<=2;i++){
    var sway=Math.sin(t*1.1+seed+i*1.3)*s*0.05;
    c.lineWidth=Math.max(1.4,s*0.045);
    c.beginPath(); c.moveTo(x,y);
    c.quadraticCurveTo(x+i*s*0.22+lean*s*0.2,y-s*0.62,
      x+i*s*0.42+lean*s*0.42+sway,y-s*(0.92-Math.abs(i)*0.13));
    c.stroke();
    for(var k=1;k<=4;k++){
      var f=k/5, bx=x+i*s*0.42*f+lean*s*0.42*f, by=y-s*(0.92-Math.abs(i)*0.13)*f;
      c.lineWidth=Math.max(1,s*0.03);
      c.beginPath(); c.moveTo(bx,by); c.lineTo(bx-s*0.16*(1-f*0.5),by-s*0.07); c.stroke();
      c.beginPath(); c.moveTo(bx,by); c.lineTo(bx+s*0.16*(1-f*0.5),by-s*0.07); c.stroke();
    }
  }
  c.restore();
}
function gGrass(c,w,h,t,seed,n,col,alpha,baseFrac,maxLen){
  var p=pts('gg'+seed,n,seed);
  c.save(); c.globalAlpha=alpha; c.strokeStyle=col; c.lineCap='round';
  for(var i=0;i<n;i++){
    var x=p[i][0]*w, len=(0.35+p[i][2]*0.65)*maxLen;
    var sway=Math.sin(t*(0.9+p[i][3]*0.7)+p[i][2]*9)*len*0.16;
    c.lineWidth=2+p[i][3]*2.4;
    c.beginPath(); c.moveTo(x,h*baseFrac);
    c.quadraticCurveTo(x+sway*0.3,h*baseFrac-len*0.6,x+sway,h*baseFrac-len);
    c.stroke();
  }
  c.restore();
}
function gCloudLayer(c,w,h,t,seed,n,yFrac,scale,col,alpha,speed){
  var p=pts('gcl'+seed,n,seed);
  for(var i=0;i<n;i++){
    var x=((p[i][0]+t*speed*(0.6+p[i][2]*0.8))%1.3-0.15)*w;
    cloud(c,x,(yFrac+p[i][1]*0.16)*h,scale*(0.7+p[i][2]*0.7),col,alpha*(0.7+p[i][3]*0.3));
  }
}
function gHills(c,w,h,t,layers){
  layers.forEach(function(L,k){
    c.fillStyle=L[1]; c.beginPath(); c.moveTo(0,h);
    for(var x=0;x<=w;x+=16)
      c.lineTo(x,h*L[0]+Math.sin(x/w*(3.4+k*1.3)+k*2.2+t*0.03*(k+1))*h*0.022
        +Math.sin(x/w*8.1+k*4)*h*0.008);
    c.lineTo(w,h); c.closePath(); c.fill();
  });
}
function gRoof(c,x,y,wd,ht,col,ridge){
  c.fillStyle=col; c.beginPath();
  c.moveTo(x-wd*0.58,y); c.quadraticCurveTo(x-wd*0.30,y-ht*0.72,x,y-ht);
  c.quadraticCurveTo(x+wd*0.30,y-ht*0.72,x+wd*0.58,y);
  c.quadraticCurveTo(x+wd*0.30,y+ht*0.16,x,y+ht*0.10);
  c.quadraticCurveTo(x-wd*0.30,y+ht*0.16,x-wd*0.58,y);
  c.closePath(); c.fill();
  if(ridge){ c.strokeStyle=ridge; c.lineWidth=Math.max(2,ht*0.16); c.lineCap='round';
    c.beginPath(); c.moveTo(x-wd*0.20,y-ht*0.94); c.lineTo(x+wd*0.20,y-ht*0.94); c.stroke(); }
}
function gWindows(c,x,y,wd,ht,t,seed,cols,rows,col){
  for(var i=0;i<cols;i++)for(var j=0;j<rows;j++){
    var q=pts('gw'+seed,cols*rows,seed)[j*cols+i];
    var flick=0.72+0.28*Math.sin(t*(0.8+q[2])+q[3]*20);
    c.save(); c.globalAlpha=(q[0]>0.24?0.9:0.25)*flick; c.fillStyle=col;
    var ww=wd/cols*0.46, hh=ht/rows*0.5;
    c.fillRect(x+wd*(i+0.5)/cols-ww/2,y+ht*(j+0.5)/rows-hh/2,ww,hh);
    c.restore();
  }
}
function gSteam(c,x,y,s,t,seed,alpha,playing){
  for(var i=0;i<5;i++){
    var u=(t*(playing?0.16:0.09)+i/5+seed*0.37)%1;
    var px=x+Math.sin(u*7+seed+i*2)*s*0.35, py=y-u*s*2.6;
    c.save(); c.globalAlpha=alpha*(1-u)*0.22; c.fillStyle='#fffaf2';
    c.beginPath(); c.ellipse(px,py,s*(0.28+u*0.44),s*(0.21+u*0.32),0,0,6.2832); c.fill();
    c.restore();
  }
}
function gBird(c,x,y,s,t,seed,col){
  var flap=Math.sin(t*5.2+seed*6)*s*0.42;
  c.save(); c.strokeStyle=col; c.lineWidth=Math.max(1.6,s*0.13); c.lineCap='round';
  c.beginPath(); c.moveTo(x-s,y-flap);
  c.quadraticCurveTo(x-s*0.4,y+s*0.28,x,y);
  c.quadraticCurveTo(x+s*0.4,y+s*0.28,x+s,y-flap);
  c.stroke(); c.restore();
}
function gWaveBand(c,w,h,t,yFrac,amp,col,alpha,speed,phase){
  c.save(); c.globalAlpha=alpha; c.fillStyle=col; c.beginPath(); c.moveTo(0,h);
  for(var x=0;x<=w;x+=12)
    c.lineTo(x,h*yFrac+Math.sin(x/w*6.28*1.6+t*speed+phase)*amp
      +Math.sin(x/w*6.28*3.7-t*speed*1.4+phase*2)*amp*0.4);
  c.lineTo(w,h); c.closePath(); c.fill(); c.restore();
}
function gFoam(c,w,h,t,seed,n,yFrac,col){
  var p=pts('gfo'+seed,n,seed);
  for(var i=0;i<n;i++){
    var x=((p[i][0]+t*0.012*(0.5+p[i][2]))%1.1-0.05)*w;
    var y=h*(yFrac+p[i][1]*0.20)+Math.sin(t*1.6+p[i][3]*9)*5;
    c.save(); c.globalAlpha=0.35+p[i][3]*0.45;
    circle(c,x,y,2+p[i][2]*5,col);
    circle(c,x+6+p[i][2]*8,y+2,1.4+p[i][3]*3.4,col);
    c.restore();
  }
}
function gCastleSil(c,cx,baseY,s,col,winCol,t,seed){
  /* small storybook castle: keep, two turrets, conical roofs, flag */
  c.save(); c.translate(cx,baseY); c.fillStyle=col;
  c.fillRect(-s*0.34,-s*0.72,s*0.68,s*0.72);
  c.fillRect(-s*0.52,-s*0.52,s*0.26,s*0.52);
  c.fillRect(s*0.26,-s*0.60,s*0.26,s*0.60);
  c.fillStyle='#7a4a5c';
  [[-0.39,-0.52,0.20],[0,-0.72,0.30],[0.39,-0.60,0.20]].forEach(function(tw){
    c.beginPath(); c.moveTo((tw[0]-tw[2])*s,tw[1]*s);
    c.quadraticCurveTo(tw[0]*s-tw[2]*s*0.4,(tw[1]-0.30)*s,tw[0]*s,(tw[1]-0.44)*s);
    c.quadraticCurveTo(tw[0]*s+tw[2]*s*0.4,(tw[1]-0.30)*s,(tw[0]+tw[2])*s,tw[1]*s);
    c.closePath(); c.fill();
  });
  c.strokeStyle=col; c.lineWidth=Math.max(1.4,s*0.035);
  c.beginPath(); c.moveTo(0,-s*1.14); c.lineTo(0,-s*1.34); c.stroke();
  c.fillStyle='#e4572e'; c.beginPath();
  c.moveTo(0,-s*1.34);
  c.quadraticCurveTo(s*0.16,-s*1.30+Math.sin(t*3+seed)*s*0.02,s*0.30,-s*1.24);
  c.quadraticCurveTo(s*0.15,-s*1.20,0,-s*1.16);
  c.closePath(); c.fill();
  gWindows(c,-s*0.30,-s*0.66,s*0.60,s*0.58,t,seed,3,3,winCol);
  c.restore();
}
function gIsland(c,cx,topY,wd,t,seed,bodyCol,grassCol,winCol,withCastle){
  var bobY=Math.sin(t*0.55+seed*2.4)*wd*0.018;
  c.save(); c.translate(cx,topY+bobY);
  /* rocky underside tapering to a point, strata lines */
  var g=c.createLinearGradient(0,0,0,wd*0.72);
  g.addColorStop(0,bodyCol); g.addColorStop(1,'rgba(16,24,40,.92)');
  c.fillStyle=g; c.beginPath();
  c.moveTo(-wd/2,0);
  c.quadraticCurveTo(-wd*0.34,wd*0.34,-wd*0.10,wd*0.58);
  c.quadraticCurveTo(-wd*0.03,wd*0.68,0,wd*0.76);
  c.quadraticCurveTo(wd*0.05,wd*0.66,wd*0.14,wd*0.52);
  c.quadraticCurveTo(wd*0.36,wd*0.30,wd/2,0);
  c.closePath(); c.fill();
  c.save(); c.globalAlpha=0.20; c.strokeStyle='#fff'; c.lineWidth=1.6;
  [0.16,0.32,0.48].forEach(function(f){
    c.beginPath(); c.moveTo(-wd*(0.5-f*0.55),wd*f);
    c.quadraticCurveTo(0,wd*(f+0.07),wd*(0.5-f*0.55),wd*f); c.stroke();
  }); c.restore();
  /* grassy top */
  c.fillStyle=grassCol; c.beginPath(); c.ellipse(0,0,wd/2,wd*0.085,0,0,6.2832); c.fill();
  c.save(); c.globalAlpha=0.5; c.fillStyle='#fff';
  c.beginPath(); c.ellipse(-wd*0.16,-wd*0.03,wd*0.26,wd*0.035,-0.08,0,6.2832); c.fill(); c.restore();
  if(withCastle) gCastleSil(c,-wd*0.08,-wd*0.02,wd*0.34,'#2c3e5c',winCol,t,seed);
  /* lone tree */
  var tx=wd*0.30;
  c.strokeStyle='#3a2c20'; c.lineWidth=Math.max(2,wd*0.022); c.lineCap='round';
  c.beginPath(); c.moveTo(tx,0); c.quadraticCurveTo(tx+wd*0.02,-wd*0.16,tx+wd*0.05,-wd*0.26); c.stroke();
  circle(c,tx+wd*0.05,-wd*0.32,wd*0.115,'#3e7d4e');
  circle(c,tx-wd*0.03,-wd*0.26,wd*0.085,'#4c8a58');
  circle(c,tx+wd*0.13,-wd*0.25,wd*0.08,'#356b42');
  gLeaf(c,tx+wd*0.02,-wd*0.30,wd*0.055,0.7,'#8bd17c',0.85);
  gLeaf(c,tx+wd*0.10,-wd*0.24,wd*0.045,2.1,'#5da85e',0.85);
  c.restore();
  return bobY;
}
function gPlane(c,x,y,s,rot,t,playing){
  c.save(); c.translate(x,y); c.rotate(rot);
  /* far wing, behind the fuselage */
  c.fillStyle='#7ba889';
  c.beginPath();
  c.moveTo(s*0.30,-s*0.10);
  c.quadraticCurveTo(-s*0.18,-s*0.78,-s*0.52,-s*0.92);
  c.quadraticCurveTo(-s*0.66,-s*0.94,-s*0.60,-s*0.78);
  c.quadraticCurveTo(-s*0.34,-s*0.34,-s*0.28,-s*0.06);
  c.closePath(); c.fill();
  /* tail fin + stabilizer */
  c.fillStyle='#c94f38';
  c.beginPath();
  c.moveTo(-s*0.78,-s*0.06);
  c.quadraticCurveTo(-s*0.96,-s*0.50,-s*1.08,-s*0.56);
  c.quadraticCurveTo(-s*1.14,-s*0.28,-s*1.06,-s*0.02);
  c.closePath(); c.fill();
  c.fillStyle='#a83e2c';
  c.beginPath();
  c.moveTo(-s*0.84,s*0.02);
  c.quadraticCurveTo(-s*1.10,s*0.24,-s*1.16,s*0.34);
  c.quadraticCurveTo(-s*0.98,s*0.26,-s*0.80,s*0.14);
  c.closePath(); c.fill();
  /* fuselage: rounded nose tapering to an upswept tail */
  var fg=c.createLinearGradient(0,-s*0.3,0,s*0.3);
  fg.addColorStop(0,'#fff6e0'); fg.addColorStop(0.55,'#f2ddae'); fg.addColorStop(1,'#d9b878');
  c.fillStyle=fg; c.beginPath();
  c.moveTo(s*0.98,0);
  c.quadraticCurveTo(s*0.96,-s*0.24,s*0.55,-s*0.27);
  c.quadraticCurveTo(s*0.05,-s*0.30,-s*0.45,-s*0.20);
  c.quadraticCurveTo(-s*0.85,-s*0.12,-s*1.02,-s*0.02);
  c.quadraticCurveTo(-s*0.80,s*0.10,-s*0.35,s*0.20);
  c.quadraticCurveTo(s*0.30,s*0.30,s*0.72,s*0.18);
  c.quadraticCurveTo(s*0.97,s*0.10,s*0.98,0);
  c.closePath(); c.fill();
  c.strokeStyle='rgba(90,58,34,.5)'; c.lineWidth=Math.max(1,s*0.033); c.stroke();
  /* red cheatline */
  c.strokeStyle='#c94f38'; c.lineWidth=s*0.085; c.lineCap='round';
  c.beginPath(); c.moveTo(-s*0.86,s*0.03);
  c.quadraticCurveTo(-s*0.1,s*0.13,s*0.70,s*0.05); c.stroke();
  /* glass canopy */
  c.fillStyle='#3d5a6b'; c.beginPath();
  c.moveTo(-s*0.42,-s*0.20);
  c.quadraticCurveTo(-s*0.34,-s*0.46,-s*0.08,-s*0.44);
  c.quadraticCurveTo(s*0.14,-s*0.42,s*0.18,-s*0.22);
  c.quadraticCurveTo(-s*0.12,-s*0.16,-s*0.42,-s*0.20);
  c.closePath(); c.fill();
  c.fillStyle='rgba(255,255,255,.75)'; c.beginPath();
  c.ellipse(-s*0.16,-s*0.36,s*0.13,s*0.05,-0.35,0,6.2832); c.fill();
  /* scarf fluttering behind the canopy */
  c.strokeStyle='#e4572e'; c.lineWidth=Math.max(1.8,s*0.07); c.lineCap='round';
  c.beginPath(); c.moveTo(-s*0.40,-s*0.28);
  c.quadraticCurveTo(-s*0.68,-s*0.44+Math.sin(t*7)*s*0.08,
                     -s*0.98,-s*0.30+Math.sin(t*7+1.2)*s*0.11);
  c.stroke();
  /* near wing, the big readable one */
  var wg=c.createLinearGradient(0,0,-s*0.6,s*0.9);
  wg.addColorStop(0,'#8fbc9c'); wg.addColorStop(1,'#5e8a6b');
  c.fillStyle=wg; c.beginPath();
  c.moveTo(s*0.42,s*0.06);
  c.quadraticCurveTo(s*0.02,s*0.62,-s*0.34,s*0.98);
  c.quadraticCurveTo(-s*0.48,s*1.08,-s*0.54,s*0.92);
  c.quadraticCurveTo(-s*0.48,s*0.45,-s*0.30,s*0.10);
  c.quadraticCurveTo(s*0.05,-s*0.02,s*0.42,s*0.06);
  c.closePath(); c.fill();
  c.strokeStyle='rgba(46,84,58,.55)'; c.lineWidth=Math.max(1,s*0.033); c.stroke();
  c.fillStyle='#c94f38'; c.beginPath(); c.arc(-s*0.28,s*0.66,s*0.11,0,6.2832); c.fill();
  c.fillStyle='#fff6e0'; c.beginPath(); c.arc(-s*0.28,s*0.66,s*0.055,0,6.2832); c.fill();
  /* nose cowl + propeller */
  c.fillStyle='#8a5a34'; c.beginPath(); c.ellipse(s*0.94,0,s*0.14,s*0.20,0,0,6.2832); c.fill();
  var pa=t*(playing?26:7);
  c.save(); c.globalAlpha=0.26; c.fillStyle='#fff8e6';
  c.beginPath(); c.ellipse(s*1.10,0,s*0.07,s*0.64,0,0,6.2832); c.fill(); c.restore();
  c.strokeStyle='#5a3a22'; c.lineWidth=Math.max(2,s*0.08); c.lineCap='round';
  c.beginPath();
  c.moveTo(s*1.10+Math.cos(pa)*s*0.05,Math.sin(pa)*s*0.60);
  c.lineTo(s*1.10-Math.cos(pa)*s*0.05,-Math.sin(pa)*s*0.60);
  c.stroke();
  circle(c,s*1.10,0,s*0.11,'#6b4238');
  c.restore();
}
function gPaperPlane(c,x,y,s,rot,alpha){
  c.save(); c.translate(x,y); c.rotate(rot); c.globalAlpha=alpha;
  c.fillStyle='#fffdf4'; c.beginPath();
  c.moveTo(s,0); c.lineTo(-s*0.8,-s*0.55); c.lineTo(-s*0.35,0); c.lineTo(-s*0.8,s*0.55);
  c.closePath(); c.fill();
  c.fillStyle='rgba(180,160,130,.55)'; c.beginPath();
  c.moveTo(s,0); c.lineTo(-s*0.35,0); c.lineTo(-s*0.8,s*0.55); c.closePath(); c.fill();
  c.strokeStyle='rgba(140,118,88,.55)'; c.lineWidth=Math.max(1,s*0.06);
  c.beginPath(); c.moveTo(s,0); c.lineTo(-s*0.8,-s*0.55);
  c.lineTo(-s*0.35,0); c.lineTo(-s*0.8,s*0.55); c.closePath(); c.stroke();
  c.restore();
}
function gBow(c,x,y,s,col){
  c.save(); c.translate(x,y); c.fillStyle=col;
  [-1,1].forEach(function(side){
    c.save(); c.rotate(side*0.5);
    c.beginPath(); c.ellipse(side*s*0.62,0,s*0.66,s*0.40,side*0.35,0,6.2832); c.fill();
    c.restore();
    c.beginPath(); c.moveTo(0,s*0.2);
    c.quadraticCurveTo(side*s*0.5,s*0.75,side*s*0.34,s*1.25);
    c.lineTo(side*s*0.08,s*1.05); c.quadraticCurveTo(side*s*0.16,s*0.6,0,s*0.35);
    c.closePath(); c.fill();
  });
  circle(c,0,0,s*0.34,col);
  circle(c,-s*0.10,-s*0.10,s*0.12,'rgba(255,255,255,.5)');
  c.restore();
}
function gParcel(c,x,y,s,rot){
  c.save(); c.translate(x,y); c.rotate(rot);
  c.fillStyle='#c98d54'; roundRect(c,-s,-s*0.72,s*2,s*1.44,s*0.16); c.fill();
  c.strokeStyle='#8a5a34'; c.lineWidth=Math.max(1.6,s*0.14);
  c.beginPath(); c.moveTo(-s,0); c.lineTo(s,0); c.stroke();
  c.beginPath(); c.moveTo(0,-s*0.72); c.lineTo(0,s*0.72); c.stroke();
  c.fillStyle='#fff6ea'; c.fillRect(s*0.18,-s*0.52,s*0.62,s*0.42);
  c.restore();
}
function gBroom(c,x,y,s,rot,t){
  c.save(); c.translate(x,y); c.rotate(rot);
  c.strokeStyle='#8a5a34'; c.lineWidth=Math.max(2.4,s*0.10); c.lineCap='round';
  c.beginPath(); c.moveTo(-s,0); c.lineTo(s*0.55,0); c.stroke();
  for(var i=-3;i<=3;i++){
    c.strokeStyle=i%2?'#d9a05b':'#c98d54'; c.lineWidth=Math.max(1.8,s*0.085);
    c.beginPath(); c.moveTo(s*0.55,0);
    c.quadraticCurveTo(s*0.95,i*s*0.18+Math.sin(t*3+i)*s*0.03,s*1.34,i*s*0.36);
    c.stroke();
  }
  c.strokeStyle='#c93b3b'; c.lineWidth=Math.max(2.4,s*0.13);
  c.beginPath(); c.moveTo(s*0.52,-s*0.20); c.lineTo(s*0.66,s*0.20); c.stroke();
  c.restore();
}
function gViolin(c,x,y,s,rot,alpha){
  c.save(); c.translate(x,y); c.rotate(rot); c.globalAlpha=alpha;
  var g=c.createLinearGradient(-s,0,s,0);
  g.addColorStop(0,'#8a4a22'); g.addColorStop(0.5,'#c97a3e'); g.addColorStop(1,'#7a3e1c');
  c.fillStyle=g;
  c.beginPath(); c.ellipse(-s*0.42,0,s*0.52,s*0.66,0,0,6.2832); c.fill();
  c.beginPath(); c.ellipse(s*0.28,0,s*0.42,s*0.52,0,0,6.2832); c.fill();
  c.fillRect(-s*0.42,-s*0.34,s*0.72,s*0.68);
  c.fillStyle='#3a2412'; c.fillRect(s*0.55,-s*0.13,s*0.95,s*0.26);
  circle(c,s*1.58,0,s*0.20,'#3a2412');
  c.strokeStyle='rgba(255,240,210,.85)'; c.lineWidth=Math.max(1,s*0.045);
  [-0.09,-0.03,0.03,0.09].forEach(function(f){
    c.beginPath(); c.moveTo(-s*0.85,f*s); c.lineTo(s*1.5,f*s*0.6); c.stroke();
  });
  c.strokeStyle='#2c1a0c'; c.lineWidth=Math.max(1.4,s*0.07); c.lineCap='round';
  [[-0.1,-1],[ -0.1,1]].forEach(function(f){
    c.beginPath(); c.moveTo(-s*0.05,f[1]*s*0.18);
    c.quadraticCurveTo(s*0.10,f[1]*s*0.34,-s*0.02,f[1]*s*0.46); c.stroke();
  });
  c.restore();
}
function gCat(c,x,y,s,col,t){
  /* generic sitting-cat silhouette, tail swaying */
  c.save(); c.translate(x,y); c.fillStyle=col;
  c.beginPath(); c.ellipse(0,-s*0.42,s*0.52,s*0.62,0,0,6.2832); c.fill();
  circle(c,0,-s*1.22,s*0.44,col);
  [-1,1].forEach(function(side){
    c.beginPath(); c.moveTo(side*s*0.36,-s*1.48);
    c.lineTo(side*s*0.42,-s*1.92); c.lineTo(side*s*0.08,-s*1.60);
    c.closePath(); c.fill();
  });
  c.strokeStyle=col; c.lineWidth=s*0.20; c.lineCap='round';
  c.beginPath(); c.moveTo(s*0.44,-s*0.16);
  c.quadraticCurveTo(s*1.05,-s*0.30,s*1.02,-s*0.95+Math.sin(t*1.8)*s*0.14);
  c.stroke();
  c.restore();
}
function gFlower(c,x,y,s,petal,center,open,t,seed){
  var sway=Math.sin(t*1.5+seed*2)*0.10;
  c.save(); c.translate(x,y); c.rotate(sway);
  c.strokeStyle='#4c7a34'; c.lineWidth=Math.max(1.8,s*0.14); c.lineCap='round';
  c.beginPath(); c.moveTo(0,s*1.5); c.quadraticCurveTo(s*0.2,s*0.7,0,0); c.stroke();
  gLeaf(c,s*0.34,s*0.95,s*0.42,1.15,'#5c8a3e',0.9);
  var pr=s*(0.28+0.55*open);
  for(var i=0;i<6;i++){
    var a=i/6*6.2832+seed;
    c.save(); c.globalAlpha=0.45+0.55*open; c.fillStyle=petal;
    c.beginPath(); c.ellipse(Math.cos(a)*pr*0.72,Math.sin(a)*pr*0.72,pr*0.55,pr*0.36,a,0,6.2832);
    c.fill(); c.restore();
  }
  circle(c,0,0,s*(0.24+0.16*open),center);
  c.restore();
}
function gDew(c,x,y,r,t,seed){
  droplet(c,x,y,r,0.85);
  if(Math.sin(t*2.2+seed*5)>0.72) sparkle4(c,x+r*0.7,y-r*0.8,r*0.55,'#ffffff',0.85,t);
}
function gNote(c,x,y,s,col,alpha,rot){
  c.save(); c.translate(x,y); c.rotate(rot||0); c.globalAlpha=alpha; c.fillStyle=col;
  c.beginPath(); c.ellipse(0,0,s*0.62,s*0.46,-0.35,0,6.2832); c.fill();
  c.fillRect(s*0.48,-s*1.7,s*0.16,s*1.7);
  c.beginPath(); c.moveTo(s*0.64,-s*1.7);
  c.quadraticCurveTo(s*1.25,-s*1.45,s*1.05,-s*0.85);
  c.quadraticCurveTo(s*0.95,-s*1.25,s*0.64,-s*1.32);
  c.closePath(); c.fill();
  c.restore();
}
function gTrunk(c,x,baseY,wd,ht,t,seed,lean){
  /* great camphor trunk with roots, bark ridges and a hollow */
  c.save(); c.translate(x,baseY);
  var g=c.createLinearGradient(-wd/2,0,wd/2,0);
  g.addColorStop(0,'#4a3826'); g.addColorStop(0.45,'#6b5236'); g.addColorStop(1,'#3d2c1e');
  c.fillStyle=g; c.beginPath();
  c.moveTo(-wd*0.72,0);
  c.quadraticCurveTo(-wd*0.40,-ht*0.30,-wd*0.30,-ht*0.78);
  c.quadraticCurveTo(-wd*0.26,-ht*0.96,-wd*0.10+lean,-ht);
  c.lineTo(wd*0.16+lean,-ht);
  c.quadraticCurveTo(wd*0.30,-ht*0.80,wd*0.38,-ht*0.34);
  c.quadraticCurveTo(wd*0.52,-ht*0.10,wd*0.78,0);
  c.quadraticCurveTo(wd*0.30,-ht*0.045,0,-ht*0.02);
  c.quadraticCurveTo(-wd*0.34,-ht*0.05,-wd*0.72,0);
  c.closePath(); c.fill();
  c.save(); c.globalAlpha=0.30; c.strokeStyle='#2c1e12'; c.lineCap='round';
  for(var i=0;i<6;i++){
    var fx=-wd*0.30+i*wd*0.13;
    c.lineWidth=2+((i*37)%3);
    c.beginPath(); c.moveTo(fx,-ht*0.06);
    c.quadraticCurveTo(fx+Math.sin(i*2.4+seed)*wd*0.05,-ht*0.5,fx+lean*0.7,-ht*0.94);
    c.stroke();
  }
  c.restore();
  /* moss patches + hollow */
  c.save(); c.globalAlpha=0.42; c.fillStyle='#4c7a3e';
  [[-0.24,0.30,0.16],[0.20,0.52,0.13],[-0.10,0.72,0.11]].forEach(function(m){
    c.beginPath(); c.ellipse(m[0]*wd,-ht*m[1],wd*m[2],ht*m[2]*0.5,0.4,0,6.2832); c.fill();
  }); c.restore();
  c.fillStyle='#1e140c';
  c.beginPath(); c.ellipse(wd*0.02,-ht*0.34,wd*0.125,ht*0.095,0.1,0,6.2832); c.fill();
  c.strokeStyle='rgba(232,200,114,.35)'; c.lineWidth=2.4;
  c.beginPath(); c.ellipse(wd*0.02,-ht*0.34,wd*0.145,ht*0.11,0.1,0,6.2832); c.stroke();
  c.restore();
}
function gCanopy(c,w,t,seed,colA,colB){
  var p=pts('gcan'+seed,16,seed);
  for(var i=0;i<16;i++){
    var x=p[i][0]*w, y=-16+p[i][1]*50+Math.sin(t*0.7+i*1.9)*4;
    var r=30+p[i][2]*56;
    c.save(); c.globalAlpha=0.92;
    circle(c,x,y,r*0.78,i%2?colA:colB);
    circle(c,x-r*0.55,y+r*0.22,r*0.52,colB);
    circle(c,x+r*0.55,y+r*0.18,r*0.56,i%2?colB:colA);
    /* lit leaf flecks on the underside */
    for(var lk=0;lk<4;lk++){
      var lx=x+(p[(i+lk)%16][0]-0.5)*r*1.5, ly=y+r*(0.28+p[(i+lk)%16][1]*0.4);
      gLeaf(c,lx,ly,8+p[(i+lk)%16][2]*8,lk*1.6+Math.sin(t+i+lk)*0.2,
        lk%2?'#5da85e':'#8bd17c',0.8);
    }
    c.restore();
  }
}
function gRays(c,w,h,t,col,alpha){
  c.save(); c.globalAlpha=alpha; c.fillStyle=col;
  for(var i=0;i<5;i++){
    var x0=w*(0.08+i*0.22)+Math.sin(t*0.22+i*1.7)*w*0.02;
    c.beginPath();
    c.moveTo(x0,0); c.lineTo(x0+w*0.07,0);
    c.lineTo(x0+w*0.30,h); c.lineTo(x0+w*0.13,h);
    c.closePath(); c.fill();
  }
  c.restore();
}
function gTrail(c,art,progress,t,draw,n){
  /* progress trail under the art: n motifs, lit up to progress,
     the current one lifted/bobbing. Returns trail y. */
  var cx=art.x+art.s/2, tw=art.s*0.94, x0=cx-tw/2, ty=art.y+art.s+38;
  var p=typeof progress==='number'?Math.min(1,Math.max(0,progress)):0;
  for(var k=0;k<n;k++){
    var f=n>1?k/(n-1):0.5, fx=x0+tw*f;
    var lit=f<=p+0.001, cur=Math.abs(f-p)<0.5/(n-1);
    var lift=cur?Math.abs(Math.sin(t*3.2))*5:(lit?Math.abs(Math.sin(t*2.4+k))*2:0);
    draw(fx,ty-lift,lit,cur,k,f);
  }
  return ty;
}
function gArcProgress(c,cx,cy,r,p,col,width,alpha){
  c.save(); c.globalAlpha=alpha==null?0.9:alpha;
  c.strokeStyle=col; c.lineWidth=width; c.lineCap='round';
  c.beginPath(); c.arc(cx,cy,r,-1.5708,-1.5708+6.2832*Math.min(1,Math.max(0,p))); c.stroke();
  c.restore();
}

Object.assign(BACKDROPS, {
totoro_forest: function(c,w,h,t,playing){
  grad(c,w,h,[[0,'#2c5a38'],[0.5,'#1d3a24'],[1,'#12261a']]);
  gRays(c,w,h,t,'#ffe9a8',0.07+0.03*Math.sin(t*0.6));
  /* far tree silhouettes, slow parallax */
  var fp=pts('gtf',9,701);
  fp.forEach(function(q,i){
    var x=((q[0]+t*0.0016*(i%3+1))%1.15-0.07)*w;
    c.save(); c.globalAlpha=0.38; c.fillStyle='#17301f';
    c.fillRect(x-5,h*0.30,10,h*0.70);
    circle(c,x,h*0.26,34+q[2]*32,'#17301f');
    circle(c,x-26-q[2]*14,h*0.32,24+q[2]*20,'#1d3a24');
    circle(c,x+26+q[2]*14,h*0.31,26+q[2]*20,'#17301f');
    c.restore();
  });
  gTrunk(c,w*0.90,h,Math.min(w,h)*0.34,h*0.94,t,1,-w*0.03);
  gTrunk(c,w*0.06,h,Math.min(w,h)*0.22,h*0.72,t,2,w*0.02);
  gCanopy(c,w,t,703,'#2f6b3e','#3e7d4e');
  /* hanging vines with leaves */
  var vp=pts('gtv',7,704);
  vp.forEach(function(q,i){
    var x=q[0]*w, len=h*(0.16+q[2]*0.22), sway=Math.sin(t*0.9+i*2.1)*12;
    c.strokeStyle='rgba(76,138,88,.75)'; c.lineWidth=2.4; c.lineCap='round';
    c.beginPath(); c.moveTo(x,0);
    c.quadraticCurveTo(x+sway*0.4,len*0.55,x+sway,len); c.stroke();
    for(var k=1;k<=3;k++)
      gLeaf(c,x+sway*k/3,len*k/3,9+q[3]*7,(k%2?0.9:-0.9)+Math.sin(t+i+k)*0.2,'#5da85e',0.85);
  });
  /* soot sprites wandering the undergrowth */
  for(var i=0;i<7;i++){
    var q=pts('gts',9,705)[i];
    var sx=(0.08+q[0]*0.84)*w+Math.sin(t*(0.24+q[3]*0.2)+i*2.6)*w*0.045;
    var sy=(0.30+q[1]*0.58)*h+Math.cos(t*(0.34+q[2]*0.25)+i*1.8)*14;
    gSoot(c,sx,sy,9+q[2]*13,t,i,0.92);
  }
  fall(c,w,h,t*(playing?1:0.55),16,706,function(x,y,q,tt){
    gLeaf(c,x,y,7+q[2]*8,Math.sin(tt*1.3+q[3]*9)*1.6,q[3]>0.5?'#8bd17c':'#e8c872',0.55);
  });
  /* dust motes in the light */
  var dp=pts('gtd',26,707);
  dp.forEach(function(q,i){
    var tw=0.3+0.7*Math.abs(Math.sin(t*1.1+i*2.3));
    c.save(); c.globalAlpha=0.5*tw;
    circle(c,(q[0]+Math.sin(t*0.18+i)*0.012)*w,q[1]*h,1.6+q[2]*2,'#fff2c8');
    c.restore();
  });
  gGrass(c,w,h,t,708,42,'#2f6b3e',0.85,1.0,h*0.10);
  gFern(c,w*0.14,h,h*0.13,0.4,'#3e7d4e',0.9,t,1);
  gFern(c,w*0.84,h,h*0.11,-0.4,'#356b42',0.9,t,2);
},
spirited_bathhouse: function(c,w,h,t,playing){
  grad(c,w,h,[[0,'#2c1220'],[0.42,'#6b2430'],[0.72,'#a03a2a'],[1,'#431a12']]);
  stars(c,w,h*0.34,t,44,'#ffe3c8',711);
  crescent(c,w*0.84,h*0.13,Math.min(w,h)*0.055,'#f7e3a1','#4a1c2a');
  glow(c,w*0.84,h*0.13,Math.min(w,h)*0.20,'#f2d98c',0.30);
  /* distant town rooftops, two parallax layers */
  [0.66,0.74].forEach(function(base,k){
    var p=pts('gsb'+k,8,712+k);
    c.fillStyle=k?'rgba(46,20,24,.92)':'rgba(74,32,40,.75)';
    c.beginPath(); c.moveTo(0,h); c.lineTo(0,h*base);
    for(var i=0;i<8;i++){
      var x=i/8*w, rh=h*(0.03+p[i][2]*0.05);
      c.lineTo(x+w/16,h*base-rh); c.lineTo(x+w/8,h*base);
    }
    c.lineTo(w,h); c.closePath(); c.fill();
    gWindows(c,0,h*(base+0.02),w,h*0.10,t,714+k,16,2,'#ffca7a');
  });
  /* the bathhouse itself along the bottom: tiered roofs, lit windows */
  var bw=Math.min(w*0.86,560), bx=w/2-bw/2, by=h*0.985;
  c.fillStyle='#3a1c14'; c.fillRect(bx,by-h*0.20,bw,h*0.20);
  gWindows(c,bx+bw*0.06,by-h*0.185,bw*0.88,h*0.15,t,716,9,2,'#ffd9a0');
  gRoof(c,w/2,by-h*0.20,bw*1.06,h*0.055,'#241014','#5a2c22');
  c.fillStyle='#46241a'; c.fillRect(bx+bw*0.22,by-h*0.315,bw*0.56,h*0.115);
  gWindows(c,bx+bw*0.27,by-h*0.30,bw*0.46,h*0.085,t,717,6,1,'#ffe3a3');
  gRoof(c,w/2,by-h*0.315,bw*0.68,h*0.06,'#2c1418','#6b3428');
  c.fillStyle='#522a1e'; c.fillRect(bx+bw*0.38,by-h*0.405,bw*0.24,h*0.09);
  gRoof(c,w/2,by-h*0.405,bw*0.36,h*0.055,'#34181c','#7a3e2c');
  /* chimney steam + bath steam */
  gSteam(c,bx+bw*0.80,by-h*0.24,h*0.055,t,3,0.8,playing);
  gSteam(c,bx+bw*0.14,by-h*0.05,h*0.07,t,7,0.7,playing);
  gSteam(c,bx+bw*0.88,by-h*0.04,h*0.06,t,11,0.7,playing);
  /* lantern strings sagging across the top, swaying */
  [0.10,0.20].forEach(function(yFrac,row){
    var sag=h*0.055, sway=Math.sin(t*0.8+row*2)*6;
    c.strokeStyle='rgba(30,14,10,.8)'; c.lineWidth=2;
    c.beginPath(); c.moveTo(-10,h*yFrac);
    c.quadraticCurveTo(w/2,h*yFrac+sag*2+sway,w+10,h*yFrac); c.stroke();
    for(var i=0;i<9;i++){
      var f=(i+0.5)/9, x=f*w;
      var y=h*yFrac+Math.sin(f*Math.PI)*(sag+sway*0.5);
      gLantern(c,x,y+16,11+((i+row)%3)*2.4,1,t,i+row*9);
    }
  });
  /* rising embers */
  rise(c,w,h,t*(playing?1:0.6),20,718,function(x,y,q,tt){
    var tw=0.4+0.6*Math.abs(Math.sin(tt*2.4+q[3]*12));
    c.save(); c.globalAlpha=0.75*tw;
    circle(c,x,y,1.6+q[2]*2.6,q[3]>0.5?'#ffb347':'#ff8a5c');
    c.restore();
  });
},
howl_castle: function(c,w,h,t,playing){
  grad(c,w,h,[[0,'#a8b8e8'],[0.45,'#dfe4f7'],[0.78,'#f7dfd8'],[1,'#cfe0c8']]);
  stars(c,w,h*0.30,t,36,'#ffffff',721);
  gCloudLayer(c,w,h,t,722,6,0.06,44,'#ffffff',0.75,0.004);
  gCloudLayer(c,w,h,t,723,5,0.30,58,'#f2e8f7',0.55,0.007);
  gHills(c,w,h,t,[[0.72,'rgba(122,168,140,.55)'],[0.82,'rgba(92,140,104,.72)'],[0.92,'#5e8a6b']]);
  /* the walking castle, small in the distance, legs stepping */
  var cx=w*(0.5+0.30*Math.sin(t*0.055)), cy=h*0.84+Math.sin(t*1.1)*4;
  var s=Math.min(w,h)*0.24;
  c.save(); c.translate(cx,cy);
  /* legs */
  c.strokeStyle='#3a3448'; c.lineCap='round';
  for(var i=0;i<4;i++){
    var lx=(i-1.5)*s*0.30, step=Math.sin(t*(playing?3.4:1.6)+i*1.7);
    c.lineWidth=s*0.095;
    c.beginPath(); c.moveTo(lx,-s*0.10);
    c.quadraticCurveTo(lx+step*s*0.16,s*0.22,lx+step*s*0.30,s*0.46);
    c.stroke();
    c.lineWidth=s*0.055;
    c.beginPath(); c.moveTo(lx+step*s*0.30,s*0.46);
    c.lineTo(lx+step*s*0.30+s*0.14,s*0.50); c.stroke();
  }
  /* mismatched body: stacked houses + turrets */
  c.fillStyle='#7a6478'; roundRect(c,-s*0.52,-s*0.78,s*1.04,s*0.72,s*0.14); c.fill();
  c.fillStyle='#7d6a82'; c.fillRect(-s*0.40,-s*1.12,s*0.52,s*0.42);
  c.fillStyle='#5d4e66'; c.fillRect(s*0.08,-s*0.98,s*0.36,s*0.34);
  [[-0.14,-1.12,0.34],[0.26,-0.98,0.26],[-0.44,-0.78,0.22]].forEach(function(tw){
    c.fillStyle='#8a4a52'; c.beginPath();
    c.moveTo((tw[0]-tw[2])*s,tw[1]*s); c.lineTo(tw[0]*s,(tw[1]-0.40)*s);
    c.lineTo((tw[0]+tw[2])*s,tw[1]*s); c.closePath(); c.fill();
  });
  /* chimney + smoke puffs */
  c.fillStyle='#4a4058'; c.fillRect(s*0.34,-s*1.30,s*0.13,s*0.40);
  for(var k=0;k<5;k++){
    var u=(t*(playing?0.22:0.13)+k/5)%1;
    c.save(); c.globalAlpha=0.5*(1-u); c.fillStyle='#f4f2fb';
    circle(c,s*0.40-u*s*0.55,-s*1.34-u*s*0.62,s*(0.10+u*0.20),'#f4f2fb');
    c.restore();
  }
  gWindows(c,-s*0.44,-s*0.72,s*0.88,s*0.56,t,724,4,3,'#ffd9a0');
  /* hearth glow at the door */
  glow(c,0,-s*0.24,s*0.42,'#ff9a4c',0.5+0.18*Math.sin(t*3.2));
  c.fillStyle='#3a2c20'; roundRect(c,-s*0.11,-s*0.44,s*0.22,s*0.38,s*0.09); c.fill();
  c.restore();
  /* meadow flowers + drifting sparkles */
  var fp=pts('ghf',34,725);
  fp.forEach(function(q,i){
    var x=q[0]*w, y=h*(0.88+q[1]*0.11);
    circle(c,x,y,2.2+q[2]*2.4,['#f2a8c4','#ffe98a','#ffffff','#c3b2f5'][i%4]);
  });
  driftMotifs(c,w,h,t,726,10,function(x,y,q){
    sparkle4(c,x,y*0.7,4+q[2]*6,'#ffffff',0.5,t+q[3]*9);
  });
  gGrass(c,w,h,t,727,36,'#4c7a58',0.8,1.0,h*0.07);
},
kiki_delivery: function(c,w,h,t,playing){
  grad(c,w,h,[[0,'#f7c8a0'],[0.42,'#fbeedd'],[0.72,'#f7dfc8'],[1,'#e8c8a8']]);
  glow(c,w*0.16,h*0.15,Math.min(w,h)*0.30,'#ffd9a0',0.5);
  circle(c,w*0.16,h*0.15,Math.min(w,h)*0.065,'#fff0c0');
  gCloudLayer(c,w,h,t,731,6,0.05,40,'#ffffff',0.8,0.005);
  /* the sea, sparkling */
  var seaG=c.createLinearGradient(0,h*0.52,0,h*0.72);
  seaG.addColorStop(0,'#7cc0dc'); seaG.addColorStop(1,'#3d8ab4');
  c.fillStyle=seaG; c.fillRect(0,h*0.52,w,h*0.20);
  c.fillStyle='rgba(255,246,234,.65)'; c.fillRect(0,h*0.52,w,2.4);
  var sp=pts('gks',40,732);
  sp.forEach(function(q,i){
    var tw=0.3+0.7*Math.abs(Math.sin(t*2+q[3]*16));
    c.save(); c.globalAlpha=0.65*tw; c.strokeStyle='#eaf7ff'; c.lineWidth=2; c.lineCap='round';
    var x=((q[0]+t*0.008)%1.05-0.02)*w, y=h*(0.54+q[1]*0.16);
    c.beginPath(); c.moveTo(x,y); c.lineTo(x+10+q[2]*16,y); c.stroke();
    c.restore();
  });
  /* harbour boats bobbing */
  [0.24,0.68,0.86].forEach(function(fx,i){
    var bx=fx*w+Math.sin(t*0.5+i*2.4)*8, by=h*(0.60+i*0.035)+Math.sin(t*1.3+i*2)*3;
    c.fillStyle='#6b4238'; c.beginPath();
    c.moveTo(bx-24,by); c.lineTo(bx+24,by); c.lineTo(bx+15,by+10); c.lineTo(bx-15,by+10);
    c.closePath(); c.fill();
    c.strokeStyle='#4a2c22'; c.lineWidth=2.4;
    c.beginPath(); c.moveTo(bx,by); c.lineTo(bx,by-30); c.stroke();
    c.fillStyle='#fff6ea'; c.beginPath();
    c.moveTo(bx+2,by-29); c.lineTo(bx+2,by-4); c.lineTo(bx+19,by-4); c.closePath(); c.fill();
  });
  /* coastal town: layered rooftops */
  [0.76,0.86].forEach(function(base,k){
    var p=pts('gkt'+k,9,733+k);
    var tx2=-6;
    for(var i=0;i<9;i++){
      var bw2=w/9*(0.78+p[i][3]*0.55), x=tx2, bh=h*(0.09+p[i][2]*0.12+k*0.04);
      tx2+=bw2+3;
      c.fillStyle=['#f2dfc8','#e8cdb2','#f7e8d4','#e2bfa4','#eed8c0'][(i+k*2)%5];
      c.fillRect(x+2,h*base-bh+bh*0.3,bw2-4,bh);
      gRoof(c,x+bw2/2,h*base-bh+bh*0.3,bw2*1.04,bh*0.36,
        ['#b5503a','#c96a4a','#a84a3a','#8a5a6b'][(i+k)%4],null);
      gWindows(c,x+6,h*base-bh+bh*0.42,bw2-12,bh*0.5,t,735+k*9+i,2,2,'#ffd9a0');
    }
    c.fillStyle=k?'#d8b294':'#e2c4a4'; c.fillRect(0,h*base+h*0.06,w,h);
  });
  /* gulls */
  for(var gi=0;gi<6;gi++){
    var q=pts('gkg',6,737)[gi];
    var gx=((q[0]+t*(playing?0.016:0.009))%1.2-0.1)*w;
    gBird(c,gx,h*(0.14+q[1]*0.26)+Math.sin(t*1.4+gi*2)*10,13+q[2]*9,t,gi,'rgba(90,70,60,.75)');
  }
  /* a delivery flight crossing now and then: broom + parcel + bow */
  var fu=(t*0.045)%1.6;
  if(fu<1){
    var fx2=-0.12*w+fu*1.24*w, fy2=h*0.30-Math.sin(fu*Math.PI)*h*0.10+Math.sin(t*2.2)*6;
    for(var k2=1;k2<=5;k2++)
      sparkle4(c,fx2-k2*26,fy2+Math.sin(t*3+k2)*7+k2*3,7-k2,'#e88bb0',0.55-k2*0.09,t+k2);
    gBroom(c,fx2,fy2,52,-0.10,t);
    gParcel(c,fx2+6,fy2+26,13,Math.sin(t*2.2)*0.14);
    gBow(c,fx2-8,fy2-20,11,'#c93b3b');
  }
  /* bunting across the top */
  var sag=h*0.05;
  c.strokeStyle='rgba(120,80,60,.6)'; c.lineWidth=2;
  c.beginPath(); c.moveTo(-8,h*0.045);
  c.quadraticCurveTo(w/2,h*0.045+sag*2,w+8,h*0.045); c.stroke();
  for(var bi=0;bi<11;bi++){
    var bf=(bi+0.5)/11, bx2=bf*w, by2=h*0.045+Math.sin(bf*Math.PI)*sag;
    c.save(); c.translate(bx2,by2); c.rotate(Math.sin(t*1.8+bi*1.4)*0.16);
    c.fillStyle=['#c93b3b','#f2a93b','#5aa9c8','#8bd17c'][bi%4];
    c.beginPath(); c.moveTo(-9,0); c.lineTo(9,0); c.lineTo(0,17); c.closePath(); c.fill();
    c.restore();
  }
},
ponyo_ocean: function(c,w,h,t,playing){
  grad(c,w,h,[[0,'#3d9fd8'],[0.4,'#1773ad'],[0.75,'#0f5f96'],[1,'#0a4d80']]);
  /* sun rays through the water */
  gRays(c,w,h,t,'#bfefff',0.07);
  glow(c,w*0.5,h*0.06,Math.min(w,h)*0.42,'#d8f4ff',0.35);
  /* a great curling wave on the left */
  c.save(); c.globalAlpha=0.85;
  var wx=w*0.10, wy=h*0.34, wr=Math.min(w,h)*0.30;
  for(var i=0;i<4;i++){
    c.strokeStyle=['#7dd3fc','#5ab8e8','#3d9fd8','#bfefff'][i];
    c.lineWidth=wr*(0.16-i*0.028); c.lineCap='round';
    c.beginPath();
    c.arc(wx+Math.sin(t*0.7)*6,wy,wr*(1-i*0.20),Math.PI*0.72,Math.PI*2.05+Math.sin(t*0.9+i)*0.06);
    c.stroke();
  }
  c.restore();
  gFoam(c,w,h,t,741,26,0.20,'#eaf7ff');
  /* fish school swimming through, two depths */
  for(var fi=0;fi<11;fi++){
    var q=pts('gpf',11,742)[fi];
    var dir=fi%3?1:-1;
    var fx=((q[0]+t*(playing?0.020:0.011)*dir)%1.25+1.25)%1.25-0.12;
    fish(c,fx*w,h*(0.24+q[1]*0.52)+Math.sin(t*1.6+fi*2)*9,16+q[2]*16,dir,
      ['#ff8a5c','#ffd166','#5cc8f2','#f28bb4'][fi%4],
      ['#c93b3b','#e89b1c','#2e6f9e','#c44a68'][fi%4],t,fi*1.7);
  }
  /* a red ribbon of current swirling past */
  c.save(); c.globalAlpha=0.40; c.strokeStyle='#ff6b57'; c.lineCap='round';
  for(var ri=0;ri<3;ri++){
    c.lineWidth=4-ri*1.1; c.beginPath();
    for(var x=0;x<=w;x+=16){
      var y=h*(0.58+ri*0.035)+Math.sin(x/w*7.5-t*(playing?1.7:0.9)+ri*1.4)*h*0.028;
      x===0?c.moveTo(x,y):c.lineTo(x,y);
    }
    c.stroke();
  }
  c.restore();
  /* layered waves along the bottom */
  gWaveBand(c,w,h,t,0.78,h*0.020,'#2e8ac4',0.75,playing?1.5:0.8,0);
  gWaveBand(c,w,h,t,0.86,h*0.024,'#1773ad',0.85,playing?1.9:1.0,2.2);
  gWaveBand(c,w,h,t,0.93,h*0.026,'#0f5f96',0.95,playing?2.3:1.2,4.1);
  gFoam(c,w,h,t,743,20,0.80,'#ffffff');
  rise(c,w,h,t*(playing?1:0.6),24,744,function(x,y,q){
    bubble(c,x,y,2.5+q[2]*7,'rgba(220,245,255,.75)');
  });
  /* sea-jellies drifting */
  [0.78,0.90].forEach(function(fx,ji){
    var jx=fx*w+Math.sin(t*0.6+ji*3)*16, jy=h*(0.30+ji*0.22)+Math.sin(t*0.9+ji*2)*12;
    var pulse=1+0.10*Math.sin(t*2.4+ji*2);
    c.save(); c.globalAlpha=0.55; c.fillStyle=ji?'#f2a8c4':'#b7a8e8';
    c.beginPath(); c.ellipse(jx,jy,20*pulse,15/pulse,0,Math.PI,0); c.closePath(); c.fill();
    c.strokeStyle=ji?'#f2a8c4':'#b7a8e8'; c.lineWidth=2.4; c.lineCap='round';
    for(var ti=-2;ti<=2;ti++){
      c.beginPath(); c.moveTo(jx+ti*7,jy);
      c.quadraticCurveTo(jx+ti*7+Math.sin(t*2.2+ti+ji)*7,jy+24,
        jx+ti*8+Math.sin(t*2.2+ti*1.4+ji)*10,jy+44);
      c.stroke();
    }
    c.restore();
  });
},
laputa_sky: function(c,w,h,t,playing){
  grad(c,w,h,[[0,'#0c1626'],[0.45,'#16283f'],[0.78,'#274a66'],[1,'#3d6a8a']]);
  stars(c,w,h*0.62,t,110,'#eaf4ff',751);
  crescent(c,w*0.13,h*0.13,Math.min(w,h)*0.058,'#f7e3a1','#101c30');
  glow(c,w*0.13,h*0.13,Math.min(w,h)*0.22,'#f2d98c',0.32);
  /* far islands at two depths */
  gIsland(c,w*0.80,h*0.30,Math.min(w,h)*0.34,t,3,'#33465e','#3e6b4e','#ffd9a0',true);
  gIsland(c,w*0.16,h*0.52,Math.min(w,h)*0.24,t,5,'#2c3e54','#356044','#ffd9a0',false);
  gIsland(c,w*0.88,h*0.60,Math.min(w,h)*0.18,t,7,'#2c3e54','#356044','#ffd9a0',false);
  /* crystal glow pulsing over the main island */
  var pulse=0.5+0.5*Math.sin(t*1.6);
  glow(c,w*0.80,h*0.24,Math.min(w,h)*0.20,'#64d8cb',0.22+0.16*pulse);
  sparkle4(c,w*0.80,h*0.24,12+5*pulse,'#bff7ec',0.9,t*0.7);
  /* a little airship crossing */
  var au=(t*0.020)%1.5;
  if(au<1){
    var ax=-0.15*w+au*1.3*w, ay=h*0.20+Math.sin(t*0.9)*8;
    c.save(); c.translate(ax,ay);
    c.fillStyle='#8a6a4a'; c.beginPath(); c.ellipse(0,0,44,15,0,0,6.2832); c.fill();
    c.fillStyle='#a8825c'; c.beginPath(); c.ellipse(-6,-4,36,10,0,0,6.2832); c.fill();
    c.fillStyle='#5a4230'; roundRect(c,-16,12,32,11,5); c.fill();
    gWindows(c,-14,13,28,9,t,752,4,1,'#ffd9a0');
    c.fillStyle='#7a5a3e';
    c.beginPath(); c.moveTo(-42,0); c.lineTo(-58,-13); c.lineTo(-54,0); c.lineTo(-58,13);
    c.closePath(); c.fill();
    var prop=Math.sin(t*(playing?24:9))*13;
    c.strokeStyle='#d8c8a8'; c.lineWidth=2.6; c.lineCap='round';
    c.beginPath(); c.moveTo(-60,-prop); c.lineTo(-60,prop); c.stroke();
    c.restore();
  }
  /* falling crystal shards */
  fall(c,w,h,t*0.5,14,753,function(x,y,q,tt){
    sparkle4(c,x,y,4+q[2]*6,'#9fe8dc',0.55,tt*1.4+q[3]*9);
  });
  /* the cloud sea, three parallax layers */
  gCloudLayer(c,w,h,t,754,7,0.76,46,'#7d9cbd',0.45,0.004);
  gCloudLayer(c,w,h,t,755,6,0.86,58,'#a8c2de',0.55,0.007);
  gCloudLayer(c,w,h,t,756,5,0.94,74,'#d8e8f7',0.75,0.011);
},
mononoke_forest: function(c,w,h,t,playing){
  grad(c,w,h,[[0,'#cfe0cc'],[0.45,'#dce8d8'],[0.8,'#b8d0b4'],[1,'#8ab08a']]);
  gRays(c,w,h,t,'#fff6d8',0.13);
  /* layered trunks, far to near (parallax drift) */
  [0.30,0.5,0.75].forEach(function(depth,k){
    var p=pts('gmt'+k,7,761+k);
    p.forEach(function(q,i){
      var x=((q[0]+t*0.0012*(k+1))%1.12-0.06)*w;
      var tw2=(10+k*13)*(0.7+q[2]*0.6);
      c.save(); c.globalAlpha=0.30+depth*0.52;
      c.fillStyle=['#7d9c82','#5d8266','#3e5c48'][k];
      c.beginPath();
      c.moveTo(x-tw2*0.72,h+10);
      c.quadraticCurveTo(x-tw2*0.34,h*0.45,x-tw2*0.30,-10);
      c.lineTo(x+tw2*0.30,-10);
      c.quadraticCurveTo(x+tw2*0.36,h*0.45,x+tw2*0.78,h+10);
      c.closePath(); c.fill();
      circle(c,x,-h*0.02,tw2*2.3,['#7d9c82','#5d8266','#3e5c48'][k]);
      circle(c,x-tw2*1.5,h*0.03,tw2*1.6,['#8fae94','#6b9274','#4c6e56'][k]);
      circle(c,x+tw2*1.5,h*0.02,tw2*1.7,['#7d9c82','#5d8266','#3e5c48'][k]);
      c.restore();
    });
  });
  /* mist bands drifting */
  [0.34,0.55,0.74].forEach(function(yFrac,k){
    var mx=((t*0.006*(k+1))%1.4-0.2)*w;
    c.save(); c.globalAlpha=0.22-k*0.04; c.fillStyle='#f2f7ec';
    c.beginPath(); c.ellipse(mx,h*yFrac,w*0.42,h*0.045,0,0,6.2832); c.fill();
    c.beginPath(); c.ellipse(mx-w*0.7,h*(yFrac+0.03),w*0.36,h*0.04,0,0,6.2832); c.fill();
    c.restore();
  });
  /* mossy rocks + ferns along the bottom */
  var rp=pts('gmr',8,764);
  rp.forEach(function(q,i){
    var x=q[0]*w, rw=34+q[2]*66;
    c.fillStyle='#6b7d6e'; c.beginPath();
    c.ellipse(x,h+6,rw,rw*0.52,0,Math.PI,0); c.closePath(); c.fill();
    c.save(); c.globalAlpha=0.7; c.fillStyle='#4c7a4e';
    c.beginPath(); c.ellipse(x-rw*0.2,h-rw*0.30,rw*0.55,rw*0.20,-0.15,0,6.2832); c.fill();
    c.restore();
    if(i%2) gFern(c,x+rw*0.5,h,h*0.10,0.3,'#3e6b48',0.9,t,i);
  });
  /* a fallen log with kodama sitting on it */
  var logY=h*0.925;
  c.fillStyle='#5a4632'; roundRect(c,w*0.08,logY,w*0.84,h*0.035,h*0.017); c.fill();
  c.save(); c.globalAlpha=0.6; c.fillStyle='#4c7a4e';
  c.beginPath(); c.ellipse(w*0.5,logY+2,w*0.40,h*0.012,0,0,6.2832); c.fill(); c.restore();
  for(var ki=0;ki<7;ki++){
    var kx=w*(0.16+ki*0.115)+Math.sin(ki*7.3)*8;
    gKodama(c,kx,logY-8,17+((ki*29)%3)*4,t,ki,Math.sin(t*0.7+ki*1.9)>0.25);
  }
  /* drifting spores + falling leaves */
  driftMotifs(c,w,h,t,765,16,function(x,y,q){
    var tw=0.35+0.65*Math.abs(Math.sin(t*1.3+q[3]*12));
    c.save(); c.globalAlpha=0.6*tw;
    circle(c,x,y,2+q[2]*3,'#fff6d8'); c.restore();
  });
  fall(c,w,h,t*(playing?0.9:0.5),13,766,function(x,y,q,tt){
    gLeaf(c,x,y,7+q[2]*7,Math.sin(tt*1.2+q[3]*9)*1.7,q[3]>0.5?'#6ba85e':'#a8c686',0.6);
  });
},
arrietty_garden: function(c,w,h,t,playing){
  grad(c,w,h,[[0,'#fdf6d8'],[0.5,'#f7f0d4'],[1,'#e2e8bc']]);
  glow(c,w*0.84,h*0.14,Math.min(w,h)*0.30,'#ffe98a',0.5);
  circle(c,w*0.84,h*0.14,Math.min(w,h)*0.065,'#fff3b0');
  gCloudLayer(c,w,h,t,771,5,0.05,38,'#ffffff',0.75,0.004);
  /* giant clover leaves framing the corners (borrower scale) */
  [[0.02,0.30,1],[0.98,0.22,-1],[0.04,0.64,1]].forEach(function(cl,i){
    var s=Math.min(w,h)*0.20, sway=Math.sin(t*0.9+i*2.2)*0.05;
    c.save(); c.translate(cl[0]*w,cl[1]*h); c.rotate(cl[2]*0.5+sway);
    c.strokeStyle='#4c7a34'; c.lineWidth=5; c.lineCap='round';
    c.beginPath(); c.moveTo(0,s*1.1); c.quadraticCurveTo(cl[2]*s*0.2,s*0.5,0,0); c.stroke();
    for(var li=0;li<3;li++){
      var a=-1.5708+(li-1)*1.05;
      c.fillStyle=['#5da85e','#4c9448','#6bb86b'][li];
      c.beginPath();
      c.ellipse(Math.cos(a)*s*0.52,Math.sin(a)*s*0.52,s*0.50,s*0.42,a,0,6.2832);
      c.fill();
      c.save(); c.globalAlpha=0.35; c.fillStyle='#dff2c8';
      c.beginPath(); c.ellipse(Math.cos(a)*s*0.40,Math.sin(a)*s*0.40,s*0.26,s*0.16,a,0,6.2832);
      c.fill(); c.restore();
    }
    gDew(c,s*0.30,-s*0.42,s*0.13,t,i+2);
    c.restore();
  });
  /* tall grass at the edges, shorter in the middle */
  gGrass(c,w,h,t,772,56,'#6ba85e',0.7,1.0,h*0.14);
  gGrass(c,w,h,t,773,36,'#4c8a44',0.85,1.0,h*0.095);
  /* flowers through the garden */
  var fp=pts('gaf',14,774);
  fp.forEach(function(q,i){
    gFlower(c,q[0]*w,h*(0.82+q[1]*0.13),13+q[2]*11,
      ['#f2a8c4','#ffffff','#c3b2f5','#ffd166'][i%4],'#f2a93b',0.85,t,i);
  });
  /* a ladybug crawling a leaf, back and forth */
  var lu=0.5+0.5*Math.sin(t*(playing?0.30:0.17));
  var lx=w*(0.12+lu*0.22), ly=h*0.625+Math.sin(lu*9)*4;
  gLeaf(c,w*0.23,h*0.66,Math.min(w,h)*0.15,1.35,'#5da85e',0.95);
  c.save(); c.translate(lx,ly); c.rotate(Math.cos(t*(playing?0.30:0.17))>0?0.12:Math.PI-0.12);
  circle(c,0,0,11,'#d83a2e');
  c.strokeStyle='#2c1a12'; c.lineWidth=2.2;
  c.beginPath(); c.moveTo(-11,0); c.lineTo(11,0); c.stroke();
  [[-5,-5],[3,-6],[-2,5],[6,4]].forEach(function(s2){ circle(c,s2[0],s2[1],2.4,'#2c1a12'); });
  circle(c,11,0,5,'#2c1a12');
  c.restore();
  /* butterfly on a wandering path */
  var bx=w*(0.5+0.34*Math.sin(t*0.23)), by=h*(0.34+0.13*Math.sin(t*0.41+1));
  var flap=Math.abs(Math.sin(t*(playing?11:6)));
  c.save(); c.translate(bx,by); c.rotate(Math.cos(t*0.23)*0.5);
  [-1,1].forEach(function(side){
    c.save(); c.scale(side*(0.35+0.65*flap),1); c.fillStyle='#f2a8c4';
    c.beginPath(); c.ellipse(13,-6,14,9,-0.5,0,6.2832); c.fill();
    c.fillStyle='#e88bb0';
    c.beginPath(); c.ellipse(11,7,11,7,0.5,0,6.2832); c.fill();
    c.restore();
  });
  c.fillStyle='#4a3436'; c.beginPath(); c.ellipse(0,0,3.4,11,0,0,6.2832); c.fill();
  c.restore();
  /* borrower props: a button and a thimble at the bottom corner */
  c.save(); c.translate(w*0.90,h*0.945); c.rotate(0.3);
  circle(c,0,0,24,'#e88bb0'); circle(c,0,0,18,'#f2a8c4');
  [[-6,-6],[6,-6],[-6,6],[6,6]].forEach(function(hole){ circle(c,hole[0],hole[1],3,'#b85a82'); });
  c.restore();
  c.save(); c.translate(w*0.10,h*0.965);
  c.fillStyle='#c8ccd4'; c.beginPath();
  c.moveTo(-20,0); c.quadraticCurveTo(-19,-34,0,-38);
  c.quadraticCurveTo(19,-34,20,0); c.closePath(); c.fill();
  c.fillStyle='#a8adb8'; c.fillRect(-21,-5,42,6);
  c.save(); c.globalAlpha=0.5; c.fillStyle='#7d828e';
  for(var di=0;di<12;di++) circle(c,-13+(di%4)*9,-26+Math.floor(di/4)*9,1.8,'#7d828e');
  c.restore(); c.restore();
  /* pollen motes */
  driftMotifs(c,w,h,t,775,18,function(x,y,q){
    c.save(); c.globalAlpha=0.45;
    circle(c,x,y,1.8+q[2]*2.6,'#f2d98c'); c.restore();
  });
},
whisper_heart: function(c,w,h,t,playing){
  grad(c,w,h,[[0,'#7a4a52'],[0.42,'#c97a52'],[0.72,'#e8a84c'],[1,'#3d2817']]);
  glow(c,w*0.72,h*0.34,Math.min(w,h)*0.34,'#ffd9a0',0.55);
  circle(c,w*0.72,h*0.34,Math.min(w,h)*0.085,'#ffe9b8');
  gCloudLayer(c,w,h,t,781,6,0.08,46,'#f7c8a0',0.55,0.004);
  /* hillside town silhouettes with lit windows */
  [0.72,0.84].forEach(function(base,k){
    var p=pts('gwt'+k,8,782+k);
    for(var i=0;i<8;i++){
      var bw2=w/8, x=i*bw2, bh=h*(0.09+p[i][2]*0.09+k*0.05);
      c.fillStyle=k?'#4a2c1c':'#6b4232';
      c.fillRect(x+2,h*base-bh+bh*0.32,bw2-4,bh);
      gRoof(c,x+bw2/2,h*base-bh+bh*0.32,bw2*1.04,bh*0.36,k?'#2c1a10':'#46281c',null);
      gWindows(c,x+7,h*base-bh+bh*0.45,bw2-14,bh*0.48,t,784+k*8+i,2,2,'#ffd9a0');
    }
    c.fillStyle=k?'#38220f':'#54341f'; c.fillRect(0,h*base+h*0.05,w,h);
  });
  /* clock tower */
  var tx=w*0.16, ty=h*0.80;
  c.fillStyle='#4a2c1c'; c.fillRect(tx-17,ty-h*0.30,34,h*0.30);
  gRoof(c,tx,ty-h*0.30,52,h*0.055,'#2c1a10',null);
  glow(c,tx,ty-h*0.245,30,'#ffd9a0',0.5);
  circle(c,tx,ty-h*0.245,14,'#fff3d8');
  c.strokeStyle='#4a2c1c'; c.lineWidth=2.4; c.lineCap='round';
  c.beginPath(); c.moveTo(tx,ty-h*0.245);
  c.lineTo(tx+Math.cos(t*0.05-1.57)*8,ty-h*0.245+Math.sin(t*0.05-1.57)*8); c.stroke();
  c.lineWidth=1.8; c.beginPath(); c.moveTo(tx,ty-h*0.245);
  c.lineTo(tx+Math.cos(t*0.6-1.57)*11,ty-h*0.245+Math.sin(t*0.6-1.57)*11); c.stroke();
  /* a cat on a rooftop, tail swaying */
  gCat(c,w*0.82,h*0.875,26,'#2c1a10',t);
  /* music notes drifting up from the antique shop */
  rise(c,w,h,t*(playing?0.8:0.45),9,786,function(x,y,q,tt){
    gNote(c,x,y,8+q[2]*7,'#ffe9b8',0.55,Math.sin(tt+q[3]*9)*0.4);
  });
  /* loose pages fluttering */
  fall(c,w,h,t*0.55,5,787,function(x,y,q,tt){
    c.save(); c.translate(x,y); c.rotate(Math.sin(tt*1.6+q[3]*9)*1.1);
    c.globalAlpha=0.75; c.fillStyle='#fff6ea';
    c.fillRect(-9,-12,18,24);
    c.globalAlpha=0.4; c.fillStyle='#8a6a4a';
    for(var li=0;li<4;li++) c.fillRect(-6,-8+li*5,12,1.6);
    c.restore();
  });
  /* warm string lights */
  var sag=h*0.045;
  c.strokeStyle='rgba(44,26,16,.75)'; c.lineWidth=2;
  c.beginPath(); c.moveTo(-8,h*0.06);
  c.quadraticCurveTo(w/2,h*0.06+sag*2,w+8,h*0.06); c.stroke();
  for(var bi=0;bi<10;bi++){
    var bf=(bi+0.5)/10, bx=bf*w, by=h*0.06+Math.sin(bf*Math.PI)*sag;
    var flick=0.75+0.25*Math.sin(t*2.4+bi*2.2);
    glow(c,bx,by+9,17,'#ffb347',0.55*flick);
    circle(c,bx,by+9,4.2,'#ffe3a3');
  }
},
wind_rises: function(c,w,h,t,playing){
  grad(c,w,h,[[0,'#a8d4ee'],[0.38,'#d8ecf2'],[0.66,'#f7e3b8'],[1,'#f2d9a0']]);
  glow(c,w*0.78,h*0.18,Math.min(w,h)*0.36,'#ffe9a8',0.55);
  circle(c,w*0.78,h*0.18,Math.min(w,h)*0.07,'#fff3c8');
  gCloudLayer(c,w,h,t,791,6,0.05,42,'#ffffff',0.9,0.005);
  gCloudLayer(c,w,h,t,792,5,0.36,58,'#fff6e0',0.7,0.008);
  /* wind streaks, sparse */
  var wp=pts('gww',8,793);
  wp.forEach(function(q,i){
    var x=((q[0]+t*(playing?0.030:0.016))%1.3-0.15)*w;
    var y=h*(0.14+q[1]*0.45);
    c.save(); c.globalAlpha=0.4; c.strokeStyle='#ffffff'; c.lineWidth=2.4; c.lineCap='round';
    c.beginPath(); c.moveTo(x,y);
    c.quadraticCurveTo(x+34,y-7,x+72+q[2]*40,y-2); c.stroke();
    c.restore();
  });
  /* the little plane on a gentle looping path + smooth contrail */
  var pu=(t*0.024)%1;
  function flightPos(u){
    return [w*(0.5+0.38*Math.sin(u*6.2832)),
            h*(0.30+0.085*Math.sin(u*12.566+1.2))];
  }
  for(var k=16;k>=1;k--){
    var p0=flightPos((pu-(k+1)*0.005+1)%1), p1=flightPos((pu-k*0.005+1)%1);
    c.save();
    c.globalAlpha=0.55*(1-k/17); c.strokeStyle='#ffffff';
    c.lineWidth=2.5+(16-k)*0.55; c.lineCap='round';
    c.beginPath(); c.moveTo(p0[0],p0[1]+10); c.lineTo(p1[0],p1[1]+10); c.stroke();
    c.restore();
  }
  var pos=flightPos(pu), ahead=flightPos((pu+0.004)%1);
  var ang=Math.atan2(ahead[1]-pos[1],ahead[0]-pos[0]);
  /* keep her mostly level — banking, never looping vertical */
  if(Math.cos(ang)<0) ang=Math.PI-ang;
  ang=Math.max(-0.42,Math.min(0.42,ang));
  var flip=Math.cos(Math.atan2(ahead[1]-pos[1],ahead[0]-pos[0]))<0;
  c.save();
  if(flip){ c.translate(pos[0],0); c.scale(-1,1); c.translate(-pos[0],0); }
  gPlane(c,pos[0],pos[1],42,flip?-ang:ang,t,playing);
  c.restore();
  /* paper planes gliding lower */
  for(var pi=0;pi<3;pi++){
    var q=pts('gwp',4,794)[pi];
    var px=((q[0]+t*(playing?0.018:0.010))%1.25-0.12)*w;
    var py=h*(0.50+q[1]*0.20)+Math.sin(t*1.5+pi*2.4)*13;
    gPaperPlane(c,px,py,16+q[2]*9,Math.sin(t*1.5+pi*2.4)*0.3,0.95);
  }
  for(var gi=0;gi<4;gi++){
    var gq=pts('gwg',5,795)[gi];
    gBird(c,((gq[0]+t*0.012)%1.2-0.1)*w,h*(0.14+gq[1]*0.18),11+gq[2]*7,t,gi,'rgba(90,70,50,.7)');
  }
  gHills(c,w,h,t,[[0.78,'rgba(150,185,130,.7)'],[0.88,'rgba(110,155,100,.9)'],[0.96,'#5e8a6b']]);
  /* field stripes on the near hill */
  c.save(); c.globalAlpha=0.20; c.strokeStyle='#3e6b48'; c.lineWidth=3;
  for(var fi2=0;fi2<6;fi2++){
    c.beginPath();
    c.moveTo(w*(fi2/6),h);
    c.quadraticCurveTo(w*(fi2/6+0.05),h*0.93,w*(fi2/6+0.10),h*0.885);
    c.stroke();
  }
  c.restore();
  gGrass(c,w,h,t,796,44,'#4c7a58',0.85,1.0,h*0.07);
  var fp=pts('gwf',26,797);
  fp.forEach(function(q,i){
    circle(c,q[0]*w,h*(0.91+q[1]*0.08),2+q[2]*2.2,['#ffffff','#ffd166','#f2a8c4'][i%3]);
  });
}
});

Object.assign(SCENES, {
totoro_hollow: function(c,w,h,t,playing,art,progress){
  var cx=art.x+art.s/2, cy=art.y+art.s/2;
  /* the great trunk arching around the artwork */
  gTrunk(c,art.x-6,art.y+art.s+16,art.s*0.25,art.s*1.16,t,3,art.s*0.05);
  gTrunk(c,art.x+art.s+6,art.y+art.s+16,art.s*0.22,art.s*1.08,t,4,-art.s*0.04);
  /* canopy over the top */
  var cp=pts('gthc',11,801);
  cp.forEach(function(q,i){
    var x=art.x+q[0]*art.s, y=art.y-26+q[1]*28+Math.sin(t*0.9+i*1.8)*3.5;
    var r=24+q[2]*28;
    circle(c,x,y,r*0.8,i%2?'#2f6b3e':'#3e7d4e');
    circle(c,x-r*0.55,y+r*0.24,r*0.54,'#356b42');
    circle(c,x+r*0.55,y+r*0.20,r*0.56,i%2?'#3e7d4e':'#2f6b3e');
    gLeaf(c,x-r*0.2,y+r*0.42,9+q[2]*7,i*1.4,'#8bd17c',0.85);
  });
  glow(c,cx,cy,art.s*0.72,'#ffe9a8',0.16+0.05*Math.sin(t*1.4));
  /* soots peeking from the hollow corners */
  gSoot(c,art.x+16,art.y+art.s-8,17,t,21,0.97);
  gSoot(c,art.x+art.s-14,art.y+22,13,t,22,0.97);
  gSoot(c,art.x+art.s-30,art.y+art.s+2,11,t,23,0.95);
  fall(c,w,h,t*0.7,9,802,function(x,y,q,tt){
    if(Math.abs(x-cx)<art.s*0.62&&y>art.y-30&&y<art.y+art.s+50)
      gLeaf(c,x,y,7+q[2]*7,Math.sin(tt*1.4+q[3]*9)*1.6,'#8bd17c',0.7);
  });
  /* progress: soot sprites walking the branch under the art,
     an acorn waiting at the end */
  var ty=art.y+art.s+38, tw=art.s*0.94, x0=cx-tw/2;
  c.strokeStyle='#5a4632'; c.lineWidth=7; c.lineCap='round';
  c.beginPath(); c.moveTo(x0-16,ty+12);
  c.quadraticCurveTo(cx,ty+2,x0+tw+16,ty+10); c.stroke();
  c.strokeStyle='rgba(76,138,88,.8)'; c.lineWidth=3;
  c.beginPath(); c.moveTo(x0-16,ty+8);
  c.quadraticCurveTo(cx,ty-2,x0+tw+16,ty+6); c.stroke();
  var p=typeof progress==='number'?Math.min(1,Math.max(0,progress)):0;
  gTrail(c,art,p,t,function(fx,fy,lit,cur,k){
    gSoot(c,fx,fy-4,cur?15:11.5,t,k+30,lit?1:0.42);
    if(lit) gLeaf(c,fx+9,fy+8,7,0.8,'#8bd17c',0.85);
  },7);
  acorn(c,x0+tw+24,ty-2,13,0.95,0.4);
},
bathhouse_lanterns: function(c,w,h,t,playing,art,progress){
  var cx=art.x+art.s/2;
  /* shoji window frame around the art */
  c.fillStyle='#3a1c14';
  roundRect(c,art.x-15,art.y-15,art.s+30,art.s+30,14); c.fill();
  c.strokeStyle='#e8a84c'; c.lineWidth=3;
  roundRect(c,art.x-15,art.y-15,art.s+30,art.s+30,14); c.stroke();
  c.save(); c.globalAlpha=0.16; c.strokeStyle='#ffd9a0'; c.lineWidth=2;
  for(var i=1;i<4;i++){
    c.beginPath(); c.moveTo(art.x+art.s*i/4,art.y); c.lineTo(art.x+art.s*i/4,art.y+art.s); c.stroke();
    c.beginPath(); c.moveTo(art.x,art.y+art.s*i/4); c.lineTo(art.x+art.s,art.y+art.s*i/4); c.stroke();
  }
  c.restore();
  /* tiered roof over the window */
  gRoof(c,cx,art.y-14,art.s*1.22,art.s*0.17,'#241014','#7a3e2c');
  gRoof(c,cx,art.y-14-art.s*0.13,art.s*0.72,art.s*0.13,'#2c1418','#8a4a34');
  /* lantern strings at the top corners */
  [-1,1].forEach(function(side){
    var sx=cx+side*art.s*0.52, sy=art.y-art.s*0.10;
    c.strokeStyle='rgba(30,14,10,.85)'; c.lineWidth=2;
    c.beginPath(); c.moveTo(sx,sy-art.s*0.16);
    c.quadraticCurveTo(sx+side*10,sy,sx+side*4,sy+art.s*0.30); c.stroke();
    for(var k=0;k<3;k++)
      gLantern(c,sx+side*(6-k*2)+Math.sin(t*1.6+k+side)*3,
        sy+k*art.s*0.155,13-k*1.6,1,t,k+side*3);
  });
  gSteam(c,art.x-8,art.y+art.s+6,16,t,5,0.7,playing);
  gSteam(c,art.x+art.s+8,art.y+art.s+6,14,t,9,0.7,playing);
  /* progress: the lantern row under the art lights up one by one */
  var p=typeof progress==='number'?Math.min(1,Math.max(0,progress)):0;
  var ty=gTrail(c,art,p,t,function(fx,fy,lit,cur,k){
    gLantern(c,fx,fy,cur?15.5:13,lit?1:0.12,t,k+40);
  },9);
  c.strokeStyle='rgba(30,14,10,.7)'; c.lineWidth=2;
  c.beginPath(); c.moveTo(cx-art.s*0.52,ty-24);
  c.quadraticCurveTo(cx,ty-13,cx+art.s*0.52,ty-24); c.stroke();
},
howl_turret: function(c,w,h,t,playing,art,progress){
  var cx=art.x+art.s/2;
  /* mismatched turrets flanking the art */
  [-1,1].forEach(function(side){
    var tx=cx+side*(art.s/2+24), tw2=art.s*0.21;
    var topY=art.y-art.s*(side<0?0.03:0.0);
    c.fillStyle=side<0?'#6b5a72':'#7d6a82';
    c.fillRect(tx-tw2/2,topY,tw2,art.s*0.98);
    c.fillStyle='#8a4a52'; c.beginPath();
    c.moveTo(tx-tw2*0.70,topY);
    c.quadraticCurveTo(tx-tw2*0.28,topY-art.s*0.11,tx,topY-art.s*0.185);
    c.quadraticCurveTo(tx+tw2*0.28,topY-art.s*0.11,tx+tw2*0.70,topY);
    c.closePath(); c.fill();
    circle(c,tx,topY-art.s*0.20,4.4,'#f2d98c');
    c.fillStyle='rgba(58,52,72,.55)';
    c.fillRect(tx-tw2/2,topY+art.s*0.46,tw2,6);
    gWindows(c,tx-tw2*0.36,topY+art.s*0.10,tw2*0.72,art.s*0.72,t,side<0?811:812,1,4,'#ffd9a0');
    /* hearth-lit arched door at the turret foot */
    glow(c,tx,art.y+art.s*0.90,26,'#ff9a4c',0.5+0.16*Math.sin(t*3.2+side));
    c.fillStyle='#3a2c20'; c.beginPath();
    c.moveTo(tx-11,art.y+art.s*0.98); c.lineTo(tx-11,art.y+art.s*0.90);
    c.quadraticCurveTo(tx,art.y+art.s*0.845,tx+11,art.y+art.s*0.90);
    c.lineTo(tx+11,art.y+art.s*0.98); c.closePath(); c.fill();
    /* little walking leg under each turret, stepping */
    var step=Math.sin(t*(playing?3.6:1.7)+(side<0?0:Math.PI));
    c.strokeStyle='#3a3448'; c.lineCap='round'; c.lineWidth=9;
    c.beginPath(); c.moveTo(tx,art.y+art.s*0.90);
    c.quadraticCurveTo(tx+step*13,art.y+art.s+16,tx+step*22,art.y+art.s+34);
    c.stroke();
    c.lineWidth=7;
    c.beginPath(); c.moveTo(tx+step*22,art.y+art.s+34);
    c.lineTo(tx+step*22+15,art.y+art.s+37); c.stroke();
  });
  /* chimney behind the top-left, puffing smoke */
  var chx=art.x+art.s*0.14, chy=art.y-art.s*0.02;
  c.fillStyle='#4a4058'; c.fillRect(chx-9,chy-44,18,48);
  for(var k=0;k<5;k++){
    var u=(t*(playing?0.24:0.14)+k/5)%1;
    c.save(); c.globalAlpha=0.5*(1-u);
    circle(c,chx-u*40,chy-50-u*34,8+u*14,'#f4f2fb');
    c.restore();
  }
  /* star sparkles + hearth embers around the frame */
  driftMotifs(c,w,h,t,813,8,function(x,y,q){
    if(Math.abs(x-cx)<art.s*0.72&&y>art.y-50&&y<art.y+art.s+50)
      sparkle4(c,x,y,5+q[2]*6,'#ffe9b8',0.65,t+q[3]*9);
  });
  /* progress: hearth flames kindling along the trail */
  var p=typeof progress==='number'?Math.min(1,Math.max(0,progress)):0;
  gTrail(c,art,p,t,function(fx,fy,lit,cur,k){
    if(!lit){ circle(c,fx,fy+4,4,'rgba(180,160,190,.5)'); return; }
    var fl=(cur?17:12.5)*(1+0.14*Math.sin(t*6+k*2.2));
    glow(c,fx,fy,fl*1.9,'#ff9a4c',cur?0.75:0.45);
    c.save(); c.translate(fx,fy+6);
    c.fillStyle='#e4572e'; c.beginPath();
    c.moveTo(0,-fl); c.quadraticCurveTo(fl*0.62,-fl*0.2,fl*0.42,fl*0.42);
    c.quadraticCurveTo(0,fl*0.72,-fl*0.42,fl*0.42);
    c.quadraticCurveTo(-fl*0.62,-fl*0.2,0,-fl); c.fill();
    c.fillStyle='#ffb347'; c.beginPath();
    c.moveTo(0,-fl*0.55); c.quadraticCurveTo(fl*0.36,0,fl*0.24,fl*0.40);
    c.quadraticCurveTo(0,fl*0.58,-fl*0.24,fl*0.40);
    c.quadraticCurveTo(-fl*0.36,0,0,-fl*0.55); c.fill();
    c.fillStyle='#ffe3a3'; c.beginPath();
    c.ellipse(0,fl*0.28,fl*0.16,fl*0.24,0,0,6.2832); c.fill();
    c.restore();
  },9);
},
kiki_bakery: function(c,w,h,t,playing,art,progress){
  var cx=art.x+art.s/2;
  /* bakery window frame */
  c.fillStyle='#7a4a34';
  roundRect(c,art.x-14,art.y-10,art.s+28,art.s+24,12); c.fill();
  c.strokeStyle='#c93b3b'; c.lineWidth=3;
  roundRect(c,art.x-14,art.y-10,art.s+28,art.s+24,12); c.stroke();
  /* striped awning, scalloped edge, gentle flap */
  var aw=art.s*1.16, ax=cx-aw/2, ay=art.y-art.s*0.145;
  for(var i=0;i<9;i++){
    c.fillStyle=i%2?'#fff6ea':'#c93b3b';
    var sx=ax+aw*i/9, flap=Math.sin(t*2.2+i*0.9)*2.2;
    c.beginPath();
    c.moveTo(sx,ay); c.lineTo(sx+aw/9,ay);
    c.lineTo(sx+aw/9-3,ay+art.s*0.105+flap);
    c.quadraticCurveTo(sx+aw/18,ay+art.s*0.145+flap,sx+3,ay+art.s*0.105+flap);
    c.closePath(); c.fill();
  }
  gBow(c,cx,ay-8,15,'#c93b3b');
  /* rooftops + sea peeking at the sides */
  [-1,1].forEach(function(side){
    var rx=cx+side*(art.s/2+30);
    c.fillStyle='#f2dfc8'; c.fillRect(rx-24,art.y+art.s*0.42,48,art.s*0.58);
    gRoof(c,rx,art.y+art.s*0.42,58,30,'#b5503a',null);
    gWindows(c,rx-16,art.y+art.s*0.52,32,art.s*0.36,t,side<0?821:822,1,2,'#ffd9a0');
  });
  /* gulls circling */
  for(var gi=0;gi<3;gi++){
    var ga=t*(playing?0.5:0.3)+gi*2.1;
    gBird(c,cx+Math.cos(ga)*art.s*0.62,art.y-34+Math.sin(ga)*16,12,t,gi,'rgba(90,70,60,.8)');
  }
  /* broom resting diagonally under the window */
  gBroom(c,cx-art.s*0.30,art.y+art.s+16,46,0.32,t);
  /* progress: dotted delivery route, parcel flying it */
  var p=typeof progress==='number'?Math.min(1,Math.max(0,progress)):0;
  var ty=art.y+art.s+42, tw=art.s*0.92, x0=cx-tw/2;
  c.save(); c.strokeStyle='rgba(201,59,59,.55)'; c.lineWidth=3; c.lineCap='round';
  c.setLineDash([1,11]); c.lineDashOffset=-t*(playing?26:10);
  c.beginPath(); c.moveTo(x0,ty+8);
  c.quadraticCurveTo(cx,ty-16,x0+tw,ty+8); c.stroke();
  c.restore();
  gTrail(c,art,p,t,function(fx,fy,lit,cur,k,f){
    var ry=ty+8-Math.sin(f*Math.PI)*17;
    if(cur){
      gParcel(c,fx,ry-4,13,Math.sin(t*2.6)*0.16);
      gBow(c,fx-4,ry-24,8.5,'#c93b3b');
    } else if(lit){
      sparkle4(c,fx,ry-2,7,'#e88bb0',0.9,t+k);
    } else {
      circle(c,fx,ry-2,3.4,'rgba(150,110,90,.55)');
    }
  },9);
},
ponyo_wave: function(c,w,h,t,playing,art,progress){
  var cx=art.x+art.s/2, cy=art.y+art.s/2, R=art.s/2;
  /* the curling wave wrapping the artwork */
  for(var i=0;i<4;i++){
    c.save(); c.globalAlpha=0.85-i*0.13;
    c.strokeStyle=['#7dd3fc','#3d9fd8','#1773ad','#bfefff'][i];
    c.lineWidth=art.s*(0.075-i*0.014); c.lineCap='round';
    c.beginPath();
    c.arc(cx,cy,R*(1.10-i*0.045),
      Math.PI*(0.62+0.03*Math.sin(t*0.8+i)),
      Math.PI*(2.18+0.04*Math.sin(t*0.9+i*1.4)));
    c.stroke(); c.restore();
  }
  /* foam crest dots riding the curl */
  for(var fi=0;fi<16;fi++){
    var a=Math.PI*(0.66+fi/16*1.44)+Math.sin(t*1.3+fi)*0.02;
    var rr=R*1.13+Math.sin(t*2+fi*1.7)*4;
    c.save(); c.globalAlpha=0.85;
    circle(c,cx+Math.cos(a)*rr,cy+Math.sin(a)*rr,4.2+((fi*37)%4),'#eaf7ff');
    c.restore();
  }
  /* fish orbiting the frame */
  for(var k=0;k<4;k++){
    var fa=t*(playing?0.55:0.30)+k*1.57;
    var fx=cx+Math.cos(fa)*R*1.24, fy=cy+Math.sin(fa)*R*1.16;
    fish(c,fx,fy,17,Math.cos(fa)>0?-1:1,
      ['#ff9a6b','#ffd166','#f2a8c4','#7dd3fc'][k],'#2e6f9e',t,k*1.9);
  }
  rise(c,w,h,t*0.8,10,831,function(x,y,q){
    if(Math.abs(x-cx)<art.s*0.66&&y>art.y-40&&y<art.y+art.s+40)
      bubble(c,x,y,3+q[2]*6,'rgba(220,245,255,.8)');
  });
  /* progress: a wave band under the art, droplet riding the crest
     at the playhead, foam filling behind it */
  var p=typeof progress==='number'?Math.min(1,Math.max(0,progress)):0;
  var ty=art.y+art.s+40, tw=art.s*0.96, x0=cx-tw/2;
  function crestY(x){
    return ty+Math.sin((x-x0)/tw*6.28*2.2-t*(playing?2.6:1.3))*8;
  }
  c.save(); c.globalAlpha=0.5; c.strokeStyle='#7dd3fc'; c.lineWidth=5; c.lineCap='round';
  c.beginPath();
  for(var x=x0;x<=x0+tw;x+=8){ var y=crestY(x); x===x0?c.moveTo(x,y):c.lineTo(x,y); }
  c.stroke(); c.restore();
  var px=x0+tw*p;
  c.save(); c.strokeStyle='#eaf7ff'; c.lineWidth=6; c.lineCap='round';
  c.beginPath();
  for(var x2=x0;x2<=px;x2+=8){ var y2=crestY(x2); x2===x0?c.moveTo(x2,y2):c.lineTo(x2,y2); }
  c.stroke(); c.restore();
  for(var bi=0;bi<7;bi++){
    var bf=bi/6; if(bf>p) continue;
    bubble(c,x0+tw*bf,crestY(x0+tw*bf)-13-Math.abs(Math.sin(t*2.4+bi))*6,4.5,'rgba(234,247,255,.9)');
  }
  var dy=crestY(px)-16-Math.abs(Math.sin(t*3))*5;
  glow(c,px,dy,26,'#7dd3fc',0.65);
  droplet(c,px,dy,11,1);
  fish(c,px-24,crestY(px)+13,12,1,'#ff9a6b','#c93b3b',t,3);
},
laputa_island: function(c,w,h,t,playing,art,progress){
  var cx=art.x+art.s/2, cy=art.y+art.s/2, R=art.s/2;
  /* castle + tree crowning the circular art */
  gCastleSil(c,cx-art.s*0.10,art.y+10,art.s*0.21,'#2c3e5c','#ffd9a0',t,41);
  var tx=cx+art.s*0.30;
  c.strokeStyle='#3a2c20'; c.lineWidth=6; c.lineCap='round';
  c.beginPath(); c.moveTo(tx,art.y+8);
  c.quadraticCurveTo(tx+8,art.y-art.s*0.14,tx+16,art.y-art.s*0.22); c.stroke();
  circle(c,tx+18,art.y-art.s*0.27,art.s*0.085,'#3e7d4e');
  circle(c,tx-2,art.y-art.s*0.21,art.s*0.062,'#4c8a58');
  circle(c,tx+36,art.y-art.s*0.20,art.s*0.058,'#356b42');
  /* grassy rim + crystal ring around the art */
  c.save(); c.strokeStyle='#4c8a58'; c.lineWidth=9;
  c.beginPath(); c.arc(cx,cy,R+5,Math.PI*1.02,Math.PI*1.98); c.stroke(); c.restore();
  var p=typeof progress==='number'?Math.min(1,Math.max(0,progress)):0;
  gArcProgress(c,cx,cy,R+13,p,'#64d8cb',4.5,0.95);
  c.save(); c.globalAlpha=0.30; c.strokeStyle='#64d8cb'; c.lineWidth=4.5;
  c.beginPath(); c.arc(cx,cy,R+13,0,6.2832); c.stroke(); c.restore();
  /* the levitation crystal hovering above, brighter as it plays */
  var cryY=art.y-art.s*0.17+Math.sin(t*1.5)*5;
  var pulse=0.5+0.5*Math.sin(t*(playing?2.4:1.3));
  glow(c,cx+art.s*0.02,cryY,44,'#64d8cb',0.40+0.30*pulse);
  c.save(); c.translate(cx+art.s*0.02,cryY); c.rotate(Math.sin(t*0.9)*0.16);
  c.fillStyle='#9fe8dc'; c.beginPath();
  c.moveTo(0,-20); c.lineTo(11,-4); c.lineTo(6,18); c.lineTo(-6,18); c.lineTo(-11,-4);
  c.closePath(); c.fill();
  c.fillStyle='rgba(255,255,255,.65)'; c.beginPath();
  c.moveTo(0,-20); c.lineTo(11,-4); c.lineTo(0,2); c.closePath(); c.fill();
  c.restore();
  /* island underside below the art; crystals embedded in the rock
     light up with progress */
  var topY=art.y+art.s-4, wd=art.s*0.84;
  var g=c.createLinearGradient(0,topY,0,topY+wd*0.52);
  g.addColorStop(0,'#41597a'); g.addColorStop(1,'rgba(16,24,40,.94)');
  c.fillStyle=g; c.beginPath();
  c.moveTo(cx-wd/2,topY);
  c.quadraticCurveTo(cx-wd*0.32,topY+wd*0.20,cx-wd*0.09,topY+wd*0.33);
  c.quadraticCurveTo(cx-wd*0.02,topY+wd*0.40,cx,topY+wd*0.45);
  c.quadraticCurveTo(cx+wd*0.04,topY+wd*0.38,cx+wd*0.12,topY+wd*0.30);
  c.quadraticCurveTo(cx+wd*0.34,topY+wd*0.17,cx+wd/2,topY);
  c.closePath(); c.fill();
  c.save(); c.globalAlpha=0.20; c.strokeStyle='#fff'; c.lineWidth=1.6;
  [0.13,0.26,0.38].forEach(function(f){
    c.beginPath(); c.moveTo(cx-wd*(0.5-f*0.6),topY+wd*f);
    c.quadraticCurveTo(cx,topY+wd*(f+0.06),cx+wd*(0.5-f*0.6),topY+wd*f); c.stroke();
  }); c.restore();
  for(var k=0;k<7;k++){
    var f=k/6, kx=cx-wd*0.36+wd*0.72*f;
    var ky=topY+wd*(0.12+0.15*Math.sin(f*Math.PI));
    var lit=f<=p+0.001;
    if(lit) glow(c,kx,ky,20,'#64d8cb',0.65);
    c.save(); c.translate(kx,ky); c.rotate((f-0.5)*0.7);
    c.fillStyle=lit?'#9fe8dc':'rgba(140,170,200,.45)';
    c.beginPath(); c.moveTo(0,-11); c.lineTo(6,2); c.lineTo(0,12); c.lineTo(-6,2);
    c.closePath(); c.fill(); c.restore();
  }
  /* clouds drifting past the island — kept high/small enough to stay
     above the title clearance (margin-bottom 126px) at max portrait
     art size: white cloud behind the near-white title washed it out */
  cloud(c,art.x-16,art.y+art.s*0.72,28,'#d8e8f7',0.85);
  cloud(c,art.x+art.s+18,art.y+art.s*0.40,28,'#d8e8f7',0.8);
  cloud(c,cx-art.s*0.34,topY+wd*0.33,25,'#eaf4ff',0.9);
  cloud(c,cx+art.s*0.38,topY+wd*0.37,22,'#eaf4ff',0.85);
},
mononoke_kodama: function(c,w,h,t,playing,art,progress){
  var cx=art.x+art.s/2, cy=art.y+art.s/2, R=art.s/2;
  gRays(c,w,h,t,'#fff6d8',0.10);
  /* mossy stone ring around the circular art */
  for(var i=0;i<22;i++){
    var a=i/22*6.2832;
    var sx=cx+Math.cos(a)*(R+9), sy=cy+Math.sin(a)*(R+9);
    var sr=11+((i*41)%5)*2.4;
    c.fillStyle=i%3?'#6b7d6e':'#7d8f7e';
    c.beginPath(); c.ellipse(sx,sy,sr,sr*0.78,a,0,6.2832); c.fill();
    c.save(); c.globalAlpha=0.75; c.fillStyle='#4c7a4e';
    c.beginPath(); c.ellipse(sx-sr*0.2,sy-sr*0.34,sr*0.62,sr*0.34,a,0,6.2832); c.fill();
    c.restore();
  }
  /* ancient trunks at the sides */
  gTrunk(c,art.x-20,art.y+art.s+22,art.s*0.24,art.s*1.22,t,6,art.s*0.04);
  gTrunk(c,art.x+art.s+20,art.y+art.s+22,art.s*0.20,art.s*1.14,t,7,-art.s*0.03);
  gFern(c,art.x+6,art.y+art.s+18,art.s*0.30,0.5,'#3e6b48',0.95,t,3);
  gFern(c,art.x+art.s-6,art.y+art.s+18,art.s*0.27,-0.5,'#356044',0.95,t,4);
  /* spores drifting through the light */
  driftMotifs(c,w,h,t,841,12,function(x,y,q){
    if(Math.abs(x-cx)<art.s*0.70&&y>art.y-40&&y<art.y+art.s+40){
      var tw=0.35+0.65*Math.abs(Math.sin(t*1.4+q[3]*12));
      c.save(); c.globalAlpha=0.7*tw; circle(c,x,y,2.4+q[2]*3,'#fff6d8'); c.restore();
    }
  });
  /* progress: the kodama row under the art wakes up in turn */
  var p=typeof progress==='number'?Math.min(1,Math.max(0,progress)):0;
  var ty=art.y+art.s+44;
  c.fillStyle='#5a4632'; roundRect(c,cx-art.s*0.52,ty+12,art.s*1.04,13,6); c.fill();
  c.save(); c.globalAlpha=0.65; c.fillStyle='#4c7a4e';
  c.beginPath(); c.ellipse(cx,ty+13,art.s*0.48,5,0,0,6.2832); c.fill(); c.restore();
  gTrail(c,art,p,t,function(fx,fy,lit,cur,k){
    gKodama(c,fx,ty+8,cur?19:16,t,k+50,lit);
  },7);
},
arrietty_clover: function(c,w,h,t,playing,art,progress){
  var cx=art.x+art.s/2, cy=art.y+art.s/2, R=art.s/2;
  /* woven grass ring around the circular art */
  for(var i=0;i<30;i++){
    var a=i/30*6.2832+t*0.02;
    var sx=cx+Math.cos(a)*(R+8), sy=cy+Math.sin(a)*(R+8);
    gLeaf(c,sx,sy,13+((i*31)%4)*2.6,a+1.5708+(i%2?0.5:-0.5),
      i%2?'#5da85e':'#4c9448',0.92);
  }
  /* giant clover crowning the top */
  [[-0.34,1],[0.36,-1]].forEach(function(cl,i){
    var s=art.s*0.17, sway=Math.sin(t*1.0+i*2.4)*0.06;
    c.save(); c.translate(cx+cl[0]*art.s,art.y-6); c.rotate(cl[1]*0.45+sway);
    c.strokeStyle='#4c7a34'; c.lineWidth=4.4; c.lineCap='round';
    c.beginPath(); c.moveTo(0,s*0.9); c.quadraticCurveTo(cl[1]*s*0.2,s*0.4,0,0); c.stroke();
    for(var li=0;li<3;li++){
      var la=-1.5708+(li-1)*1.05;
      c.fillStyle=['#5da85e','#4c9448','#6bb86b'][li];
      c.beginPath();
      c.ellipse(Math.cos(la)*s*0.52,Math.sin(la)*s*0.52,s*0.50,s*0.42,la,0,6.2832);
      c.fill();
    }
    gDew(c,s*0.28,-s*0.40,s*0.13,t,i+8);
    c.restore();
  });
  /* fern tufts + dewdrops at the sides (full-width tall grass
     crowded the title zone) */
  gFern(c,art.x-10,art.y+art.s+26,art.s*0.34,0.45,'#4c8a44',0.92,t,21);
  gFern(c,art.x+art.s+10,art.y+art.s+26,art.s*0.30,-0.45,'#5da85e',0.92,t,22);
  [[art.x-14,art.y+art.s*0.36],[art.x+art.s+14,art.y+art.s*0.55],
   [art.x+art.s*0.16,art.y-16]].forEach(function(d,i){
    gDew(c,d[0],d[1],8,t,i+12);
  });
  /* butterfly visiting */
  var bx=cx+Math.sin(t*0.7)*art.s*0.58, by=art.y-30+Math.sin(t*1.6)*12;
  var flap=Math.abs(Math.sin(t*(playing?11:6)));
  c.save(); c.translate(bx,by);
  [-1,1].forEach(function(side){
    c.save(); c.scale(side*(0.35+0.65*flap),1); c.fillStyle='#c3b2f5';
    c.beginPath(); c.ellipse(12,-5,13,8,-0.5,0,6.2832); c.fill();
    c.fillStyle='#b79ced';
    c.beginPath(); c.ellipse(10,6,10,6.4,0.5,0,6.2832); c.fill();
    c.restore();
  });
  c.fillStyle='#4a3436'; c.beginPath(); c.ellipse(0,0,3.2,10,0,0,6.2832); c.fill();
  c.restore();
  /* progress: flowers blooming one by one under the art */
  var p=typeof progress==='number'?Math.min(1,Math.max(0,progress)):0;
  gTrail(c,art,p,t,function(fx,fy,lit,cur,k,f){
    var open=lit?Math.min(1,0.35+(p-f)*7):0.12;
    gFlower(c,fx,fy-6,cur?16:13.5,
      ['#f2a8c4','#ffffff','#c3b2f5','#ffd166'][k%4],'#f2a93b',open,t,k+60);
  },9);
},
whisper_window: function(c,w,h,t,playing,art,progress){
  var cx=art.x+art.s/2, cy=art.y+art.s/2, R=art.s/2;
  /* arched antique-shop window around the circular art */
  c.save(); c.strokeStyle='#4a2c1c'; c.lineWidth=13;
  c.beginPath(); c.arc(cx,cy,R+9,0,6.2832); c.stroke();
  c.strokeStyle='#c97a3e'; c.lineWidth=3.4;
  c.beginPath(); c.arc(cx,cy,R+16,0,6.2832); c.stroke();
  c.globalAlpha=0.35; c.strokeStyle='#ffd9a0'; c.lineWidth=2.4;
  c.beginPath(); c.moveTo(cx-R,cy); c.lineTo(cx+R,cy); c.stroke();
  c.beginPath(); c.moveTo(cx,cy-R); c.lineTo(cx,cy+R); c.stroke();
  c.restore();
  /* bookshelves flanking the window */
  [-1,1].forEach(function(side){
    var bx=cx+side*(R+34);
    c.fillStyle='#3d2417'; c.fillRect(bx-17,art.y+6,34,art.s-12);
    for(var shelf=0;shelf<3;shelf++){
      var sy=art.y+art.s*(0.14+shelf*0.30);
      for(var bi=0;bi<4;bi++){
        var bh=art.s*0.20-((bi*37+shelf*13)%3)*5;
        c.save();
        c.translate(bx-13+bi*8.6,sy+art.s*0.20);
        c.rotate(bi===3?0.16:0);
        c.fillStyle=['#a03a2a','#2e6f8e','#5e8a6b','#c97a3e','#6b5a72'][(bi+shelf+(side>0?2:0))%5];
        c.fillRect(-3.4,-bh,6.8,bh);
        c.fillStyle='rgba(255,240,210,.7)'; c.fillRect(-3.4,-bh+5,6.8,2.4);
        c.restore();
      }
      c.fillStyle='#5a3626'; c.fillRect(bx-17,sy+art.s*0.20,34,5);
    }
  });
  /* violin + cat at the sill */
  gViolin(c,art.x+art.s*0.16,art.y+art.s+14,26,-0.5,0.97);
  gCat(c,art.x+art.s*0.86,art.y+art.s+22,24,'#2c1a10',t);
  /* notes rising */
  rise(c,w,h,t*0.6,7,861,function(x,y,q,tt){
    if(Math.abs(x-cx)<art.s*0.68&&y>art.y-46&&y<art.y+art.s+30)
      gNote(c,x,y,8+q[2]*6,'#ffe9b8',0.6,Math.sin(tt+q[3]*9)*0.4);
  });
  /* progress: a staff of music under the art, note at the playhead */
  var p=typeof progress==='number'?Math.min(1,Math.max(0,progress)):0;
  var ty=art.y+art.s+46, tw=art.s*0.92, x0=cx-tw/2;
  c.save(); c.strokeStyle='rgba(255,233,184,.55)'; c.lineWidth=1.8;
  for(var li=0;li<5;li++){
    c.beginPath(); c.moveTo(x0,ty-14+li*7);
    c.quadraticCurveTo(cx,ty-18+li*7,x0+tw,ty-14+li*7); c.stroke();
  }
  c.restore();
  gTrail(c,art,p,t,function(fx,fy,lit,cur,k,f){
    var ny=ty-14+((k*29)%5)*7-Math.sin(f*Math.PI)*4;
    if(cur){
      glow(c,fx,ny,24,'#ffb347',0.7);
      gNote(c,fx,ny,13,'#ffe9b8',1,Math.sin(t*2.4)*0.12);
    } else {
      gNote(c,fx,ny,9.5,lit?'#ffd9a0':'rgba(220,190,160,.45)',lit?0.95:0.6,0);
    }
  },9);
},
wind_flight: function(c,w,h,t,playing,art,progress){
  var cx=art.x+art.s/2, cy=art.y+art.s/2, R=art.s/2;
  /* brass porthole ring */
  c.save(); c.strokeStyle='#8a6a34'; c.lineWidth=11;
  c.beginPath(); c.arc(cx,cy,R+8,0,6.2832); c.stroke();
  c.strokeStyle='#c9a85c'; c.lineWidth=3.4;
  c.beginPath(); c.arc(cx,cy,R+14,0,6.2832); c.stroke();
  for(var i=0;i<12;i++){
    var a=i/12*6.2832;
    circle(c,cx+Math.cos(a)*(R+8),cy+Math.sin(a)*(R+8),3.4,'#5a4230');
  }
  c.restore();
  var p=typeof progress==='number'?Math.min(1,Math.max(0,progress)):0;
  /* progress: dotted route + flown contrail arc around the porthole */
  c.save(); c.globalAlpha=0.4; c.strokeStyle='#ffffff'; c.lineWidth=4.5; c.lineCap='round';
  c.setLineDash([1,13]);
  c.beginPath(); c.arc(cx,cy,R+30,0,6.2832); c.stroke();
  c.restore();
  /* contrail puffs trailing the plane along the flown arc */
  var pa=-1.5708+p*6.2832;
  for(var k=12;k>=1;k--){
    var ta=pa-k*0.045;
    if(ta<-1.5708) break;
    c.save(); c.globalAlpha=0.5*(1-k/13);
    circle(c,cx+Math.cos(ta)*(R+30),cy+Math.sin(ta)*(R+30),3.2+k*0.55,'#ffffff');
    c.restore();
  }
  gArcProgress(c,cx,cy,R+30,p,'rgba(255,255,255,.85)',5,0.9);
  /* the plane riding the progress arc, banked into the turn */
  var px=cx+Math.cos(pa)*(R+30), py=cy+Math.sin(pa)*(R+30);
  gPlane(c,px,py,23,pa+1.5708,t,playing);
  /* corner clouds, kept clear of the title */
  cloud(c,art.x-18,art.y+art.s*0.78,30,'#ffffff',0.92);
  cloud(c,art.x+art.s+20,art.y+art.s*0.22,26,'#ffffff',0.88);
  cloud(c,art.x+art.s*0.06,art.y-24,24,'#fff6e0',0.85);
  /* two paper planes drifting at the sides */
  for(var pi=0;pi<2;pi++){
    var side=pi?1:-1;
    var ppx=cx+side*(R+34)+Math.sin(t*0.9+pi*2.6)*8;
    var ppy=cy+side*art.s*0.18+Math.cos(t*1.2+pi*2)*12;
    gPaperPlane(c,ppx,ppy,15,side>0?0.25:Math.PI-0.25,0.95);
  }
  /* low rolling field hills under the porthole */
  var hy=art.y+art.s+52;
  c.save();
  c.fillStyle='rgba(140,180,125,.85)'; c.beginPath();
  c.moveTo(cx-art.s*0.60,hy+16);
  c.quadraticCurveTo(cx-art.s*0.28,hy-14,cx-art.s*0.02,hy+4);
  c.quadraticCurveTo(cx+art.s*0.30,hy-16,cx+art.s*0.60,hy+14);
  c.lineTo(cx+art.s*0.60,hy+30); c.lineTo(cx-art.s*0.60,hy+30);
  c.closePath(); c.fill();
  c.fillStyle='rgba(94,138,107,.92)'; c.beginPath();
  c.moveTo(cx-art.s*0.60,hy+30);
  c.quadraticCurveTo(cx-art.s*0.20,hy+8,cx+art.s*0.16,hy+22);
  c.quadraticCurveTo(cx+art.s*0.42,hy+10,cx+art.s*0.60,hy+26);
  c.lineTo(cx+art.s*0.60,hy+38); c.lineTo(cx-art.s*0.60,hy+38);
  c.closePath(); c.fill();
  c.globalAlpha=0.25; c.strokeStyle='#3e6b48'; c.lineWidth=2.6;
  for(var fi2=0;fi2<5;fi2++){
    c.beginPath();
    c.moveTo(cx-art.s*0.5+fi2*art.s*0.25,hy+38);
    c.quadraticCurveTo(cx-art.s*0.46+fi2*art.s*0.25,hy+24,
                       cx-art.s*0.40+fi2*art.s*0.25,hy+14);
    c.stroke();
  }
  c.restore();
}
});

/* ---------- scene composition ----------
   The player overlay is opaque, so a scene painted alone sat on flat
   --bg. Like Android, paint the theme backdrop under the scene, calmed
   by a scrim, so every player style feels composed. Vaporwave Ride and
   Frutiger Aquarium are full-bleed scenes with their own sky/water and
   scrims, so they skip the backdrop. */
var currentThemeId = 'pastel_dream';
Object.keys(SCENES).forEach(function (id) {
  if (id === 'vaporwave_ride' || id === 'frutiger_aquarium') return;
  var inner = SCENES[id];
  SCENES[id] = function (c,w,h,t,playing,art,progress) {
    var th = themeById[currentThemeId] || THEMES[0];
    var bd = BACKDROPS[currentThemeId];
    if (bd) bd(c,w,h,t,playing);
    calmScrim(c,w,h,th[3][0],!!th[3][8]);
    inner(c,w,h,t,playing,art,progress);
  };
});

/* ---------- animation engine ---------- */
var reduced = global.matchMedia && global.matchMedia('(prefers-reduced-motion: reduce)').matches;
function Animator(canvas, painter) {
  this.canvas = canvas; this.ctx = canvas.getContext('2d');
  this.painter = painter; this.raf = 0; this.last = 0; this.t0 = performance.now();
  this.playing = false; this.art = null; this.progress = 0; this.active = true; this.dpr = 1;
  /* Phase time: advances at full speed while playing and eases down
     to a calm drift when paused (the owner: animated is good, messy is
     not) — no jump when toggling, scenes just breathe slower. */
  this.phase = 0; this.speed = 0.35; this.lastNow = 0;
  var self = this;
  this.resize = function () {
    /* use self.canvas, not the constructor canvas: the player overlay
       recreates its scene canvas per track and swaps it in, and sizing
       the old detached canvas left the new one at 300x150 stretched
       full-screen (misplaced TVA monitor / every scene). */
    var dpr = Math.min(2, global.devicePixelRatio || 1);
    var r = self.canvas.getBoundingClientRect();
    if (r.width > 0 && r.height > 0) {
      self.canvas.width = Math.max(1, Math.round(r.width * dpr));
      self.canvas.height = Math.max(1, Math.round(r.height * dpr));
    }
    self.dpr = dpr;
    if (reduced || !self.active) self.frame(performance.now(), true);
  };
  global.addEventListener('resize', this.resize);
}
Animator.prototype.frame = function (now, force) {
  var w = this.canvas.width / this.dpr, h = this.canvas.height / this.dpr;
  this.ctx.setTransform(this.dpr, 0, 0, this.dpr, 0, 0);
  /* Clear first: painters that don't fill the whole canvas (rain
     streaks, grid lines, droplets) otherwise accumulate frame over
     frame into a dense mess — the owner's rainy/vaporwave screenshots. */
  this.ctx.clearRect(0, 0, w, h);
  if (this.lastNow && now > this.lastNow) {
    var dt = Math.min(0.25, (now - this.lastNow) / 1000);
    var target = this.playing ? 1 : 0.35;
    this.speed += (target - this.speed) * Math.min(1, dt * 2.2);
    this.phase += dt * this.speed;
  }
  this.lastNow = now;
  var t = reduced ? 4.2 : this.phase;
  /* Scene painters dereference art.x — never hand them null. The first
     frame can run (reduced-motion resize) before positionSceneArt();
     a centered default keeps that frame sane instead of throwing and
     leaving the player half-rendered. Backdrops ignore art. */
  var art = this.art || { x: Math.max(0, w / 2 - 170), y: 120, s: Math.min(340, w * 0.78) };
  if (this.painter) this.painter(this.ctx, w, h, t, this.playing, art, this.progress);
};
Animator.prototype.loop = function (now) {
  var self = this;
  if (!this.active || document.hidden) { this.raf = 0; return; }
  if (now - this.last >= 33) { this.last = now; this.frame(now); }
  this.raf = requestAnimationFrame(function (n) { self.loop(n); });
};
Animator.prototype.start = function () {
  this.resize();
  if (reduced) { this.frame(performance.now(), true); return; }
  if (!this.raf && this.active) { var self = this; this.raf = requestAnimationFrame(function (n) { self.loop(n); }); }
};
Animator.prototype.setPainter = function (p) { this.painter = p; this.start(); };
Animator.prototype.setActive = function (on) {
  this.active = on;
  if (on) this.start();
  else if (this.raf) { cancelAnimationFrame(this.raf); this.raf = 0; }
};
document.addEventListener('visibilitychange', function () {
  /* loops self-stop when hidden; app restarts them on visible */
  if (!document.hidden && global.__animators) global.__animators.forEach(function (a) { if (a.active) a.start(); });
});

global.PlayerThemes = {
  THEMES: THEMES, STYLES: STYLES, themeById: themeById, styleName: styleName,
  themeDisplayName: themeDisplayName, styleDisplayName: styleDisplayName,
  BACKDROPS: BACKDROPS, SCENES: SCENES, Animator: Animator, reducedMotion: reduced,
  applyPalette: function (themeId) {
    var th = themeById[themeId] || THEMES[0], p = th[3], root = document.documentElement.style;
    currentThemeId = th[0];
    root.setProperty('--bg', p[0]); root.setProperty('--surface', p[1]);
    root.setProperty('--card', p[2]); root.setProperty('--accent', p[3]);
    root.setProperty('--accent2', p[4]); root.setProperty('--on-accent', p[5]);
    root.setProperty('--text', p[6]); root.setProperty('--muted', p[7]);
    root.setProperty('--light', p[8] ? '1' : '0');
    document.body.classList.toggle('light-theme', !!p[8]);
    document.body.dataset.theme = th[0];
    var meta = document.querySelector('meta[name=theme-color]');
    if (meta) meta.setAttribute('content', p[0]);
    return th;
  }
};
})(window);
