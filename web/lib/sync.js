import { createCipheriv, createDecipheriv, createHmac, randomBytes, randomInt, randomUUID, timingSafeEqual } from 'node:crypto';
import { createSocket } from 'node:dgram';
import { createServer } from 'node:net';
import { hostname, networkInterfaces } from 'node:os';
import { exportBackup } from './backup.js';

/**
 * Sends finished episodes and films to the paired phone over the home network.
 *
 * Nothing listens on the network until the user turns pairing on. The pairing
 * code (80 random bits) is the only secret: it never travels, and every message
 * is AES-256-GCM encrypted with a key made from it. The phone keeps the cursor,
 * so a sync that is cut off is simply repeated.
 *
 * TCP frame: 4-byte length, 12-byte nonce, ciphertext with its 16-byte tag.
 * UDP find:  "SEENLY1", 16-byte nonce, 16-byte proof; answered with a proof.
 * PcSyncProtocol.kt is the other half; change both together.
 */
const ALPHABET = '0123456789ABCDEFGHJKMNPQRSTVWXYZ';
const REQUEST = Buffer.from('seenly-sync-request');
const RESPONSE = Buffer.from('seenly-sync-response');
const MAGIC = Buffer.from('SEENLY1');
const BATCH = 200;
const MAX_REQUEST = 4096;

export const newCode = () => Array.from({ length: 16 }, () => ALPHABET[randomInt(32)]).join('').replace(/(.{4})(?=.)/g, '$1-');
const normalize = (code) => code.toUpperCase().replace(/[^0-9A-Z]/g, '').replace(/O/g, '0').replace(/[IL]/g, '1');
const hmac = (key, ...parts) => createHmac('sha256', key).update(Buffer.concat(parts.map((part) => Buffer.from(part)))).digest();
export const keyOf = (code) => hmac(normalize(code), 'seenly-sync-v1');

export function seal(key, aad, value) {
  const nonce = randomBytes(12);
  const cipher = createCipheriv('aes-256-gcm', key, nonce).setAAD(aad);
  const body = Buffer.concat([nonce, cipher.update(JSON.stringify(value), 'utf8'), cipher.final(), cipher.getAuthTag()]);
  const length = Buffer.alloc(4);
  length.writeUInt32BE(body.length);
  return Buffer.concat([length, body]);
}

/** Throws when the key is wrong or anything was changed on the way. */
export function open(key, aad, body) {
  const decipher = createDecipheriv('aes-256-gcm', key, body.subarray(0, 12), { authTagLength: 16 }).setAAD(aad).setAuthTag(body.subarray(-16));
  return JSON.parse(Buffer.concat([decipher.update(body.subarray(12, -16)), decipher.final()]).toString('utf8'));
}

export const requestAad = REQUEST;
export const responseAad = (requestNonce) => Buffer.concat([RESPONSE, requestNonce]);
export const findPacket = (key, nonce = randomBytes(16)) => Buffer.concat([MAGIC, nonce, hmac(key, 'find', nonce).subarray(0, 16)]);
export const foundProof = (key, nonce) => hmac(key, 'found', nonce).subarray(0, 16);

export function createSync(db, { port, log = console.error }) {
  let tcp = null;
  let udp = null;
  let problem = null;
  const code = () => db.setting('syncCode', null);
  const pcId = () => {
    if (!db.setting('syncId', null)) db.setSetting('syncId', randomUUID());
    return db.setting('syncId', null);
  };

  /** Everything finished on this PC after the phone's cursor, oldest first. */
  function changes({ pc, after }) {
    const id = pcId();
    const from = pc === id && Number.isSafeInteger(after) && after > 0 ? after : 0;
    const rows = db.all('SELECT o.seq, e.id, e.mediaId, e.source FROM outbox o JOIN events e ON e.id = o.eventId WHERE o.seq > ? ORDER BY o.seq LIMIT ?', from, BATCH + 1);
    const more = rows.length > BATCH;
    if (more) rows.pop();
    return {
      v: 1, pc: id, name: hostname(), seq: rows.at(-1)?.seq ?? from, more,
      played: rows.filter((row) => row.source.startsWith('auto:')).map((row) => row.id),
      backup: exportBackup(db, { media: new Set(rows.map((row) => row.mediaId)), events: new Set(rows.map((row) => row.id)) }),
    };
  }

  function serve(socket, key) {
    let received = Buffer.alloc(0);
    let answered = false;
    socket.setTimeout(10_000, () => socket.destroy());
    socket.on('error', () => socket.destroy());
    socket.on('data', (chunk) => {
      if (answered) return;
      received = Buffer.concat([received, chunk]);
      if (received.length < 4) return;
      const length = received.readUInt32BE(0);
      if (length < 28 || length > MAX_REQUEST) { socket.destroy(); return; }
      if (received.length < 4 + length) return;
      answered = true;
      const body = received.subarray(4, 4 + length);
      let request;
      try { request = open(key, REQUEST, body); } catch { socket.destroy(); return; } // wrong code: say nothing
      try {
        const answer = changes(request);
        db.setSetting('syncLast', { at: Date.now(), phone: String(request.name ?? 'Phone').slice(0, 60) });
        socket.end(seal(key, responseAad(body.subarray(0, 12)), answer));
      } catch (error) { log(error); socket.destroy(); }
    });
  }

  function start() {
    if (tcp || !port || !code()) return;
    problem = null;
    const key = keyOf(code());
    const failed = (error) => {
      problem = error.code === 'EADDRINUSE' ? `Port ${port} is busy` : 'Could not listen on your network';
      stop();
    };
    tcp = createServer((socket) => serve(socket, key));
    tcp.maxConnections = 8;
    tcp.on('error', failed);
    tcp.listen(port, '0.0.0.0');
    udp = createSocket('udp4');
    udp.on('error', failed);
    udp.on('message', (packet, from) => {
      if (packet.length !== 39 || !packet.subarray(0, 7).equals(MAGIC)) return;
      const nonce = packet.subarray(7, 23);
      if (!timingSafeEqual(packet, findPacket(key, nonce))) return;
      udp?.send(foundProof(key, nonce), from.port, from.address, () => {});
    });
    udp.bind(port, '0.0.0.0');
  }

  function stop() {
    tcp?.close();
    try { udp?.close(); } catch { /* it never opened */ }
    tcp = null;
    udp = null;
  }

  return {
    start,
    stop,
    changes,
    status: () => ({
      code: code(), last: db.setting('syncLast', null), problem, waiting: db.get('SELECT COUNT(*) AS n FROM outbox').n,
      addresses: Object.entries(networkInterfaces()).flatMap(([name, list]) => list.filter((a) => a.family === 'IPv4' && !a.internal && !/vethernet|virtual|vmware|wsl|docker/i.test(name)).map((a) => a.address)),
    }),
    pair() { stop(); db.setSetting('syncCode', newCode()); db.setSetting('syncLast', null); start(); },
    unpair() { stop(); problem = null; db.setSetting('syncCode', null); db.setSetting('syncLast', null); },
  };
}
