'use strict';
const fs=require('fs'), vm=require('vm');
let passed=0,failed=0;
const check=(n,c,x='')=>{if(c){passed++;console.log('  PASS',n);}else{failed++;console.log('  FAIL',n,x);}};
const sleep=ms=>new Promise(r=>setTimeout(r,ms));

function makeEl(tag){
  const el={tagName:(tag||'div').toUpperCase(),children:[],style:{},dataset:{},get firstElementChild(){return this._fec||(this._fec=makeEl('div'));},
    classList:{_s:new Set(),add(c){this._s.add(c);},remove(c){this._s.delete(c);},
      toggle(c,f){if(f===undefined)f=!this._s.has(c);f?this._s.add(c):this._s.delete(c);return f;},
      contains(c){return this._s.has(c);}},
    _html:'',textContent:'',hidden:false,value:'',disabled:false,
    set innerHTML(v){this._html=v;},get innerHTML(){return this._html;},
    addEventListener(){},removeEventListener(){},appendChild(c){this.children.push(c);return c;},
    remove(){},_q:{},querySelector(sel){if(!this._q[sel])this._q[sel]=makeEl('div');return this._q[sel];},
    querySelectorAll(){return [];},
    closest(){return null;},getBoundingClientRect(){return{left:0,top:0,width:400,height:400};},
    getContext(){return new Proxy({},{get:(t,k)=>k==='canvas'?el:(()=>({addColorStop(){}})),set:()=>true});},
    setAttribute(){},getAttribute(){return null;},animate(){},select(){},focus(){},
    setPointerCapture(){}};
  return el;
}
const audio=makeEl('audio');
Object.assign(audio,{paused:true,ended:false,currentTime:0,duration:Infinity,volume:1,
  playbackRate:1,readyState:4,error:null,src:'',seekable:{length:0,end:()=>0},
  _listeners:{},
  addEventListener(t,f){(this._listeners[t]=this._listeners[t]||[]).push(f);},
  removeEventListener(t,f){this._listeners[t]=(this._listeners[t]||[]).filter(x=>x!==f);},
  emit(t){(this._listeners[t]||[]).slice().forEach(f=>f());},
  play(){this.paused=false;this.emit('play');return Promise.resolve();},
  pause(){this.paused=true;this.emit('pause');},
  removeAttribute(){this.src='';}});
const els={};
const documentStub={
  body:makeEl('body'),hidden:false,
  querySelector(sel){ if(sel==='#audio')return audio;
    if(!els[sel])els[sel]=makeEl('div'); return els[sel]; },
  querySelectorAll(){return [];},
  createElement(t){return makeEl(t);},
  addEventListener(){},
  documentElement:{style:{setProperty(){}}},
};
const storage={_d:{},getItem(k){return this._d[k]??null;},setItem(k,v){this._d[k]=v;},removeItem(k){delete this._d[k];}};
let wsSent=[]; let wsInstance=null;
let fetchImpl=()=>Promise.reject(new Error('offline'));
let fetchCalls=[];
class FakeWS{constructor(url){this.url=url;this.readyState=1;wsInstance=this;}
  send(m){wsSent.push(JSON.parse(m));}close(){this.readyState=3;}}
const sandbox={
  console,setTimeout,clearTimeout,setInterval,clearInterval,Date,Math,JSON,Promise,
  document:documentStub,localStorage:storage,sessionStorage:storage,
  navigator:{onLine:true,userAgent:'node',connection:{type:'wifi'}},
  location:{reload(){},href:'https://player.example.com/',origin:'https://player.example.com',host:'player.example.com',protocol:'https:'},
  WebSocket:FakeWS,fetch:(...a)=>{fetchCalls.push(a);return fetchImpl(...a);},
  requestAnimationFrame:()=>0,performance:{now:()=>Date.now()},
  matchMedia:()=>({matches:false,addEventListener(){}}),
  URL,AbortController,MediaMetadata:class{},btoa:s=>Buffer.from(s).toString('base64'),
};
sandbox.window=sandbox; sandbox.globalThis=sandbox;
sandbox.addEventListener=()=>{};
vm.createContext(sandbox);
const W=require('path').join(__dirname,'..','js')+'/';
for(const f of ['config.js','md5.js','themes.js','listen-sync.js']) vm.runInContext(fs.readFileSync(W+f,'utf8'),sandbox,{filename:f});
let appSrc=fs.readFileSync(W+'app.js','utf8');
// expose internals for the harness only (not shipped)
appSrc=appSrc.replace(/\}\)\(\);\s*$/,
  ';globalThis.__t={player,LT,startTrack,playQueue,playNext,playPrev,togglePlay,seekToPosition,positionSec,trackDuration,ltBroadcast,ltHandle,ltCreate,ltJoin,ltLeave,ltConnect,errorNextIndex,rebuildShuffleOrder,shuffleOrderValid,setShuffle,ltRetryPending,ltPanelHtml,ltIsTransientError,playNextSong,addToQueue,streamUrl,scheduleRecovery,setVolume,adjustVolume,toggleMute,applyVolume,syncVolumeUI,volumeRowHtml,renderMini,renderPlayerFull,settings,playRadio,isRadioSong,radioSong,sortByUserOrder,sharedState,sharedFetch,loadSharedMeta,loadRadio,toggleFavorite,isFavorite,stationArtImg,sharedArtImg,playlistArtImg,updateProgressUI,songMeta,maybeScrobble,get session(){return session;},setSession(v){session=v;},   sleepTimer,setSleepTimer,cancelSleepTimer,sleepCheck,sleepFadeFor,sleepRemainingMs,   sleepStatusText,sleepSheetHtml,expireSleepTimer,sleepActive,get sleepFade(){return sleepFade;},   duetHeartbeat,duetAction,duetMembers,fmtTogether,duetCardHtml,renderDuet,duetState,   parseLrc,lyricsFromStructured,currentLyricIndex,lyricsState,toggleLyrics,fetchLyrics,   updateKaraoke,closeLyrics,smartScore,smartPick,smartPrefs,smartRadio,   startSmartRadio,startSmartRadioFromSong,startSmartRadioFromArtist,startSmartRadioHome,   smartRefillCheck,smartThumb,deactivateSmartRadio,smartBarHtml,renderHome,renderSettings,   setCacheSongs(songs){cache.songs=songs;cache.songsAt=Date.now();},dlState,dlIsLink,dlLinkKind,dlFmtSize,dlNormCandidate,dlSortCandidates,dlGroups,dlCandidateMeta,dlNormJob,dlJobActive,dlSearch,dlStart,dlStartYoutube,dlCancel,dlFetchJobs,dlFetchStatus,dlConfirmPending,dlResultsHtml,dlJobsHtml,renderAddMusic,dlHomeStatusText};\n})();');
vm.runInContext(appSrc,sandbox,{filename:'app.js'});
const T=sandbox.__t;
const song=(id,title,dur=276)=>({id,title,artist:'A',album:'Al',albumId:'al'+id,coverArt:'c'+id,
  duration:dur,genre:'rock',bpm:120,starred:false,suffix:'flac',bitRate:900,track:1,year:2020,musicBrainzId:''});

