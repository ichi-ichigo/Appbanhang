const http=require('node:http');
const crypto=require('node:crypto');
const path=require('node:path');
const fs=require('node:fs');
const {initializeApp}=require('firebase-admin/app');
const {getAuth}=require('firebase-admin/auth');
const {Runtime,CardError}=require('./card-runtime.cjs');
const {Firestore}=require('./firestore.cjs');
const {Journal}=require('./journal.cjs');
const {CardService}=require('./service.cjs');

function config(args){
  const options={project:'demo-smartcard',engine:'jcide',port:17891,state:path.resolve(__dirname,'../state/demo'),reader:'JAVACOS Virtual Contact Reader 0'};
  for(const arg of args){const match=/^--(project|engine|port|state|reader)=(.*)$/.exec(arg);if(!match)throw new Error('INVALID_BRIDGE_OPTION');options[match[1]]=match[1]==='port'?Number(match[2]):match[2];}
  if(!Number.isInteger(options.port)||options.port<1024||options.port>65535)throw new Error('INVALID_BRIDGE_PORT');
  if(!['jcide','pcsc'].includes(options.engine))throw new Error('JCIDE_RUNTIME_REQUIRED');
  if(!/^[a-z][a-z0-9-]{3,62}$/.test(options.project))throw new Error('INVALID_PROJECT');
  if((process.env.FIRESTORE_EMULATOR_HOST||process.env.FIREBASE_AUTH_EMULATOR_HOST)&&!options.project.startsWith('demo-'))throw new Error('EMULATOR_CANNOT_USE_LIVE_PROJECT');
  return options;
}
function start(options){
  const journal=new Journal(options.state),runtime=new Runtime({engine:options.engine,reader:options.reader,state:path.join(options.state,'simulator')});
  const app=initializeApp({projectId:options.project},'bridge-'+options.project+'-'+options.port);
  const service=new CardService({runtime,journal,firestore:token=>new Firestore({project:options.project,token,emulatorHost:process.env.FIRESTORE_EMULATOR_HOST})});
  const connection={url:'http://127.0.0.1:'+options.port,token:journal.secret.toString('base64url'),project:options.project};
  fs.writeFileSync(path.join(options.state,'connection.json'),JSON.stringify(connection),{mode:0o600});
  const server=http.createServer(async(req,res)=>{
    res.setHeader('content-type','application/json; charset=utf-8');res.setHeader('cache-control','no-store');res.setHeader('x-content-type-options','nosniff');
    const reply=(status,data)=>{res.statusCode=status;res.end(JSON.stringify(data));};
    const supplied=String(req.headers['x-smartcard-bridge']||''),expected=connection.token;
    if(Buffer.byteLength(supplied)!==Buffer.byteLength(expected)||!crypto.timingSafeEqual(Buffer.from(supplied),Buffer.from(expected)))return reply(401,{ok:false,error:'BRIDGE_PAIRING_REQUIRED'});
    if(req.method==='GET'&&req.url==='/health'){
      try{return reply(200,{ok:true,runtime:await runtime.health()});}catch{return reply(503,{ok:false,error:'CARD_RUNTIME_UNAVAILABLE'});}
    }
    if(req.method!=='POST'||req.url!=='/v1/card')return reply(404,{ok:false,error:'NOT_FOUND'});
    let size=0;const chunks=[];
    try{
      for await(const part of req){size+=part.length;if(size>131072)throw new CardError('REQUEST_TOO_LARGE');chunks.push(part);}
      const body=JSON.parse(Buffer.concat(chunks).toString('utf8'));
      if(!body||typeof body!=='object'||Array.isArray(body))throw new CardError('INVALID_REQUEST');
      const header=String(req.headers.authorization||'');if(!header.startsWith('Bearer '))throw new CardError('AUTH_REQUIRED');
      const token=header.slice(7);let user;
      try{user=await getAuth(app).verifyIdToken(token);}catch{throw new CardError('AUTH_REQUIRED');}
      const result=await service.execute(user,token,body);
      reply(200,{ok:true,...result});
    }catch(error){
      const code=error instanceof CardError?error.code:error instanceof SyntaxError?'INVALID_REQUEST':'BRIDGE_UNAVAILABLE';
      const unavailable=['DATABASE_UNAVAILABLE','DATABASE_CONFLICT','CARD_RUNTIME_UNAVAILABLE','CARD_RUNTIME_STOPPED','CARD_OUTCOME_UNKNOWN','CARD_STATE_LOST','JCIDE_READER_UNAVAILABLE','JCIDE_CARD_UNAVAILABLE','RECONCILIATION_REQUIRED','BRIDGE_UNAVAILABLE'].includes(code);
      reply(code==='AUTH_REQUIRED'?401:unavailable?503:409,{ok:false,error:code,...(error.stage?{databaseStage:error.stage}:{}),...(error.result||{}),...(error.sw?{sw:error.sw.toString(16).toUpperCase()}:{}),...(error.state?{cardState:error.state}:{})});
      // No bodies, bearer tokens, pairing keys, PINs or APDU payloads in logs.
      if(unavailable)process.stderr.write('Java Card operation pending or unavailable: '+code+'\n');
    }
  });
  server.requestTimeout=90000;server.headersTimeout=15000;
  const ready=(async()=>{
    const health=await runtime.health();
    if(!health.cardPresent)throw new CardError('JCIDE_CARD_UNAVAILABLE');
    const migration=await runtime.migrateLegacy();
    if(migration.migrated)process.stdout.write('Native checkpoint verified for '+migration.migrated+' existing card(s).\n');
    await new Promise(resolve=>server.listen(options.port,'127.0.0.1',()=>{process.stdout.write('Java Card bridge ready on 127.0.0.1:'+options.port+' (JCIDE_PCSC)\n');resolve();}));
  })();
  ready.catch(async()=>{process.stderr.write('Could not initialize the card runtime. Check its private state directory and Java installation.\n');await runtime.close();journal.close();process.exitCode=1;});
  const close=()=>new Promise(resolve=>server.close(async()=>{await runtime.close();journal.close();resolve();}));
  process.once('SIGINT',close);process.once('SIGTERM',close);
  return {server,service,runtime,journal,close,ready};
}
if(require.main===module){try{start(config(process.argv.slice(2)));}catch(error){process.stderr.write('Could not start Java Card bridge.\n');process.exitCode=1;}}
module.exports={start,config};
