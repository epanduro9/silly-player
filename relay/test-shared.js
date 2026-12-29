// Shared-control two-client simulation against a relay URL.
'use strict';
const URL_ = process.argv[2] || 'ws://127.0.0.1:18080/sync';
let passed=0, failed=0;
const check=(n,c,x='')=>{ if(c){passed++;console.log('  PASS',n);} else {failed++;console.log('  FAIL',n,x);} };
const sleep=ms=>new Promise(r=>setTimeout(r,ms));
class Client{
  constructor(l){this.label=l;this.queue=[];this.waiters=[];this.lastSeq=0;this.closed=false;}
  connect(){return new Promise((res,rej)=>{this.ws=new WebSocket(URL_);
    this.ws.onopen=()=>res(); this.ws.onerror=()=>rej(new Error(this.label+' connect'));
    this.ws.onclose=()=>{this.closed=true;};
    this.ws.onmessage=ev=>{const m=JSON.parse(ev.data);
      const i=this.waiters.findIndex(w=>w.pred(m));
      if(i>=0){const[w]=this.waiters.splice(i,1);w.resolve(m);}else this.queue.push(m);};});}
  send(o){this.ws.send(JSON.stringify(o));}
  waitFor(type,pred=()=>true,timeout=6000){
    const i=this.queue.findIndex(m=>m.type===type&&pred(m));
    if(i>=0)return Promise.resolve(this.queue.splice(i,1)[0]);
    return new Promise((resolve,reject)=>{const w={pred:m=>m.type===type&&pred(m),resolve};
      this.waiters.push(w);setTimeout(()=>{const j=this.waiters.indexOf(w);
        if(j>=0){this.waiters.splice(j,1);reject(new Error(this.label+' timeout '+type));}},timeout);});}
  drain(type){const n=this.queue.filter(m=>m.type===type).length;
    this.queue=this.queue.filter(m=>m.type!==type);return n;}
  close(){try{this.ws.close();}catch(_){}}
}
const track=(id,t)=>({id,title:t,artist:'A',album:'Al',coverArt:'c'+id,duration:200});
(async()=>{
  console.log('Testing',URL_);
  const host=new Client('host'), guest=new Client('guest');
  await host.connect(); await sleep(800); await guest.connect();
  host.send({type:'create',name:'alice-test'});
  const created=await host.waitFor('created');
  const code=created.code;
  check('created seq 0', created.seq===0||created.seq===undefined, String(created.seq));
  // host initial state
  host.send({type:'state',kind:'action',baseSeq:0,state:{queue:[track('1','One'),track('2','Two'),track('3','Three')],index:0,playing:true,positionSec:10,shuffle:false,repeat:'off'}});
  const ack1=await host.waitFor('state-ack');
  check('host state acked seq=1', ack1.seq===1, JSON.stringify(ack1));
  host.lastSeq=ack1.seq;
  guest.send({type:'join',code,name:'bob-test'});
  const joined=await guest.waitFor('joined');
  check('guest joined with state+seq', joined.state&&joined.state.index===0&&joined.seq===1, JSON.stringify(joined.seq));
  guest.lastSeq=joined.seq;
  await host.waitFor('members');
  // GUEST skips
  guest.send({type:'state',kind:'action',action:'skipped to “Two”',baseSeq:guest.lastSeq,
    state:{queue:[track('1','One'),track('2','Two'),track('3','Three')],index:1,playing:true,positionSec:0,shuffle:false,repeat:'off'}});
  const hostGot=await host.waitFor('state');
  check('guest skip reaches host', hostGot.state.index===1&&hostGot.seq===2, JSON.stringify(hostGot.seq));
  check('action + from carried', hostGot.action==='skipped to “Two”'&&hostGot.from.name==='bob-test'&&hostGot.from.role==='guest');
  const gAck=await guest.waitFor('state-ack');
  check('guest acked seq=2, no echo state to guest', gAck.seq===2&&guest.drain('state')===0);
  guest.lastSeq=2; host.lastSeq=2;
  // stale host heartbeat (baseSeq 1) must be dropped, not clobber guest skip
  host.send({type:'state',kind:'heartbeat',baseSeq:1,state:{queue:[track('1','One'),track('2','Two'),track('3','Three')],index:0,playing:true,positionSec:12}});
  const dropAck=await host.waitFor('state-ack');
  check('stale heartbeat dropped', dropAck.dropped===true&&dropAck.seq===2, JSON.stringify(dropAck));
  await sleep(300);
  check('guest got no stale state', guest.drain('state')===0);
  // fresh heartbeat passes
  host.send({type:'state',kind:'heartbeat',baseSeq:2,state:{queue:[track('1','One'),track('2','Two'),track('3','Three')],index:1,playing:true,positionSec:5}});
  const hb=await guest.waitFor('state');
  check('fresh heartbeat reaches guest seq=3', hb.seq===3&&hb.state.positionSec===5);
  guest.lastSeq=3;
  await host.waitFor('state-ack');
  // GUEST play-next (queue edit) + pause
  guest.send({type:'state',kind:'action',action:'queued “Four” next',baseSeq:3,
    state:{queue:[track('1','One'),track('2','Two'),track('4','Four'),track('3','Three')],index:1,playing:true,positionSec:6,shuffle:true,repeat:'all'}});
  const q=await host.waitFor('state');
  check('guest play-next queue+shuffle+repeat reach host',
    q.state.queue.length===4&&q.state.queue[2].id==='4'&&q.state.shuffle===true&&q.state.repeat==='all');
  await guest.waitFor('state-ack'); guest.lastSeq=q.seq; host.lastSeq=q.seq;
  guest.send({type:'state',kind:'action',action:'paused',baseSeq:guest.lastSeq,
    state:{queue:q.state.queue,index:1,playing:false,positionSec:7,shuffle:true,repeat:'all'}});
  const p=await host.waitFor('state');
  check('guest pause reaches host', p.state.playing===false&&p.action==='paused');
  await guest.waitFor('state-ack');
  // conflict: both act near-simultaneously, relay order = last wins, seqs distinct
  host.send({type:'state',kind:'action',action:'pressed play',baseSeq:p.seq,state:{queue:q.state.queue,index:1,playing:true,positionSec:7}});
  guest.send({type:'state',kind:'action',action:'skipped to “Four”',baseSeq:p.seq,state:{queue:q.state.queue,index:2,playing:true,positionSec:0}});
  const a1=await host.waitFor('state-ack'); const a2=await guest.waitFor('state-ack');
  check('conflict seqs distinct + ordered', a1.seq!==a2.seq&&Math.abs(a1.seq-a2.seq)===1, a1.seq+'/'+a2.seq);
  const winnerSeq=Math.max(a1.seq,a2.seq);
  const hostState=await host.waitFor('state').catch(()=>null);
  const guestState=await guest.waitFor('state').catch(()=>null);
  const finalMsg=[hostState,guestState].filter(Boolean).find(m=>m.seq===winnerSeq);
  check('last action broadcast to the other side', !!finalMsg, JSON.stringify([hostState&&hostState.seq,guestState&&guestState.seq]));
  // non-member state rejected
  const outsider=new Client('outsider'); await outsider.connect();
  outsider.send({type:'state',state:{queue:[],index:0,playing:false,positionSec:0}});
  const err=await outsider.waitFor('error');
  check('non-member state rejected', /not in a session/i.test(err.message), err.message);
  outsider.close();
  // --- Dec 24 regression: whole-library queue must not kill the host.
  // Old relay: 2,287 tracks ≈ 354KB > 256KB maxPayload -> ws terminated
  // the host socket (1009) on the state sent right after 'created',
  // client rejoined ~1s later, re-broadcast, looped until the join
  // rate limit kicked the host out. Now the relay windows oversized
  // queues (200 around the index) and the session survives.
  const bigQ=Array.from({length:2287},(_,i)=>({id:'track'+i,
    title:'A reasonably long song title '+i,artist:'Some Artist Name',
    album:'Some Album Title',coverArt:'cover'+i,duration:213}));
  const bigBytes=Buffer.byteLength(JSON.stringify({type:'state',state:{queue:bigQ,index:1000}}));
  check('big queue really is oversized vs old 256KB cap', bigBytes>256*1024, bigBytes+'B');
  guest.drain('state');
  host.send({type:'state',kind:'action',baseSeq:host.lastSeq,
    state:{queue:bigQ,index:1000,playing:true,positionSec:42,shuffle:false,repeat:'off'}});
  const bigAck=await host.waitFor('state-ack');
  const bigGuest=await guest.waitFor('state');
  check('host survives 2287-track broadcast (acked, socket open)',
    !!bigAck&&!host.closed, 'closed='+host.closed);
  check('guest receives windowed queue, correct index/track',
    bigGuest.state.queue.length===200&&bigGuest.state.index===40&&
    bigGuest.state.queue[40].id==='track1000'&&
    bigGuest.state.queue[0].id==='track960'&&
    bigGuest.state.queue[199].id==='track1159',
    JSON.stringify({len:bigGuest.state.queue.length,index:bigGuest.state.index,
      cur:bigGuest.state.queue[bigGuest.state.index].id}));
  host.lastSeq=bigAck.seq; guest.lastSeq=bigGuest.seq;
  // guest skip + play-next still work on the windowed queue
  const winQ=bigGuest.state.queue;
  guest.send({type:'state',kind:'action',action:'skipped to next',baseSeq:guest.lastSeq,
    state:{queue:winQ,index:41,playing:true,positionSec:0,shuffle:false,repeat:'off'}});
  const gSkip=await host.waitFor('state');
  check('guest skip on windowed queue reaches host',
    gSkip.state.index===41&&gSkip.state.queue[41].id==='track1001');
  await guest.waitFor('state-ack'); guest.lastSeq=gSkip.seq; host.lastSeq=gSkip.seq;
  const pnQ=winQ.slice(); pnQ.splice(42,0,track('next1','Play Next Song'));
  guest.send({type:'state',kind:'action',action:'queued “Play Next Song” next',baseSeq:guest.lastSeq,
    state:{queue:pnQ,index:41,playing:true,positionSec:3,shuffle:false,repeat:'off'}});
  const gPn=await host.waitFor('state');
  // relay windows the 201-track queue back to 200 (start=1, index 41->40)
  check('guest play-next on windowed queue reaches host',
    gPn.state.queue.length===200&&gPn.state.index===40&&
    gPn.state.queue[40].id==='track1001'&&gPn.state.queue[41].id==='next1',
    JSON.stringify({len:gPn.state.queue.length,index:gPn.state.index}));
  await guest.waitFor('state-ack'); guest.lastSeq=gPn.seq; host.lastSeq=gPn.seq;
  // even bigger (old Android client, >1MB): windowed, not terminated
  const hugeQ=Array.from({length:7000},(_,i)=>({id:'h'+i,
    title:'A reasonably long song title '+i,artist:'Some Artist Name',
    album:'Some Album Title',coverArt:'cover'+i,duration:213}));
  guest.drain('state');
  host.send({type:'state',kind:'heartbeat',baseSeq:host.lastSeq,
    state:{queue:hugeQ,index:6999,playing:true,positionSec:1}});
  const hugeAck=await host.waitFor('state-ack');
  const hugeGuest=await guest.waitFor('state');
  check('host survives >1MB queue broadcast, windowed at end',
    !!hugeAck&&!host.closed&&hugeGuest.state.queue.length===200&&
    hugeGuest.state.index===199&&hugeGuest.state.queue[199].id==='h6999',
    JSON.stringify({closed:host.closed,len:hugeGuest.state.queue.length,index:hugeGuest.state.index}));
  host.lastSeq=hugeAck.seq; guest.lastSeq=hugeGuest.seq;
  // --- rejoin rate limit: valid hostToken never counts toward the
  // join limit, so reconnect flapping can't lock the host out.
  // (created.hostToken from the original create above)
  let hostCur=host;
  for(let i=0;i<12;i++){
    hostCur.close(); await sleep(120);
    const re=new Client('host-rejoin-'+i); await re.connect();
    re.send({type:'rejoin',code,hostToken:created.hostToken,name:'alice-test'});
    const rc=await re.waitFor('created');
    if(i===11) check('12 rapid valid-token rejoins all succeed', rc.code===code);
    hostCur=re;
  }
  // invalid tokens DO count toward the join limit (brute-force surface)
  let sawRateLimit=false;
  for(let i=0;i<14;i++){
    const bad=new Client('bad-'+i); await bad.connect();
    bad.send({type:'rejoin',code,hostToken:'wrong-token-'+i,name:'mallory'});
    const e=await bad.waitFor('error');
    if(e.code==='rate_limited') sawRateLimit=true;
    bad.close(); await sleep(30);
  }
  check('invalid-token rejoins hit join rate limit (with code)', sawRateLimit);
  // ...and the real host can STILL rejoin right after, limit or not
  hostCur.close(); await sleep(150);
  const hostFinal=new Client('host-final'); await hostFinal.connect();
  hostFinal.send({type:'rejoin',code,hostToken:created.hostToken,name:'alice-test'});
  const fin=await hostFinal.waitFor('created');
  check('valid rejoin succeeds despite exhausted join limit', fin.code===code);
  hostFinal.close(); guest.close();
  console.log(`\n${passed} passed, ${failed} failed`);
  process.exit(failed?1:0);
})().catch(e=>{console.error('ERROR',e.message);process.exit(2);});
