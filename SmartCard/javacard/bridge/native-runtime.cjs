const fs = require('node:fs');
const path = require('node:path');
const crypto = require('node:crypto');
const {spawn} = require('node:child_process');
const {createInterface} = require('node:readline');
const {NativeArchive} = require('./native-archive.cjs');
const {privateDirectory} = require('./private-directory.cjs');

const AID = Buffer.from('A00000006203010C0601', 'hex');
const SELECT = Buffer.concat([Buffer.from([0, 0xA4, 4, 0, AID.length]), AID, Buffer.from([0])]);
const MUTATING = new Set([0x10, 0x20, 0x24, 0x30, 0x40, 0x76, 0x84]);
const error = code => { const {CardError} = require('./card-runtime.cjs'); return new CardError(code); };
const stableImage = value => JSON.stringify(value, function(key, item) {
  return item && !Array.isArray(item) && typeof item === 'object'
    ? Object.fromEntries(Object.keys(item).sort().map(name => [name, item[name]])) : item;
});

class PcscWorker {
  constructor({java, reader, root, lockFile}) {
    const separator = process.platform === 'win32' ? ';' : ':';
    const cp = [path.join(root, 'javacard/build/classes/java/main'), path.join(root, 'javacard/build/runtime/*')].join(separator);
    const studioJava = 'C:/Program Files/Android/Android Studio/jbr/bin/java.exe';
    const executable = java || process.env.JC_BRIDGE_JAVA || (process.env.JAVA_HOME
      ? path.join(process.env.JAVA_HOME, 'bin', process.platform === 'win32' ? 'java.exe' : 'java')
      : process.platform === 'win32' && fs.existsSync(studioJava) ? studioJava : 'java');
    this.pending = [];
    this.chain = Promise.resolve();
    const args = ['-cp', cp, 'com.smarteshop.bridge.RuntimeWorker', '--engine=pcsc', '--reader=' + reader];
    if (lockFile) args.push('--lock-file=' + lockFile);
    this.process = spawn(executable, args,
      {windowsHide: true, stdio: ['pipe', 'pipe', 'pipe']});
    createInterface({input: this.process.stdout}).on('line', line => {
      const pending = this.pending.shift();
      if (!pending) return;
      try {
        const value = JSON.parse(line);
        if (!value.ok) pending.reject(error(value.error || 'CARD_RUNTIME_PROTOCOL_ERROR'));
        else pending.resolve(value);
      } catch { pending.reject(error('CARD_RUNTIME_PROTOCOL_ERROR')); }
    });
    this.process.stderr.on('data', () => {});
    this.process.on('error', () => this.fail('CARD_RUNTIME_UNAVAILABLE'));
    this.process.on('exit', () => this.fail('CARD_RUNTIME_STOPPED'));
    this.process.stdin.on('error', () => this.fail('CARD_RUNTIME_UNAVAILABLE'));
  }

  fail(code) { while (this.pending.length) this.pending.shift().reject(error(code)); }

  call(request) {
    const run = () => new Promise((resolve, reject) => {
      if (!this.process.stdin.writable) return reject(error('CARD_RUNTIME_STOPPED'));
      this.pending.push({resolve, reject});
      this.process.stdin.write(JSON.stringify(request) + '\n');
      // A native debugger can hold an APDU at a breakpoint. Do not kill the card
      // or retransmit the command when the Android HTTP client times out.
    });
    const result = this.chain.then(run, run);
    this.chain = result.catch(() => {});
    return result;
  }

  async close() {
    if (this.process.exitCode !== null || this.process.signalCode !== null) return;
    this.process.stdin.end();
    await new Promise(resolve => {
      const timer = setTimeout(() => { this.process.kill(); resolve(); }, 5000);
      this.process.once('exit', () => { clearTimeout(timer); resolve(); });
    });
  }
}

