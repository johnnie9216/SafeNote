package io.github.safenote.data

import android.content.Context
import android.os.Environment
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class Note(
    val file: File,
    val title: String,
    val modified: Long,
    val encrypted: Boolean,
    val preview: String,
)

/** 匯入結果統計 */
class ImportResult {
    var added = 0
    var renamed = 0
    var skipped = 0
    override fun toString(): String = buildString {
        append("匯入 $added 篇")
        if (renamed > 0) append("（其中 $renamed 篇因同名而自動改名）")
        if (skipped > 0) append("，略過 $skipped 篇完全相同的筆記")
    }
}

/**
 * 筆記存放位置：手機的 Documents/SafeNote/（公開資料夾，解除安裝 App 也不會被刪除）
 *   標題.txt   一般筆記（純文字，任何編輯器都能開）
 *   標題.hcke  加密筆記（硬碟上只有密文）
 *   .backup/   每篇保留最近 10 個舊版本
 *   .trash/    回收桶（資料救援）
 */
class NoteRepository(val root: File) {
    init { root.mkdirs() }
    private val backupDir = File(root, ".backup").apply { mkdirs() }
    private val trashDir = File(root, ".trash").apply { mkdirs() }

    fun list(): List<Note> = notesIn(root)
    fun listTrash(): List<Note> = notesIn(trashDir)

    private fun notesIn(dir: File): List<Note> = (dir.listFiles() ?: emptyArray())
        .filter { it.isFile && (it.extension == EXT_PLAIN || it.extension == EXT_ENC) }
        .map { f ->
            val enc = f.extension == EXT_ENC
            val preview = if (enc) "" else runCatching {
                f.bufferedReader().useLines { lines -> lines.firstOrNull { it.isNotBlank() }?.trim()?.take(60) ?: "" }
            }.getOrDefault("")
            Note(f, f.nameWithoutExtension, f.lastModified(), enc, preview)
        }

    /** 搜尋標題；一般筆記也搜尋內文（加密筆記只搜尋標題）。簡繁互通、不分大小寫。 */
    fun matches(note: Note, query: String): Boolean {
        if (query.isBlank()) return true
        if (TextSearch.contains(note.title, query)) return true
        if (note.encrypted) return false
        return runCatching { TextSearch.contains(note.file.readText(), query) }.getOrDefault(false)
    }

    fun readPlain(file: File): String = file.readText()

    /** 儲存；回傳實際檔案（改標題、加密/解密時檔名會變） */
    fun save(current: File?, title: String, content: String, key: NoteKey?): File {
        val base = sanitize(title).ifBlank { defaultTitle() }
        val ext = if (key != null) EXT_ENC else EXT_PLAIN
        val same = File(root, "$base.$ext")
        val target = if (current != null && current.nameWithoutExtension == base && (!same.exists() || same == current)) {
            same
        } else {
            uniqueFile(root, base, ext)
        }
        val goingEncrypted = key != null && current?.extension == EXT_PLAIN

        // 從明文轉成加密時，不備份明文，避免明文殘留
        if (current != null && current.exists() && !goingEncrypted) backup(current)

        val bytes = if (key != null) NoteCrypto.encrypt(content, key) else content.toByteArray(Charsets.UTF_8)
        atomicWrite(target, bytes)
        if (current != null && current != target) current.delete()
        if (goingEncrypted && current != null) purgeBackups(current.nameWithoutExtension, EXT_PLAIN)
        return target
    }

    // ---- 舊版本備份 ----
    fun backupsOf(title: String): List<File> = (backupDir.listFiles() ?: emptyArray())
        .filter { it.isFile && it.name.substringBeforeLast('@') == title }
        .sortedByDescending { it.name.substringAfterLast('@') }

    fun readBackup(file: File, key: NoteKey?): String =
        if (file.extension == EXT_ENC) NoteCrypto.decrypt(file.readBytes(), key ?: throw WrongPasswordException())
        else file.readText()

    fun purgeBackups(title: String, ext: String? = null) {
        backupsOf(title).filter { ext == null || it.extension == ext }.forEach { it.delete() }
    }

