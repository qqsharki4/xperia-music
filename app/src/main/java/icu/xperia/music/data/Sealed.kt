package icu.xperia.music.data

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.SecureRandom
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Архив под паролем: AES-256-GCM, ключ из пароля через PBKDF2. Внутри zip, порезанный на куски.
 * У каждого куска свой номер и пометка «последний», поэтому подменить, переставить или обрезать файл незаметно нельзя. Без Android, чтобы проверять тестами.
 */
object Sealed {
    class WrongPassword : IOException("Неверный пароль или файл повреждён")
    class NotOurs : IOException("Это не файл полного переноса")

    private val MAGIC = "XMFULL1\n".encodeToByteArray()
    private const val PART = 1 shl 20
    private const val TAG = 16
    private const val ROUNDS = 310_000

    private fun key(password: String, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(password.toCharArray(), salt, ROUNDS, 256)
        return SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded, "AES")
    }

    private fun cipher(mode: Int, key: SecretKeySpec, number: Long, last: Boolean) = Cipher.getInstance("AES/GCM/NoPadding").apply {
        // Соль у каждого файла новая, значит и ключ новый, и номеров хватает, чтобы ни один не повторился
        init(mode, key, GCMParameterSpec(TAG * 8, ByteArray(12).also { b -> for (i in 0..7) b[11 - i] = (number ushr (8 * i)).toByte() }))
        updateAAD(byteArrayOf(if (last) 1 else 0))
    }

    private class Out(to: OutputStream, private val key: SecretKeySpec) : OutputStream() {
        private val to = DataOutputStream(to)
        private val part = ByteArray(PART)
        private var used = 0
        private var number = 0L
        private var closed = false

        private fun send(last: Boolean) {
            val sealed = cipher(Cipher.ENCRYPT_MODE, key, number++, last).doFinal(part, 0, used)
            to.writeInt(sealed.size); to.writeByte(if (last) 1 else 0); to.write(sealed)
            used = 0
        }

        override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)
        override fun write(b: ByteArray, off: Int, len: Int) {
            var at = off; var left = len
            while (left > 0) {
                if (used == PART) send(false)
                val n = minOf(left, PART - used)
                System.arraycopy(b, at, part, used, n)
                used += n; at += n; left -= n
            }
        }

        override fun close() { if (!closed) { closed = true; send(true); to.flush(); to.close() } }
    }

    private class In(from: InputStream, private val key: SecretKeySpec) : InputStream() {
        private val from = DataInputStream(from)
        private var part = ByteArray(0)
        private var at = 0
        private var number = 0L
        private var last = false

        private fun more(): Boolean {
            while (at == part.size) {
                if (last) return false
                try {
                    val size = from.readInt()
                    if (size !in TAG..PART + TAG) throw WrongPassword()
                    last = from.readByte().toInt() == 1
                    part = cipher(Cipher.DECRYPT_MODE, key, number++, last).doFinal(ByteArray(size).also(from::readFully))
                } catch (_: AEADBadTagException) { throw WrongPassword() } catch (_: EOFException) { throw IOException("Файл обрывается, он скачался или сохранился не целиком") }
                at = 0
            }
            return true
        }

        override fun read(): Int = if (more()) part[at++].toInt() and 255 else -1
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            if (!more()) return -1
            val n = minOf(len, part.size - at)
            System.arraycopy(part, at, b, off, n)
            at += n
            return n
        }
        override fun close() = from.close()
    }

    /** Складывает файлы из папки root. names: пути относительно неё. */
    fun pack(root: File, names: List<String>, password: String, to: OutputStream) {
        val salt = ByteArray(16).also(SecureRandom()::nextBytes)
        to.write(MAGIC); to.write(salt)
        ZipOutputStream(Out(to, key(password, salt))).use { zip ->
            names.forEach { name ->
                zip.putNextEntry(ZipEntry(name))
                File(root, name).inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }

    /** Распаковывает в пустую папку. allowed: какие верхние папки могут быть в архиве. */
    fun unpack(from: InputStream, password: String, root: File, allowed: Set<String>) {
        val head = ByteArray(MAGIC.size + 16)
        try { DataInputStream(from).readFully(head) } catch (_: EOFException) { throw NotOurs() }
        if (!head.copyOf(MAGIC.size).contentEquals(MAGIC)) throw NotOurs()
        val inside = In(from, key(password, head.copyOfRange(MAGIC.size, head.size)))
        val home = root.canonicalPath + File.separator
        ZipInputStream(inside).let { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                val file = File(root, e.name)
                if (!file.canonicalPath.startsWith(home) || e.name.substringBefore('/') !in allowed) throw IOException("В архиве чужой файл: ${e.name}")
                file.parentFile!!.mkdirs()
                file.outputStream().use { zip.copyTo(it) }
            }
        }
        // Хвост zip читать необязательно, но только так видно, что файл целый до самого конца
        val rest = ByteArray(8192)
        while (inside.read(rest) >= 0) Unit
    }
}
