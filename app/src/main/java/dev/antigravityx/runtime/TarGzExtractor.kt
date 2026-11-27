package dev.antigravityx.runtime

import android.system.Os
import android.system.OsConstants
import java.io.BufferedInputStream
import java.io.EOFException
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.util.zip.GZIPInputStream

object TarGzExtractor {
    private const val TAR_BLOCK_SIZE = 512
    private const val COPY_BUFFER_SIZE = 32 * 1024

    fun extract(
        archiveFile: File,
        destDir: File,
        stripComponents: Int = 0,
        onProgress: ((bytesRead: Long, totalBytes: Long, entryName: String) -> Unit)? = null,
    ) {
        require(archiveFile.exists() && archiveFile.isFile) {
            "Archive file does not exist: ${archiveFile.absolutePath}"
        }
        FileInputStream(archiveFile).use { fis ->
            extract(
                inputStream = fis,
                destDir = destDir,
                totalBytes = archiveFile.length(),
                stripComponents = stripComponents,
                onProgress = onProgress,
            )
        }
    }

    fun extract(
        inputStream: InputStream,
        destDir: File,
        totalBytes: Long = -1L,
        stripComponents: Int = 0,
        onProgress: ((bytesRead: Long, totalBytes: Long, entryName: String) -> Unit)? = null,
    ) {
        require(stripComponents >= 0) { "stripComponents must be >= 0" }
        if (!destDir.exists() && !destDir.mkdirs()) {
            throw IOException("Failed to create destination directory: ${destDir.absolutePath}")
        }
        val destCanonicalRoot = destDir.canonicalPath
        val countingStream = CountingInputStream(BufferedInputStream(inputStream, COPY_BUFFER_SIZE))
        val deferredDirModes = ArrayList<Pair<File, Int>>()
        val header = ByteArray(TAR_BLOCK_SIZE)
        val copyBuffer = ByteArray(COPY_BUFFER_SIZE)

        var gnuLongName: String? = null
        var gnuLongLink: String? = null
        var paxNextHeaders: Map<String, String> = emptyMap()
        var paxGlobalHeaders: Map<String, String> = emptyMap()

        GZIPInputStream(countingStream, COPY_BUFFER_SIZE).use { tarStream ->
            while (true) {
                val readHeader = readUpTo(tarStream, header, TAR_BLOCK_SIZE)
                if (readHeader == 0) break
                if (readHeader < TAR_BLOCK_SIZE) {
                    throw EOFException("Truncated tar header ($readHeader bytes)")
                }
                if (isZeroBlock(header)) {
                    break
                }

                val typeFlag = header[156].toInt().toChar()
                val size = parseTarSize(header)
                val mode = parseOctal(header, 100, 8) and 0xFFF

                val rawName = parseNameField(header)
                val rawLink = parseNullTerminatedString(header, 157, 100)

                when (typeFlag) {
                    'L' -> {
                        gnuLongName = readMetaPayload(tarStream, size).trimEnd('\u0000')
                        skipPadding(tarStream, size)
                        continue
                    }
                    'K' -> {
                        gnuLongLink = readMetaPayload(tarStream, size).trimEnd('\u0000')
                        skipPadding(tarStream, size)
                        continue
                    }
                    'x' -> {
                        paxNextHeaders = parsePaxRecords(readMetaPayload(tarStream, size))
                        skipPadding(tarStream, size)
                        continue
                    }
                    'g' -> {
                        paxGlobalHeaders = paxGlobalHeaders + parsePaxRecords(readMetaPayload(tarStream, size))
                        skipPadding(tarStream, size)
                        continue
                    }
                }

                val effectivePax = if (paxGlobalHeaders.isEmpty() && paxNextHeaders.isEmpty()) {
                    emptyMap()
                } else {
                    paxGlobalHeaders + paxNextHeaders
                }
                val entrySize = effectivePax["size"]?.toLongOrNull() ?: size
                val entryName = (effectivePax["path"] ?: gnuLongName ?: rawName)
                val linkTarget = (effectivePax["linkpath"] ?: gnuLongLink ?: rawLink)

                gnuLongName = null
                gnuLongLink = null
                paxNextHeaders = emptyMap()

                val cleanRelativePath = sanitizeRelativePath(entryName, stripComponents)
                if (cleanRelativePath == null) {
                    skipExact(tarStream, entrySize)
                    skipPadding(tarStream, entrySize)
                    continue
                }

                onProgress?.invoke(countingStream.bytesRead, totalBytes, cleanRelativePath)

                val outFile = File(destDir, cleanRelativePath)
                ensurePathWithinRoot(outFile, destCanonicalRoot, allowTerminalSymlink = typeFlag == '2')

                when (typeFlag) {
                    '5' -> {
                        if (isSymlink(outFile)) {
                            outFile.delete()
                        }
                        if (!outFile.exists() && !outFile.mkdirs()) {
                            throw IOException("Failed to create directory: ${outFile.absolutePath}")
                        }
                        // Ensure owner rwx while extracting children; apply strict mode after extraction.
                        safeChmod(outFile, mode or 0b111_000_000)
                        deferredDirModes.add(outFile to mode)
                        skipExact(tarStream, entrySize)
                    }
                    '2' -> {
                        ensureParentDirectory(outFile.parentFile, destCanonicalRoot)
                        if (outFile.exists() || isSymlink(outFile)) {
                            outFile.deleteRecursively()
                        }
                        safeSymlink(linkTarget, outFile)
                        skipExact(tarStream, entrySize)
                    }
                    '1' -> {
                        ensureParentDirectory(outFile.parentFile, destCanonicalRoot)
                        val cleanLinkPath = sanitizeRelativePath(linkTarget, stripComponents)
                            ?: throw IOException("Invalid hardlink target: $linkTarget")
                        val existingTarget = File(destDir, cleanLinkPath)
                        ensurePathWithinRoot(existingTarget, destCanonicalRoot, allowTerminalSymlink = false)
                        if (outFile.exists() || isSymlink(outFile)) {
                            outFile.deleteRecursively()
                        }
                        safeHardlink(existingTarget, outFile, mode)
                        skipExact(tarStream, entrySize)
                    }
                    '3', '4', '6', 'S' -> {
                        // Device nodes, FIFOs, and sparse metadata cannot be created unprivileged in PRoot;
                        // PRoot bind-mounts host /dev at runtime.
                        skipExact(tarStream, entrySize)
                    }
                    '0', '\u0000' -> {
                        ensureParentDirectory(outFile.parentFile, destCanonicalRoot)
                        if (outFile.exists() || isSymlink(outFile)) {
                            outFile.deleteRecursively()
                        }
                        FileOutputStream(outFile).use { out ->
                            copyExact(tarStream, out, entrySize, copyBuffer)
                        }
                        safeChmod(outFile, mode)
                    }
                    else -> {
                        skipExact(tarStream, entrySize)
                    }
                }

                skipPadding(tarStream, entrySize)
            }
        }

        // Apply exact directory permissions deepest-first (e.g. sticky bit 01777 on /tmp or read-only dirs).
        for (i in deferredDirModes.indices.reversed()) {
            val (dir, mode) = deferredDirModes[i]
            if (dir.exists() && dir.isDirectory && mode != 0) {
                safeChmod(dir, mode)
            }
        }
        onProgress?.invoke(totalBytes.coerceAtLeast(countingStream.bytesRead), totalBytes, "")
    }

