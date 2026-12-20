/**
 * WebCrypto implementation of Raaga Connect v1 cryptography.
 * Byte-for-byte compatible with Android and Desktop `ConnectCrypto.kt`.
 */

const PAIR_CONTEXT = 'raaga-connect/v1 pair';
const KEY_INFO = 'raaga-connect/v1 key';
const SESSION_INFO = 'raaga-connect/v1 session';
export const NONCE_BYTES = 16;

const encoder = new TextEncoder();

export function nonce(): Uint8Array {
  return crypto.getRandomValues(new Uint8Array(NONCE_BYTES));
}

export function randomId(): string {
  const bytes = crypto.getRandomValues(new Uint8Array(12));
  return Array.from(bytes, (b) => b.toString(16).padStart(2, '0')).join('');
}

export function toBase64(bytes: Uint8Array): string {
  let binary = '';
  for (let i = 0; i < bytes.length; i++) binary += String.fromCharCode(bytes[i]!);
  return btoa(binary);
}

export function fromBase64(b64: string): Uint8Array {
  const binary = atob(b64);
  const out = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) out[i] = binary.charCodeAt(i);
  return out;
}

function toArrayBuffer(bytes: Uint8Array): ArrayBuffer {
  const copy = new Uint8Array(bytes.byteLength);
  copy.set(bytes);
  return copy.buffer;
}

export async function generateKeyPair(): Promise<{ privateKey: CryptoKey; pub: Uint8Array }> {
  const pair = await crypto.subtle.generateKey(
    { name: 'ECDH', namedCurve: 'P-256' },
    true,
    ['deriveBits'],
  );
  const raw = new Uint8Array(await crypto.subtle.exportKey('raw', pair.publicKey));
  return { privateKey: pair.privateKey, pub: raw };
}

export async function agree(privateKey: CryptoKey, peerRawPub: Uint8Array): Promise<Uint8Array> {
  if (peerRawPub.length !== 65 || peerRawPub[0] !== 4) {
    throw new Error('not an uncompressed P-256 point');
  }
  const peerKey = await crypto.subtle.importKey(
    'raw',
    toArrayBuffer(peerRawPub),
    { name: 'ECDH', namedCurve: 'P-256' },
    false,
    [],
  );
  const bits = await crypto.subtle.deriveBits(
    { name: 'ECDH', public: peerKey },
    privateKey,
    256,
  );
  return new Uint8Array(bits);
}

export async function transcript(
  clientId: string,
  serverId: string,
  clientNonce: Uint8Array,
  serverNonce: Uint8Array,
  clientPub: Uint8Array,
  serverPub: Uint8Array,
): Promise<Uint8Array> {
  const parts: Uint8Array[] = [
    encoder.encode(PAIR_CONTEXT),
    new Uint8Array([0]),
    encoder.encode(clientId),
    new Uint8Array([0]),
    encoder.encode(serverId),
    new Uint8Array([0]),
    clientNonce,
    serverNonce,
    clientPub,
    serverPub,
  ];
  const total = parts.reduce((sum, p) => sum + p.length, 0);
  const merged = new Uint8Array(total);
  let offset = 0;
  for (const p of parts) {
    merged.set(p, offset);
    offset += p.length;
  }
  const digest = await crypto.subtle.digest('SHA-256', toArrayBuffer(merged));
  return new Uint8Array(digest);
}

export async function hmacSha256(key: Uint8Array, data: Uint8Array): Promise<Uint8Array> {
  const cryptoKey = await crypto.subtle.importKey(
    'raw',
    toArrayBuffer(key),
    { name: 'HMAC', hash: 'SHA-256' },
    false,
    ['sign'],
  );
  const sig = await crypto.subtle.sign('HMAC', cryptoKey, toArrayBuffer(data));
  return new Uint8Array(sig);
}

