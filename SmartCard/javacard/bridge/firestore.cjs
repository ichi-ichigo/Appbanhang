const {CardError}=require('./card-runtime.cjs');

function encode(value){
  if(value===null)return {nullValue:null};
  if(value instanceof Date)return {timestampValue:value.toISOString()};
  if(typeof value==='string')return {stringValue:value};
  if(typeof value==='boolean')return {booleanValue:value};
  if(typeof value==='number'&&Number.isFinite(value))return Number.isInteger(value)?{integerValue:String(value)}:{doubleValue:value};
  if(Array.isArray(value))return {arrayValue:{values:value.map(encode)}};
  if(value&&typeof value==='object')return {mapValue:{fields:fields(value)}};
  throw new CardError('INVALID_DATABASE_VALUE');
}
function fields(object){return Object.fromEntries(Object.entries(object).filter(([,value])=>value!==undefined).map(([key,value])=>[key,encode(value)]));}
function decode(value){
  if('nullValue'in value)return null;
  if('stringValue'in value)return value.stringValue;
  if('booleanValue'in value)return value.booleanValue;
  if('integerValue'in value)return Number(value.integerValue);
  if('doubleValue'in value)return value.doubleValue;
  if('timestampValue'in value)return new Date(value.timestampValue);
  if('arrayValue'in value)return(value.arrayValue.values||[]).map(decode);
  if('mapValue'in value)return decodeFields(value.mapValue.fields||{});
  throw new CardError('UNSUPPORTED_DATABASE_VALUE');
}
function decodeFields(object){return Object.fromEntries(Object.entries(object).map(([key,value])=>[key,decode(value)]));}

class Firestore {
  constructor({project,token,emulatorHost}){
    if(!/^[a-z][a-z0-9-]{3,62}$/.test(project))throw new CardError('INVALID_PROJECT');
    if(emulatorHost&&(!project.startsWith('demo-')||!/^127\.0\.0\.1:\d+$/.test(emulatorHost)))throw new CardError('UNSAFE_EMULATOR_CONFIGURATION');
    this.name=`projects/${project}/databases/(default)/documents`;
    this.base=(emulatorHost?`http://${emulatorHost}`:'https://firestore.googleapis.com')+'/v1/';
    this.token=token;
  }
  async request(resource,body,method='POST'){
    const response=await fetch(this.base+resource,{method,headers:{authorization:'Bearer '+this.token,'content-type':'application/json'},body:body===undefined?undefined:JSON.stringify(body),redirect:'error',signal:AbortSignal.timeout(20000)});
    const data=await response.json().catch(()=>({}));
    if(!response.ok){
      if(response.status===404&&method==='GET')return null;
      const code=data.error?.status;
      const error=new CardError(['ABORTED','FAILED_PRECONDITION','ALREADY_EXISTS'].includes(code)?'DATABASE_CONFLICT':code==='PERMISSION_DENIED'?'DATABASE_PERMISSION_DENIED':'DATABASE_UNAVAILABLE');error.http=response.status;
      error.stage=resource.includes(':')?resource.substring(resource.lastIndexOf(':')+1).toUpperCase():'READ_DOCUMENT';
      throw error;
    }
    return data;
  }
  async get(document){
    if(!/^[A-Za-z0-9_-]+\/[A-Za-z0-9_-]+$/.test(document))throw new CardError('INVALID_DOCUMENT');
    const result=await this.request(this.name+'/'+document,undefined,'GET');
    return result?{data:decodeFields(result.fields||{}),updateTime:result.updateTime}:null;
  }
  async query(collection,property,value,limit=1){
    const result=await this.request(this.name+':runQuery',{structuredQuery:{from:[{collectionId:collection}],where:{fieldFilter:{field:{fieldPath:property},op:'EQUAL',value:encode(value)}},limit}});
    return(result||[]).filter(row=>row.document).map(row=>({data:decodeFields(row.document.fields||{}),updateTime:row.document.updateTime}));
  }
  async transact(work){
    for(let attempt=0;attempt<5;attempt++){
      // Mobile-client style optimistic transaction. beginTransaction requires
      // database IAM privileges on live Firestore and rejects Firebase user tokens.
      const reads=new Map(),writes=[];
      const transaction={
        get:async document=>{if(!reads.has(document))reads.set(document,await this.get(document));return reads.get(document);},
        set:(document,value)=>writes.push({update:{name:this.name+'/'+document,fields:fields(value)}}),
        create:(document,value)=>writes.push({update:{name:this.name+'/'+document,fields:fields(value)},currentDocument:{exists:false}})
      };
      try{
        const result=await work(transaction);
        const changed=new Set();
        for(const write of writes){
          const document=write.update.name.substring(this.name.length+1);changed.add(document);
          if(!write.currentDocument&&reads.has(document)){const old=reads.get(document);write.currentDocument=old?{updateTime:old.updateTime}:{exists:false};}
        }
        // Verify every read dependency, including documents not changed by this
        // operation, in the same atomic commit as all mirror/order/ledger writes.
        for(const [document,old]of reads)if(!changed.has(document))writes.push({verify:this.name+'/'+document,currentDocument:old?{updateTime:old.updateTime}:{exists:false}});
        if(writes.length)await this.request(this.name+':commit',{writes});
        return result;
      }catch(error){
        if(error.code==='DATABASE_CONFLICT'&&attempt<4)continue;
        throw error;
      }
    }
    throw new CardError('DATABASE_CONFLICT');
  }
}
module.exports={Firestore,encode,decode,fields,decodeFields};