    internal fun sanitizeRelativePath(rawPath: String, stripComponents: Int = 0): String? {
        if (rawPath.indexOf('\u0000') >= 0) {
            throw IOException("Invalid null byte in tar entry path")
        }
        val normalized = rawPath.replace('\\', '/').trimEnd('/')
        val rawSegments = normalized.split('/')
        val segments = ArrayList<String>(rawSegments.size)
        for (seg in rawSegments) {
            if (seg.isEmpty() || seg == ".") continue
            if (seg == "..") {
                throw IOException("Path traversal detected in tar entry: $rawPath")
            }
            segments.add(seg)
        }
        if (segments.size <= stripComponents) return null
        return segments.subList(stripComponents, segments.size).joinToString("/")
    }

    private fun ensureParentDirectory(parent: File?, destCanonicalRoot: String) {
        if (parent == null) return
        ensureNearestAncestorInsideRoot(parent, destCanonicalRoot)
        if (!parent.exists() && !parent.mkdirs()) {
            throw IOException("Failed to create parent directory: ${parent.absolutePath}")
        }
        val parentCanonical = parent.canonicalPath
        if (!isInsideRoot(parentCanonical, destCanonicalRoot)) {
            throw IOException("Path traversal blocked outside extraction root: $parentCanonical")
        }
    }

    private fun ensurePathWithinRoot(
        targetFile: File,
        destCanonicalRoot: String,
        allowTerminalSymlink: Boolean,
    ) {
        ensureNearestAncestorInsideRoot(targetFile.parentFile, destCanonicalRoot)
        if (!allowTerminalSymlink && targetFile.exists()) {
            val targetCanonical = targetFile.canonicalPath
            if (!isInsideRoot(targetCanonical, destCanonicalRoot)) {
                throw IOException("Path traversal blocked outside extraction root: $targetCanonical")
            }
        }
    }

