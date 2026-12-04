package moe.nnka.nethunter.runtime

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import moe.nnka.nethunter.NnkaConstant
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

object SingletonKaliDownloader {

    private const val URL_ROOTFS =
        "https://kali.download/nethunter-images/current/rootfs/kali-nethunter-rootfs-minimal-arm64.tar.xz"

    private const val URL_SHA256SUMS =
        "https://kali.download/nethunter-images/current/rootfs/SHA256SUMS"

    private const val BUFFER_SIZE     = 64 * 1024
    private const val CONNECT_TIMEOUT = 30_000
    private const val READ_TIMEOUT    = 30_000

    /**
     * Downloads the Kali NetHunter rootfs image to the local storage.
     *
     * This function performs the following steps:
     * 1. Checks if the file already exists and verifies its SHA-256 checksum.
     * 2. Supports resumable downloads by checking for an existing `.part` file and using HTTP Range headers.
     * 3. Fetches the expected SHA-256 hash from the official repository.
     * 4. Downloads the file while reporting progress via the [onProgress] callback.
     * 5. Verifies the integrity of the downloaded file using SHA-256.
     * 6. Finalizes the file by renaming it to the target destination.
     *
     */
    suspend fun downloadRootfs(
        onProgress: (downloaded: Long, total: Long) -> Unit = { _, _ -> }
    ): File = withContext(Dispatchers.IO) {

        val fileName = URL_ROOTFS.substringAfterLast('/')
        val destDir  = File(NnkaConstant.PACKAGE_PATH).apply { if (!exists()) mkdirs() }
        val destFile = File(destDir, fileName)
        val partFile = File(destDir, "$fileName.part")

        val expectedHash = fetchExpectedHash(fileName)

        if (destFile.exists() && destFile.length() > 0L) {
            if (sha256(destFile).equals(expectedHash, ignoreCase = true)) {
                onProgress(destFile.length(), destFile.length())
                return@withContext destFile
            }
            destFile.delete()
        }

        var existingBytes = if (partFile.exists()) partFile.length() else 0L

        val conn = (URL(URL_ROOTFS).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = CONNECT_TIMEOUT
            readTimeout    = READ_TIMEOUT
            setRequestProperty("User-Agent", "NnkaDownloader/1.0")
            if (existingBytes > 0L) {
                setRequestProperty("Range", "bytes=$existingBytes-")
            }
        }
        conn.connect()

        val code = conn.responseCode
        val resumeSupported = code == HttpURLConnection.HTTP_PARTIAL

        if (code != HttpURLConnection.HTTP_OK && !resumeSupported) {
            conn.disconnect()
            throw IOException("$code $URL_ROOTFS")
        }

        if (!resumeSupported && existingBytes > 0L) {
            partFile.delete()
            existingBytes = 0L
        }

        val contentLength = conn.contentLengthLong
        val total = if (resumeSupported) existingBytes + contentLength else contentLength

        try {
            conn.inputStream.use { input ->
                FileOutputStream(partFile, resumeSupported && existingBytes > 0L).use { output ->
                    val buf = ByteArray(BUFFER_SIZE)
                    var downloaded = existingBytes
                    var read: Int
                    while (input.read(buf).also { read = it } != -1) {
                        coroutineContext.ensureActive()
                        output.write(buf, 0, read)
                        downloaded += read
                        onProgress(downloaded, total)
                    }
                }
            }
        } finally {
            conn.disconnect()
        }

        if (total > 0L && partFile.length() != total) {
            throw IOException("Size Invalid: ${partFile.length()} != $total")
        }

        val actualHash = sha256(partFile)
        if (!actualHash.equals(expectedHash, ignoreCase = true)) {
            partFile.delete()
            throw IOException("Checksum Invalid: $actualHash != $expectedHash")
        }

        if (!partFile.renameTo(destFile)) {
            partFile.copyTo(destFile, overwrite = true)
            partFile.delete()
        }
        onProgress(destFile.length(), destFile.length())
        destFile
    }

    /**
     * Fetches the expected SHA-256 hash for a specific file from the remote SHA256SUMS file.
     *
     * This function connects to the URL defined by [URL_SHA256SUMS], parses the content line by line,
     * and looks for a match corresponding to the provided [fileName].
     *
     * @param fileName The name of the file whose checksum needs to be retrieved.
     * @return The SHA-256 hash string associated with the file.
     * @throws IOException If the HTTP request fails, or if the checksum for the specified file
     * is not found in the remote manifest.
     */
    private fun fetchExpectedHash(fileName: String): String {
        val conn = (URL(URL_SHA256SUMS).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = CONNECT_TIMEOUT
            readTimeout    = READ_TIMEOUT
            setRequestProperty("User-Agent", "NnkaDownloader/1.0")
        }
        try {
            val code = conn.responseCode
            if (code != HttpURLConnection.HTTP_OK) {
                throw IOException("$code $URL_SHA256SUMS")
            }
            conn.inputStream.bufferedReader(Charsets.UTF_8).useLines { lines ->
                lines.forEach { line ->
                    val parts = line.trim().split(Regex("\\s+"), limit = 2)
                    if (parts.size == 2 && parts[1].trim() == fileName) {
                        return parts[0]
                    }
                }
            }
            throw IOException("Checksum $fileName not found")
        } finally {
            conn.disconnect()
        }
    }

    private fun sha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { ins ->
            val buf = ByteArray(BUFFER_SIZE)
            var n: Int
            while (ins.read(buf).also { n = it } != -1) md.update(buf, 0, n)
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}