(async()=>{
  T.setSession({server:'https://player.example.com',username:'bob',salt:'s',token:'t'});
  // 1. transcoded duration fallback + progress
  T.playQueue([song('1','One'),song('2','Two'),song('3','Three')],0,'Test');
  check('stream is mp3 transcode by default', /format=mp3/.test(audio.src), audio.src);
  audio.currentTime=135; // 2:15 into 4:36, duration=Infinity
  check('trackDuration falls back to metadata', T.trackDuration()===276, String(T.trackDuration()));
  check('positionSec = currentTime at offset 0', T.positionSec()===135);
  // 2. seek in Infinity stream -> timeOffset reload
  T.seekToPosition(200);
  check('seek reloads with timeOffset=200', /timeOffset=200/.test(audio.src), audio.src);
  check('streamOffset tracked', T.player.streamOffset===200);
  audio.currentTime=10;
  check('position = offset + currentTime', T.positionSec()===210);
  // seek backwards before offset -> reload
  T.seekToPosition(30);
  check('backward seek reloads timeOffset=30', /timeOffset=30/.test(audio.src)&&T.player.streamOffset===30, audio.src);
  // 3. recovery ladder: error -> retry resumes, exhaust -> skip
  T.startTrack(0,true,0);
  audio.currentTime=42; audio.error={code:2};
  const realSetTimeout=setTimeout;
  // speed up: monkeypatch timers in sandbox is hard; instead drive retries manually
  T.player.retries=6; // ladder exhausted
  T.player.intentPlaying=true;
  T.scheduleRecovery(2);
  check('ladder exhausted skips to next track', T.player.index===1, 'index='+T.player.index);
  check('consecutiveFailures counted', T.player.consecutiveFailures===1);
  // 4. guest shared control broadcast
  T.LT.role='guest'; T.LT.code='ABC123'; T.LT.members=[{name:'alice',role:'host'},{name:'bob',role:'guest'}];
  T.LT.ws=wsInstance||new FakeWS('wss://x'); T.LT.ws.readyState=1; wsSent=[];
  T.playNext(false); // guest manual skip
  const skipMsg=wsSent.find(m=>m.type==='state');
  check('guest skip broadcasts state', !!skipMsg&&skipMsg.state.index===2, JSON.stringify(wsSent));
  check('guest skip action label', !!skipMsg&&/skipped to/.test(skipMsg.action||''), skipMsg&&skipMsg.action);
  wsSent=[];
  T.addToQueue(song('9','Nine'));
  await sleep(350); // broadcastSoon debounce
  const qMsg=wsSent.find(m=>m.type==='state');
  check('guest add-to-queue broadcasts', !!qMsg&&qMsg.state.queue.length===4&&/added/.test(qMsg.action||''), JSON.stringify(wsSent));
  wsSent=[];
  T.togglePlay(); // pause
  const pMsg=wsSent.find(m=>m.type==='state');
  check('guest pause broadcasts', !!pMsg&&pMsg.state.playing===false&&pMsg.action==='paused', JSON.stringify(wsSent));
  // 5. applying remote state does not rebroadcast (echo loop)
  wsSent=[];
  T.ltHandle({type:'state',seq:50,serverTime:Date.now(),from:{name:'alice',role:'host'},
    action:'skipped to “One”',
    state:{queue:[{id:'1',title:'One',artist:'A',album:'Al',coverArt:'c1',duration:276},
                 {id:'2',title:'Two',artist:'A',album:'Al',coverArt:'c2',duration:200}],
           index:0,playing:true,positionSec:5,shuffle:false,repeat:'off'}});
  await sleep(50);
  check('remote state applied (index 0, playing)', T.player.index===0&&T.player.intentPlaying===true);
  check('no echo broadcast on apply', wsSent.filter(m=>m.type==='state').length===0, JSON.stringify(wsSent));
  // stale seq ignored
  T.ltHandle({type:'state',seq:49,serverTime:Date.now(),from:{name:'alice',role:'host'},
    state:{queue:[{id:'2',title:'Two',duration:200}],index:0,playing:false,positionSec:0}});
  check('stale seq ignored', T.player.queue.length===2&&T.player.intentPlaying===true);
  // 6. regression (Dec 18): Start/Join clicked while the lobby socket is
  // ALREADY open must send create/join immediately — the old ltConnect
  // early-returned on readyState 1 without sending the pending action,
  // leaving "Starting session… Connecting to the sync relay…" forever
  // with nothing reaching the relay.
  T.LT.role=null; T.LT.code=null; T.LT.pending=null; T.LT.status='idle';
  T.LT.ws=new FakeWS('wss://x'); T.LT.ws.readyState=1; wsSent=[];
  T.ltCreate(false);
  check('create sent when socket already open',
    wsSent.some(m=>m.type==='create'&&m.name==='bob'), JSON.stringify(wsSent));
  // simulate relay reply, then leave back to idle
  T.ltHandle({type:'created',code:'XYZ789',hostToken:'h',role:'host',
    members:[{name:'bob',role:'host'}],private:false,seq:0});
  check('created reply enters session', T.LT.role==='host'&&!T.LT.pending);
  T.LT.role=null; T.LT.code=null; T.LT.status='idle'; wsSent=[];
  T.ltJoin('abc123');
  check('join sent when socket already open',
    wsSent.some(m=>m.type==='join'&&m.code==='ABC123'), JSON.stringify(wsSent));
  T.ltHandle({type:'error',message:'session not found'});
  check('relay error clears pending', !T.LT.pending&&T.LT.status==='idle');
  // 7. connect timeout: no reply within budget -> clear error + Retry,
  // never a silent forever-spinner; Retry resends on a fresh socket.
  T.LT.connectTimeoutMs=60;
  T.LT.ws=new FakeWS('wss://x'); T.LT.ws.readyState=1; wsSent=[];
  T.ltCreate(true);
  check('timeout test create sent', wsSent.some(m=>m.type==='create'));
  await sleep(120);
  check('timeout fails pending with error',
    !T.LT.pending&&!!T.LT.connectError&&T.LT.failedPending&&T.LT.failedPending.kind==='create',
    JSON.stringify({p:T.LT.pending,e:T.LT.connectError,f:T.LT.failedPending}));
  check('error panel offers Retry', /id="ltRetry"/.test(T.ltPanelHtml()));
  wsSent=[];
  T.ltRetryPending();
  if(T.LT.ws&&T.LT.ws.onopen)T.LT.ws.onopen(); // FakeWS starts "open"
  check('retry resends create', wsSent.some(m=>m.type==='create'&&m.private===true),
    JSON.stringify(wsSent));
  T.ltHandle({type:'created',code:'RTY123',hostToken:'h',role:'host',
    members:[{name:'bob',role:'host'}],private:true,seq:0});
  check('retry success clears error', T.LT.role==='host'&&!T.LT.connectError&&!T.LT.failedPending);
  // 8. regression (Dec 24): host with a whole-library queue (2,287
  // tracks ≈ 354KB JSON) broadcast ALL of it after 'created'; the
  // relay's 256KB maxPayload terminated the socket (1009), the client
  // rejoined ~1s later and re-broadcast, looping until the join rate
  // limit kicked the host out. Guests never broadcast on join, which
  // is why joining as guest worked and hosting flapped.
  const LS=sandbox.ListenSync;
  const bigQueue=Array.from({length:2287},(_,i)=>song('t'+i,'A reasonably long song title '+i));
  const win=LS.windowQueue(bigQueue,1000);
  check('windowQueue caps at 200 around index',
    win.queue.length===200&&win.index===40&&win.queue[40].id==='t1000'&&win.start===960,
    JSON.stringify({len:win.queue.length,index:win.index,start:win.start}));
  check('windowQueue at queue start', (()=>{const w=LS.windowQueue(bigQueue,0);
    return w.start===0&&w.index===0&&w.queue.length===200;})());
  check('windowQueue at queue end', (()=>{const w=LS.windowQueue(bigQueue,2286);
    return w.start===2087&&w.index===199&&w.queue[199].id==='t2286';})());
  check('windowQueue small queue untouched', (()=>{const w=LS.windowQueue(bigQueue.slice(0,3),1);
    return w.queue.length===3&&w.index===1&&w.start===0;})());
  // host broadcast of the big queue is windowed + under the relay cap,
  // and the LOCAL queue keeps all 2,287 tracks
  T.player.queue=bigQueue.slice(); T.player.index=1000; T.player.intentPlaying=true;
  T.LT.role='host'; T.LT.code='BIG123'; T.LT.status='in';
  T.LT.ws=new FakeWS('wss://x'); T.LT.ws.readyState=1; wsSent=[];
  T.ltBroadcast();
  const bigMsg=wsSent.find(m=>m.type==='state');
  const bigBytes=Buffer.byteLength(JSON.stringify(bigMsg));
  check('host big-queue broadcast windowed to 200, index adjusted',
    !!bigMsg&&bigMsg.state.queue.length===200&&bigMsg.state.index===40&&
    bigMsg.state.queue[40].id==='t1000', JSON.stringify(bigMsg&&bigMsg.state.index));
  check('host big-queue broadcast under relay 256KB cap', bigBytes<256*1024, bigBytes+'B');
  check('local queue untouched by windowing', T.player.queue.length===2287&&T.player.index===1000);
  // guest broadcasting (shared control) windows too
  T.LT.role='guest'; wsSent=[];
  T.playNext(false); // guest skip inside the big queue
  const gBig=wsSent.find(m=>m.type==='state');
  check('guest big-queue skip broadcast windowed',
    !!gBig&&gBig.state.queue.length===200&&gBig.state.queue[gBig.state.index].id==='t1001',
    JSON.stringify(gBig&&{len:gBig.state.queue.length,index:gBig.state.index}));
  // payload guard: pathological metadata shrinks the window further
  const fatQueue=Array.from({length:300},(_,i)=>song('f'+i+'x'.repeat(400),'x'.repeat(500)));
  fatQueue.forEach(t=>{t.artist='y'.repeat(500);t.album='z'.repeat(500);});
  T.player.queue=fatQueue; T.player.index=150; T.LT.role='host'; wsSent=[];
  T.ltBroadcast();
  const fatMsg=wsSent.find(m=>m.type==='state');
  const fatBytes=Buffer.byteLength(JSON.stringify(fatMsg));
  check('payload guard shrinks window under 192KB, current track kept',
    !!fatMsg&&fatBytes<=192*1024&&fatMsg.state.queue.length<200&&
    fatMsg.state.queue[fatMsg.state.index].id.indexOf('f150')===0,
    fatBytes+'B len='+(fatMsg&&fatMsg.state.queue.length));
  // 9. reconnect backoff resets only after a STABLE connection, not
  // on open (a socket dying ~1s after open must keep backing off)
  T.LT.role='host'; T.LT.code='BIG123'; T.LT.hostToken='h'; T.LT.status='reconnecting';
  T.LT.ws=null; T.LT.reconnectDelay=8000; T.LT.stableMs=40; wsSent=[];
  T.ltConnect();
  const flapWs=T.LT.ws;
  if(flapWs&&flapWs.onopen)flapWs.onopen();
  check('backoff NOT reset on socket open', T.LT.reconnectDelay===8000,
    String(T.LT.reconnectDelay));
  await sleep(90);
  check('backoff reset after stable connection', T.LT.reconnectDelay===1000,
    String(T.LT.reconnectDelay));
  T.LT.stableMs=15000;
  // 10. transient relay errors while rejoining -> reconnect, NOT
  // session ended; definitive not-found still ends it
  T.LT.role='host'; T.LT.code='BIG123'; T.LT.awaiting=true; T.LT.status='reconnecting';
  T.LT.ws=new FakeWS('wss://x'); T.LT.ws.readyState=1;
  T.ltHandle({type:'error',code:'rate_limited',message:'too many join attempts, slow down'});
  check('rate-limit error while rejoining keeps session',
    T.LT.role==='host'&&T.LT.code==='BIG123'&&T.LT.status==='reconnecting',
    JSON.stringify({role:T.LT.role,code:T.LT.code,status:T.LT.status}));
  check('transient classifier (code + old-relay message)',
    T.ltIsTransientError({code:'rate_limited',message:'x'})&&
    T.ltIsTransientError({message:'too many join attempts, slow down'})&&
    !T.ltIsTransientError({code:'not_found',message:'session not found'}));
  T.LT.awaiting=true;
  T.ltHandle({type:'error',code:'not_found',message:'session not found'});
  check('session-not-found while rejoining ends session', !T.LT.role&&!T.LT.code);
  // in-session non-awaiting error (invalid state) is never fatal
  T.LT.role='guest'; T.LT.code='ABC123'; T.LT.awaiting=false; T.LT.status='in';
  T.ltHandle({type:'error',code:'invalid_state',message:'invalid state'});
  check('invalid-state error in session is not fatal', T.LT.role==='guest');
  // 11. volume: persisted, mute, keyboard adjust, slider markup sync
  T.setVolume(0.35);
  check('setVolume applies to audio element', Math.abs(audio.volume-0.35)<1e-9, String(audio.volume));
  const persisted=JSON.parse(storage.getItem('npw.settings'));
  check('volume persisted to localStorage', persisted.volume===0.35&&persisted.muted===false,
    JSON.stringify(persisted.volume));
  check('volume slider markup shows 35%',
    /data-vol-slider[^>]*value="35"/.test(T.volumeRowHtml('mini-vol'))&&
    /data-vol-pct>35%/.test(T.volumeRowHtml('player-vol')));
  T.player.queue=[song('1','One')]; T.player.index=0;
  T.renderMini();
  check('mini player has volume slider at 35%',
    /mini-vol/.test(els['#miniplayer'].innerHTML)&&
    /data-vol-slider[^>]*value="35"/.test(els['#miniplayer'].innerHTML));
  T.renderPlayerFull();
  check('full player has clearly-placed volume slider + mute at 35%',
    /player-vol/.test(els['#playerOverlay'].innerHTML)&&
    /data-vol-slider[^>]*value="35"/.test(els['#playerOverlay'].innerHTML)&&
    /data-vol-mute/.test(els['#playerOverlay'].innerHTML)&&
    els['#playerOverlay'].innerHTML.indexOf('player-vol')>
      els['#playerOverlay'].innerHTML.indexOf('transport')&&
    els['#playerOverlay'].innerHTML.indexOf('player-vol')<
      els['#playerOverlay'].innerHTML.indexOf('player-actions'),
    els['#playerOverlay'].innerHTML.slice(0,200));
  check('LT guest panel slider syncs to 35%',
    /id="ltVol"[^>]*value="35"|value="35"[^>]*id="ltVol"/.test(T.ltPanelHtml())||
    (/ltVol/.test(T.ltPanelHtml())&&/value="35"/.test(T.ltPanelHtml())));
  T.toggleMute();
  check('mute toggle mutes + persists',
    audio.muted===true&&JSON.parse(storage.getItem('npw.settings')).muted===true);
  T.adjustVolume(0.1); // keyboard up while muted: unmutes from 0
  check('keyboard volume-up unmutes and applies',
    T.settings.muted===false&&Math.abs(audio.volume-0.1)<1e-9&&audio.muted===false,
    JSON.stringify({v:T.settings.volume,m:T.settings.muted,av:audio.volume}));
  T.setVolume(0);
  T.toggleMute(); // unmute from zero restores a sane level
  check('unmute from zero restores volume', T.settings.volume===0.5&&audio.volume===0.5);
  T.setVolume(2); // clamp
  check('volume clamps to 1', T.settings.volume===1&&audio.volume===1);
  // 12. v10 themes: 40 themes, 38 styles, every backdrop+scene paints
  const PT=sandbox.PlayerThemes;
  check('40 themes / 38 styles', PT.THEMES.length===40&&PT.STYLES.length===38,
    PT.THEMES.length+'/'+PT.STYLES.length);
  const newThemes=['chiikawa','hachiware','usagi','momonga','cinnamoroll'];
  check('five character themes present with own styles',
    newThemes.every(id=>{const th=PT.themeById[id];
      return th&&PT.BACKDROPS[id]&&PT.SCENES[th[4]];}));
  const ghibli=['totoro_forest','spirited_bathhouse','howl_castle','kiki_delivery',
    'ponyo_ocean','laputa_sky','mononoke_forest','arrietty_garden','whisper_heart','wind_rises'];
  check('ten film-inspired themes present, public names applied',
    ghibli.every(id=>{const th=PT.themeById[id];
      return th&&PT.BACKDROPS[id]&&PT.SCENES[th[4]]&&PT.themeDisplayName(id)!==th[1];}) &&
    PT.themeDisplayName('totoro_forest')==='Camphor Forest' &&
    PT.themeDisplayName('chiikawa')==='Tiny Bear' &&
    PT.themeDisplayName('tva')==='Retro Time Monitor' &&
    PT.styleDisplayName('tva_monitor')==='Retro Time Monitor');
  check('every theme has a backdrop and its style has a scene',
    PT.THEMES.every(th=>PT.BACKDROPS[th[0]]&&PT.SCENES[th[4]]));
  /* paint sweep: recording ctx, finite coords, real op counts, many
     frames, phone/desktop/car sizes, playing+paused, progress edges */
  let paintErr='';
  const recCtx=()=>{let ops=0;const bad=[];
    const ctx=new Proxy({},{get:(t,k)=>{
      if(typeof k==='string'&&k.startsWith('create'))return()=>({addColorStop(){}});
      if(typeof k==='string')return(...a)=>{ops++;
        for(const v of a)if(typeof v==='number'&&!isFinite(v))bad.push(k);};
      return undefined;},set:()=>true});
    return{ctx,get ops(){return ops;},bad};};
  for(const th of PT.THEMES){
    PT.applyPalette(th[0]);
    for(const [w,h] of [[390,844],[1280,800],[800,480]]){
      for(const t of [0,1.7,9.3,47.5]){
        for(const playing of [true,false]){
          for(const prog of [0,0.42,1]){
            const r=recCtx();
            try{PT.BACKDROPS[th[0]](r.ctx,w,h,t,playing);
                PT.SCENES[th[4]](r.ctx,w,h,t,playing,{x:w/2-170,y:120,s:340},prog);}
            catch(e){paintErr=th[0]+': '+e.message;}
            if(r.bad.length)paintErr=th[0]+' non-finite '+r.bad[0];
            if(r.ops<20)paintErr=th[0]+' too few ops '+r.ops;
          }
        }
      }
    }
  }
  check('all 40 backdrops + scenes paint-swept (3 sizes x 4 frames x play/pause x progress)',
    !paintErr, paintErr);
  /* readability sweep: palette contrast floors for every theme */
  const lum=hex=>{const c=[1,3,5].map(i=>parseInt(hex.slice(i,i+2),16)/255)
    .map(x=>x<=0.03928?x/12.92:Math.pow((x+0.055)/1.055,2.4));
    return 0.2126*c[0]+0.7152*c[1]+0.0722*c[2];};
  const ratio=(a,b)=>{const la=lum(a),lb=lum(b);
    return (Math.max(la,lb)+0.05)/(Math.min(la,lb)+0.05);};
  const weak=PT.THEMES.filter(th=>{const p=th[3];
    return ratio(p[6],p[0])<7||ratio(p[7],p[0])<3.4||ratio(p[5],p[3])<3.0;})
    .map(th=>th[0]);
  check('all 40 palettes pass contrast floors (text/bg>=7, muted/bg>=3.4, onAccent/accent>=3)',
    weak.length===0, weak.join(','));
  const ghibliWeak=ghibli.filter(id=>{const p=PT.themeById[id][3];
    return ratio(p[7],p[0])<4.5||ratio(p[5],p[3])<4.5;});
  check('Ghibli palettes pass stricter floors (muted + onAccent >= 4.5)',
    ghibliWeak.length===0, ghibliWeak.join(','));
  check('applyPalette sets body[data-theme] for themed song bar',
    sandbox.document.body.dataset.theme==='wind_rises',
    String(sandbox.document.body.dataset.theme));
  /* Animator phase: paused eases to a calm drift, playing full speed,
     and toggling never jumps the phase backwards */
  const fakeCanvas={width:390,height:844,getContext:()=>recCtx().ctx,
    getBoundingClientRect:()=>({width:390,height:844})};
  const anim=new PT.Animator(fakeCanvas,()=>{});
  anim.playing=true; for(let i=0;i<=30;i++)anim.frame(1000+i*33,true);
  const phasePlaying=anim.phase;
  anim.playing=false;
  for(let i=1;i<=60;i++)anim.frame(1990+i*33,true);
  check('animator: playing advances ~1s/s, paused eases slower, no jump',
    phasePlaying>0.7&&anim.speed<0.45&&anim.phase>phasePlaying,
    JSON.stringify({phasePlaying,speed:anim.speed,phase:anim.phase}));

  // 13. Free Radio playback model
  const station={id:'somafm-lush',name:'Lush',provider:'SomaFM',genre:'Mellow',
    streamUrl:'https://ice1.somafm.com/lush-128-aac',format:'aac',
    artUrl:'https://api.somafm.com/logos/256/lush256.png',emoji:'🌸',colors:['#d96c85','#f7c3d4']};
  T.LT.role=null; T.LT.code=null;
  T.playRadio(station);
  check('radio plays station stream directly',
    audio.src===station.streamUrl&&T.isRadioSong(T.player.queue[0])&&!audio.paused, audio.src);
  T.renderMini();
  check('mini player shows station art + name',
    els['#miniplayer'].innerHTML.includes('lush256.png')&&
    els['#miniplayer'].innerHTML.includes('Lush'));
  T.renderPlayerFull();
  check('full player shows LIVE, stations button, no Like/Lyrics',
    els['#playerOverlay'].innerHTML.includes('● LIVE')&&
    els['#playerOverlay'].innerHTML.includes('btnStations')&&
    !els['#playerOverlay'].innerHTML.includes('btnLike')&&
    !els['#playerOverlay'].innerHTML.includes('btnLyrics'));
  const srcBefore=audio.src;
  T.seekToPosition(120);
  check('radio seek is a no-op', audio.src===srcBefore&&T.player.streamOffset===0);
  T.maybeScrobble(true);
  check('radio never scrobbles', T.player.scrobbled===false);
  T.togglePlay(); // pause
  check('radio pause works', audio.paused===true);
  audio.src=''; // simulate dropped buffer; play must reload live edge
  T.togglePlay();
  check('radio resume reloads live stream', audio.src===station.streamUrl&&!audio.paused);
  // LT radio: relayTrack carries stream, guest applies + plays it
  const rt=LS.relayTrack(T.player.queue[0]);
  check('relayTrack carries radioStream, no credentials',
    rt.radioStream===station.streamUrl&&!JSON.stringify(rt).match(/token|salt|pass/i),
    JSON.stringify(rt));
  T.LT.role='guest'; T.LT.code='RAD123'; T.LT.members=[{name:'alice',role:'host'},{name:'bob',role:'guest'}];
  T.player.queue=[song('1','One')]; T.player.index=0; audio.src='';
  T.ltHandle({type:'state',seq:99,serverTime:Date.now(),from:{name:'alice',role:'host'},
    action:'put on Lush radio',
    state:{queue:[rt],index:0,playing:true,positionSec:3600,shuffle:false,repeat:'off'}});
  await sleep(30);
  check('guest applies LT radio and streams station',
    T.isRadioSong(T.player.queue[0])&&audio.src===station.streamUrl, audio.src);
  T.LT.role=null; T.LT.code=null;

  // 14. shared order/favorites + auth headers
  T.sharedState.order=['pl-b','shared:sp_1','pl-a'];
  T.sharedState.favorites=['pl-a'];
  const sorted=T.sortByUserOrder(
    [{id:'pl-a'},{id:'pl-b'},{id:'sp_1',shared:true},{id:'pl-new'}],
    p=>p.shared?'shared:'+p.id:p.id).map(p=>p.id);
  check('favorites pinned top, then saved order, new last',
    sorted.join()=== 'pl-a,pl-b,sp_1,pl-new', sorted.join());
  fetchCalls=[];
  fetchImpl=(url,init)=>Promise.resolve({ok:true,status:200,
    json:()=>Promise.resolve(url.includes('/radio')?{stations:[station]}
      :url.includes('/shared-playlists')?{playlists:[]}
      :url.includes('/playlist-covers')?{covers:{'pl-a':{version:5,coverUrl:'/shared/v1/playlist-covers/pl-a?v=5'}}}
      :{order:['pl-a'],favorites:[]})});
  const meta=await T.loadSharedMeta(true);
  const authCall=fetchCalls.find(c=>String(c[0]).startsWith('/shared/v1/'));
  check('shared API sends Navidrome auth headers, no password',
    !!authCall&&authCall[1].headers['X-Navidrome-User']==='bob'&&
    authCall[1].headers['X-Navidrome-Token']==='t'&&
    !JSON.stringify(fetchCalls).match(/password/i),
    JSON.stringify(authCall&&authCall[1].headers));
  check('custom playlist cover wins in playlistArtImg',
    T.playlistArtImg({id:'pl-a',name:'A',coverArt:'c1'},120).includes('/shared/v1/playlist-covers/pl-a?v=5'));
  const stations=await T.loadRadio();
  check('radio list loads from shared API', stations.length===1&&stations[0].id==='somafm-lush');
  check('station art img / generated tile',
    T.stationArtImg(station).includes('lush256.png')&&
    T.stationArtImg({...station,artUrl:null}).includes('station-art'));
  fetchImpl=()=>Promise.reject(new Error('offline'));

  /* Dec 25 regression: two-column lists must use minmax(0,1fr) —
     plain 1fr = minmax(auto,1fr), whose auto minimum is the
     min-content of nowrap titles, blowing columns off-screen. */
  const css=fs.readFileSync(__dirname+'/../css/app.css','utf8');
  check('song/queue grid columns cannot blow out (minmax(0,1fr))',
    /\.song-list,\.queue-list\{[^}]*grid-template-columns:minmax\(0,1fr\) minmax\(0,1fr\)/.test(css) &&
    !/grid-template-columns:1fr 1fr/.test(css));
  check('grid children can shrink (min-width:0)',
    css.includes('.song-list>*,.queue-list>*{min-width:0}') &&
    css.includes('.grid>*,.theme-grid>*{min-width:0}'));
  /* v10: themed animated seek/mini bars for the Ghibli ten + a drifting
     sheen for every theme, calmer when paused, stage clearance */
  const ghibliCss=['totoro_forest','spirited_bathhouse','howl_castle','kiki_delivery',
    'ponyo_ocean','laputa_sky','mononoke_forest','arrietty_garden','whisper_heart','wind_rises'];
  check('Ghibli seek + mini bars themed in CSS',
    ghibliCss.every(id=>css.includes('body[data-theme="'+id+'"] .seek .fill')&&
      css.includes('body[data-theme="'+id+'"] #miniplayer .prog i')));
  check('every theme seek/mini bar animated, calmer when paused',
    css.includes('#playerOverlay .seek .fill,#miniplayer .prog i')&&
    css.includes('body.paused .seek .fill')&&css.includes('animation:barDrift'));
  check('Ghibli stage clearance + circular art for mockup row 2',
    ['totoro_hollow','bathhouse_lanterns','howl_turret','kiki_bakery','ponyo_wave',
     'laputa_island','mononoke_kodama','arrietty_clover','whisper_window','wind_flight']
     .every(st=>css.includes('.art-stage.stage-'+st))&&
    css.includes('.art-stage.stage-laputa_island img.main-art'));


  // 15. sleep timer (v11): fade math, deadline, end-of-track, radio,
  // Listen Together local-only pause + resync, dimming
  check('sleep fade math (30s window)',
    T.sleepFadeFor(60000)===1&&T.sleepFadeFor(30000)===1&&
    T.sleepFadeFor(15000)===0.5&&T.sleepFadeFor(0)===0);
  T.LT.role=null; T.LT.code=null; T.LT.sleepPaused=false;
  T.setVolume(0.8);
  T.playQueue([song('s1','Sleepy',276),song('s2','Next',200)],0,'Test');
  check('sleep sheet offers Off/5-60/end-of-track/dim toggle',
    (()=>{const h=T.sleepSheetHtml();
      return h.includes('data-sleep="0"')&&h.includes('data-sleep="5"')&&
        h.includes('data-sleep="60"')&&h.includes('data-sleep="track"')&&
        h.includes('sleepDimToggle')&&h.includes('aria-pressed');})());
  T.setSleepTimer(5);
  check('minutes timer active with ~5min remaining',
    T.sleepActive()&&T.sleepRemainingMs()>290000&&T.sleepRemainingMs()<=300000&&
    /left/.test(T.sleepStatusText()), T.sleepStatusText());
  T.renderPlayerFull();
  check('full player sleep chip shows countdown',
    els['#playerOverlay'].innerHTML.includes('id="btnSleep"')&&
    els['#playerOverlay'].innerHTML.includes('🌙'));
  T.sleepTimer.deadline=Date.now()+15000;
  T.sleepCheck();
  check('fade halves audio volume, persisted volume untouched',
    Math.abs(audio.volume-0.4)<0.02&&T.settings.volume===0.8&&
    JSON.parse(storage.getItem('npw.settings')).volume===0.8,
    JSON.stringify({av:audio.volume,v:T.settings.volume}));
  T.cancelSleepTimer(true);
  check('cancel restores volume + clears timer',
    !T.sleepActive()&&Math.abs(audio.volume-0.8)<1e-9&&T.sleepFade===1);
  T.settings.sleepDim=true;
  T.setSleepTimer(5); T.sleepCheck();
  check('dimming toggle applies body.sleep-dim while timer runs',
    sandbox.document.body.classList.contains('sleep-dim'));
  T.cancelSleepTimer(true);
  check('cancel removes dimming', !sandbox.document.body.classList.contains('sleep-dim'));
  T.settings.sleepDim=false;
  T.setSleepTimer(0.01); // 0.6s
  await sleep(1100);
  check('deadline expiry pauses + restores volume',
    audio.paused===true&&!T.sleepActive()&&Math.abs(audio.volume-0.8)<1e-9,
    JSON.stringify({paused:audio.paused,av:audio.volume}));
  // end of track: pauses instead of auto-advancing
  T.playQueue([song('e1','Ending',10),song('e2','After',200)],0,'Test');
  audio.currentTime=9.5;
  check('end-of-track timer set', T.setSleepTimer('track')===true&&
    T.sleepRemainingMs()<=600, String(T.sleepRemainingMs()));
  audio.emit('ended');
  check('end-of-track expiry pauses, no auto-advance',
    audio.paused===true&&T.player.index===0&&!T.sleepActive());
  // radio: end-of-track rejected, minutes timer pauses the stream
  T.playRadio(station);
  check('end-of-track rejected for live radio',
    T.setSleepTimer('track')===false&&!T.sleepActive());
  T.setSleepTimer(0.01);
  await sleep(1100);
  check('minutes timer pauses radio', audio.paused===true&&!T.sleepActive());
  // Listen Together: local-only pause, partner untouched, resync on play
  T.playQueue([song('l1','Together',276)],0,'Test');
  T.LT.role='guest'; T.LT.code='SLP123';
  T.LT.members=[{name:'alice',role:'host'},{name:'bob',role:'guest'}];
  T.LT.ws=new FakeWS('wss://x'); T.LT.ws.readyState=1; wsSent=[];
  T.player.intentPlaying=true; audio.paused=false;
  T.setSleepTimer(0.01);
  await sleep(1100);
  check('LT sleep expiry pauses locally, broadcasts nothing',
    audio.paused===true&&T.LT.sleepPaused===true&&
    wsSent.filter(m=>m.type==='state').length===0,
    JSON.stringify(wsSent));
  T.ltHandle({type:'state',seq:500,serverTime:Date.now(),from:{name:'alice',role:'host'},
    state:{queue:[{id:'l2',title:'Partner Pick',artist:'A',album:'Al',coverArt:'c',duration:200}],
           index:0,playing:true,positionSec:0,shuffle:false,repeat:'off'}});
  check('remote state not applied while sleep-paused',
    T.player.queue[0].id==='l1'&&audio.paused===true);
  T.togglePlay(); // wake: resync to the session
  check('pressing play resyncs to partner state',
    T.LT.sleepPaused===false&&T.player.queue[0].id==='l2'&&audio.paused===false,
    JSON.stringify({id:T.player.queue[0].id,paused:audio.paused}));
  T.LT.role=null; T.LT.code=null; T.LT.sleepPaused=false;

  // 16. Duet Stats client (v11): heartbeat/action payloads, own-action
  // hooks, no feedback loop from remote state, formatting, panel
  fetchCalls=[];
  fetchImpl=(url,init)=>Promise.resolve({ok:true,status:200,
    json:()=>Promise.resolve({ok:true,enabled:true,creditedSeconds:0})});
  T.playQueue([song('d1','Duet Song',276),song('d2','Second',200)],0,'Test');
  T.LT.role='host'; T.LT.code='DUET12';
  T.LT.members=[{name:'bob',role:'host'},{name:'alice',role:'guest'}];
  T.LT.ws=new FakeWS('wss://x'); T.LT.ws.readyState=1;
  T.duetState.lastSentAt=0; T.duetState.lastSig='';
  check('duetMembers from LT roster', T.duetMembers().join()=== 'bob,alice');
  await T.duetHeartbeat(true);
  const hbCall=fetchCalls.find(c=>String(c[0]).includes('/duet/heartbeat'));
  const hbBody=hbCall?JSON.parse(hbCall[1].body):{};
  check('heartbeat payload (code/members/playing/track, auth headers)',
    hbBody.sessionCode==='DUET12'&&hbBody.members.join()=== 'bob,alice'&&
    hbBody.playing===true&&hbBody.track.id==='d1'&&
    hbCall[1].headers['X-Navidrome-User']==='bob',
    JSON.stringify(hbBody));
  const hbCount=fetchCalls.filter(c=>String(c[0]).includes('/duet/heartbeat')).length;
  await T.duetHeartbeat(true);
  check('immediate duplicate heartbeat throttled',
    fetchCalls.filter(c=>String(c[0]).includes('/duet/heartbeat')).length===hbCount);
  fetchCalls=[];
  T.playNext(false); // own skip
  await sleep(20);
  let actionBodies=fetchCalls.filter(c=>String(c[0]).includes('/duet/action'))
    .map(c=>JSON.parse(c[1].body));
  check('own skip reported as duet action',
    actionBodies.some(b=>b.action==='skip'&&b.track.id==='d2'),
    JSON.stringify(actionBodies));
  fetchCalls=[];
  T.togglePlay(); // pause
  T.togglePlay(); // play
  await sleep(20);
  actionBodies=fetchCalls.filter(c=>String(c[0]).includes('/duet/action'))
    .map(c=>JSON.parse(c[1].body));
  check('own pause + play reported',
    actionBodies.some(b=>b.action==='pause')&&actionBodies.some(b=>b.action==='play'),
    JSON.stringify(actionBodies));
  fetchCalls=[];
  T.addToQueue(song('d3','Queued',200));
  T.playNextSong(song('d4','Next Up',200));
  await sleep(20);
  actionBodies=fetchCalls.filter(c=>String(c[0]).includes('/duet/action'))
    .map(c=>JSON.parse(c[1].body));
  check('own queue + play-next reported',
    actionBodies.some(b=>b.action==='queue')&&
    actionBodies.some(b=>b.action==='play_next'),
    JSON.stringify(actionBodies));
  fetchCalls=[];
  T.ltHandle({type:'state',seq:600,serverTime:Date.now(),from:{name:'alice',role:'guest'},
    action:'skipped to “Duet Song”',
    state:{queue:[{id:'d1',title:'Duet Song',artist:'A',album:'Al',coverArt:'c',duration:276}],
           index:0,playing:true,positionSec:3,shuffle:false,repeat:'off'}});
  await sleep(20);
  check('remote state reports no duet action (no feedback loop)',
    fetchCalls.filter(c=>String(c[0]).includes('/duet/action')).length===0,
    JSON.stringify(fetchCalls.map(c=>c[0])));
  check('fmtTogether', T.fmtTogether(45)==='45s'&&T.fmtTogether(1500)==='25m'&&
    T.fmtTogether(7500)==='2h 5m');
  const card=T.duetCardHtml({users:['alice','bob'],other:'alice',secondsTogether:7500,
    sessions:3,lastTogetherAt:'2026-12-29T00:00:00.000Z',
    topTracks:[{id:'x',title:'<b>Bold</b>',artist:'A',seconds:600,plays:4}],
    actions:{alice:{queue:2,playNext:1,skip:3,pick:0,play:1,pause:0,seek:0},
             bob:{queue:0,playNext:0,skip:1,pick:2,play:0,pause:1,seek:0}}},false);
  check('duet card: pair/time/sessions/top track/actions, escaped',
    card.includes('You + alice')&&card.includes('2h 5m')&&card.includes('3 sessions')&&
    card.includes('&lt;b&gt;Bold&lt;/b&gt;')&&card.includes('3 skips')&&
    card.includes('2 queued')&&!card.includes('<b>Bold</b>'), card.slice(0,300));
  fetchImpl=(url)=>Promise.resolve({ok:true,status:200,json:()=>Promise.resolve(
    String(url).includes('/duet/stats')
      ? {enabled:true,username:'bob',pairs:[{users:['alice','bob'],other:'alice',
          secondsTogether:3600,sessions:2,lastTogetherAt:null,topTracks:[],
          actions:{alice:{},bob:{}}}],groups:[],
         totals:{secondsTogether:3600,sessions:2}}
      : {ok:true})});
  const duetApp=makeEl('div');
  T.renderDuet(duetApp);
  await sleep(30);
  const duetHtml=duetApp.querySelector('#duetBody').innerHTML;
  check('duet panel renders toggle + totals + pair card',
    duetHtml.includes('duetToggle')&&duetHtml.includes('1h 0m')&&
    duetHtml.includes('You + alice')&&duetApp.innerHTML.includes('no public leaderboard'),
    duetHtml.slice(0,300));
  T.LT.role=null; T.LT.code=null;

  // 17. karaoke lyrics (v11): LRC + structured parsing, current line,
  // synced/unsynced/no-lyrics rendering
  const lrc=T.parseLrc('[ti:Song]\n[ar:Artist]\n[00:01.50]First line\n[00:05.00][00:20.00]Repeated\nplain tail');
  check('LRC parse: metadata skipped, stamps parsed, repeats expanded',
    lrc.synced===true&&lrc.lines.length===3&&lrc.lines[0].start===1.5&&
    lrc.lines[1].text==='Repeated'&&lrc.lines[2].start===20,
    JSON.stringify(lrc));
  const plain=T.parseLrc('Just some words\n\nSecond stanza');
  check('plain lyrics stay unsynced', plain.synced===false&&
    plain.lines.filter(l=>l.text).length===2);
  const structured=T.lyricsFromStructured([{synced:true,line:[
    {start:10000,value:'Later'},{start:0,value:'Start'},{start:5000,value:'Middle'}]}]);
  check('structured lyrics ms->s + sorted',
    structured.synced===true&&structured.lines.map(l=>l.text).join()=== 'Start,Middle,Later'&&
    structured.lines[1].start===5);
  const unsynced=T.lyricsFromStructured([{synced:false,line:[{value:'Words'}]}]);
  check('structured unsynced has no timestamps',
    unsynced.synced===false&&unsynced.lines[0].start===null);
  check('currentLyricIndex boundaries',
    T.currentLyricIndex(structured.lines,-1)===-1&&
    T.currentLyricIndex(structured.lines,0)===0&&
    T.currentLyricIndex(structured.lines,4.9)===0&&
    T.currentLyricIndex(structured.lines,5)===1&&
    T.currentLyricIndex(structured.lines,999)===2);
  T.playQueue([song('k1','Karaoke',276)],0,'Test');
  T.renderPlayerFull();
  fetchImpl=(url)=>Promise.resolve({ok:true,status:200,json:()=>Promise.resolve(
    String(url).includes('getLyricsBySongId')
      ? {'subsonic-response':{status:'ok',lyricsList:{structuredLyrics:[
          {synced:true,line:[{start:0,value:'Line one'},{start:5000,value:'Line two'},
                             {start:10000,value:'Line three'}]}]}}}
      : {'subsonic-response':{status:'ok',lyrics:{value:''}}})});
  T.toggleLyrics(T.player.queue[0]);
  await sleep(30);
  check('synced karaoke renders tappable lines',
    T.lyricsState.synced===true&&
    els['#lyricsBox'].innerHTML.includes('karaoke synced')&&
    els['#lyricsBox'].innerHTML.includes('data-line="1"')&&
    els['#lyricsBox'].innerHTML.includes('tap a line'),
    els['#lyricsBox'].innerHTML.slice(0,200));
  audio.currentTime=6; T.player.streamOffset=0;
  T.updateKaraoke(true);
  check('karaoke active line follows position', T.lyricsState.active===1,
    String(T.lyricsState.active));
  fetchImpl=(url)=>Promise.resolve({ok:true,status:200,json:()=>Promise.resolve(
    String(url).includes('getLyricsBySongId')
      ? {'subsonic-response':{status:'ok',lyricsList:{structuredLyrics:[
          {synced:false,line:[{value:'Readable words'},{value:'More words'}]}]}}}
      : {'subsonic-response':{status:'ok',lyrics:{value:''}}})});
  T.toggleLyrics(song('k2','Plain Song',200));
  await sleep(30);
  check('unsynced lyrics readable, no fake sync buttons',
    T.lyricsState.synced===false&&
    els['#lyricsBox'].innerHTML.includes('not synced')&&
    els['#lyricsBox'].innerHTML.includes('Readable words')&&
    !els['#lyricsBox'].innerHTML.includes('data-line'),
    els['#lyricsBox'].innerHTML.slice(0,200));
  fetchImpl=()=>Promise.resolve({ok:true,status:200,json:()=>Promise.resolve(
    {'subsonic-response':{status:'ok',lyricsList:{structuredLyrics:[]},lyrics:{value:''}}})});
  T.toggleLyrics(song('k3','Silent Song',200));
  await sleep(30);
  check('no-lyrics fallback', els['#lyricsBox'].innerHTML.includes('No lyrics'));
  T.closeLyrics();

  // 18. Smart Radio (v11): scoring, picks, start/refill/thumbs/exit, LT
  const mk=(id,artist,genre,bpm,extra={})=>Object.assign(
    song(id,'Song '+id,210),{artist,artistId:'ar-'+artist,genre,bpm,
      playCount:0,starred:false},extra);
  const seed=mk('seed','Alpha','rock',120);
  const similar=mk('sim','Beta','rock',122,{starred:true,playCount:20});
  const sameArtist=mk('same','Alpha','jazz',90);
  const far=mk('far','Gamma','classical',60);
  const seedProfile={artist:'Alpha',artistId:'ar-Alpha',genre:'rock',bpm:120,duration:210};
  check('smart score: similar + same-artist beat far',
    T.smartScore(seedProfile,similar,{songs:{},artists:{},genres:{}})>
      T.smartScore(seedProfile,far,{songs:{},artists:{},genres:{}}) &&
    T.smartScore(seedProfile,sameArtist,{songs:{},artists:{},genres:{}})>
      T.smartScore(seedProfile,far,{songs:{},artists:{},genres:{}}));
  check('thumbs-down pref sinks a song score',
    T.smartScore(seedProfile,similar,{songs:{sim:-1},artists:{},genres:{}})<
    T.smartScore(seedProfile,similar,{songs:{},artists:{},genres:{}})-50);
  const library=[seed,similar,sameArtist,far];
  for(let i=0;i<56;i++) library.push(mk('lib'+i,'Artist '+(i%14),
    ['rock','indie rock','pop','jazz','electronic'][i%5],90+(i%60),
    {playCount:i%9,starred:i%11===0}));
  const picks=T.smartPick(library,seedProfile,
    {count:10,exclude:{seed:1},prefs:{songs:{sim:-1},artists:{},genres:{}},rng:()=>0});
  check('smartPick excludes seed + downvoted, fills count',
    picks.length===10&&!picks.some(s=>s.id==='seed'||s.id==='sim'));
  const diverse=T.smartPick(library,seedProfile,
    {count:12,exclude:{seed:1},prefs:{songs:{},artists:{},genres:{}},rng:()=>0});
  const perArtist={}; diverse.forEach(s=>{perArtist[s.artist]=(perArtist[s.artist]||0)+1;});
  check('smartPick diversity cap per artist',
    Object.values(perArtist).every(n=>n<=3), JSON.stringify(perArtist));
  T.setCacheSongs(library);
  T.LT.role=null; T.LT.code=null;
  await T.startSmartRadioFromSong(seed);
  await sleep(20);
  check('smart radio starts with seed + similar queue',
    T.smartRadio.active===true&&T.player.queue[0].id==='seed'&&
    T.player.queue.length>=20&&/^Smart Radio/.test(T.player.source),
    JSON.stringify({active:T.smartRadio.active,len:T.player.queue.length,src:T.player.source}));
  T.renderPlayerFull();
  check('full player smart bar with thumbs + exit',
    els['#playerOverlay'].innerHTML.includes('smart-bar')&&
    els['#playerOverlay'].innerHTML.includes('data-smart-thumb="1"')&&
    els['#playerOverlay'].innerHTML.includes('id="smartExit"'));
  const queueBefore=T.player.queue.length;
  T.player.index=T.player.queue.length-2;
  T.smartRefillCheck();
  await sleep(30);
  const queueIds=T.player.queue.map(s=>s.id);
  check('refill near end appends without repeats',
    T.player.queue.length>queueBefore&&
    new Set(queueIds).size===queueIds.length,
    JSON.stringify({before:queueBefore,after:T.player.queue.length}));
  const thumbedId=T.player.queue[T.player.index].id;
  const indexBefore=T.player.index;
  T.smartThumb(-1);
  check('thumbs-down persists pref + skips',
    T.smartPrefs.songs[thumbedId]===-1&&
    JSON.parse(storage.getItem('npw.smartRadioPrefs')).songs[thumbedId]===-1&&
    T.player.index===indexBefore+1);
  T.smartThumb(1);
  check('thumbs-up persists pref',
    T.smartPrefs.songs[T.player.queue[T.player.index].id]===1);
  T.playQueue([song('m1','Mood Song',200)],0,'Calm');
  check('playing something else exits Smart Radio', T.smartRadio.active===false);
  // Smart Radio in Listen Together broadcasts the refilled queue
  T.LT.role='host'; T.LT.code='SMT123';
  T.LT.members=[{name:'bob',role:'host'},{name:'alice',role:'guest'}];
  T.LT.ws=new FakeWS('wss://x'); T.LT.ws.readyState=1;
  fetchImpl=()=>Promise.resolve({ok:true,status:200,
    json:()=>Promise.resolve({ok:true,enabled:true})});
  await T.startSmartRadioFromSong(seed);
  await sleep(20);
  wsSent=[];
  T.player.index=T.player.queue.length-2;
  T.smartRefillCheck();
  await sleep(400); // broadcastSoon debounce
  const refillMsg=wsSent.find(m=>m.type==='state');
  check('LT smart refill broadcasts resulting queue',
    !!refillMsg&&refillMsg.state.queue.length>=20,
    JSON.stringify(wsSent.map(m=>m.type)));
  T.deactivateSmartRadio();
  T.LT.role=null; T.LT.code=null;

  // 19. v11 surfaces: Home tile, Settings rows, version strings, CSS
  fetchImpl=()=>Promise.reject(new Error('offline'));
  const homeApp=makeEl('div');
  T.renderHome(homeApp);
  check('Home has Smart Radio tile',
    homeApp.innerHTML.includes('smartHomeBtn')&&homeApp.innerHTML.includes('Smart Radio'));
  check('Home has Add music card + Recently added host',
    homeApp.innerHTML.includes('addMusicBtn')&&homeApp.innerHTML.includes('Add music')&&
    homeApp.innerHTML.includes('homeRecent'));
  const settingsApp=makeEl('div');
  T.renderSettings(settingsApp);
  check('Settings has sleep + duet rows, Web v13',
    settingsApp.innerHTML.includes('setSleep')&&
    settingsApp.innerHTML.includes('setDuet')&&
    settingsApp.innerHTML.includes('Web v13'));
  const indexHtml=fs.readFileSync(__dirname+'/../index.html','utf8');
  const swJs=fs.readFileSync(__dirname+'/../sw.js','utf8');
  check('assets + SW bumped to v13',
    indexHtml.includes('js/app.js?v=13')&&!indexHtml.includes('?v=12')&&
    swJs.includes('navidrome-web-v13')&&swJs.includes('css/app.css?v=13'));
  check('v11 CSS: karaoke glow, sleep dim, duet grid, smart bar, reduced motion',
    css.includes('.karaoke-line.active')&&css.includes('body.sleep-dim')&&
    css.includes('.duet-grid{')&&css.includes('grid-template-columns:minmax(0,1fr)')&&
    css.includes('.smart-bar{')&&css.includes('.karaoke-line{transition:none}'));
  /* v12 scene safety: Animator never hands a scene painter null art
     (reduced-motion first frame threw before positionSceneArt), and
     no single painted shape blows up past the viewport in any theme */
  {
    const cv=makeEl('canvas');
    const anim=new PT.Animator(cv,PT.SCENES.laputa_island);
    let threw='';
    try{ anim.frame(1000,true); }catch(e){ threw=e.message; }
    check('v12: scene frame with unset art does not throw', threw==='', threw);
    check('v12: landscape column-gap clears scene side decorations',
      css.includes('column-gap:84px'));
  }


  // 20. repeat/shuffle regression (Jan 1: "sometimes a song repeats a lot")
  {
    const q=[song('r1','R1',200),song('r2','R2',200),song('r3','R3',200),song('r4','R4',200)];
    T.player.repeat='one'; T.player.shuffle=false;
    T.playQueue(q,0,'Album');
    check('repeat-one does not carry into a new queue', T.player.repeat==='off');
    T.player.repeat='all';
    T.playQueue(q,0,'Album');
    check('repeat-all persists across queues', T.player.repeat==='all');
    T.player.repeat='one';
    T.playQueue(q,0,'Smart Radio · test');
    check('Smart Radio forces repeat off', T.player.repeat==='off'&&T.player.shuffle===false);
    T.deactivateSmartRadio();
    // shuffle persists + order is a permutation around the start index
    T.playQueue(q,0,'Album');
    T.setShuffle(true);
    T.playQueue(q,2,'Album2');
    check('shuffle persists with valid order on new queue',
      T.player.shuffle===true&&T.shuffleOrderValid()&&T.player.order[0]===2,
      JSON.stringify(T.player.order));
    // Play-next under shuffle: no duplicate index, nothing skipped
    T.playQueue(q,0,'Album');
    T.setShuffle(true);
    T.playNextSong(song('rx','Inserted',200));
    const ids=T.player.queue.map(x=>x.id);
    const orderIds=T.player.order.map(i=>ids[i]);
    check('play-next under shuffle keeps order a permutation',
      T.shuffleOrderValid()&&new Set(orderIds).size===5&&orderIds.includes('rx'),
      JSON.stringify({ids,order:T.player.order}));
    check('inserted song plays next under shuffle',
      T.player.order[T.player.order.indexOf(T.player.index)+1]===T.player.index+1);
    T.setShuffle(false);
    // error skip: never same track, never wrap without repeat-all
    T.playQueue(q,3,'Album');
    T.player.repeat='one';
    check('error skip at queue end + repeat-one does not wrap/repeat',
      T.errorNextIndex()===-1);
    T.player.repeat='all';
    check('error skip wraps only with repeat-all', T.errorNextIndex()===0);
    T.playQueue(q,1,'Album');
    T.player.repeat='one';
    check('error skip escapes repeat-one to next track', T.errorNextIndex()===2);
    T.player.repeat='off';
    // guest adopts host repeat-one, leaving restores their own
    T.player.shuffle=false; T.player.repeat='off';
    T.LT.savedShuffle=false; T.LT.savedRepeat='off';
    T.LT.role='guest'; T.LT.code='GST123';
    T.player.repeat='one';
    T.ltLeave(true);
    check('leaving as guest restores own repeat (no host repeat-one carryover)',
      T.player.repeat==='off');
    T.LT.role=null; T.LT.code=null;
  }


  // 20. Add music downloader (relay DOWNLOAD_API.md contract shapes)
  {
    check('dl link detection', T.dlIsLink('https://open.spotify.com/track/x')&&
      T.dlIsLink('https://youtu.be/x')&&!T.dlIsLink('clairo heaven')&&
      T.dlLinkKind('https://music.apple.com/us/song/x')==='Apple Music');
    const resp={searchId:'s_1',alreadyInLibrary:true,youtubeAvailable:true,
      qualityFloorKbps:192,
      metadata:{source:'spotify',title:'Heaven',artist:'Clairo',album:'Heaven - Single',durationSec:122,coverUrl:null},
      libraryMatches:[{id:'m1',title:'Heaven',artist:'Clairo',suffix:'flac'}],
      groups:[
        {key:'k1',titleGuess:'Heaven',artistGuess:'Clairo',bestResultId:'r2',alreadyInLibrary:true,results:[
          {resultId:'r1',filename:'01 Heaven.mp3',username:'peer1',sizeBytes:5000000,format:'mp3',lossless:false,bitrateKbps:320,durationSec:122,titleGuess:'Heaven',artistGuess:'Clairo',score:80,qualityOk:true,belowQualityFloor:false,alreadyInLibrary:true},
          {resultId:'r2',filename:'01 Heaven.flac',username:'peer2',sizeBytes:18234567,format:'flac',lossless:true,bitrateKbps:900,durationSec:122,titleGuess:'Heaven',artistGuess:'Clairo',score:87,qualityOk:true,belowQualityFloor:false,alreadyInLibrary:true}]},
        {key:'k2',titleGuess:'Heaven (live)',artistGuess:'Someone',bestResultId:'r3',alreadyInLibrary:false,results:[
          {resultId:'r3',filename:'live.mp3',username:'peer3',sizeBytes:3000000,format:'mp3',bitrateKbps:128,durationSec:200,titleGuess:'Heaven (live)',artistGuess:'Someone',score:40,qualityOk:false,belowQualityFloor:true,alreadyInLibrary:false}]}
      ]};
    const groups=T.dlGroups(resp);
    check('dl groups: likely first, FLAC first inside',
      groups.length===2&&groups[0].likely===true&&
      groups[0].label==='Clairo — Heaven'&&
      groups[0].candidates[0].id==='r2'&&groups[0].candidates[0].inLibrary===true,
      JSON.stringify(groups.map(g=>[g.label,g.candidates.map(c=>c.id)])));
    check('dl candidate meta has format/bitrate/length/size/peer',
      /FLAC/.test(T.dlCandidateMeta(groups[0].candidates[0]))&&
      /900 kbps/.test(T.dlCandidateMeta(groups[0].candidates[0]))&&
      /2:02/.test(T.dlCandidateMeta(groups[0].candidates[0]))&&
      /MB/.test(T.dlCandidateMeta(groups[0].candidates[0]))&&
      /from peer2/.test(T.dlCandidateMeta(groups[0].candidates[0])),
      T.dlCandidateMeta(groups[0].candidates[0]));
    check('dl below-floor flag parsed', groups[1].candidates[0].belowQualityFloor===true);

    // search -> start (duplicate confirm) -> confirm resend -> jobs -> cancel
    const calls=[];
    fetchImpl=(url,init)=>{
      calls.push({url,init});
      const body=init&&init.body?JSON.parse(init.body):null;
      const ok=(json,status=200)=>Promise.resolve({ok:status<300,status,json:()=>Promise.resolve(json)});
      if(url.includes('/download/search')) return ok(resp);
      if(url.includes('/download/status')) return ok({enabled:true,
        soulseek:{configured:true,connected:true},
        youtube:{enabled:true,version:'2026.01.01'},qualityFloorKbps:192});
      if(url.includes('/download/start')){
        if(body.resultId&&!body.allowDuplicate)
          return ok({error:{code:'DL-010',name:'already_in_library',message:'Already have it.'}},409);
        return ok({job:{id:'job_1',source:body.source||'soulseek',status:'queued',
          progress:{percent:null,bytesTransferred:0,totalBytes:null,speedBps:null},
          title:'Heaven',artist:'Clairo',addedBy:'bob',playlistAdd:'none',
          error:null,warnings:[]}},202);
      }
      if(url.includes('/download/jobs')) return ok({jobs:[
        {id:'job_1',source:'soulseek',status:'downloading',
         progress:{percent:42.5,bytesTransferred:10000000,totalBytes:25000000,speedBps:2000000},
         title:'Heaven',artist:'Clairo',peerUsername:'peer2',addedBy:'bob',
         playlistAdd:'pending',error:null,warnings:[]},
        {id:'job_2',source:'youtube',status:'failed',title:'Bad',artist:'X',
         addedBy:'alice',playlistAdd:'none',
         error:{code:'DL-007',name:'download_failed',message:'Peer went offline.'},
         warnings:[{code:'DL-015',name:'scan_or_playlist_pending',message:'Scan pending.'}]}]});
      if(url.includes('/download/cancel')) return ok({job:{id:body.jobId,status:'cancelled'}});
      return ok({});
    };
    T.dlState.sharedPlaylistId='sp_ours';
    const found=await T.dlSearch('https://open.spotify.com/track/xyz');
    const searchCall=calls.find(c=>c.url.includes('/download/search'));
    check('dl search sends {link} for links',
      !!searchCall&&JSON.parse(searchCall.init.body).link.includes('spotify'),
      searchCall&&searchCall.init.body);
    check('dl search result: metadata + in-library + groups',
      !!found&&found.metadata.title==='Heaven'&&found.alreadyInLibrary===true&&
      found.groups.length===2);
    const html=T.dlResultsHtml();
    check('dl results html: likely, badge, youtube fallback',
      html.includes('Likely match')&&html.includes('Already in library')&&
      html.includes('dlYoutube')&&html.includes('Below quality floor'));
    // tapping in-library candidate asks first (no start call yet)
    const startsBefore=calls.filter(c=>c.url.includes('/download/start')).length;
    await T.dlStart(found.groups[0].candidates[0]);
    check('dl duplicate asks before starting',
      !!T.dlState.confirm&&T.dlState.confirm.kind==='duplicate'&&
      T.dlState.confirm.code==='DL-010'&&
      calls.filter(c=>c.url.includes('/download/start')).length===startsBefore);
    T.dlConfirmPending();
    await sleep(30);
    const startCall=calls.filter(c=>c.url.includes('/download/start')).pop();
    const startBody=JSON.parse(startCall.init.body);
    check('dl confirm resends allowDuplicate + shared playlist',
      startBody.resultId==='r2'&&startBody.allowDuplicate===true&&
      startBody.addToSharedPlaylistId==='sp_ours'&&startBody.title==='Heaven',
      startCall.init.body);
    check('dl jobs parsed: progress object, added-by, DL-007, warnings',
      T.dlState.jobs.length===2&&T.dlState.jobs[0].percent===42.5&&
      T.dlState.jobs[0].addedBy==='bob'&&T.dlJobActive(T.dlState.jobs[0])&&
      T.dlState.jobs[1].errorCode==='DL-007'&&
      T.dlState.jobs[1].warnings[0].startsWith('DL-015'));
    const jobsHtml=T.dlJobsHtml();
    check('dl jobs html: progress bar, added by, cancel, DL code plain',
      jobsHtml.includes('dl-progress')&&jobsHtml.includes('added by bob')&&
      jobsHtml.includes('data-dl-cancel="job_1"')&&jobsHtml.includes('DL-007'));
    await T.dlCancel(T.dlState.jobs[0]);
    check('dl cancel sends {jobId}',
      calls.some(c=>c.url.includes('/download/cancel')&&
        JSON.parse(c.init.body).jobId==='job_1'));
    // YouTube fallback body
    T.dlState.query='clairo heaven';
    await T.dlStartYoutube();
    const ytCall=calls.filter(c=>c.url.includes('/download/start')).pop();
    const ytBody=JSON.parse(ytCall.init.body);
    check('dl youtube fallback body',
      ytBody.source==='youtube'&&ytBody.query==='clairo heaven'&&
      ytBody.addToSharedPlaylistId==='sp_ours', ytCall.init.body);
    // status + not-configured calm state
    await T.dlFetchStatus();
    check('dl status enabled + youtube on',
      T.dlState.status.enabled===true&&T.dlState.notConfigured===false);
    fetchImpl=()=>Promise.resolve({ok:false,status:503,
      json:()=>Promise.resolve({error:{code:'DL-001',name:'download_disabled',
        message:'Downloader is not configured on this server.'}})});
    await T.dlFetchStatus();
    check('dl DL-001 -> notConfigured calm state',
      T.dlState.notConfigured===true&&!T.dlState.error);
    const ncApp=makeEl('div');
    T.renderAddMusic(ncApp);
    check('dl not-configured screen copy',
      ncApp.innerHTML.includes('Downloader not configured on this server')&&
      ncApp.innerHTML.includes('DL-001'));
    T.dlState.notConfigured=false; T.dlState.sharedPlaylistId=null;
    check('dl CSS present', css.includes('.dl-row{')&&css.includes('.dl-progress{')&&
      css.includes('.dl-badge{')&&css.includes('.addmusic-home{'));
  }

  console.log(`\n${passed} passed, ${failed} failed`);
  process.exit(failed?1:0);
})().catch(e=>{console.error('HARNESS ERROR',e);process.exit(2);});
