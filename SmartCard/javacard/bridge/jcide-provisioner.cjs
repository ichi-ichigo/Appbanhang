const fs = require('node:fs');
const path = require('node:path');
const crypto = require('node:crypto');
const {spawn} = require('node:child_process');

const PACKAGE_AID = 'A00000006203010C06';
const APPLET_AID = 'A00000006203010C0601';
const GP_RELEASE = 'v25.10.20';
// Digest published with the official GitHub release asset, not a locally invented checksum.
const GP_SHA256 = 'c88e0c5093032ec4571571f5397b6174e56bf632667950fa5bb716338534b122';
const DEFAULT_GP = path.resolve(__dirname, '../../../build/runtime-tools/globalplatformpro/gp.jar');
const OUTPUT_LIMIT = 256 * 1024;

class JcideProvisionError extends Error {
  constructor(code, stage, outcomeUnknown = false) {
    super(code);
    this.code = code;
    this.stage = stage;
    this.outcomeUnknown = outcomeUnknown;
  }
}

function javaExecutable(explicit) {
  if (explicit) return explicit;
  if (process.env.JC_BRIDGE_JAVA) return process.env.JC_BRIDGE_JAVA;
  if (process.env.JAVA_HOME) return path.join(process.env.JAVA_HOME, 'bin', process.platform === 'win32' ? 'java.exe' : 'java');
  const studio = 'C:/Program Files/Android/Android Studio/jbr/bin/java.exe';
  return process.platform === 'win32' && fs.existsSync(studio) ? studio : 'java';
}

function toolEnvironment() {
  const env = {...process.env};
  // A host's unrelated GP credentials, trace settings or injected JVM options must
  // not select a different card/key or cause APDU material to be written to logs.
  for (const name of Object.keys(env)) {
    if (/^GP_/i.test(name) || /^(?:JAVA_TOOL_OPTIONS|_JAVA_OPTIONS|JDK_JAVA_OPTIONS)$/i.test(name)) delete env[name];
  }
  return env;
}

function registry(text) {
  const entries = {APP: new Set(), PKG: new Set()};
  for (const match of text.matchAll(/^\s*(APP|PKG):\s*([0-9a-f]+)\b/gim)) entries[match[1].toUpperCase()].add(match[2].toUpperCase());
  return entries;
}

/**
 * Provision the existing JCIDE virtual PC/SC card. This never launches a VM,
 * touches SDK configuration, exports card data, or sends checkpoint secrets.
 * The caller must checkpoint its active card before explicitly replacing it.
 */
class JcideProvisioner {
  constructor({reader = 'JAVACOS Virtual Contact Reader 0', capPath, java, gpJar, timeoutMs = 30000} = {}) {
    if (typeof reader !== 'string' || !reader.trim() || /^-/.test(reader) || /[\0\r\n]/.test(reader)) throw new JcideProvisionError('INVALID_NATIVE_READER', 'CONFIGURATION');
    if (!Number.isInteger(timeoutMs) || timeoutMs < 100 || timeoutMs > 300000) throw new JcideProvisionError('INVALID_PROVISION_TIMEOUT', 'CONFIGURATION');
    this.reader = reader;
    this.capPath = capPath ? path.resolve(capPath) : path.resolve(__dirname, '../applet/bin/com/smarteshop/card/javacard/card.cap');
    this.gpJar = path.resolve(gpJar || process.env.JC_GP_JAR || DEFAULT_GP);
    this.java = javaExecutable(java);
    this.timeoutMs = timeoutMs;
    this.closed = false;
    this.active = null;
    this.tail = Promise.resolve();
  }

  enqueue(action) {
    const run = () => {
      if (this.closed) throw new JcideProvisionError('JCIDE_PROVISIONER_CLOSED', 'CLOSED');
      return action();
    };
    const task = this.tail.then(run, run);
    this.tail = task.catch(() => {});
    return task;
  }

  checkTool() {
    try {
      if (!fs.statSync(this.gpJar).isFile()) throw new Error();
      const digest = crypto.createHash('sha256').update(fs.readFileSync(this.gpJar)).digest('hex');
      if (digest !== GP_SHA256) throw new JcideProvisionError('GP_TOOL_INTEGRITY_FAILED', 'TOOL');
    } catch (error) {
      if (error instanceof JcideProvisionError) throw error;
      throw new JcideProvisionError('GP_TOOL_NOT_INSTALLED', 'TOOL');
    }
  }

