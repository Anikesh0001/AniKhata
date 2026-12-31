package com.anikesh.anikhata.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

object Crypto {
    private const val ALIAS = "anikhata.aadhaar"
    private const val GCM = "AES/GCM/NoPadding"
    private val random = SecureRandom()

    /** The phone's own key store. Replaced in tests, which have none. */
    var fieldKey: () -> SecretKey = {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey) ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256).build(),
            )
            generateKey()
        }
    }

    fun encrypt(text: String): String {
        if (text.isEmpty()) return ""
        val c = Cipher.getInstance(GCM).apply { init(Cipher.ENCRYPT_MODE, fieldKey()) }
        return Base64.encodeToString(c.iv + c.doFinal(text.toByteArray()), Base64.NO_WRAP)
    }

    fun decrypt(enc: String): String {
        if (enc.isEmpty()) return ""
        val raw = Base64.decode(enc, Base64.NO_WRAP)
        val c = Cipher.getInstance(GCM).apply { init(Cipher.DECRYPT_MODE, fieldKey(), GCMParameterSpec(128, raw, 0, 12)) }
        return String(c.doFinal(raw, 12, raw.size - 12))
    }

    private fun derive(secret: String, salt: ByteArray, iterations: Int): ByteArray =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(secret.toCharArray(), salt, iterations, 256)).encoded

    fun hashPin(pin: String): String {
        val salt = ByteArray(16).also(random::nextBytes)
        return Base64.encodeToString(salt + derive(pin, salt, PIN_ROUNDS), Base64.NO_WRAP)
    }

    fun checkPin(pin: String, stored: String): Boolean {
        val raw = Base64.decode(stored, Base64.NO_WRAP)
        return MessageDigest.isEqual(derive(pin, raw.copyOf(16), PIN_ROUNDS), raw.copyOfRange(16, raw.size))
    }

    private const val PIN_ROUNDS = 60_000
    private const val FILE_ROUNDS = 210_000
    private const val CHUNK = 256 * 1024
    private val MAGIC = "AKB1".toByteArray()

    class WrongPassword : IOException("Wrong password, or the file is damaged")
    class NotABackup : IOException("This is not an AniKhata backup file")

    private fun chunkCipher(mode: Int, key: ByteArray, prefix: ByteArray, n: Int, last: Boolean) = Cipher.getInstance(GCM).apply {
        val nonce = prefix + byteArrayOf((n ushr 24).toByte(), (n ushr 16).toByte(), (n ushr 8).toByte(), n.toByte())
        init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
        updateAAD(byteArrayOf(if (last) 1 else 0))
    }

    /**
     * Encrypts in chunks, so a backup full of photos never has to fit in memory.
     * Chunks are numbered and the last one is marked: a file that was cut short,
     * reordered or changed fails to open instead of restoring half a book.
     */
    fun encryptTo(out: OutputStream, password: String): OutputStream {
        val salt = ByteArray(16).also(random::nextBytes)
        val prefix = ByteArray(8).also(random::nextBytes)
        val key = derive(password, salt, FILE_ROUNDS)
        val data = DataOutputStream(out)
        data.write(MAGIC); data.write(salt); data.writeInt(FILE_ROUNDS); data.write(prefix)
        return object : OutputStream() {
            private val buf = ByteArray(CHUNK)
            private var len = 0
            private var n = 0
            private var done = false
            override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)
            override fun write(b: ByteArray, off: Int, count: Int) {
                var o = off
                var left = count
                while (left > 0) {
                    if (len == CHUNK) emit(false)
                    val take = minOf(left, CHUNK - len)
                    b.copyInto(buf, len, o, o + take)
                    len += take; o += take; left -= take
                }
            }
            private fun emit(last: Boolean) {
                val sealed = chunkCipher(Cipher.ENCRYPT_MODE, key, prefix, n++, last).doFinal(buf, 0, len)
                data.writeByte(if (last) 1 else 0); data.writeInt(sealed.size); data.write(sealed)
                len = 0
            }
            override fun close() {
                if (done) return
                done = true
                emit(true); data.flush(); data.close()
            }
        }
    }

    fun decryptFrom(input: InputStream, password: String): InputStream {
        val data = DataInputStream(input)
        val magic = ByteArray(4)
        val salt = ByteArray(16)
        val prefix = ByteArray(8)
        val rounds: Int
        try {
            data.readFully(magic)
            if (!magic.contentEquals(MAGIC)) throw NotABackup()
            data.readFully(salt); rounds = data.readInt(); data.readFully(prefix)
        } catch (e: EOFException) { throw NotABackup() }
        if (rounds !in 1..5_000_000) throw NotABackup()
        val key = derive(password, salt, rounds)
        return object : InputStream() {
            private var buf = ByteArray(0)
            private var pos = 0
            private var n = 0
            private var last = false
            private fun fill(): Boolean {
                while (pos == buf.size) {
                    if (last) return false
                    try {
                        last = data.readByte().toInt() == 1
                        val size = data.readInt()
                        if (size !in 16..CHUNK + 16) throw WrongPassword()
                        val sealed = ByteArray(size).also(data::readFully)
                        buf = chunkCipher(Cipher.DECRYPT_MODE, key, prefix, n++, last).doFinal(sealed)
                        pos = 0
                    } catch (e: GeneralSecurityException) { throw WrongPassword() } catch (e: EOFException) { throw WrongPassword() }
                }
                return true
            }
            override fun read(): Int = if (fill()) buf[pos++].toInt() and 0xff else -1
            override fun read(b: ByteArray, off: Int, count: Int): Int {
                if (count == 0) return 0
                if (!fill()) return -1
                val take = minOf(count, buf.size - pos)
                buf.copyInto(b, off, pos, pos + take)
                pos += take
                return take
            }
            override fun close() = data.close()
        }
    }
}