/** One physical virtual reader, encrypted checkpoints for multiple logical cards. */
class NativeRuntime {
  constructor({engine = 'jcide', reader = 'JAVACOS Virtual Contact Reader 0', java, state,
    root = path.resolve(__dirname, '../..'), capPath, sdkHome, installer} = {}) {
    if (!['jcide', 'pcsc'].includes(engine)) throw error('INVALID_RUNTIME');
    this.engine = 'jcide';
    this.maxProfileBytes = 1024;
    this.reader = reader || 'JAVACOS Virtual Contact Reader 0';
    this.root = root;
    this.stateDirectory = path.resolve(state || path.join(root, 'javacard/state/demo/simulator'));
    this.archive = new NativeArchive(this.stateDirectory);
    this.controlDirectory = path.join(root, 'javacard/state/native-reader');
    privateDirectory(this.controlDirectory);
    const readerHash = crypto.createHash('sha256').update(this.reader).digest('hex').slice(0, 16);
    this.lockFile = path.join(this.controlDirectory, readerHash + '.lock');
    this.registryFile = path.join(this.controlDirectory, readerHash + '.json');
    this.intentFile = path.join(this.controlDirectory, readerHash + '.restore.json');
    this.workerOptions = {java, reader: this.reader, root, lockFile: this.lockFile};
    const {JcideProvisioner} = require('./jcide-provisioner.cjs');
    this.installer = installer || new JcideProvisioner({java, reader: this.reader,
      stateDirectory: path.join(this.archive.directory, 'provisioner'), capPath: capPath || path.join(root, 'javacard/applet/bin/com/smarteshop/card/javacard/card.cap'), sdkHome});
    if (!fs.existsSync(this.installer.capPath)) throw error('CAP_FILE_NOT_FOUND');
    this.capHash = crypto.createHash('sha256').update(fs.readFileSync(this.installer.capPath)).digest('hex');
    this.worker = new PcscWorker(this.workerOptions);
    this.current = null;
    this.cache = null;
    this.lease = null;
    this.depth = 0;
    this.poisoned = false;
    this.serial = Promise.resolve();
    this.sessionSerial = Promise.resolve();
  }

  async acquire() {
    if (this.lease) return;
    await this.worker.call({action: 'acquire'});
    this.lease = true;
  }

  async release() {
    if (!this.lease) return;
    try { await this.worker.call({action: 'release'}); }
    finally { this.lease = null; }
  }

  withSession(action) {
    const run = async () => {
      await this.acquire(); this.depth++;
      try { return await action(); }
      finally { if (--this.depth === 0) await this.release(); }
    };
    const result = this.sessionSerial.then(run, run);
    this.sessionSerial = result.catch(() => {});
    return result;
  }

  queue(action) {
    const run = async () => {
      if (this.poisoned) throw error('CARD_IMAGE_WRITE_FAILED');
      await this.acquire();
      try { return await action(); }
      catch (failure) {
        const code = failure.code || failure.message;
        if (typeof code === 'string' && /^[A-Z][A-Z0-9_]{2,80}$/.test(code)) throw error(code);
        throw error('CARD_RUNTIME_UNAVAILABLE');
      }
    };
    const result = this.serial.then(run, run);
    this.serial = result.catch(() => {});
    return result;
  }

  checkpoint(cardId, archive = this.archive) {
    const {CheckpointClient} = require('./native-checkpoint.cjs');
    const secret = archive.secret(cardId);
    try { return new CheckpointClient({secret, exchange: command => this.raw(cardId, command)}); }
    finally { secret.fill(0); }
  }

  async withCheckpoint(cardId, archive, action) {
    const checkpoint = this.checkpoint(cardId, archive);
    try { return await action(checkpoint); }
    finally { checkpoint.close(); }
  }

  async raw(cardId, command) {
    const result = await this.worker.call({action: 'exchange', cardId, apdu: command.toString('base64')});
    return Buffer.from(result.response, 'base64');
  }

  async selectedInfo(cardId) {
    await this.worker.call({action: 'connect', cardId});
    const selected = await this.raw(cardId, SELECT);
    if (selected.length < 2 || selected.readUInt16BE(selected.length - 2) !== 0x9000) return null;
    const info = await this.raw(cardId, Buffer.from([0x80, 0x12, 0, 0, 0]));
    if (info.length === 2 && info.readUInt16BE(0) === 0x6985) return {restoring: true, initialized: false};
    if (info.length !== 124 || info.readUInt16BE(122) !== 0x9000 || info[0] !== 1) throw error('UNSUPPORTED_APPLET');
    return {initialized: info[1] === 1, cardId: 'CARD-' + info.subarray(24, 36).toString('hex').toUpperCase(), bytes: info.subarray(0, 122)};
  }