  runTool(arguments_, stage, mutating = false) {
    return new Promise((resolve, reject) => {
      let child;
      let failure = null;
      let size = 0;
      const stdout = [];
      try {
        child = spawn(this.java, ['-jar', this.gpJar, ...arguments_], {
          cwd: path.dirname(this.gpJar), env: toolEnvironment(), windowsHide: true,
          stdio: ['ignore', 'pipe', 'pipe'],
        });
      } catch {
        reject(new JcideProvisionError('GP_TOOL_UNAVAILABLE', stage));
        return;
      }
      this.active = child;
      const timer = setTimeout(() => {
        failure = new JcideProvisionError(mutating ? 'JCIDE_PROVISION_OUTCOME_UNKNOWN' : 'GP_TOOL_TIMEOUT', stage, mutating);
        child.kill(); // Only this GP CLI process; never the JCIDE/native VM process.
      }, this.timeoutMs);
      const consume = (chunk, retain) => {
        size += chunk.length;
        if (size > OUTPUT_LIMIT && !failure) {
          failure = new JcideProvisionError(mutating ? 'JCIDE_PROVISION_OUTCOME_UNKNOWN' : 'GP_TOOL_OUTPUT_LIMIT', stage, mutating);
          child.kill();
        }
        if (retain && size <= OUTPUT_LIMIT) stdout.push(chunk);
      };
      child.stdout.on('data', chunk => consume(chunk, true));
      child.stderr.on('data', chunk => consume(chunk, false)); // Never forward GP/APDU output to server logs.
      child.once('error', () => { failure = new JcideProvisionError('GP_TOOL_UNAVAILABLE', stage); });
      child.once('close', (code, signal) => {
        clearTimeout(timer);
        if (this.active === child) this.active = null;
        if (failure) return reject(failure);
        if (this.closed) return reject(new JcideProvisionError(mutating ? 'JCIDE_PROVISION_OUTCOME_UNKNOWN' : 'JCIDE_PROVISIONER_CLOSED', stage, mutating));
        if (code !== 0 || signal) return reject(new JcideProvisionError(mutating ? 'JCIDE_PROVISION_OUTCOME_UNKNOWN' : 'GP_TOOL_FAILED', stage, mutating));
        resolve(Buffer.concat(stdout).toString('utf8'));
      });
    });
  }

  async checkReader() {
    this.checkTool();
    // A bare --reader enumerates PC/SC names without selecting a card/ISD.
    const text = await this.runTool(['--reader'], 'READER');
    const readers = text.split(/\r?\n/).filter(line => /^\s*-\s+/.test(line)).map(line => line.replace(/^\s*-\s+/, '').trim());
    if (!readers.includes(this.reader)) throw new JcideProvisionError('NATIVE_READER_NOT_FOUND', 'READER');
    return {ready: true, reader: this.reader, tool: 'GlobalPlatformPro', release: GP_RELEASE};
  }

  ready() {
    return this.enqueue(() => this.checkReader());
  }

  install(options = {}) {
    return this.enqueue(async () => {
      if (!options || typeof options !== 'object' || Array.isArray(options)) throw new JcideProvisionError('INVALID_INSTALL_OPTIONS', 'CONFIGURATION');
      if (typeof options.replace !== 'undefined' && typeof options.replace !== 'boolean') throw new JcideProvisionError('INVALID_REPLACE_OPTION', 'CONFIGURATION');
      if ('secret64' in options) throw new JcideProvisionError('BOOTSTRAP_SECRET_REQUIRES_APDU', 'CONFIGURATION');
      await this.checkReader();
      try { if (!fs.statSync(this.capPath).isFile() || fs.statSync(this.capPath).size === 0) throw new Error(); }
      catch { throw new JcideProvisionError('CAP_FILE_NOT_FOUND', 'CAP'); }
      const args = ['--reader', this.reader];
      const current = registry(await this.runTool([...args, '--list'], 'REGISTRY'));
      const exists = current.PKG.has(PACKAGE_AID) || current.APP.has(APPLET_AID);
      if (exists && !options.replace) throw new JcideProvisionError('APPLET_ALREADY_INSTALLED', 'REGISTRY');
      let changed = false;
      if (exists) {
        const target = current.PKG.has(PACKAGE_AID) ? PACKAGE_AID : APPLET_AID;
        await this.runTool([...args, '--force', '--delete', target], 'DELETE', true);
        changed = true;
      }
      try {
        await this.runTool([...args, '--install', this.capPath], 'INSTALL', true);
        changed = true;
        const after = registry(await this.runTool([...args, '--list'], 'VERIFY'));
        if (!after.PKG.has(PACKAGE_AID) || !after.APP.has(APPLET_AID)) throw new JcideProvisionError('JCIDE_PROVISION_OUTCOME_UNKNOWN', 'VERIFY', true);
      } catch (error) {
        if (changed && !error.outcomeUnknown) throw new JcideProvisionError('JCIDE_PROVISION_OUTCOME_UNKNOWN', error.stage || 'VERIFY', true);
        throw error;
      }
      return {installed: true, replaced: exists, packageAid: PACKAGE_AID, appletAid: APPLET_AID, bootstrapRequired: true};
    });
  }

  async close() {
    this.closed = true;
    if (this.active) this.active.kill();
    await this.tail;
  }
}

module.exports = {JcideProvisioner, JcideProvisionError};
