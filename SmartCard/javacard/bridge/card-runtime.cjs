const crypto = require('node:crypto');

const AID = Buffer.from('A00000006203010C0601', 'hex');
const u16 = value => { const b=Buffer.alloc(2); b.writeUInt16BE(value); return b; };
const u32 = value => { const b=Buffer.alloc(4); b.writeUInt32BE(value); return b; };
const money = value => { const b=Buffer.alloc(8); b.writeBigUInt64BE(BigInt(value)); return b; };
const operationBytes = id => { if (!/^[a-fA-F0-9]{24}$/.test(id)) throw new Error('INVALID_OPERATION_ID'); return Buffer.from(id,'hex'); };
const derivedId = (id,kind) => crypto.createHash('sha256').update(id+'|'+kind).digest().subarray(0,12).toString('hex');
const join = (...items) => Buffer.concat(items);
const hash = bytes => crypto.createHash('sha256').update(bytes).digest();

class CardError extends Error {
  constructor(code, message, state) { super(message||code); this.code=code; this.state=state; }
}

class Runtime {
  constructor(options={}) { const {NativeRuntime}=require('./native-runtime.cjs'); return new NativeRuntime(options); }
}

class CardClient {
  constructor(runtime,cardId,issuerKey){
    if(!/^CARD-[A-F0-9]{24}$/.test(cardId))throw new CardError('INVALID_CARD_ID');
    this.runtime=runtime;this.id=cardId;this.cardBytes=Buffer.from(cardId.slice(5),'hex');this.issuerKey=issuerKey;
  }
  async exchange(ins,data=Buffer.alloc(0),p1=0){
    if(data.length>255)throw new CardError('APDU_TOO_LARGE');
    const command=data.length?join(Buffer.from([0x80,ins,p1,0,data.length]),data,Buffer.from([0])):Buffer.from([0x80,ins,p1,0,0]);
    const response=await this.runtime.transmit(this.id,command);
    if(response.length<2)throw new CardError('CARD_RUNTIME_PROTOCOL_ERROR');
    const sw=response.readUInt16BE(response.length-2);
    if(sw!==0x9000){
      const code=sw===0x6983?'CARD_BLOCKED':(sw&0xfff0)===0x63c0?'WRONG_PIN':sw===0x6982?'PIN_REQUIRED':sw===0x6985?'RECONCILIATION_REQUIRED':sw===0x6a85?'INSUFFICIENT_BALANCE':sw===0x6a88?'STALE_OPERATION':sw===0x6a80?'INVALID_CARD_DATA':sw===0x6984?'PROFILE_CORRUPTED':'APDU_REJECTED';
      const error=new CardError(code);error.sw=sw;throw error;
    }
    return response.subarray(0,-2);
  }
  async select(){
    await this.runtime.connect(this.id);
    const response=await this.runtime.transmit(this.id,join(Buffer.from([0,0xa4,4,0,AID.length]),AID,Buffer.from([0])));
    if(response.readUInt16BE(response.length-2)!==0x9000)throw new CardError('APPLET_NOT_INSTALLED');
    const info=await this.info();
    if(info.initialized&&info.cardId!==this.id)throw new CardError('CARD_IDENTITY_MISMATCH');
    return info;
  }
  async info(){
    const data=await this.exchange(0x12);
    if(data.length!==122||data[0]!==1)throw new CardError('UNSUPPORTED_APPLET');
    const readMoney=o=>{const value=data.readBigUInt64BE(o);if(value>9000000000000n)throw new CardError('INVALID_CARD_BALANCE');return Number(value);};
    return {protocolVersion:1,initialized:data[1]===1,status:data[2]===1?'ACTIVE':data[2]===2?'BLOCKED':'UNINITIALIZED',
      attemptsLeft:data[3],sequence:data.readUInt32BE(4),pinRevision:data.readUInt32BE(8),balance:readMoney(12),rewardPoints:data.readUInt32BE(20),
      cardId:'CARD-'+data.subarray(24,36).toString('hex').toUpperCase(),profileLength:data.readUInt16BE(36),cipherLength:data.readUInt16BE(38),
      profileVersion:data.readUInt32BE(40),pending:data[44]===1,pendingOperation:data.subarray(45,57).toString('hex'),pendingInstruction:data[57],
      aesSalt:data.subarray(58,74).toString('base64'),aesNonce:data.subarray(74,90).toString('base64'),profileMac:data.subarray(90,122).toString('base64')};
  }
  async chunks(ins,p1,length){
    const parts=[];for(let offset=0;offset<length;offset+=240){const count=Math.min(240,length-offset);const part=await this.exchange(ins,join(u16(offset),u16(count)),p1);if(part.length!==count)throw new CardError('CARD_RESPONSE_TRUNCATED');parts.push(part);}return join(...parts);
  }
  async publicKey(){
    const modulus=await this.chunks(0x14,0,256),exponent=await this.chunks(0x14,1,3);
    return crypto.createPublicKey({key:{kty:'RSA',n:modulus.toString('base64url'),e:exponent.toString('base64url')},format:'jwk'}).export({type:'spki',format:'der'}).toString('base64');
  }
  async snapshot(){
    const info=await this.info();
    if(!info.initialized)throw new CardError('CARD_NOT_PERSONALIZED');
    if(info.cardId!==this.id)throw new CardError('CARD_IDENTITY_MISMATCH');
    const rsaPublicKey=await this.publicKey();
    return {...info,rsaPublicKey,keyFingerprint:hash(Buffer.from(rsaPublicKey,'base64')).toString('hex'),
      encryptedProfile:(await this.chunks(0x1a,0,info.cipherLength)).toString('base64'),
      cardEngine:'JAVACARD',runtimeEngine:'JCIDE_PCSC',
      profileAlgorithm:'AES-256-CBC-HMAC-SHA256',pinKdf:'SHA256-4096-CARD-SECRET',memberTier:info.rewardPoints>=1000?'PLATINUM':info.rewardPoints>=500?'GOLD':info.rewardPoints>=200?'SILVER':'STANDARD'};
  }
  async initialize(operation,pin,balance=0,points=0){
    pinBytes(pin);validateMoney(balance,false);
    if(!Number.isInteger(points)||points<0||points>2147483647)throw new CardError('INVALID_POINTS');
    await this.exchange(0x10,join(operationBytes(operation),this.cardBytes,pinBytes(pin),this.issuerKey,money(balance),u32(points)));
  }
  async verify(operation,pin){
    try{await this.exchange(0x20,join(operationBytes(operation),pinBytes(pin)));}
    catch(error){if(['WRONG_PIN','CARD_BLOCKED'].includes(error.code))error.state=await this.snapshot();throw error;}
    return this.info();
  }
  async receipt(){
    const header=await this.chunks(0x62,0,102),data=await this.chunks(0x62,0,102+header.readUInt16BE(100)),signature=await this.chunks(0x62,1,256);
    const publicKey=await this.publicKey();
    if(!crypto.verify('RSA-SHA256',data,{key:Buffer.from(publicKey,'base64'),type:'spki',format:'der'},signature))throw new CardError('INVALID_CARD_SIGNATURE');
    const cardId='CARD-'+data.subarray(2,14).toString('hex').toUpperCase();if(cardId!==this.id)throw new CardError('CARD_IDENTITY_MISMATCH');
    return {version:data[0],instruction:data[1],cardId,operationId:data.subarray(14,26).toString('hex'),requestDigest:data.subarray(26,58).toString('hex'),
      sequence:data.readUInt32BE(58),balanceBefore:Number(data.readBigUInt64BE(62)),balanceAfter:Number(data.readBigUInt64BE(70)),rewardPoints:data.readUInt32BE(78),
      timestamp:Number(data.readBigUInt64BE(82)),pinRevision:data.readUInt32BE(90),profileVersion:data.readUInt32BE(94),status:data[98]===1?'ACTIVE':'BLOCKED',attemptsLeft:data[99],
      orderId:data.subarray(102).toString('utf8'),signedPayload:data.toString('base64'),signature:signature.toString('base64'),rsaPublicKey:publicKey};
  }
  async recover(operation){const info=await this.info();if(info.pending&&info.pendingOperation!==operation)throw new CardError('RECONCILIATION_REQUIRED');if(info.pendingOperation===operation)return this.receipt();return null;}
  async writeProfile(operation,pin,profile,{alreadyVerified=false}={}){
    const old=await this.recover(operation);if(old)return old;
    const value=validateProfile(profile),text=Buffer.from(JSON.stringify(value),'utf8');
    if(text.length>(this.runtime.maxProfileBytes||16384))throw new CardError('PROFILE_TOO_LARGE');
    if(!alreadyVerified)await this.verify(derivedId(operation,'verify'),pin);
    const info=await this.info(),digest=hash(text),id=operationBytes(operation),seq=u32(info.sequence);
    await this.exchange(0x72,join(id,seq,u16(text.length),digest));
    for(let offset=0;offset<text.length;offset+=220)await this.exchange(0x74,join(u16(offset),text.subarray(offset,offset+220)));
    await this.exchange(0x76,join(id,seq,digest));
    return this.receipt();
  }
  async readProfile(operation,pin){await this.verify(derivedId(operation,'verify'),pin);const info=await this.info();return validateProfile(JSON.parse((await this.chunks(0x70,0,info.profileLength)).toString('utf8')));}
  async changePin(operation,oldPin,newPin,expectedSequence){
    const previous=await this.recover(operation);if(previous)return previous;
    if(oldPin===newPin)throw new CardError('NEW_PIN_MUST_DIFFER');
    const info=await this.info();
    try{await this.exchange(0x24,join(operationBytes(operation),u32(expectedSequence??info.sequence),pinBytes(oldPin),pinBytes(newPin)));}
    catch(error){if(['WRONG_PIN','CARD_BLOCKED'].includes(error.code))error.state=await this.snapshot();throw error;}
    return this.receipt();
  }
  async wallet(operation,pin,type,amount,orderId,timestamp,saveSequence){
    const previous=await this.recover(operation);if(previous)return previous;
    validateMoney(amount,true);
    if(!['TOP_UP','PAYMENT'].includes(type)||type==='TOP_UP'&&orderId||type==='PAYMENT'&&!/^[A-Za-z0-9_-]{1,120}$/.test(orderId))throw new CardError('INVALID_PAYMENT');
    await this.verify(derivedId(operation,'verify'),pin);
    const info=await this.info(),expected=saveSequence?await saveSequence(info.sequence):info.sequence,text=Buffer.from(orderId,'ascii');
    await this.exchange(type==='TOP_UP'?0x30:0x40,join(operationBytes(operation),u32(expected),money(amount),money(timestamp),Buffer.from([text.length]),text));
    return this.receipt();
  }
  async challenge(operation,pin,nonce){
    if(nonce.length!==32)throw new CardError('INVALID_CHALLENGE');
    await this.verify(derivedId(operation,'verify'),pin);
    const signed=await this.exchange(0x60,nonce),signature=await this.chunks(0x61,0,256),key=await this.publicKey();
    if(signed.length!==48||!signed.subarray(4,16).equals(this.cardBytes)||!signed.subarray(16).equals(nonce)
       ||!crypto.verify('RSA-SHA256',signed,{key:Buffer.from(key,'base64'),type:'spki',format:'der'},signature))throw new CardError('INVALID_CARD_SIGNATURE');
    return {challenge:nonce.toString('base64'),signedPayload:signed.toString('base64'),signature:signature.toString('base64')};
  }
  async admin(action,operation){
    if(![1,2,3].includes(action)||!this.issuerKey||this.issuerKey.length!==32)throw new CardError('ISSUER_KEY_UNAVAILABLE');
    const info=await this.info(),nonce=await this.exchange(0x82),data=join(nonce,operationBytes(operation),u32(info.sequence),Buffer.from([action]));
    const mac=crypto.createHmac('sha256',this.issuerKey).update(join(this.cardBytes,data)).digest();
    await this.exchange(0x84,join(data,mac));
    return action===3?this.info():this.receipt();
  }
}

