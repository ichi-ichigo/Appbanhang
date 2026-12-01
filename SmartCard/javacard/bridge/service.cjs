const crypto=require('node:crypto');
const {promisify}=require('node:util');
const {CardClient,CardError,validateProfile,validateMoney,derivedId,hash}=require('./card-runtime.cjs');
const {stable}=require('./journal.cjs');
const pbkdf2=promisify(crypto.pbkdf2);
const now=()=>Date.now();
const txId=id=>'TX-'+id.toUpperCase();
const isAdmin=user=>['admin','super_admin'].includes(user.role)||user.email==='admin@gmail.com';

class CardService {
  constructor({runtime,journal,firestore}){this.runtime=runtime;this.journal=journal;this.firestore=firestore;this.serial=Promise.resolve();this.privateResults=new Map();this.demoLeases=new Map();}
  execute(user,token,request){
    const run=()=>this.run(user,this.firestore(token),request);
    const result=this.serial.then(()=>this.runtime.withSession?this.runtime.withSession(run):run());this.serial=result.catch(()=>{});return result;
  }
  async run(user,db,body){
    if(!user?.uid)throw new CardError('AUTH_REQUIRED');
    const kind=body.kind;
    if(kind==='health')return {runtime:await this.runtime.health()};
    if(kind==='operationStatus'){
      const operation=this.journal.get(String(body.operationId||'').toLowerCase());
      if(!operation||operation.owner_uid!==user.uid)throw new CardError('OPERATION_NOT_FOUND');
      if(operation.state==='COMPLETED'){
        const current=operation.card_id?await db.get('javacard_cards/'+operation.card_id):null;
        return {...operation.result,...(current?{card:current.data}:{}),operationState:'COMPLETED',operationKind:operation.kind,recoveredPrevious:true};
      }
      if(operation.state==='REJECTED')return {operationState:'REJECTED',operationKind:operation.kind,rejection:operation.result?.error,...operation.result};
      if(['issue','migrate'].includes(operation.kind)){
        if(!operation.card_id){
          const migration=operation.kind==='migrate'?await db.get('java_card_migrations/'+user.uid):null;
          const failed=operation.kind==='migrate'?await db.get('java_card_migration_attempts/'+operation.id):null;
          if(failed||!migration){
            const rejection=failed?(failed.data.status==='BLOCKED'?'CARD_BLOCKED':'WRONG_PIN'):'STALE_OPERATION';
            this.journal.save(operation.id,'REJECTED',{error:rejection});
            return {operationState:'REJECTED',operationKind:operation.kind,rejection};
          }
          return {operationState:operation.state,operationKind:operation.kind};
        }
        const binding=this.journal.card(operation.card_id);if(!binding)throw new CardError('CARD_BINDING_MISSING');
        const client=new CardClient(this.runtime,operation.card_id,binding.issuer_key);await client.select();
        const info=await client.info();
        if(info.pending&&info.pendingOperation===operation.id){
          const receipt=await client.receipt(),snapshot=await client.snapshot();this.journal.pinKey(operation.card_id,snapshot.keyFingerprint);
          const card=this.toRecord(snapshot,{customerId:user.uid,predecessorCardId:operation.payload.legacyCardId||'',issuedAt:operation.created_at});
          this.journal.save(operation.id,'CARD_APPLIED',{receipt,card});
          const result=await this.finalize(user,db,client,this.journal.get(operation.id),receipt,card);
          return {...result,operationState:'COMPLETED',operationKind:operation.kind,recoveredPrevious:true};
        }
        if(operation.result?.receipt){const result=await this.finalize(user,db,client,operation,operation.result.receipt,operation.result.card);return {...result,operationState:'COMPLETED',operationKind:operation.kind,recoveredPrevious:true};}
        return {operationState:operation.state,operationKind:operation.kind};
      }
      return this.run(user,db,{kind:'recover',cardId:operation.card_id,operationId:operation.id});
    }
    if(['issue','migrate'].includes(kind))return this.issue(user,db,body);
    const doc=await db.get('javacard_cards/'+body.cardId);
    if(!doc)throw new CardError('CARD_NOT_FOUND');
    let mirror=doc.data;
    if(mirror.customerId!==user.uid&&!(isAdmin(user)&&['read','setStatus','recover'].includes(kind)))throw new CardError('CARD_ACCESS_DENIED');
    const binding=this.journal.card(body.cardId);
    if(!binding||binding.owner_uid!==mirror.customerId)throw new CardError('CARD_BINDING_MISSING');
    const client=new CardClient(this.runtime,body.cardId,binding.issuer_key);
    const demoLease=this.demoLeases.get(body.cardId);
    if(kind==='demo'&&body.command==='BALANCE'){
      if(!demoLease||demoLease.uid!==user.uid||demoLease.token!==body.session||demoLease.expires<now())throw new CardError('PIN_REQUIRED');
      const data=await client.exchange(0x50),state=await client.snapshot();this.assertKey(state,mirror);
      return {card:this.toRecord(state,mirror),sw:'9000',data:data.toString('hex').toUpperCase(),session:demoLease.token};
    }
    this.demoLeases.delete(body.cardId);
    await client.select();
    await this.reconcilePending(user,db,client,mirror);
    if(!['read','recover'].includes(kind))await this.resolveUnfinished(db,client,mirror,String(body.operationId||'').toLowerCase());
    if(kind==='recover'&&body.operationId)await this.resolveUnfinished(db,client,mirror,'');
    const refreshed=await db.get('javacard_cards/'+body.cardId);if(!refreshed)throw new CardError('CARD_NOT_FOUND');mirror=refreshed.data;
    const fresh=await client.snapshot();this.assertKey(fresh,mirror);
    if(kind==='read'||kind==='recover'){
      const card=await this.sync(db,fresh,mirror),result={card};
      if(kind==='recover'&&body.operationId){
        const operation=this.journal.get(String(body.operationId).toLowerCase());
        if(!operation||operation.owner_uid!==user.uid||operation.card_id!==body.cardId)throw new CardError('OPERATION_NOT_FOUND');
        Object.assign(result,{operationState:operation.state,operationKind:operation.kind,recoveredPrevious:true});
        if(operation.state==='COMPLETED')Object.assign(result,operation.result,{card,recoveredPrevious:true});
        if(operation.state==='REJECTED')result.rejection=operation.result?.error;
      }
      return result;
    }
    if(kind==='demo'&&body.command==='SELECT'){
      return {card:await this.sync(db,fresh,mirror),sw:'9000',data:Buffer.from(fresh.cardId+'|'+fresh.status+'|'+fresh.memberTier).toString('hex').toUpperCase()};
    }
    if(!['verify','loadProfile','saveProfile','changePin','topUp','pay','authenticate','setStatus','demo'].includes(kind))throw new CardError('UNKNOWN_CARD_OPERATION');
    if(kind==='setStatus'&&!isAdmin(user))throw new CardError('ADMIN_REQUIRED');
    if(kind==='setStatus'&&!['ACTIVE','BLOCKED'].includes(body.status))throw new CardError('INVALID_CARD_STATUS');
    if(kind==='demo'&&body.command!=='VERIFY')throw new CardError('INVALID_DEMO_COMMAND');
    const id=String(body.operationId||'').toLowerCase();
    const safePayload={};
    if(kind==='topUp'){validateMoney(body.amount,true);safePayload.amount=body.amount;}
    if(kind==='pay'){safePayload.order=checkout(body.order,user.uid,body.cardId,body.orderId,id);safePayload.orderId=body.orderId;safePayload.amount=safePayload.order.totalAmount;}
    if(kind==='setStatus')safePayload.status=body.status;
    const operation=this.journal.begin(id,user.uid,kind,body.cardId,body,safePayload);
    if(operation.state==='REJECTED')throw resultError({...operation.result,card:await this.sync(db,fresh,mirror)});
    if(operation.state==='COMPLETED'){
      if(kind==='loadProfile'){
        const cached=this.privateResults.get(id);if(!cached||cached.expires<now())throw new CardError('RETRY_WITH_NEW_REQUEST');
        return {...operation.result,profile:cached.profile};
      }
      return {...operation.result,card:this.toRecord(fresh,mirror)};
    }
    if(operation.state==='CARD_APPLIED'||operation.state==='SYNC_PENDING')return this.finalize(user,db,client,operation,operation.result.receipt,operation.result.card);
    try{
      let receipt=null,profile,proof;
      if(kind==='verify'||kind==='demo')await client.verify(derivedId(id,'verify'),body.pin);
      else if(kind==='loadProfile')profile=await client.readProfile(id,body.pin);
      else if(kind==='saveProfile')receipt=await client.writeProfile(id,body.pin,body.profile);
      else if(kind==='changePin')receipt=await client.changePin(id,body.pin,body.newPin,this.journal.saveSequence(id,fresh.sequence));
      else if(kind==='topUp'||kind==='pay'){
        await this.prepareWallet(user,db,operation,mirror);
        receipt=await client.wallet(id,body.pin,kind==='pay'?'PAYMENT':'TOP_UP',safePayload.amount,safePayload.orderId||'',operation.created_at,sequence=>this.journal.saveSequence(id,sequence));
      }else if(kind==='authenticate')proof=await client.challenge(id,body.pin,Buffer.from(body.challenge||'','base64'));
      else if(kind==='setStatus')receipt=await client.admin(body.status==='ACTIVE'?2:1,id);
      const state=await client.snapshot();this.assertKey(state,mirror);
      if(receipt){
        const prepared={receipt,card:this.toRecord(state,mirror)};this.journal.save(id,'CARD_APPLIED',prepared);
        return await this.finalize(user,db,client,this.journal.get(id),receipt,prepared.card);
      }
      const card=await this.sync(db,state,mirror),result={card};
      if(proof)result.proof=proof;
      if(profile){this.privateResults.set(id,{profile,expires:now()+300000});}
      if(kind==='demo'){
        const token=crypto.randomBytes(24).toString('base64url');
        this.demoLeases.set(body.cardId,{uid:user.uid,token,expires:now()+120000});
        result.session=token;result.sw='9000';result.data='';
      }
      this.journal.save(id,'COMPLETED',result);
      return profile?{...result,profile}:result;
    }catch(error){
      if(error instanceof CardError&&['WRONG_PIN','CARD_BLOCKED','STALE_OPERATION','INSUFFICIENT_BALANCE','INVALID_AMOUNT','INVALID_PAYMENT','INVALID_ORDER','INVALID_VOUCHER','VOUCHER_EXPIRED','VOUCHER_EXHAUSTED','INVALID_PROFILE','PROFILE_NAME_REQUIRED','INVALID_BIRTH_DATE','INVALID_PHONE','INVALID_EMAIL','INVALID_PHOTO','INVALID_PIN','INVALID_CARD_DATA','NEW_PIN_MUST_DIFFER','PROFILE_TOO_LARGE'].includes(error.code)){
        const state=error.state||await client.snapshot();
        const card=this.toRecord(state,mirror);
        const result={error:error.code,card,sw:error.sw?error.sw.toString(16).toUpperCase():undefined};
        // Record the PIN outcome before network synchronization, so no retry can
        // re-check the same failed attempt after another caller displaces it.
        this.journal.save(id,'REJECTED',result);
        await this.sync(db,state,mirror);
        if(['topUp','pay'].includes(kind))await this.rejectWallet(db,operation);
        throw resultError(result);
      }
      // A transport/database failure is an unknown outcome, never a new debit.
      const saved=this.journal.get(id);
      if(saved.state==='CARD_APPLIED')this.journal.save(id,'SYNC_PENDING',saved.result);
      throw error;
    }
  }
  assertKey(state,record){if(state.cardId!==record.cardId||state.keyFingerprint!==record.keyFingerprint)throw new CardError('CARD_IDENTITY_MISMATCH');this.journal.pinKey(state.cardId,state.keyFingerprint);}
  toRecord(state,old={}){
    const changed=old.cardSequence!==state.sequence||old.keyFingerprint!==state.keyFingerprint||old.runtimeEngine!==state.runtimeEngine||old.failedAttempts!==3-state.attemptsLeft||old.status!==state.status;
    return {cardId:state.cardId,customerId:old.customerId,customerName:'Thành viên',cardEngine:'JAVACARD',runtimeEngine:state.runtimeEngine,
      protocolVersion:1,status:state.status,balance:state.balance,rewardPoints:state.rewardPoints,memberTier:state.memberTier,
      failedAttempts:3-state.attemptsLeft,maxAttempts:3,pinRevision:state.pinRevision,cardSequence:state.sequence,profileVersion:state.profileVersion,
      rsaPublicKey:state.rsaPublicKey,keyFingerprint:state.keyFingerprint,encryptedProfile:state.encryptedProfile,aesSalt:state.aesSalt,aesNonce:state.aesNonce,
      profileMac:state.profileMac,profileAlgorithm:state.profileAlgorithm,pinKdf:state.pinKdf,
      issuedAt:old.issuedAt||now(),updatedAt:changed?now():(old.updatedAt||now()),lockedAt:state.status==='BLOCKED'?(old.lockedAt||now()):0,
      lastTransactionId:old.lastTransactionId||'',lastOperationId:old.lastOperationId||'',predecessorCardId:old.predecessorCardId||''};
  }
  async sync(db,state,mirror){
    const result=this.toRecord(state,mirror);
    if(result.cardSequence===mirror.cardSequence&&result.runtimeEngine===mirror.runtimeEngine&&result.failedAttempts===mirror.failedAttempts&&result.status===mirror.status)return result;
    const metadataOnly=Object.entries(result).every(([key,value])=>['runtimeEngine','updatedAt'].includes(key)||JSON.stringify(value)===JSON.stringify(mirror[key]));
    try{
      await db.transact(async tx=>{
        const current=await tx.get('javacard_cards/'+state.cardId);
        if(!current)throw new CardError('CARD_NOT_FOUND');this.assertKey(state,current.data);
        if(current.data.cardSequence>state.sequence)throw new CardError('CARD_STATE_LOST');
        tx.set('javacard_cards/'+state.cardId,this.toRecord(state,current.data));
      });
    }catch(error){
      // Respect deployed Rules while a metadata-only engine upgrade awaits approval.
      // Never suppress a refusal to persist money, PIN state, keys or sequence.
      if(!metadataOnly||error.code!=='DATABASE_PERMISSION_DENIED')throw error;
    }
    return result;
  }
  async issue(user,db,body){
    const id=String(body.operationId||'').toLowerCase(),kind=body.kind;
    const existing=await db.get('javacard_owners/'+user.uid);
    if(existing){
      const operation=this.journal.get(id);
      if(operation?.state==='COMPLETED'&&operation.owner_uid===user.uid)return operation.result;
      if(operation&&['CARD_APPLIED','SYNC_PENDING'].includes(operation.state)){
        const binding=this.journal.card(operation.card_id),client=new CardClient(this.runtime,operation.card_id,binding.issuer_key);await client.select();
        return this.finalize(user,db,client,operation,operation.result.receipt,operation.result.card);
      }
      return this.run(user,db,{kind:'read',cardId:existing.data.cardId});
    }
    let legacyDoc=null;
    if(kind==='migrate'){
      if(!/^CARD-[A-F0-9]{24}$/.test(body.legacyCardId||''))throw new CardError('INVALID_CARD_ID');
      legacyDoc=await db.get('virtual_cards/'+body.legacyCardId);
      if(!legacyDoc||legacyDoc.data.customerId!==user.uid)throw new CardError('CARD_ACCESS_DENIED');
    }else{
      const legacy=await db.query('virtual_cards','customerId',user.uid,1);
      if(legacy.length)throw new CardError('LEGACY_MIGRATION_REQUIRED');
    }
    let operation=this.journal.begin(id,user.uid,kind,null,body,kind==='migrate'?{legacyCardId:body.legacyCardId}:{});
    if(operation.state==='REJECTED')throw resultError(operation.result);
    if(operation.state==='COMPLETED')return operation.result;
    let profile,balance=0,points=0;
    if(legacyDoc){
      const prepared=await this.prepareMigration(user,db,operation,body.pin);
      profile=prepared.profile;balance=prepared.card.balance;points=prepared.card.rewardPoints;
    }else profile=validateProfile({fullName:body.holderName,email:user.email||'',phone:''});
    const cardId=operation.card_id||'CARD-'+crypto.randomBytes(12).toString('hex').toUpperCase();
    operation=this.journal.bind(id,cardId);
    const binding=this.journal.createCard(cardId,user.uid,legacyDoc?.data.cardId);
    const client=new CardClient(this.runtime,cardId,binding.issuer_key);
    try{
      if(operation.state==='CARD_APPLIED'||operation.state==='SYNC_PENDING'){
        await client.select();return this.finalize(user,db,client,operation,operation.result.receipt,operation.result.card);
      }
      await this.runtime.create(cardId);await client.select();
      await client.initialize(id,body.pin,balance,points);
      const receipt=await client.writeProfile(id,body.pin,profile),snapshot=await client.snapshot();
      this.journal.pinKey(cardId,snapshot.keyFingerprint);
      const card=this.toRecord(snapshot,{customerId:user.uid,predecessorCardId:legacyDoc?.data.cardId||'',issuedAt:operation.created_at});
      this.journal.save(id,'CARD_APPLIED',{card,receipt});
      return await this.finalize(user,db,client,this.journal.get(id),receipt,card);
    }catch(error){if(this.journal.get(id).state==='CARD_APPLIED')this.journal.save(id,'SYNC_PENDING',this.journal.get(id).result);throw error;}
  }
  async prepareMigration(user,db,operation,pin){
    if(typeof pin!=='string'||!/^\d{6}$/.test(pin))throw new CardError('INVALID_PIN');
    const result=await db.transact(async tx=>{
      const legacy=await tx.get('virtual_cards/'+operation.payload.legacyCardId),migration=await tx.get('java_card_migrations/'+user.uid),owner=await tx.get('javacard_owners/'+user.uid),attempt=await tx.get('java_card_migration_attempts/'+operation.id);
      if(owner)throw new CardError('MIGRATION_ALREADY_COMPLETED');
      if(!legacy||legacy.data.customerId!==user.uid)throw new CardError('CARD_ACCESS_DENIED');
      const card=legacy.data;
      if(attempt)return {rejected:true,card,error:attempt.data.status==='BLOCKED'?'CARD_BLOCKED':'WRONG_PIN'};
      if(migration&&migration.data.operationId!==operation.id&&migration.data.state!=='CANCELLED')throw new CardError('MIGRATION_PENDING');
      if(card.status!=='ACTIVE')throw new CardError('CARD_BLOCKED');
      const pinRounds=card.pinKdfIterations||10000,aesRounds=card.aesKdfIterations||10000;
      if(![10000,210000].includes(pinRounds)||![10000,210000].includes(aesRounds))throw new CardError('UNSUPPORTED_LEGACY_KDF');
      const verifier=await pbkdf2(pin,Buffer.from(card.pinSalt,'base64'),pinRounds,32,'sha256');
      const stored=Buffer.from(card.pinHash,'base64');
      if(stored.length!==32||!crypto.timingSafeEqual(verifier,stored)){
        if(migration)throw new CardError('MIGRATION_PIN_MISMATCH');
        const failed=Math.min(3,(card.failedAttempts||0)+1),updated={...card,failedAttempts:failed,status:failed===3?'BLOCKED':'ACTIVE',updatedAt:now(),lockedAt:failed===3?now():card.lockedAt};
        tx.set('virtual_cards/'+card.cardId,updated);
        tx.create('java_card_migration_attempts/'+operation.id,{customerId:user.uid,legacyCardId:card.cardId,operationId:operation.id,failedAttempts:failed,status:updated.status,state:'REJECTED',createdAt:operation.created_at});
        return {rejected:true,card:updated};
      }
      const key=await pbkdf2(pin,Buffer.from(card.aesSalt,'base64'),aesRounds,32,'sha256'),blob=Buffer.from(card.encryptedProfile,'base64');
      const decipher=crypto.createDecipheriv('aes-256-gcm',key,Buffer.from(card.aesNonce,'base64'));decipher.setAuthTag(blob.subarray(-16));
      let profile;try{profile=validateProfile(JSON.parse(Buffer.concat([decipher.update(blob.subarray(0,-16)),decipher.final()]).toString('utf8')));}catch{throw new CardError('LEGACY_PROFILE_DECRYPTION_FAILED');}finally{key.fill(0);verifier.fill(0);}
      if(!migration||migration.data.state==='CANCELLED')tx.set('java_card_migrations/'+user.uid,{customerId:user.uid,legacyCardId:card.cardId,operationId:operation.id,state:'PREPARED',balance:card.balance,rewardPoints:card.rewardPoints,createdAt:operation.created_at});
      return {profile,card};
    });
    if(result.rejected){const outcome={error:result.error||(result.card.status==='BLOCKED'?'CARD_BLOCKED':'WRONG_PIN'),legacyCard:result.card};this.journal.save(operation.id,'REJECTED',outcome);throw resultError(outcome);}
    return result;
  }
  async prepareWallet(user,db,operation,mirror){
    await db.transact(async tx=>{
      const previous=await tx.get('javacard_operations/'+operation.id),card=await tx.get('javacard_cards/'+mirror.cardId);
      if(!card||card.data.customerId!==user.uid)throw new CardError('CARD_ACCESS_DENIED');
      if(previous){if(previous.data.fingerprint!==operation.fingerprint||previous.data.customerId!==user.uid)throw new CardError('OPERATION_CONFLICT');return;}
      let reservation,order,voucher;
      const payload=operation.payload;
      if(operation.kind==='pay'){
        order=await tx.get('orders/'+payload.orderId);reservation=await tx.get('javacard_checkouts/'+payload.orderId);
        if(order)throw new CardError('ORDER_ALREADY_EXISTS');
        if(reservation&&reservation.data.operationId!==operation.id&&reservation.data.state!=='REJECTED')throw new CardError('ORDER_PAYMENT_PENDING');
        if(payload.order.promoCode){voucher=await tx.get('vouchers/'+payload.order.promoCode);validateVoucher(voucher?.data);}
      }
      tx.create('javacard_operations/'+operation.id,{customerId:user.uid,cardId:mirror.cardId,kind:operation.kind,fingerprint:operation.fingerprint,state:'PREPARED',amount:payload.amount,orderId:payload.orderId||'',createdAt:operation.created_at});
      if(operation.kind==='pay'){
        tx.set('javacard_checkouts/'+payload.orderId,{customerId:user.uid,cardId:mirror.cardId,operationId:operation.id,state:'PREPARED',amount:payload.amount,fingerprint:operation.fingerprint,createdAt:operation.created_at,promoCode:payload.order.promoCode});
        if(voucher)tx.set('vouchers/'+payload.order.promoCode,{...voucher.data,javaCardReserved:(voucher.data.javaCardReserved||0)+1});
      }
    });
  }
  async rejectWallet(db,operation){
    await db.transact(async tx=>{
      const intent=await tx.get('javacard_operations/'+operation.id);
      const checkout=operation.kind==='pay'?await tx.get('javacard_checkouts/'+operation.payload.orderId):null;
      const promo=checkout?.data.promoCode,voucher=promo?await tx.get('vouchers/'+promo):null;
      if(intent&&intent.data.state==='PREPARED')tx.set('javacard_operations/'+operation.id,{...intent.data,state:'REJECTED'});
      if(checkout?.data.state==='PREPARED'){
        tx.set('javacard_checkouts/'+operation.payload.orderId,{...checkout.data,state:'REJECTED'});
        if(voucher)tx.set('vouchers/'+promo,{...voucher.data,javaCardReserved:Math.max(0,(voucher.data.javaCardReserved||0)-1)});
      }
    });
  }
  async finalize(user,db,client,operation,receipt,card){
    if(!receipt||receipt.operationId!==operation.id||receipt.cardId!==operation.card_id||receipt.sequence!==card.cardSequence||receipt.balanceAfter!==card.balance||receipt.rewardPoints!==card.rewardPoints)throw new CardError('INVALID_CARD_RECEIPT');
    const type=operation.kind==='topUp'?'TOP_UP':operation.kind==='pay'?'PAYMENT':null;
    const payload=operation.payload;
    let transaction=null;
    if(type){
      const difference=type==='TOP_UP'?receipt.balanceAfter-receipt.balanceBefore:receipt.balanceBefore-receipt.balanceAfter;
      if(difference!==payload.amount||receipt.orderId!==(payload.orderId||''))throw new CardError('INVALID_CARD_RECEIPT');
      transaction={transactionId:txId(operation.id),cardId:card.cardId,customerId:card.customerId,type,amount:payload.amount,balanceBefore:receipt.balanceBefore,balanceAfter:receipt.balanceAfter,
        orderId:payload.orderId||'',status:'SUCCESS',signature:receipt.signature,signedPayload:receipt.signedPayload,signatureFormat:'JAVACARD_RECEIPT_V1',cardSequence:receipt.sequence,
        note:type==='TOP_UP'?'Nạp tiền mô phỏng qua Java Card':'Thanh toán mô phỏng qua Java Card',timestamp:receipt.timestamp};
      card={...card,lastTransactionId:transaction.transactionId,lastOperationId:operation.id};
    }else card={...card,lastOperationId:operation.id};
    const latestInfo=await client.info();
    await db.transact(async tx=>{
      const current=await tx.get('javacard_cards/'+card.cardId);
      const owner=['issue','migrate'].includes(operation.kind)?await tx.get('javacard_owners/'+card.customerId):null;
      const migration=operation.kind==='migrate'?await tx.get('java_card_migrations/'+card.customerId):null;
      const legacy=migration?await tx.get('virtual_cards/'+migration.data.legacyCardId):null;
      const intent=type?await tx.get('javacard_operations/'+operation.id):null;
      const oldTx=type?await tx.get('javacard_transactions/'+transaction.transactionId):null;
      const savedOrder=operation.kind==='pay'?await tx.get('orders/'+payload.orderId):null;
      const reserved=operation.kind==='pay'?await tx.get('javacard_checkouts/'+payload.orderId):null;
      const voucher=operation.kind==='pay'&&payload.order.promoCode?await tx.get('vouchers/'+payload.order.promoCode):null;
      if(oldTx){
        if(oldTx.data.cardId!==card.cardId||oldTx.data.signedPayload!==transaction.signedPayload)throw new CardError('OPERATION_CONFLICT');
        if(operation.kind==='pay'&&(!savedOrder||savedOrder.data.cardTransactionId!==transaction.transactionId))throw new CardError('ORDER_STATE_MISMATCH');
        if(current){this.assertKey(card,current.data);card=current.data;}
        transaction=oldTx.data;return;
      }
      if(current){
        this.assertKey({...card,sequence:card.cardSequence},current.data);
        if(current.data.cardSequence>card.cardSequence){
          if(!type&&!latestInfo.pending&&latestInfo.sequence>=current.data.cardSequence){card=current.data;return;}
          throw new CardError('CARD_STATE_LOST');
        }
      }
      if(owner&&owner.data.cardId!==card.cardId)throw new CardError('MIGRATION_ALREADY_COMPLETED');
      if(operation.kind==='migrate'&&(!migration||migration.data.operationId!==operation.id||!['PREPARED','COMPLETED'].includes(migration.data.state)||!legacy||legacy.data.balance!==card.balance&&migration.data.state==='PREPARED'))throw new CardError('MIGRATION_STATE_MISMATCH');
      if(type&&(!intent||intent.data.fingerprint!==operation.fingerprint))throw new CardError('OPERATION_CONFLICT');
      if(operation.kind==='pay'&&(!reserved||reserved.data.operationId!==operation.id||reserved.data.state!=='PREPARED'||savedOrder))throw new CardError('ORDER_STATE_MISMATCH');
      tx.set('javacard_cards/'+card.cardId,card);
      if(['issue','migrate'].includes(operation.kind)){
        if(!owner)tx.create('javacard_owners/'+card.customerId,{customerId:card.customerId,cardId:card.cardId});
        if(migration)tx.set('java_card_migrations/'+card.customerId,{...migration.data,newCardId:card.cardId,state:'COMPLETED',completedAt:now()});
      }
      if(type){
        tx.create('javacard_transactions/'+transaction.transactionId,transaction);
        tx.set('javacard_operations/'+operation.id,{...intent.data,state:'COMPLETED',cardSequence:receipt.sequence,transactionId:transaction.transactionId});
      }
      if(operation.kind==='pay'){
        tx.create('orders/'+payload.orderId,{...payload.order,createdAt:new Date(operation.created_at),updatedAt:new Date(),orderDate:new Date(operation.created_at)});
        tx.set('javacard_checkouts/'+payload.orderId,{...reserved.data,state:'COMPLETED'});
        if(voucher)tx.set('vouchers/'+payload.order.promoCode,{...voucher.data,javaCardReserved:Math.max(0,(voucher.data.javaCardReserved||0)-1),usedCount:(voucher.data.usedCount||0)+1});
      }
    });
    const state=await client.info();
    if(state.pending){if(state.pendingOperation!==operation.id)throw new CardError('RECONCILIATION_REQUIRED');await client.admin(3,operation.id);}
    const result={card,receipt};if(transaction)result.transaction=transaction;
    this.journal.save(operation.id,'COMPLETED',result);return result;
  }
  async reconcilePending(user,db,client,mirror){
    const info=await client.info();
    if(!info.pending)return;
    const operation=this.journal.get(info.pendingOperation);
    if(!operation||operation.card_id!==mirror.cardId)throw new CardError('RECONCILIATION_REQUIRED');
    if(operation.owner_uid!==user.uid&&!isAdmin(user))throw new CardError('CARD_ACCESS_DENIED');
    const receipt=await client.receipt(),card=this.toRecord(await client.snapshot(),mirror);
    if(operation.state==='COMPLETED'){await client.admin(3,operation.id);return;}
    this.journal.save(operation.id,'CARD_APPLIED',{receipt,card});
    await this.finalize(user,db,client,this.journal.get(operation.id),receipt,card);
  }
  async resolveUnfinished(db,client,mirror,currentId){
    const info=await client.info();if(info.pending)throw new CardError('RECONCILIATION_REQUIRED');
    for(const operation of this.journal.pending(mirror.cardId)){
      if(operation.id===currentId)continue;
      if(operation.state==='PREPARED'){
        // No pending card receipt and no CARD_APPLIED journal means no wallet
        // commit occurred. Cancel this displaced request without verifying PIN again.
        if(['topUp','pay'].includes(operation.kind))await this.rejectWallet(db,operation);
        this.journal.save(operation.id,'REJECTED',{error:'STALE_OPERATION',card:this.toRecord(await client.snapshot(),mirror)});
      }else if(operation.result?.receipt){
        const record=await db.get('javacard_cards/'+mirror.cardId);
        const financial=['topUp','pay'].includes(operation.kind);
        const ledger=financial?await db.get('javacard_transactions/'+txId(operation.id)):null;
        const order=operation.kind==='pay'?await db.get('orders/'+operation.payload.orderId):null;
        if(financial&&(!ledger||ledger.data.signedPayload!==operation.result.receipt.signedPayload||operation.kind==='pay'&&order?.data.cardTransactionId!==txId(operation.id)))throw new CardError('RECONCILIATION_REQUIRED');
        if(record?.data.cardSequence>=operation.result.receipt.sequence)this.journal.save(operation.id,'COMPLETED',{...operation.result,card:record.data,...(ledger?{transaction:ledger.data}:{})});
        else throw new CardError('RECONCILIATION_REQUIRED');
      }
    }
  }
}

