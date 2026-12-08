import { deflateSync, inflateSync } from 'fflate'
import { ecb } from '@noble/ciphers/aes.js'
import { pbkdf2 } from '@noble/hashes/pbkdf2.js'
import { sha1 } from '@noble/hashes/legacy.js'
import { hmac } from '@noble/hashes/hmac.js'
import { ImportError } from './model'

/**
 * ZIP files with AES-256 encryption in the WinZip AE-2 format (the Android app's backup format;
 * opens in 7-Zip, WinRAR, Keka). Without a password, entries are plain deflated ZIP entries.
 */
const ITER = 1000
const SALT = 16
const MAC_LEN = 10

export class WrongPassword extends Error { constructor() { super('Wrong password') } }

const crcTable = (() => { const t = new Uint32Array(256); for (let n = 0; n < 256; n++) { let c = n; for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1; t[n] = c >>> 0 } return t })()
export const crc32 = (b: Uint8Array) => { let c = 0xffffffff; for (let i = 0; i < b.length; i++) c = crcTable[(c ^ b[i]) & 0xff] ^ (c >>> 8); return (c ^ 0xffffffff) >>> 0 }

const le = (v: number, n: number) => { const o = new Uint8Array(n); for (let i = 0; i < n; i++) o[i] = Math.floor(v / 2 ** (8 * i)) & 0xff; return o }
const cat = (...p: Uint8Array[]) => { const o = new Uint8Array(p.reduce((s, x) => s + x.length, 0)); let i = 0; for (const x of p) { o.set(x, i); i += x.length } return o }
const u16 = (b: Uint8Array, p: number) => b[p] | (b[p + 1] << 8)
const u32 = (b: Uint8Array, p: number) => (u16(b, p) | (u16(b, p + 2) << 16)) >>> 0

export const pbkdf2Sha1 = (pw: Uint8Array, salt: Uint8Array, iter: number, len: number) => pbkdf2(sha1, pw, salt, { c: iter, dkLen: len })

function keys(password: string, salt: Uint8Array, keyLen = 32) {
  const pw = new TextEncoder().encode(password)
  if (pw.length === 0) throw new Error('empty password')
  const k = pbkdf2Sha1(pw, salt, ITER, 2 * keyLen + 2)
  return { enc: k.slice(0, keyLen), mac: k.slice(keyLen, 2 * keyLen), check: k.slice(2 * keyLen, 2 * keyLen + 2) }
}

/** AES-CTR as in the AE format: 128-bit little-endian counter starting at 1 */
function ctr(data: Uint8Array, key: Uint8Array): Uint8Array {
  const aes = ecb(key, { disablePadding: true })
  const nBlocks = Math.ceil(data.length / 16)
  const counters = new Uint8Array(nBlocks * 16)
  const dv = new DataView(counters.buffer)
  for (let i = 0; i < nBlocks; i++) { dv.setUint32(i * 16, (i + 1) >>> 0, true) }
  const ks = aes.encrypt(counters)
  const out = new Uint8Array(data.length)
  for (let i = 0; i < data.length; i++) out[i] = data[i] ^ ks[i]
  return out
}

const hmac10 = (key: Uint8Array, data: Uint8Array) => hmac(sha1, key, data).slice(0, MAC_LEN)
const eq = (a: Uint8Array, b: Uint8Array) => a.length === b.length && a.every((x, i) => x === b[i])

function dosTime(): [number, number] {
  const t = new Date()
  return [(t.getHours() << 11) | (t.getMinutes() << 5) | (t.getSeconds() >> 1), ((t.getFullYear() - 1980) << 9) | ((t.getMonth() + 1) << 5) | t.getDate()]
}