function pinBytes(pin){if(typeof pin!=='string'||!/^\d{6}$/.test(pin))throw new CardError('INVALID_PIN');return Buffer.from(pin,'ascii');}
function validateMoney(value,transaction){if(!Number.isSafeInteger(value)||value<(transaction?1:0)||value>(transaction?1000000000:9000000000000))throw new CardError('INVALID_AMOUNT');}
function validateProfile(input){
  if(!input||typeof input!=='object'||Array.isArray(input))throw new CardError('INVALID_PROFILE');
  const result={version:2};
  for(const [key,limit] of Object.entries({fullName:120,dateOfBirth:10,homeTown:120,phone:20,email:160,address:500,photoBase64:11000})){
    const value=input[key]??(key==='fullName'?input.holder:'')??'';
    if(typeof value!=='string'||value.trim().length>limit)throw new CardError('INVALID_PROFILE');result[key]=value.trim();
  }
  if(!result.fullName)throw new CardError('PROFILE_NAME_REQUIRED');
  if(result.dateOfBirth&&(!/^\d{4}-\d{2}-\d{2}$/.test(result.dateOfBirth)||Number.isNaN(Date.parse(result.dateOfBirth))||new Date(result.dateOfBirth).toISOString().slice(0,10)!==result.dateOfBirth||result.dateOfBirth<'1900-01-01'||result.dateOfBirth>new Date().toISOString().slice(0,10)))throw new CardError('INVALID_BIRTH_DATE');
  if(result.phone&&(!/^[+0-9 ()-]{6,20}$/.test(result.phone)||result.phone.replace(/\D/g,'').length<6))throw new CardError('INVALID_PHONE');
  if(result.email&&!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(result.email))throw new CardError('INVALID_EMAIL');
  if(result.photoBase64&&(!/^[A-Za-z0-9+/]+={0,2}$/.test(result.photoBase64)||Buffer.from(result.photoBase64,'base64').length>8192))throw new CardError('INVALID_PHOTO');
  return result;
}
module.exports={Runtime,CardClient,CardError,validateProfile,validateMoney,derivedId,hash,AID};