function resultError(result){const error=new CardError(result.error);error.result=result;return error;}
function checkout(order,uid,cardId,orderId,id){
  if(!order||order.userUid!==uid||!/^[A-Za-z0-9_-]{1,120}$/.test(orderId||''))throw new CardError('INVALID_ORDER');
  validateMoney(order.totalAmount,true);
  for(const key of ['subtotal','shippingFee','discount'])if(!Number.isSafeInteger(order[key])||order[key]<0)throw new CardError('INVALID_ORDER');
  if(BigInt(order.subtotal)+BigInt(order.shippingFee)-BigInt(order.discount)!==BigInt(order.totalAmount)||!Array.isArray(order.items)||!order.items.length||order.items.length>200)throw new CardError('INVALID_ORDER');
  let subtotal=0n;
  for(const item of order.items){if(!Number.isSafeInteger(item.price)||item.price<0||item.price>1000000000||!Number.isInteger(item.quantity)||item.quantity<1||item.quantity>10000)throw new CardError('INVALID_ORDER');subtotal+=BigInt(item.price)*BigInt(item.quantity);}
  if(subtotal!==BigInt(order.subtotal))throw new CardError('INVALID_ORDER');
  const promo=String(order.promoCode||'').toUpperCase();if(promo&&!/^[A-Z0-9_-]{1,64}$/.test(promo))throw new CardError('INVALID_VOUCHER');
  const result={...order,promoCode:promo,orderDocId:orderId,userUid:uid,paymentMethodCode:'JAVA_CARD',paymentStatus:'PAID',smartCardId:cardId,cardTransactionId:txId(id)};
  result.smartCardCheckoutFingerprint=hash(Buffer.from(stable({items:order.items,totalAmount:order.totalAmount,subtotal:order.subtotal,shippingFee:order.shippingFee,discount:order.discount,promoCode:promo,deliveryAddress:order.deliveryAddress||''}))).toString('hex');
  return result;
}
function validateVoucher(voucher){
  if(!voucher||voucher.isActive===false||voucher.active===false)throw new CardError('INVALID_VOUCHER');
  const end=voucher.expiryDate||voucher.endDate||voucher.expiresAt;
  if(end&&new Date(end).getTime()<now())throw new CardError('VOUCHER_EXPIRED');
  const maximum=voucher.usageLimit??voucher.maxUses??voucher.maxUsage;
  if(Number.isFinite(maximum)&&maximum>0&&(voucher.usedCount||0)+(voucher.javaCardReserved||0)>=maximum)throw new CardError('VOUCHER_EXHAUSTED');
}
module.exports={CardService,checkout,validateVoucher,isAdmin};