  readRegistry() {
    try { return JSON.parse(fs.readFileSync(this.registryFile, 'utf8')); }
    catch (failure) { if (failure.code === 'ENOENT') return null; throw error('NATIVE_REGISTRY_INVALID'); }
  }

  async register(cardId, stateDirectory = this.stateDirectory, capSha256 = this.capHash) {
    const temporary = this.registryFile + '.pending';
    await fs.promises.writeFile(temporary, JSON.stringify({version: 1, cardId, stateDirectory, capSha256}), {mode: 0o600});
    await fs.promises.rename(temporary, this.registryFile);
  }

  async beginRestore(cardId) {
    const temporary = this.intentFile + '.pending';
    await fs.promises.writeFile(temporary, JSON.stringify({version: 1, cardId, stateDirectory: this.stateDirectory, capSha256: this.capHash}), {mode: 0o600});
    await fs.promises.rename(temporary, this.intentFile);
  }

  async endRestore() {
    try { await fs.promises.unlink(this.intentFile); }
    catch (failure) { if (failure.code !== 'ENOENT') throw failure; }
  }

  async recoverImport() {
    let intent;
    try { intent = JSON.parse(await fs.promises.readFile(this.intentFile, 'utf8')); }
    catch { throw error('NATIVE_RESTORE_RECOVERY_REQUIRED'); }
    if (intent?.version !== 1 || !/^CARD-[A-F0-9]{24}$/.test(intent.cardId) || typeof intent.stateDirectory !== 'string') {
      throw error('NATIVE_RESTORE_RECOVERY_REQUIRED');
    }
    const archive = path.resolve(intent.stateDirectory) === this.stateDirectory ? this.archive : new NativeArchive(intent.stateDirectory);
    try {
      const image = archive.read(intent.cardId);
      if (!image) throw error('CARD_STATE_LOST');
      if (image.fields.profileLength > this.maxProfileBytes) throw error('PROFILE_TOO_LARGE');
      const restored = await this.withCheckpoint(intent.cardId, archive, async checkpoint => {
        await checkpoint.restore(image);
        return checkpoint.save();
      });
      if (stableImage(restored) !== stableImage(image)) throw error('NATIVE_RESTORE_MISMATCH');
      await archive.save(intent.cardId, restored);
      await this.register(intent.cardId, intent.stateDirectory, intent.capSha256 || null);
      await this.endRestore();
      if (archive === this.archive) { this.current = intent.cardId; this.cache = restored; }
    } finally { if (archive !== this.archive) archive.close(); }
  }

  async preserveActive(info) {
    if (!info?.initialized) return;
    const previous = this.readRegistry();
    let archive = this.archive, owned = false;
    if (!archive.exists(info.cardId)) {
      if (previous?.version !== 1 || previous.cardId !== info.cardId || typeof previous.stateDirectory !== 'string') {
        throw error('JCIDE_CARD_NOT_MANAGED');
      }
      archive = new NativeArchive(previous.stateDirectory); owned = true;
    }
    try {
      if (!archive.exists(info.cardId)) throw error('CARD_STATE_LOST');
      const image = await this.withCheckpoint(info.cardId, archive, checkpoint => checkpoint.save());
      await archive.save(info.cardId, image);
    } finally { if (owned) archive.close(); }
  }

