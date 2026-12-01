const fs = require('node:fs');
const path = require('node:path');
const crypto = require('node:crypto');
const {privateDirectory} = require('./private-directory.cjs');

const MAGIC = Buffer.from('NCS1');
const ID = /^CARD-[A-F0-9]{24}$/;

/** Durable, encrypted storage for native simulator checkpoints and legacy images. */
class NativeArchive {
  constructor(directory) {
    if (!directory) throw new Error('NATIVE_STATE_DIRECTORY_REQUIRED');
    this.legacy = path.resolve(directory);
    this.directory = path.join(this.legacy, 'native');
    privateDirectory(this.directory);
    const keyFile = path.join(this.directory, 'archive.key');
    if (!fs.existsSync(keyFile)) {
      if (fs.readdirSync(this.directory).some(name => name.endsWith('.native.card')) ||
          fs.readdirSync(this.legacy).some(name => name.endsWith('.native.known'))) {
        throw new Error('NATIVE_ARCHIVE_KEY_MISSING');
      }
      fs.writeFileSync(keyFile, crypto.randomBytes(32), {flag: 'wx', mode: 0o600});
    }
    this.key = fs.readFileSync(keyFile);
    if (this.key.length !== 32) throw new Error('NATIVE_ARCHIVE_KEY_INVALID');
  }

  file(cardId) {
    if (!ID.test(cardId)) throw new Error('INVALID_CARD_ID');
    return path.join(this.directory, cardId + '.native.card');
  }

  secret(cardId) {
    this.file(cardId);
    return crypto.createHmac('sha512', this.key).update('JCIDE-CHECKPOINT-v1|' + cardId).digest();
  }

  exists(cardId) {
    return fs.existsSync(this.file(cardId)) || !fs.existsSync(this.authority(cardId)) && fs.existsSync(path.join(this.legacy, cardId + '.card'));
  }

  authority(cardId) { this.file(cardId); return path.join(this.legacy, cardId + '.native.known'); }

  known(cardId) {
    return this.exists(cardId) || fs.existsSync(this.authority(cardId)) || fs.existsSync(path.join(this.legacy, cardId + '.known'));
  }

  legacyCards() {
    return fs.readdirSync(this.legacy).filter(name => /^CARD-[A-F0-9]{24}\.card$/.test(name)).map(name => name.slice(0, -5));
  }

  read(cardId) {
    const filename = this.file(cardId);
    if (fs.existsSync(filename)) {
      return this.decrypt(fs.readFileSync(filename), this.key, MAGIC, 'JCIDE-CHECKPOINT-v1|' + cardId, cardId);
    }
    if (fs.existsSync(this.authority(cardId))) throw new Error('CARD_STATE_LOST');
    const previous = path.join(this.legacy, cardId + '.card');
    if (!fs.existsSync(previous)) return null;
    const legacyKeyFile = path.join(this.legacy, 'simulator-image.key');
    if (!fs.existsSync(legacyKeyFile)) throw new Error('CARD_IMAGE_KEY_MISSING');
    const legacyKey = fs.readFileSync(legacyKeyFile);
    try {
      if (legacyKey.length !== 32) throw new Error('CARD_IMAGE_KEY_INVALID');
      return this.decrypt(fs.readFileSync(previous), legacyKey, Buffer.from('JCS1'), cardId, cardId);
    } finally { legacyKey.fill(0); }
  }

  decrypt(bytes, key, magic, aad, cardId) {
    let clear;
    try {
      if (bytes.length < 32 || bytes.length > 262144 || !bytes.subarray(0, 4).equals(magic)) throw new Error();
      const cipher = crypto.createDecipheriv('aes-256-gcm', key, bytes.subarray(4, 16));
      cipher.setAAD(Buffer.from(aad, 'ascii'));
      cipher.setAuthTag(bytes.subarray(-16));
      clear = Buffer.concat([cipher.update(bytes.subarray(16, -16)), cipher.final()]);
      const image = JSON.parse(clear.toString('utf8'));
      this.validate(image, cardId);
      return image;
    } catch { throw new Error('CARD_IMAGE_CORRUPTED'); }
    finally { if (clear) clear.fill(0); }
  }

  validate(image, cardId) {
    if (image?.version !== 1 || !image.fields || typeof image.fields.initialized !== 'boolean') throw new Error('INVALID_CHECKPOINT');
    const identity = Buffer.from(image.fields.cardId || '', 'base64');
    if (identity.length !== 12 || image.fields.initialized && 'CARD-' + identity.toString('hex').toUpperCase() !== cardId) {
      throw new Error('CARD_IDENTITY_MISMATCH');
    }
  }

  async save(cardId, image) {
    this.validate(image, cardId);
    const filename = this.file(cardId);
    const nonce = crypto.randomBytes(12);
    const cipher = crypto.createCipheriv('aes-256-gcm', this.key, nonce);
    cipher.setAAD(Buffer.from('JCIDE-CHECKPOINT-v1|' + cardId, 'ascii'));
    const clear = Buffer.from(JSON.stringify(image));
    let bytes;
    try { bytes = Buffer.concat([MAGIC, nonce, cipher.update(clear), cipher.final(), cipher.getAuthTag()]); }
    finally { clear.fill(0); }
    const temporary = filename + '.pending';
    const handle = await fs.promises.open(temporary, 'w', 0o600);
    try { await handle.writeFile(bytes); await handle.sync(); }
    finally { await handle.close(); }
    for (let attempt = 0; ; attempt++) {
      try { await fs.promises.rename(temporary, filename); break; }
      catch (error) {
        if (!['EPERM', 'EACCES', 'EBUSY'].includes(error.code) || attempt >= 7) throw new Error('CARD_IMAGE_WRITE_FAILED');
        await new Promise(resolve => setTimeout(resolve, 10 * (2 ** attempt)));
      }
    }
    const known = path.join(this.legacy, cardId + '.known');
    if (!fs.existsSync(known)) fs.writeFileSync(known, '1', {flag: 'wx', mode: 0o600});
    const authority = this.authority(cardId);
    if (!fs.existsSync(authority)) fs.writeFileSync(authority, 'JCIDE_PCSC', {flag: 'wx', mode: 0o600});
  }

  close() { this.key.fill(0); }
}

module.exports = {NativeArchive};
