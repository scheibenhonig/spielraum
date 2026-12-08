package app.spielraum.core

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.Inflater
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * ZIP files with AES-256 encryption in the WinZip AE-2 format (opens in 7-Zip, WinRAR, Keka and
 * other AES-capable unzippers). The old "ZipCrypto" password is not used: it is
 * broken with known plaintext, and a SQLite file starts with a well-known header.
 * Without a password, entries are stored as plain deflated ZIP entries.
 */
object SecureZip {
    private const val ITER = 1000          // fixed by the AE format
    private const val SALT = 16            // AES-256
    private const val MAC_LEN = 10

    class WrongPassword : Exception("Wrong password")

    fun write(entries: List<Pair<String, ByteArray>>, password: String?): ByteArray {
        val out = ByteArrayOutputStream()
        val central = ByteArrayOutputStream()
        val (time, date) = dosTime()
        for ((name, data) in entries) {
            val nameBytes = name.toByteArray(Charsets.UTF_8)
            val deflated = deflate(data)
            val crc = CRC32().apply { update(data) }.value
            val enc = password != null
            val body: ByteArray
            val extra: ByteArray
            if (enc) {
                val salt = ByteArray(SALT).also { SecureRandom().nextBytes(it) }
                val k = keys(password!!, salt)
                val cipher = ctr(deflated, k.enc)
                val mac = Mac.getInstance("HmacSHA1").apply { init(SecretKeySpec(k.mac, "HmacSHA1")) }.doFinal(cipher).copyOf(MAC_LEN)
                body = salt + k.check + cipher + mac
                extra = le(0x9901, 2) + le(7, 2) + le(2, 2) + "AE".toByteArray() + byteArrayOf(3) + le(8, 2)
            } else {
                body = deflated
                extra = ByteArray(0)
            }
            val offset = out.size()
            val flags = (if (enc) 1 else 0) or 0x800 // bit 11: UTF-8 names
            val method = if (enc) 99 else 8
            val crcField = if (enc) 0L else crc     // AE-2: no CRC (the MAC protects the data)
            fun common(): ByteArray = le(if (enc) 51 else 20, 2) + le(flags, 2) + le(method, 2) + le(time, 2) + le(date, 2) +
                le(crcField, 4) + le(body.size.toLong(), 4) + le(data.size.toLong(), 4) + le(nameBytes.size, 2) + le(extra.size, 2)
            out.write(le(0x04034b50L, 4) + common() + nameBytes + extra)
            out.write(body)
            central.write(le(0x02014b50L, 4) + le(if (enc) 51 else 20, 2) + common() + le(0, 2) + le(0, 2) + le(0, 2) +
                le(0L, 4) + le(offset.toLong(), 4) + nameBytes + extra)
        }
        val cdOffset = out.size()
        val cd = central.toByteArray()
        out.write(cd)
        out.write(le(0x06054b50L, 4) + le(0, 2) + le(0, 2) + le(entries.size, 2) + le(entries.size, 2) +
            le(cd.size.toLong(), 4) + le(cdOffset.toLong(), 4) + le(0, 2))
        return out.toByteArray()
    }

    /** true if any entry is encrypted (a password is needed) */
    fun isEncrypted(zip: ByteArray): Boolean =
        zip.size > 8 && u32(zip, 0) == 0x04034b50L && (u16(zip, 6) and 1) != 0

    /** reads the entries of a ZIP written by [write] (or any ZIP with sizes in the local headers) */
    fun read(zip: ByteArray, password: String?): Map<String, ByteArray> {
        val out = LinkedHashMap<String, ByteArray>()
        var p = 0
        while (p + 30 <= zip.size && u32(zip, p) == 0x04034b50L) {
            val flags = u16(zip, p + 6)
            var method = u16(zip, p + 8)
            val crc = u32(zip, p + 14)
            val csize = u32(zip, p + 18).toInt()
            val usize = u32(zip, p + 22).toInt()
            val nlen = u16(zip, p + 26); val xlen = u16(zip, p + 28)
            if ((flags and 8) != 0) throw ImportError("Unsupported ZIP (data descriptor)")
            val name = String(zip, p + 30, nlen, Charsets.UTF_8)
            val extra = zip.copyOfRange(p + 30 + nlen, p + 30 + nlen + xlen)
            var data = zip.copyOfRange(p + 30 + nlen + xlen, p + 30 + nlen + xlen + csize)
            p += 30 + nlen + xlen + csize
            var checkCrc = true
            if (method == 99) {
                if (password == null) throw WrongPassword()
                var q = 0
                var strength = 0
                while (q + 4 <= extra.size) {
                    val id = u16(extra, q); val len = u16(extra, q + 2)
                    if (id == 0x9901) { checkCrc = u16(extra, q + 4) == 1; strength = extra[q + 8].toInt(); method = u16(extra, q + 9) }
                    q += 4 + len
                }
                val saltLen = when (strength) { 1 -> 8; 2 -> 12; 3 -> 16; else -> throw ImportError("Unsupported AES strength") }
                val salt = data.copyOfRange(0, saltLen)
                val k = keys(password, salt, saltLen * 2)
                if (!MessageDigest.isEqual(k.check, data.copyOfRange(saltLen, saltLen + 2))) throw WrongPassword()
                val cipher = data.copyOfRange(saltLen + 2, data.size - MAC_LEN)
                val mac = Mac.getInstance("HmacSHA1").apply { init(SecretKeySpec(k.mac, "HmacSHA1")) }.doFinal(cipher).copyOf(MAC_LEN)
                if (!MessageDigest.isEqual(mac, data.copyOfRange(data.size - MAC_LEN, data.size))) throw ImportError("Backup is damaged (MAC mismatch)")
                data = ctr(cipher, k.enc)
            } else if ((flags and 1) != 0) throw ImportError("Unsupported ZIP encryption")
            val plain = when (method) {
                0 -> data
                8 -> inflate(data, usize)
                else -> throw ImportError("Unsupported ZIP compression $method")
            }
            if (checkCrc && CRC32().apply { update(plain) }.value != crc) throw ImportError("Backup is damaged (CRC mismatch)")
            out[name] = plain
        }
        return out
    }