    private fun backup(file: File) {
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date(file.lastModified()))
        file.copyTo(File(backupDir, "${file.nameWithoutExtension}@$stamp.${file.extension}"), overwrite = true)
        backupsOf(file.nameWithoutExtension).drop(MAX_BACKUPS).forEach { it.delete() }
    }

    // ---- 回收桶 ----
    fun moveToTrash(file: File) {
        file.renameTo(uniqueFile(trashDir, file.nameWithoutExtension, file.extension))
    }

    fun restore(file: File) {
        file.renameTo(uniqueFile(root, file.nameWithoutExtension, file.extension))
    }

    fun deleteForever(file: File) {
        purgeBackups(file.nameWithoutExtension)
        file.delete()
    }

    fun emptyTrash() {
        trashDir.listFiles()?.forEach { deleteForever(it) }
    }

    // ---- 匯出 / 匯入（換機用） ----

    /**
     * 把所有筆記、歷史版本、回收桶打包成一個 zip。
     * 加密筆記以原本的密文放進 zip，換機後用同一組密碼即可開啟。
     * 回傳打包的筆記篇數（不含備份與回收桶）。
     */
    fun exportZip(out: OutputStream): Int {
        var count = 0
        ZipOutputStream(BufferedOutputStream(out)).use { zip ->
            zip.putNextEntry(ZipEntry(ZIP_MARKER))
            zip.write("SafeNote backup v1\n".toByteArray())
            zip.closeEntry()
            fun addDir(dir: File, prefix: String) {
                dir.listFiles()?.filter { it.isFile && isNoteName(it.name) }?.forEach { f ->
                    zip.putNextEntry(ZipEntry("$prefix/${f.name}").apply { time = f.lastModified() })
                    f.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                    if (dir == root) count++
                }
            }
            addDir(root, "notes")
            addDir(backupDir, "backup")
            addDir(trashDir, "trash")
        }
        return count
    }

    /** 匯入本 App 匯出的 zip，或任何含 .txt / .hcke 的 zip */
    fun importZip(input: InputStream, result: ImportResult) {
        ZipInputStream(BufferedInputStream(input)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (!entry.isDirectory) {
                    val name = File(entry.name).name // 只取檔名，防止 zip 內路徑跳出資料夾
                    val dir = when (entry.name.substringBefore('/', "")) {
                        "backup" -> backupDir
                        "trash" -> trashDir
                        else -> root
                    }
                    if (name != ZIP_MARKER) {
                        importBytes(dir, name, zip.readBytes(), entry.time, result, count = dir == root)
                    }
                }
                zip.closeEntry()
            }
        }
    }

    /** 匯入單一 .txt 或 .hcke 檔 */
    fun importSingle(name: String, bytes: ByteArray, result: ImportResult) {
        importBytes(root, name, bytes, System.currentTimeMillis(), result, count = true)
    }

    private fun importBytes(dir: File, name: String, bytes: ByteArray, time: Long, r: ImportResult, count: Boolean) {
        val lower = name.lowercase()
        // 以內容判斷是否為加密檔（檔名被改成 .bin 之類也能認得）
        val ext = when {
            NoteCrypto.isEncrypted(bytes) -> EXT_ENC
            lower.endsWith(".$EXT_PLAIN") -> EXT_PLAIN
            else -> { if (count) r.skipped++; return }
        }
        var baseName = name
        listOf(".bin", ".$EXT_PLAIN", ".$EXT_ENC").forEach { suffix ->
            if (baseName.lowercase().endsWith(suffix)) baseName = baseName.dropLast(suffix.length)
        }
        val base = sanitize(baseName).ifBlank { defaultTitle() }
        val existing = File(dir, "$base.$ext")
        if (existing.exists() && existing.readBytes().contentEquals(bytes)) {
            if (count) r.skipped++
            return
        }
        val target = uniqueFile(dir, base, ext)
        target.writeBytes(bytes)
        if (time > 0) target.setLastModified(time)
        if (count) {
            r.added++
            if (target.nameWithoutExtension != base) r.renamed++
        }
    }

    // ---- 從舊位置搬家 ----

    /**
     * 把舊版存在 App 私有資料夾（解除安裝會被刪）的筆記搬到新位置。
     * 同名但內容不同的會自動改名，不會覆蓋；完全相同的直接刪掉舊的。
     * 回傳搬過來的筆記篇數。
     */
    fun migrateFrom(oldRoot: File): Int {
        if (!oldRoot.isDirectory || oldRoot.canonicalPath == root.canonicalPath) return 0
        var moved = 0
        listOf(oldRoot to root, File(oldRoot, ".backup") to backupDir, File(oldRoot, ".trash") to trashDir)
            .forEach { (from, to) ->
                from.listFiles()?.filter { it.isFile && isNoteName(it.name) }?.forEach { f ->
                    val same = File(to, f.name)
                    if (same.exists() && same.readBytes().contentEquals(f.readBytes())) {
                        f.delete()
                    } else {
                        val target = if (to == backupDir) same else uniqueFile(to, f.nameWithoutExtension, f.extension)
                        f.copyTo(target, overwrite = true)
                        target.setLastModified(f.lastModified())
                        f.delete()
                        if (to == root) moved++
                    }
                }
            }
        oldRoot.deleteRecursively()
        return moved
    }

    // ---- 工具 ----
    private fun uniqueFile(dir: File, base: String, ext: String): File {
        var name = base
        var i = 2
        while (File(dir, "$name.$EXT_PLAIN").exists() || File(dir, "$name.$EXT_ENC").exists()) {
            name = "$base ($i)"
            i++
        }
        return File(dir, "$name.$ext")
    }

    private fun atomicWrite(target: File, bytes: ByteArray) {
        val tmp = File(target.parentFile, ".${target.name}.tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(target)) {
            target.writeBytes(bytes)
            tmp.delete()
        }
    }

    companion object {
        const val EXT_PLAIN = "txt"
        const val EXT_ENC = "hcke"
        const val MAX_BACKUPS = 10

        /** 正式存放位置：Documents/SafeNote */
        fun publicRoot(): File =
            File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS), "SafeNote")

        /** v0.3.0 以前的存放位置（App 私有，解除安裝會被刪） */
        fun legacyRoot(context: Context): File =
            File(context.getExternalFilesDir(null) ?: context.filesDir, "notes")
        private const val ZIP_MARKER = "SAFENOTE_BACKUP"

        fun isNoteName(name: String): Boolean {
            val ext = name.substringAfterLast('.', "").lowercase()
            return ext == EXT_PLAIN || ext == EXT_ENC
        }

        fun sanitize(title: String): String =
            title.replace(Regex("[\\\\/:*?\"<>|\\r\\n]"), "_").trim().take(80)

        fun defaultTitle(): String =
            SimpleDateFormat("yyyy-MM-dd HH.mm", Locale.US).format(Date())
    }
}