  async ensure(cardId, create = false) {
    this.archive.file(cardId);
    let image = this.archive.read(cardId);
    if (image && image.fields.profileLength > this.maxProfileBytes) throw error('PROFILE_TOO_LARGE');
    if (!image && !create && this.current !== cardId) throw error('CARD_STATE_LOST');
    if (!image && create && this.archive.known(cardId)) throw error('CARD_STATE_LOST');
    let info = await this.selectedInfo(cardId);
    if (info?.restoring) { await this.recoverImport(); info = await this.selectedInfo(cardId); }
    const registered = this.readRegistry();
    const currentCode = registered?.capSha256 === this.capHash;
    if (info?.initialized && info.cardId === cardId && currentCode) {
      // Authenticate the checkpoint channel, preserving live state even after a
      // bridge restart while the native VM stayed running.
      if (this.current !== cardId || !this.cache) {
        this.cache = await this.withCheckpoint(cardId, this.archive, checkpoint => checkpoint.save());
        await this.archive.save(cardId, this.cache);
      }
      this.current = cardId;
      await this.register(cardId);
      await this.endRestore();
      return;
    }
    if (this.current === cardId && !info?.initialized && !image && currentCode) return;
    if (info?.initialized) {
      await this.preserveActive(info);
      if (info.cardId === cardId) image = this.archive.read(cardId);
    }
    // A fresh unconfigured instance is the only place allowed to bind a new
    // checkpoint secret. Replacement is explicit and happens after persistence.
    if (info?.initialized || !info || !registered || registered.cardId !== cardId || !currentCode) {
      await this.worker.call({action: 'disconnect'});
      await this.installer.ready();
      await this.installer.install({replace: true});
      info = await this.selectedInfo(cardId);
    }
    let checkpoint = this.checkpoint(cardId);
    try {
      if (image) await this.beginRestore(cardId);
      try { await checkpoint.configure(); }
      catch (failure) {
        if (failure.sw !== 0x6D00 && failure.code !== 'CHECKPOINT_UNSUPPORTED') throw failure;
        checkpoint.close();
        await this.worker.call({action: 'disconnect'});
        await this.installer.ready();
        await this.installer.install({replace: true});
        await this.selectedInfo(cardId);
        checkpoint = this.checkpoint(cardId);
        await checkpoint.configure();
      }
      if (image) {
        await checkpoint.restore(image);
        const restored = await checkpoint.save();
        if (stableImage(restored) !== stableImage(image)) throw error('NATIVE_RESTORE_MISMATCH');
        await this.archive.save(cardId, restored);
        this.cache = restored;
      } else this.cache = null;
    } finally { checkpoint.close(); }
    this.current = cardId;
    await this.register(cardId);
    await this.endRestore();
  }

  create(cardId) { return this.queue(() => this.ensure(cardId, true)); }
  connect(cardId) { return this.queue(() => this.ensure(cardId)); }

  transmit(cardId, command) {
    return this.queue(async () => {
      if (this.current !== cardId) await this.ensure(cardId);
      const response = await this.raw(cardId, command);
      if (command[0] === 0x80 && MUTATING.has(command[1])) {
        try {
          let omit = ['cipherA', 'cipherB', 'rsa', 'issuer'];
          if (command[1] === 0x10) omit = [];
          if ([0x24, 0x76].includes(command[1])) omit = ['rsa', 'issuer'];
          if (command[1] === 0x20) omit.push('receiptA', 'receiptB');
          this.cache = await this.withCheckpoint(cardId, this.archive, checkpoint => checkpoint.save(this.cache, {omit: this.cache ? omit : []}));
          await this.archive.save(cardId, this.cache);
        } catch {
          this.poisoned = true;
          throw error('CARD_IMAGE_WRITE_FAILED');
        }
      }
      return response;
    });
  }

  async health() {
    const result = await this.worker.call({action: 'health'});
    return {...result, engine: 'JCIDE_PCSC', checkpoint: 'AES256_GCM_NATIVE', reader: this.reader};
  }

  async migrateLegacy() {
    let migrated = 0;
    for (const cardId of this.archive.legacyCards()) {
      await this.withSession(() => this.connect(cardId));
      migrated++;
    }
    return {migrated};
  }

  eject() {
    return this.queue(async () => {
      const registered = this.readRegistry();
      if (!registered || path.resolve(registered.stateDirectory) !== this.stateDirectory) {
        throw error('JCIDE_CARD_NOT_MANAGED');
      }
      const info = await this.selectedInfo(registered.cardId);
      if (info?.restoring) throw error('NATIVE_RESTORE_RECOVERY_REQUIRED');
      if (info?.initialized) {
        if (info.cardId !== registered.cardId) throw error('JCIDE_CARD_NOT_MANAGED');
        await this.preserveActive(info);
      }
      await this.worker.call({action: 'disconnect'});
      await this.installer.install({replace: true});
      await fs.promises.unlink(this.registryFile);
      await this.endRestore();
      this.current = null; this.cache = null;
    });
  }

  async close() {
    await this.serial;
    await this.sessionSerial;
    await this.release();
    await this.worker.close();
    await this.installer.close();
    this.current = null; this.cache = null;
    this.archive.close();
  }
}

module.exports = {NativeRuntime, PcscWorker};