    private fun ensureNearestAncestorInsideRoot(dir: File?, destCanonicalRoot: String) {
        var ancestor = dir
        while (ancestor != null && !ancestor.exists()) {
            ancestor = ancestor.parentFile
        }
        if (ancestor != null) {
            val ancestorCanonical = ancestor.canonicalPath
            if (!isInsideRoot(ancestorCanonical, destCanonicalRoot)) {
                throw IOException("Path traversal blocked outside extraction root: $ancestorCanonical")
            }
        }
    }

    private fun isInsideRoot(canonicalPath: String, canonicalRoot: String): Boolean {
        return canonicalPath == canonicalRoot || canonicalPath.startsWith("$canonicalRoot${File.separator}")
    }

    private fun isSymlink(file: File): Boolean = runCatching {
        OsConstants.S_ISLNK(Os.lstat(file.absolutePath).st_mode)
    }.getOrDefault(false)

    private fun safeChmod(file: File, mode: Int) {
        if (mode <= 0) return
        runCatching { Os.chmod(file.absolutePath, mode) }
    }

    private fun safeSymlink(target: String, linkFile: File) {
        Os.symlink(target, linkFile.absolutePath)
    }

    private fun safeHardlink(existingTarget: File, newLink: File, mode: Int) {
        try {
            Os.link(existingTarget.absolutePath, newLink.absolutePath)
            return
        } catch (_: Throwable) {
            // Android untrusted_app SELinux policy blocks link(2) on app_data_file; fall back below.
        }
        val linkParent = newLink.parentFile
        if ((existingTarget.exists() || isSymlink(existingTarget)) && linkParent != null) {
            val relTarget = computeRelativeSymlinkTarget(linkParent, existingTarget)
            val linked = runCatching {
                Os.symlink(relTarget, newLink.absolutePath)
            }.isSuccess
            if (linked) return
        }
        if (existingTarget.exists() && existingTarget.isFile) {
            existingTarget.copyTo(newLink, overwrite = true)
            safeChmod(newLink, if (mode > 0) mode else 0b111_101_101)
        } else {
            throw IOException("Failed to create hardlink from ${existingTarget.absolutePath} to ${newLink.absolutePath}")
        }
    }

    internal fun computeRelativeSymlinkTarget(linkParentDir: File, targetFile: File): String {
        val fromParts = linkParentDir.toPath().normalize().toString()
            .split('/').filter { it.isNotEmpty() }
        val toParts = targetFile.toPath().normalize().toString()
            .split('/').filter { it.isNotEmpty() }
        var common = 0
        val minLen = minOf(fromParts.size, toParts.size)
        while (common < minLen && fromParts[common] == toParts[common]) {
            common++
        }
        val upCount = fromParts.size - common
        val result = ArrayList<String>(upCount + (toParts.size - common))
        repeat(upCount) { result.add("..") }
        for (i in common until toParts.size) {
            result.add(toParts[i])
        }
        return if (result.isEmpty()) "." else result.joinToString("/")
    }

    private fun parseNameField(header: ByteArray): String {
        val name = parseNullTerminatedString(header, 0, 100)
        val prefix = parseNullTerminatedString(header, 345, 155)
        return if (prefix.isNotEmpty()) "$prefix/$name" else name
    }

    private fun parseNullTerminatedString(buffer: ByteArray, offset: Int, maxLen: Int): String {
        var end = offset
        val limit = (offset + maxLen).coerceAtMost(buffer.size)
        while (end < limit && buffer[end] != 0.toByte()) {
            end++
        }
        return String(buffer, offset, end - offset, StandardCharsets.UTF_8)
    }

    private fun parseOctal(buffer: ByteArray, offset: Int, length: Int): Int {
        var value = 0
        val end = offset + length
        var i = offset
        while (i < end && (buffer[i] == ' '.code.toByte() || buffer[i] == 0.toByte())) {
            i++
        }
        while (i < end) {
            val b = buffer[i]
            if (b == 0.toByte() || b == ' '.code.toByte()) break
            if (b in '0'.code.toByte()..'7'.code.toByte()) {
                value = (value shl 3) or (b - '0'.code.toByte())
            }
            i++
        }
        return value
    }

