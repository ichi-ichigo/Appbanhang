'use strict';
const crypto = require('node:crypto');

// This is the encrypted EEPROM backup channel of the local native simulator.
// It is never forwarded to the Android member APDU console.
const DOMAIN = Buffer.from('SCCHK1', 'ascii');
const MAX_CHUNK = 48;
const FAST_CHUNK = 112;
const SPECS = [{"tag":1,"type":"byte[]","name":"salt","size":16},{"tag":2,"type":"byte[]","name":"pepper","size":32},{"tag":3,"type":"byte[]","name":"pinVerifier","size":32},{"tag":4,"type":"byte[]","name":"cardId","size":12},{"tag":5,"type":"byte[]","name":"lastVerifyId","size":12},{"tag":6,"type":"byte[]","name":"lastVerifyHash","size":32},{"tag":7,"type":"short","name":"lastVerifyStatus","size":2},{"tag":8,"type":"int","name":"lastVerifyRevision","size":4},{"tag":9,"type":"boolean","name":"hasVerifyResult","size":1},{"tag":10,"type":"byte[]","name":"cipherA","size":16400},{"tag":11,"type":"byte[]","name":"cipherB","size":16400},{"tag":12,"type":"byte[]","name":"ivA","size":16},{"tag":13,"type":"byte[]","name":"ivB","size":16},{"tag":14,"type":"byte[]","name":"macA","size":32},{"tag":15,"type":"byte[]","name":"macB","size":32},{"tag":16,"type":"byte","name":"profileBank","size":1},{"tag":17,"type":"short","name":"profileLength","size":2},{"tag":18,"type":"short","name":"cipherLength","size":2},{"tag":19,"type":"int","name":"profileVersion","size":4},{"tag":20,"type":"byte[]","name":"balance","size":8},{"tag":21,"type":"int","name":"points","size":4},{"tag":22,"type":"int","name":"sequence","size":4},{"tag":23,"type":"int","name":"pinRevision","size":4},{"tag":24,"type":"byte","name":"status","size":1},{"tag":25,"type":"byte[]","name":"receiptA","size":512},{"tag":26,"type":"byte[]","name":"receiptB","size":512},{"tag":27,"type":"short","name":"receiptLength","size":2},{"tag":28,"type":"byte","name":"receiptBank","size":1},{"tag":29,"type":"boolean","name":"pending","size":1},{"tag":30,"type":"byte[]","name":"initialId","size":12},{"tag":31,"type":"byte[]","name":"initialHash","size":32},{"tag":32,"type":"boolean","name":"initialized","size":1},{"tag":33,"type":"byte","name":"attempts","size":1}];
const FIELD_NAMES = Object.freeze(Object.fromEntries(SPECS.map(field => [field.name, field.tag])));
const RSA_NAMES = Object.freeze(['n', 'e', 'p', 'q', 'dp', 'dq', 'pq']);
const KNOWN = new Set([...Object.keys(FIELD_NAMES), 'rsa', 'issuer']);
const fail = code => { const error = new Error(code); error.code = code; throw error; };
const clone = value => JSON.parse(JSON.stringify(value));
const equal = (a, b) => a.length === b.length && crypto.timingSafeEqual(a, b);

function bytes(value) {
  if (typeof value !== 'string') fail('CHECKPOINT_INVALID_IMAGE');
  const result = Buffer.from(value, 'base64');
  if (result.toString('base64') !== value) fail('CHECKPOINT_INVALID_IMAGE');
  return result;
}
function encode(field, value) {
  if (field.type === 'byte[]') {
    const result = bytes(value);
    if (result.length !== field.size) fail('CHECKPOINT_INVALID_FIELD_LENGTH');
    return result;
  }
  if (field.type === 'boolean') {
    if (typeof value !== 'boolean') fail('CHECKPOINT_INVALID_IMAGE');
    return Buffer.from([value ? 1 : 0]);
  }
  if (!Number.isInteger(value)) fail('CHECKPOINT_INVALID_IMAGE');
  const result = Buffer.alloc(field.size);
  if (field.type === 'byte') {
    if (value < -128 || value > 127) fail('CHECKPOINT_INVALID_IMAGE');
    result.writeInt8(value);
  } else if (field.type === 'short') {
    if (value < -32768 || value > 32767) fail('CHECKPOINT_INVALID_IMAGE');
    result.writeInt16BE(value);
  } else {
    if (value < -2147483648 || value > 2147483647) fail('CHECKPOINT_INVALID_IMAGE');
    result.writeInt32BE(value);
  }
  return result;
}
function decode(field, data) {
  if (field.type === 'byte[]') return data.toString('base64');
  if (field.type === 'boolean') {
    if (data[0] > 1) fail('CHECKPOINT_INVALID_IMAGE');
    return data[0] === 1;
  }
  return field.type === 'byte' ? data.readInt8() : field.type === 'short' ? data.readInt16BE() : data.readInt32BE();
}
function validate(image) {
  if (!image || image.version !== 1 || !image.fields || typeof image.fields !== 'object') fail('CHECKPOINT_INVALID_IMAGE');
  if (Object.keys(image.fields).some(name => !Object.hasOwn(FIELD_NAMES, name))) fail('CHECKPOINT_UNSUPPORTED_FIELD');
  for (const field of SPECS) encode(field, image.fields[field.name]);
  if (image.rsa !== undefined) {
    if (!image.rsa || Object.keys(image.rsa).some(name => !RSA_NAMES.includes(name))) fail('CHECKPOINT_INVALID_IMAGE');
    for (const name of RSA_NAMES) {
      const length = bytes(image.rsa[name]).length;
      if (length < 1 || length > 256) fail('CHECKPOINT_INVALID_RSA_LENGTH');
    }
  }
  if (image.issuer !== undefined && bytes(image.issuer).length !== 32) fail('CHECKPOINT_INVALID_ISSUER_LENGTH');
  if (image.fields.initialized && (!image.rsa || image.issuer === undefined)) fail('CHECKPOINT_INVALID_IMAGE');
}
function header(tag, total, offset, count) {
  const result = Buffer.alloc(6);
  result[0] = tag; result.writeUInt16BE(total, 1); result.writeUInt16BE(offset, 3); result[5] = count;
  return result;
}
function pad(data) {
  const result = Buffer.alloc((Math.floor(data.length / 16) + 1) * 16);
  data.copy(result); result[data.length] = 0x80;
  return result;
}