export async function hkdfSha256(
  ikm: Uint8Array,
  salt: Uint8Array,
  info: Uint8Array,
  length: number,
): Promise<Uint8Array> {
  const effectiveSalt = salt.length === 0 ? new Uint8Array(32) : salt;
  const keyMaterial = await crypto.subtle.importKey(
    'raw',
    toArrayBuffer(ikm),
    'HKDF',
    false,
    ['deriveBits'],
  );
  const bits = await crypto.subtle.deriveBits(
    {
      name: 'HKDF',
      hash: 'SHA-256',
      salt: toArrayBuffer(effectiveSalt),
      info: toArrayBuffer(info),
    },
    keyMaterial,
    length * 8,
  );
  return new Uint8Array(bits);
}

export async function pairingCode(shared: Uint8Array, script: Uint8Array): Promise<string> {
  const mac = await hmacSha256(shared, script);
  const view = new DataView(mac.buffer, mac.byteOffset, 4);
  const n = view.getInt32(0, false) & 0x7fffffff;
  return String(n % 1_000_000).padStart(6, '0');
}

export async function pairingKey(shared: Uint8Array, script: Uint8Array): Promise<Uint8Array> {
  return hkdfSha256(shared, script, encoder.encode(KEY_INFO), 32);
}

export async function sessionKeys(
  key: Uint8Array,
  clientNonce: Uint8Array,
  serverNonce: Uint8Array,
): Promise<[Uint8Array, Uint8Array]> {
  const salt = new Uint8Array(clientNonce.length + serverNonce.length);
  salt.set(clientNonce, 0);
  salt.set(serverNonce, clientNonce.length);
  const okm = await hkdfSha256(key, salt, encoder.encode(SESSION_INFO), 64);
  return [okm.slice(0, 32), okm.slice(32, 64)];
}

export class CryptoChannel {
  private sent = 0n;
  private received = 0n;
  private sendLock: Promise<unknown> = Promise.resolve();
  private recvLock: Promise<unknown> = Promise.resolve();

  private constructor(
    private readonly sendKey: CryptoKey,
    private readonly receiveKey: CryptoKey,
  ) {}

  static async create(sendRaw: Uint8Array, receiveRaw: Uint8Array): Promise<CryptoChannel> {
    const sendKey = await crypto.subtle.importKey('raw', toArrayBuffer(sendRaw), 'AES-GCM', false, ['encrypt']);
    const receiveKey = await crypto.subtle.importKey('raw', toArrayBuffer(receiveRaw), 'AES-GCM', false, ['decrypt']);
    return new CryptoChannel(sendKey, receiveKey);
  }

  private iv(counter: bigint): ArrayBuffer {
    const buf = new ArrayBuffer(12);
    const view = new DataView(buf);
    view.setUint32(0, 0, false);
    view.setBigUint64(4, counter, false);
    return buf;
  }

  /** Serialized so concurrent callers cannot overtake each other and scramble frame counters. */
  seal(plain: Uint8Array): Promise<Uint8Array<ArrayBuffer>> {
    const next = this.sendLock.then(async () => {
      const counter = ++this.sent;
      const sealed = new Uint8Array(
        await crypto.subtle.encrypt(
          { name: 'AES-GCM', iv: this.iv(counter), tagLength: 128 },
          this.sendKey,
          toArrayBuffer(plain),
        ),
      );
      const out = new Uint8Array(new ArrayBuffer(8 + sealed.length));
      new DataView(out.buffer).setBigUint64(0, counter, false);
      out.set(sealed, 8);
      return out;
    });
    this.sendLock = next.catch(() => {});
    return next;
  }

  /** Serialized so concurrent decrypts commit `received` strictly in arrival order. */
  open(frame: Uint8Array): Promise<Uint8Array | null> {
    const next = this.recvLock.then(async () => {
      if (frame.length < 8 + 16) return null;
      const view = new DataView(frame.buffer, frame.byteOffset, 8);
      const counter = view.getBigUint64(0, false);
      if (counter <= this.received) return null;
      try {
        const cipher = frame.slice(8);
        const plain = await crypto.subtle.decrypt(
          { name: 'AES-GCM', iv: this.iv(counter), tagLength: 128 },
          this.receiveKey,
          toArrayBuffer(cipher),
        );
        this.received = counter;
        return new Uint8Array(plain);
      } catch {
        return null;
      }
    });
    this.recvLock = next.catch(() => {});
    return next;
  }
}