    private fun parseTarSize(header: ByteArray): Long {
        val first = header[124].toInt() and 0xFF
        // GNU base-256 extension when MSB is set
        if ((first and 0x80) != 0) {
            var value = (first and 0x7F).toLong()
            for (i in 125 until 136) {
                value = (value shl 8) or (header[i].toInt() and 0xFF).toLong()
            }
            return value
        }
        var value = 0L
        var i = 124
        while (i < 136 && (header[i] == ' '.code.toByte() || header[i] == 0.toByte())) {
            i++
        }
        while (i < 136) {
            val b = header[i]
            if (b == 0.toByte() || b == ' '.code.toByte()) break
            if (b in '0'.code.toByte()..'7'.code.toByte()) {
                value = (value shl 3) + (b - '0'.code.toByte())
            }
            i++
        }
        return value
    }

    private fun readMetaPayload(input: InputStream, size: Long): String {
        if (size <= 0L) return ""
        if (size > 8 * 1024 * 1024L) {
            throw IOException("Tar metadata entry too large: $size")
        }
        val bytes = ByteArray(size.toInt())
        val read = readUpTo(input, bytes, bytes.size)
        if (read < bytes.size) {
            throw EOFException("Truncated tar metadata entry")
        }
        return String(bytes, StandardCharsets.UTF_8)
    }

    internal fun parsePaxRecords(payload: String): Map<String, String> {
        if (payload.isEmpty()) return emptyMap()
        val bytes = payload.toByteArray(StandardCharsets.UTF_8)
        val result = LinkedHashMap<String, String>()
        var pos = 0
        while (pos < bytes.size) {
            val spaceIdx = findByte(bytes, pos, ' '.code.toByte())
            if (spaceIdx <= pos) break
            val recordLen = String(bytes, pos, spaceIdx - pos, StandardCharsets.UTF_8).toIntOrNull() ?: break
            if (recordLen <= 0 || pos + recordLen > bytes.size) break
            val recordEnd = pos + recordLen
            val eqIdx = findByte(bytes, spaceIdx + 1, '='.code.toByte(), recordEnd)
            if (eqIdx > spaceIdx + 1) {
                val key = String(bytes, spaceIdx + 1, eqIdx - (spaceIdx + 1), StandardCharsets.UTF_8)
                val valEnd = if (bytes[recordEnd - 1] == '\n'.code.toByte()) recordEnd - 1 else recordEnd
                val value = String(bytes, eqIdx + 1, (valEnd - (eqIdx + 1)).coerceAtLeast(0), StandardCharsets.UTF_8)
                result[key] = value
            }
            pos = recordEnd
        }
        return result
    }

    private fun findByte(bytes: ByteArray, start: Int, target: Byte, end: Int = bytes.size): Int {
        for (i in start until end) {
            if (bytes[i] == target) return i
        }
        return -1
    }

    private fun isZeroBlock(block: ByteArray): Boolean {
        for (b in block) {
            if (b != 0.toByte()) return false
        }
        return true
    }

    private fun readUpTo(input: InputStream, buffer: ByteArray, length: Int): Int {
        var total = 0
        while (total < length) {
            val n = input.read(buffer, total, length - total)
            if (n < 0) break
            total += n
        }
        return total
    }

    private fun copyExact(input: InputStream, output: FileOutputStream, size: Long, buffer: ByteArray) {
        var remaining = size
        while (remaining > 0L) {
            val toRead = remaining.coerceAtMost(buffer.size.toLong()).toInt()
            val n = input.read(buffer, 0, toRead)
            if (n < 0) throw EOFException("Unexpected EOF while extracting tar file")
            output.write(buffer, 0, n)
            remaining -= n
        }
    }

    private fun skipExact(input: InputStream, size: Long) {
        var remaining = size
        val scratch = ByteArray(4096)
        while (remaining > 0L) {
            val skipped = input.skip(remaining)
            if (skipped > 0L) {
                remaining -= skipped
            } else {
                val n = input.read(scratch, 0, remaining.coerceAtMost(scratch.size.toLong()).toInt())
                if (n < 0) throw EOFException("Unexpected EOF while skipping tar entry")
                remaining -= n
            }
        }
    }

    private fun skipPadding(input: InputStream, size: Long) {
        val rem = (size % TAR_BLOCK_SIZE).toInt()
        if (rem != 0) {
            skipExact(input, (TAR_BLOCK_SIZE - rem).toLong())
        }
    }

    private class CountingInputStream(private val delegate: InputStream) : InputStream() {
        @Volatile
        var bytesRead: Long = 0L
            private set

        override fun read(): Int {
            val b = delegate.read()
            if (b >= 0) bytesRead++
            return b
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val n = delegate.read(b, off, len)
            if (n > 0) bytesRead += n
            return n
        }

        override fun close() {
            delegate.close()
        }
    }
}