class CheckpointClient {
  constructor({exchange, secret, secret64}) {
    if (typeof exchange !== 'function') fail('CHECKPOINT_EXCHANGE_REQUIRED');
    const supplied = secret === undefined ? secret64 : secret;
    if (!Buffer.isBuffer(supplied) || supplied.length !== 64) fail('CHECKPOINT_SECRET_REQUIRED');
    this.exchange = exchange;
    this.secret = Buffer.from(supplied);
    this.nonce = null;
    this.closed = false;
    this.chunkSize = MAX_CHUNK;
  }
  async request(operation, body = Buffer.alloc(0)) {
    if (this.closed) fail('CHECKPOINT_CLOSED');
    if (body.length > 255) fail('CHECKPOINT_PACKET_TOO_LARGE');
    const command = body.length
      ? Buffer.concat([Buffer.from([0x80, 0xe0, operation, 0, body.length]), body, Buffer.from([0])])
      : Buffer.from([0x80, 0xe0, operation, 0, 0]);
    const response = Buffer.from(await this.exchange(command));
    if (response.length < 2) fail('CHECKPOINT_INVALID_RESPONSE');
    const sw = response.readUInt16BE(response.length - 2);
    if (sw !== 0x9000) {
      const code = sw === 0x6d00 || sw === 0x6a86 ? 'CHECKPOINT_UNSUPPORTED' : 'CHECKPOINT_REJECTED_' + sw.toString(16).toUpperCase();
      const error = new Error(code); error.code = code; error.sw = sw; throw error;
    }
    return response.subarray(0, -2);
  }
  async configure() {
    try { await this.request(0, this.secret); }
    catch (error) {
      if (error.sw !== 0x6985) throw error;
      // Prove the existing binding with the authenticated backup protocol; never rekey.
      await this.challenge();
      await this.read(0, 17);
      const info = Buffer.from(await this.exchange(Buffer.from([0x80, 0x12, 0, 0, 0])));
      if (info.length !== 124 || info.readUInt16BE(122) !== 0x9000 || info[1] !== 0) fail('CHECKPOINT_ALREADY_INITIALIZED');
    }
  }
  async challenge() {
    this.nonce = Buffer.from(await this.request(1));
    if (this.nonce.length !== 16) fail('CHECKPOINT_INVALID_CHALLENGE');
    // Negotiate with an authenticated read, never replay a mutating command.
    this.chunkSize = FAST_CHUNK;
    try {
      const prefix = await this.read(FIELD_NAMES.cipherA, 16400, FAST_CHUNK);
      prefix.fill(0);
    } catch (error) {
      this.chunkSize = MAX_CHUNK;
      if (![0x6700, 0x6a80, 0x6985].includes(error.sw)) throw error;
    }
  }
  mac(operation, body) {
    if (!this.nonce) fail('CHECKPOINT_CHALLENGE_REQUIRED');
    return crypto.createHmac('sha256', this.secret.subarray(32)).update(DOMAIN)
      .update(this.nonce).update(Buffer.from([operation])).update(body).digest();
  }
  encrypt(data, iv) {
    const cipher = crypto.createCipheriv('aes-256-cbc', this.secret.subarray(0, 32), iv);
    cipher.setAutoPadding(false);
    const padded = pad(data);
    try { return Buffer.concat([cipher.update(padded), cipher.final()]); }
    finally { padded.fill(0); }
  }
  decrypt(ciphertext, iv, count) {
    const cipher = crypto.createDecipheriv('aes-256-cbc', this.secret.subarray(0, 32), iv);
    cipher.setAutoPadding(false);
    const padded = Buffer.concat([cipher.update(ciphertext), cipher.final()]);
    try {
      if (padded[count] !== 0x80 || padded.subarray(count + 1).some(value => value !== 0)) fail('CHECKPOINT_INVALID_PADDING');
      return Buffer.from(padded.subarray(0, count));
    } finally { padded.fill(0); }
  }
  async read(tag, total, limit = total) {
    if (!Number.isInteger(limit) || limit < 1 || limit > total) fail('CHECKPOINT_INVALID_READ_LIMIT');
    const output = Buffer.alloc(limit);
    for (let offset = 0; offset < limit; offset += this.chunkSize) {
      const count = Math.min(this.chunkSize, limit - offset);
      const field = header(tag, total, offset, count);
      const frame = await this.request(2, Buffer.concat([field, this.mac(2, field)]));
      const padded = (Math.floor(count / 16) + 1) * 16;
      if (frame.length !== 54 + padded || !equal(frame.subarray(0, 6), field)) fail('CHECKPOINT_INVALID_FRAME');
      const body = frame.subarray(0, -32);
      if (!equal(this.mac(0x12, body), frame.subarray(-32))) fail('CHECKPOINT_INVALID_MAC');
      const plaintext = this.decrypt(frame.subarray(22, -32), frame.subarray(6, 22), count);
      plaintext.copy(output, offset); plaintext.fill(0);
    }
    return output;
  }
  async write(tag, data) {
    for (let offset = 0; offset < data.length; offset += this.chunkSize) {
      const count = Math.min(this.chunkSize, data.length - offset), field = header(tag, data.length, offset, count);
      const iv = crypto.randomBytes(16), ciphertext = this.encrypt(data.subarray(offset, offset + count), iv);
      const body = Buffer.concat([field, iv, ciphertext]);
      await this.request(3, Buffer.concat([body, this.mac(3, body)]));
    }
  }
  // Omitted fields are copied from a fully validated previous image. Return schema stays v1.
  async save(previous, {omit = []} = {}) {
    if (!Array.isArray(omit) || omit.some(name => !KNOWN.has(name))) fail('CHECKPOINT_INVALID_OMIT');
    if (omit.length) validate(previous);
    const image = previous ? clone(previous) : {version: 1, fields: {}};
    await this.challenge();
    const manifest = await this.read(0, 17);
    if (manifest[0] !== 1 || manifest[1] > 1 || manifest[2] > 1) fail('CHECKPOINT_UNSUPPORTED_VERSION');
    for (const field of SPECS) {
      if (omit.includes(field.name)) continue;
      const data = await this.read(field.tag, field.size);
      image.fields[field.name] = decode(field, data); data.fill(0);
    }
    if (manifest[1]) {
      if (!omit.includes('rsa')) {
        image.rsa = {};
        for (let index = 0; index < RSA_NAMES.length; index++) {
          const length = manifest.readUInt16BE(3 + index * 2);
          if (length < 1 || length > 256) fail('CHECKPOINT_INVALID_RSA_LENGTH');
          const data = await this.read(34 + index, length);
          image.rsa[RSA_NAMES[index]] = data.toString('base64'); data.fill(0);
        }
      } else if (!image.rsa) fail('CHECKPOINT_MISSING_PREVIOUS_RSA');
    } else delete image.rsa;
    if (manifest[2]) {
      if (!omit.includes('issuer')) {
        const data = await this.read(41, 32); image.issuer = data.toString('base64'); data.fill(0);
      } else if (image.issuer === undefined) fail('CHECKPOINT_MISSING_PREVIOUS_ISSUER');
    } else delete image.issuer;
    validate(image);
    return image;
  }
  async restore(image) {
    validate(image);
    await this.challenge();
    const manifest = Buffer.alloc(17);
    manifest[0] = 1; manifest[1] = image.rsa ? 1 : 0; manifest[2] = image.issuer === undefined ? 0 : 1;
    if (image.rsa) RSA_NAMES.forEach((name, index) => manifest.writeUInt16BE(bytes(image.rsa[name]).length, 3 + index * 2));
    await this.write(0, manifest);
    for (const field of SPECS) {
      const data = encode(field, image.fields[field.name]);
      try { await this.write(field.tag, data); } finally { data.fill(0); }
    }
    if (image.rsa) for (let index = 0; index < RSA_NAMES.length; index++) {
      const data = bytes(image.rsa[RSA_NAMES[index]]);
      try { await this.write(34 + index, data); } finally { data.fill(0); }
    }
    if (image.issuer !== undefined) {
      const data = bytes(image.issuer);
      try { await this.write(41, data); } finally { data.fill(0); }
    }
    await this.request(4, this.mac(4, Buffer.alloc(0)));
  }
  close() {
    this.secret.fill(0); if (this.nonce) this.nonce.fill(0);
    this.closed = true;
  }
}

module.exports = {CheckpointClient, FIELD_NAMES, MAX_CHUNK, FAST_CHUNK};
