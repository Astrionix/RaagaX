import { describe, expect, it } from 'vitest';
import {
  agree,
  CryptoChannel,
  generateKeyPair,
  hkdfSha256,
  nonce,
  pairingCode,
  pairingKey,
  sessionKeys,
  transcript,
} from './crypto';
import { isPortableTrackId } from './types';

function bytesToHex(bytes: Uint8Array): string {
  return Array.from(bytes, (b) => b.toString(16).padStart(2, '0')).join('');
}

describe('Raaga Connect WebCrypto parity', () => {
  it('computes identical deterministic pairing vector and HKDF keys', async () => {
    const shared = Uint8Array.from({ length: 32 }, (_, i) => i + 1);
    const cNonce = Uint8Array.from({ length: 16 }, (_, i) => i + 0x10);
    const sNonce = Uint8Array.from({ length: 16 }, (_, i) => i + 0x20);
    const cPub = Uint8Array.from({ length: 65 }, (_, i) => (i === 0 ? 4 : i + 0x30));
    const sPub = Uint8Array.from({ length: 65 }, (_, i) => (i === 0 ? 4 : i + 0x40));

    const script = await transcript('pc-1', 'phone-1', cNonce, sNonce, cPub, sPub);
    const code = await pairingCode(shared, script);
    const key = await pairingKey(shared, script);
    const [c2s, s2c] = await sessionKeys(key, cNonce, sNonce);

    expect(bytesToHex(script)).toBe('2ccdef8b912b9d20ef8356ff45b598cc9d8ee89fe3bee129553ca23954d30612');
    expect(code).toBe('146298');
    expect(bytesToHex(key)).toBe('6ab79cb591439552bc06d8dcac51ff6a09f847c6c43276216b2d99938c76afb0');
    expect(bytesToHex(c2s)).toBe('1f5d6663f6304cd4282cc125329c739890af8e21c52c8e207df4b34036fd519e');
    expect(bytesToHex(s2c)).toBe('c2963beec6ef93d886773fd5cda0922b411c347a9c5af6b3b57150d29e4a2e41');

    // Empty salt HKDF defaults to 32 zeros
    const derived = await hkdfSha256(shared, new Uint8Array(0), new TextEncoder().encode('info'), 32);
    expect(derived.length).toBe(32);
  });

  it('completes P-256 ECDH and rejects replay and tampering', async () => {
    const a = await generateKeyPair();
    const b = await generateKeyPair();
    const sA = await agree(a.privateKey, b.pub);
    const sB = await agree(b.privateKey, a.pub);
    expect(bytesToHex(sA)).toBe(bytesToHex(sB));

    const cNonce = nonce();
    const sNonce = nonce();
    const script = await transcript('web-1', 'phone-1', cNonce, sNonce, a.pub, b.pub);
    const key = await pairingKey(sA, script);
    const [c2s, s2c] = await sessionKeys(key, cNonce, sNonce);

    const client = await CryptoChannel.create(c2s, s2c);
    const server = await CryptoChannel.create(s2c, c2s);

    const plain = new TextEncoder().encode('{"t":"ping","at":77}');
    const frame = await client.seal(plain);
    const opened = await server.open(frame);
    expect(opened).not.toBeNull();
    expect(new TextDecoder().decode(opened!)).toBe('{"t":"ping","at":77}');

    // Replay rejected
    expect(await server.open(frame)).toBeNull();

    // Wrong direction rejected
    const frame2 = await client.seal(plain);
    expect(await client.open(frame2)).toBeNull();

    // Tampered rejected
    const bad = frame2.slice();
    bad[bad.length - 1] = bad[bad.length - 1]! ^ 0xff;
    expect(await server.open(bad)).toBeNull();
  });

  it('serializes concurrent seal and open calls without scrambling counters', async () => {
    const a = await generateKeyPair();
    const b = await generateKeyPair();
    const sA = await agree(a.privateKey, b.pub);
    const cNonce = nonce();
    const sNonce = nonce();
    const script = await transcript('web-burst', 'phone-burst', cNonce, sNonce, a.pub, b.pub);
    const key = await pairingKey(sA, script);
    const [c2s, s2c] = await sessionKeys(key, cNonce, sNonce);

    const client = await CryptoChannel.create(c2s, s2c);
    const server = await CryptoChannel.create(s2c, c2s);

    const payloads = Array.from({ length: 20 }, (_, i) => `msg-${i}-${'x'.repeat((i % 5) * 10)}`);
    const frames = await Promise.all(payloads.map((text) => client.seal(new TextEncoder().encode(text))));
    const opened = await Promise.all(frames.map((frame) => server.open(frame)));

    expect(opened.map((buf) => (buf ? new TextDecoder().decode(buf) : null))).toEqual(payloads);
  });

  it('validates portable YouTube IDs', () => {
    expect(isPortableTrackId('dQw4w9WgXcQ')).toBe(true);
    expect(isPortableTrackId('local:/song.flac')).toBe(false);
    expect(isPortableTrackId('too-short')).toBe(false);
  });
});