export function writeZip(entries: [string, Uint8Array][], password: string | null): Uint8Array {
  const out: Uint8Array[] = []
  const central: Uint8Array[] = []
  let size = 0
  const [time, date] = dosTime()
  for (const [name, data] of entries) {
    const nameBytes = new TextEncoder().encode(name)
    const deflated = deflateSync(data, { level: 9 })
    const crc = crc32(data)
    const enc = password !== null
    let body: Uint8Array, extra: Uint8Array
    if (enc) {
      const salt = crypto.getRandomValues(new Uint8Array(SALT))
      const k = keys(password!, salt)
      const cipher = ctr(deflated, k.enc)
      body = cat(salt, k.check, cipher, hmac10(k.mac, cipher))
      extra = cat(le(0x9901, 2), le(7, 2), le(2, 2), new TextEncoder().encode('AE'), Uint8Array.of(3), le(8, 2))
    } else { body = deflated; extra = new Uint8Array(0) }
    const offset = size
    const flags = (enc ? 1 : 0) | 0x800
    const method = enc ? 99 : 8
    const common = cat(le(enc ? 51 : 20, 2), le(flags, 2), le(method, 2), le(time, 2), le(date, 2), le(enc ? 0 : crc, 4), le(body.length, 4), le(data.length, 4), le(nameBytes.length, 2), le(extra.length, 2))
    const local = cat(le(0x04034b50, 4), common, nameBytes, extra, body)
    out.push(local); size += local.length
    central.push(cat(le(0x02014b50, 4), le(enc ? 51 : 20, 2), common, le(0, 2), le(0, 2), le(0, 2), le(0, 4), le(offset, 4), nameBytes, extra))
  }
  const cd = cat(...central)
  return cat(...out, cd, le(0x06054b50, 4), le(0, 2), le(0, 2), le(entries.length, 2), le(entries.length, 2), le(cd.length, 4), le(size, 4), le(0, 2))
}

/** true if any entry is encrypted (a password is needed) */
export const isEncrypted = (zip: Uint8Array) => zip.length > 8 && u32(zip, 0) === 0x04034b50 && (u16(zip, 6) & 1) !== 0

/** reads the entries of a ZIP written by [writeZip] (or any ZIP with sizes in the local headers) */
export function readZip(zip: Uint8Array, password: string | null): Map<string, Uint8Array> {
  const out = new Map<string, Uint8Array>()
  let p = 0
  while (p + 30 <= zip.length && u32(zip, p) === 0x04034b50) {
    const flags = u16(zip, p + 6)
    let method = u16(zip, p + 8)
    const crc = u32(zip, p + 14)
    const csize = u32(zip, p + 18)
    const nlen = u16(zip, p + 26), xlen = u16(zip, p + 28)
    if (flags & 8) throw new ImportError('Unsupported ZIP (data descriptor)')
    const name = new TextDecoder().decode(zip.subarray(p + 30, p + 30 + nlen))
    const extra = zip.subarray(p + 30 + nlen, p + 30 + nlen + xlen)
    let data = zip.subarray(p + 30 + nlen + xlen, p + 30 + nlen + xlen + csize)
    p += 30 + nlen + xlen + csize
    let checkCrc = true
    if (method === 99) {
      if (password === null) throw new WrongPassword()
      let q = 0, strength = 0
      while (q + 4 <= extra.length) {
        const id = u16(extra, q), len = u16(extra, q + 2)
        if (id === 0x9901) { checkCrc = u16(extra, q + 4) === 1; strength = extra[q + 8]; method = u16(extra, q + 9) }
        q += 4 + len
      }
      const saltLen = strength === 1 ? 8 : strength === 2 ? 12 : strength === 3 ? 16 : 0
      if (!saltLen) throw new ImportError('Unsupported AES strength')
      const salt = data.subarray(0, saltLen)
      const k = keys(password, salt, saltLen * 2)
      if (!eq(k.check, data.subarray(saltLen, saltLen + 2))) throw new WrongPassword()
      const cipher = data.subarray(saltLen + 2, data.length - MAC_LEN)
      if (!eq(hmac10(k.mac, cipher), data.subarray(data.length - MAC_LEN))) throw new ImportError('Backup is damaged (MAC mismatch)')
      data = ctr(cipher, k.enc)
    } else if (flags & 1) throw new ImportError('Unsupported ZIP encryption')
    let plain: Uint8Array
    if (method === 0) plain = data
    else if (method === 8) plain = inflateSync(data)
    else throw new ImportError(`Unsupported ZIP compression ${method}`)
    if (checkCrc && crc32(plain) !== crc) throw new ImportError('Backup is damaged (CRC mismatch)')
    out.set(name, plain)
  }
  return out
}
