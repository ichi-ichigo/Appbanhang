const fs=require('node:fs');
const path=require('node:path');
const crypto=require('node:crypto');
const {DatabaseSync}=require('node:sqlite');
const {CardError}=require('./card-runtime.cjs');
const {privateDirectory}=require('./private-directory.cjs');

class Journal {
  constructor(directory){
    privateDirectory(directory);
    this.directory=directory;
    const keyFile=path.join(directory,'bridge-secret.key');
    if(!fs.existsSync(keyFile))fs.writeFileSync(keyFile,crypto.randomBytes(32),{mode:0o600,flag:'wx'});
    this.secret=fs.readFileSync(keyFile);
    if(this.secret.length!==32)throw new Error('INVALID_BRIDGE_SECRET');
    this.database=new DatabaseSync(path.join(directory,'operations.sqlite'));
    this.database.exec(`PRAGMA journal_mode=WAL; PRAGMA synchronous=FULL;
      CREATE TABLE IF NOT EXISTS cards(card_id TEXT PRIMARY KEY, owner_uid TEXT NOT NULL, issuer_key BLOB NOT NULL, key_fingerprint TEXT, legacy_card_id TEXT);
      CREATE TABLE IF NOT EXISTS operations(id TEXT PRIMARY KEY, owner_uid TEXT NOT NULL, kind TEXT NOT NULL, card_id TEXT, fingerprint TEXT NOT NULL,
        state TEXT NOT NULL DEFAULT 'PREPARED', created_at INTEGER NOT NULL, sequence_hint INTEGER, payload TEXT, result TEXT);
      CREATE INDEX IF NOT EXISTS operation_card_state ON operations(card_id,state);`);
  }
  fingerprint(body){return crypto.createHmac('sha256',this.secret).update(stable(body)).digest('hex');}
  begin(id,uid,kind,cardId,body,payload={}){
    if(!/^[a-f0-9]{24}$/.test(id))throw new CardError('INVALID_OPERATION_ID');
    const fingerprint=this.fingerprint(body),old=this.get(id);
    if(old){if(old.owner_uid!==uid||old.kind!==kind||old.fingerprint!==fingerprint||cardId&&old.card_id!==cardId)throw new CardError('OPERATION_CONFLICT');return old;}
    this.database.prepare('INSERT INTO operations(id,owner_uid,kind,card_id,fingerprint,created_at,payload) VALUES(?,?,?,?,?,?,?)').run(id,uid,kind,cardId||null,fingerprint,Date.now(),JSON.stringify(payload));
    return this.get(id);
  }
  get(id){const row=this.database.prepare('SELECT * FROM operations WHERE id=?').get(id);return row?{...row,payload:row.payload?JSON.parse(row.payload):{},result:row.result?JSON.parse(row.result):null}:null;}
  bind(id,cardId){this.database.prepare('UPDATE operations SET card_id=? WHERE id=?').run(cardId,id);return this.get(id);}
  saveSequence(id,sequence){const old=this.get(id);if(old.sequence_hint!==null)return old.sequence_hint;this.database.prepare('UPDATE operations SET sequence_hint=? WHERE id=?').run(sequence,id);return sequence;}
  save(id,state,result){this.database.prepare('UPDATE operations SET state=?,result=? WHERE id=?').run(state,result===undefined?null:JSON.stringify(result),id);}
  pending(cardId){return this.database.prepare("SELECT id FROM operations WHERE card_id=? AND state IN ('PREPARED','CARD_APPLIED','SYNC_PENDING') ORDER BY created_at").all(cardId).map(row=>this.get(row.id));}
  createCard(id,uid,legacyId){
    const old=this.card(id);if(old){if(old.owner_uid!==uid)throw new CardError('CARD_IDENTITY_MISMATCH');return old;}
    this.database.prepare('INSERT INTO cards(card_id,owner_uid,issuer_key,legacy_card_id) VALUES(?,?,?,?)').run(id,uid,crypto.randomBytes(32),legacyId||null);return this.card(id);
  }
  card(id){const row=this.database.prepare('SELECT * FROM cards WHERE card_id=?').get(id);return row?{...row,issuer_key:Buffer.from(row.issuer_key)}:null;}
  pinKey(id,fingerprint){
    const record=this.card(id);if(!record)throw new CardError('CARD_BINDING_MISSING');
    if(record.key_fingerprint&&record.key_fingerprint!==fingerprint)throw new CardError('CARD_IDENTITY_MISMATCH');
    this.database.prepare('UPDATE cards SET key_fingerprint=? WHERE card_id=?').run(fingerprint,id);
  }
  close(){this.database.close();}
}
function stable(value){if(Array.isArray(value))return '['+value.map(stable).join(',')+']';if(value&&typeof value==='object')return '{'+Object.keys(value).sort().map(key=>JSON.stringify(key)+':'+stable(value[key])).join(',')+'}';return JSON.stringify(value);}
module.exports={Journal,stable};