    private class Keys(val enc: ByteArray, val mac: ByteArray, val check: ByteArray)

    private fun keys(password: String, salt: ByteArray, keyLen: Int = 32): Keys {
        val k = pbkdf2(password.toByteArray(Charsets.UTF_8), salt, ITER, 2 * keyLen + 2)
        return Keys(k.copyOfRange(0, keyLen), k.copyOfRange(keyLen, 2 * keyLen), k.copyOfRange(2 * keyLen, 2 * keyLen + 2))
    }

    /** PBKDF2-HMAC-SHA1 (RFC 2898) */
    fun pbkdf2(pw: ByteArray, salt: ByteArray, iter: Int, len: Int): ByteArray {
        require(pw.isNotEmpty()) { "empty password" }
        val mac = Mac.getInstance("HmacSHA1").apply { init(SecretKeySpec(pw, "HmacSHA1")) }
        val out = ByteArrayOutputStream()
        var block = 1
        while (out.size() < len) {
            var u = mac.doFinal(salt + le(block.toLong(), 4).reversedArray())
            val t = u.copyOf()
            for (i in 1 until iter) { u = mac.doFinal(u); for (j in t.indices) t[j] = (t[j].toInt() xor u[j].toInt()).toByte() }
            out.write(t)
            block++
        }
        return out.toByteArray().copyOf(len)
    }

    /** AES-CTR as in the AE format: 128-bit little-endian counter starting at 1 */
    private fun ctr(data: ByteArray, key: ByteArray): ByteArray {
        val aes = Cipher.getInstance("AES/ECB/NoPadding").apply { init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES")) }
        val out = ByteArray(data.size)
        val counter = ByteArray(16)
        var n = 1L
        var i = 0
        while (i < data.size) {
            ByteBuffer.wrap(counter).order(ByteOrder.LITTLE_ENDIAN).putLong(0, n++)
            val ks = aes.doFinal(counter)
            val m = minOf(16, data.size - i)
            for (j in 0 until m) out[i + j] = (data[i + j].toInt() xor ks[j].toInt()).toByte()
            i += 16
        }
        return out
    }

    private fun deflate(data: ByteArray): ByteArray {
        val d = Deflater(Deflater.BEST_COMPRESSION, true)
        d.setInput(data); d.finish()
        val out = ByteArrayOutputStream()
        val buf = ByteArray(65536)
        while (!d.finished()) out.write(buf, 0, d.deflate(buf))
        d.end()
        return out.toByteArray()
    }

    private fun inflate(data: ByteArray, size: Int): ByteArray {
        val inf = Inflater(true)
        inf.setInput(data + byteArrayOf(0)) // nowrap needs one extra byte
        val out = ByteArray(size)
        var n = 0
        while (n < size && !inf.finished()) { val r = inf.inflate(out, n, size - n); if (r == 0 && inf.needsInput()) break; n += r }
        inf.end()
        if (n != size) throw ImportError("Backup is damaged (size)")
        return out
    }

    private fun dosTime(): Pair<Int, Int> {
        val t = java.time.LocalDateTime.now()
        return ((t.hour shl 11) or (t.minute shl 5) or (t.second / 2)) to (((t.year - 1980) shl 9) or (t.monthValue shl 5) or t.dayOfMonth)
    }

    private fun le(v: Long, n: Int) = ByteArray(n) { i -> (v shr (8 * i) and 0xFF).toByte() }
    private fun le(v: Int, n: Int) = le(v.toLong(), n)
    private fun u16(b: ByteArray, p: Int) = (b[p].toInt() and 0xFF) or ((b[p + 1].toInt() and 0xFF) shl 8)
    private fun u32(b: ByteArray, p: Int) = (u16(b, p).toLong()) or (u16(b, p + 2).toLong() shl 16)
}
