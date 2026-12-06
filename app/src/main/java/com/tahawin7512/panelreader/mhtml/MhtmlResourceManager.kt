
package com.tahawin7512.panelreader.mhtml

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID

class MhtmlResourceManager(
    context: Context
) {

    private val appContext = context.applicationContext

    private val resourceDirectory: File =
        File(appContext.cacheDir, "mhtml_resources")

    private var currentDirectory: File? = null

    private val resourceMap =
        mutableMapOf<String, File>()

    @Synchronized
    fun prepare(document: MhtmlDocument): File {

        cleanupCurrent()

        if (!resourceDirectory.exists() &&
            !resourceDirectory.mkdirs()
        ) {
            throw IOException(
                "Could not create MHTML resource directory."
            )
        }

        val directory = File(
            resourceDirectory,
            "document_${UUID.randomUUID()}"
        )

        if (!directory.mkdirs()) {
            throw IOException(
                "Could not create document resource directory."
            )
        }

        currentDirectory = directory
        resourceMap.clear()

        try {
            document.parts.forEach { part ->

                if (part === document.mainPart) {
                    return@forEach
                }

                val file = writeResource(
                    directory,
                    part
                )

                registerAliases(part, file)
            }
        } catch (error: Exception) {
            deleteRecursivelySafely(directory)
            currentDirectory = null
            resourceMap.clear()
            throw error
        }

        return directory
    }

    private fun writeResource(
        directory: File,
        part: MhtmlPart
    ): File {

        val extension = extensionFor(part.contentType)
        val identifier = stableIdentifier(part)

        val file = File(
            directory,
            "$identifier.$extension"
        )

        file.outputStream().use { output ->
            output.write(part.data)
            output.flush()
        }

        return file
    }

    private fun registerAliases(
        part: MhtmlPart,
        file: File
    ) {

        // Generated filename
        registerAlias(file.name, file)

        // Absolute file path
        registerAlias(file.absolutePath, file)

        // Content-ID aliases
        part.contentId?.let { contentId ->

            val normalized = normalizeContentId(contentId)

            if (normalized.isNotBlank()) {
                registerAlias(normalized, file)
                registerAlias("cid:$normalized", file)
                registerAlias("cid:<$normalized>", file)
            }
        }

        // Content-Location aliases
        part.contentLocation?.let { location ->

            val normalized = normalizeLocation(location)

            if (normalized.isNotBlank()) {
                registerAlias(normalized, file)

                val uri = try {
                    Uri.parse(location)
                } catch (_: Exception) {
                    null
                }

                val path = uri?.lastPathSegment

                if (!path.isNullOrBlank()) {
                    registerAlias(path, file)
                }
            }
        }
    }

    private fun registerAlias(
        alias: String,
        file: File
    ) {

        val normalized = normalizeReference(alias)

        if (normalized.isNotBlank()) {
            resourceMap[normalized] = file
        }
    }

    @Synchronized
    fun resolve(reference: String): File? {

        val value = reference.trim()

        if (value.isBlank()) {
            return null
        }

        val normalized = normalizeReference(value)

        resourceMap[normalized]?.let {
            if (it.exists()) return it
        }

        // Try resolving URL path without query or fragment.
        val path = try {
            Uri.parse(value).path
        } catch (_: Exception) {
            null
        }

        if (!path.isNullOrBlank()) {
            val normalizedPath = normalizeReference(path)

            resourceMap[normalizedPath]?.let {
                if (it.exists()) return it
            }

            val lastSegment = path.substringAfterLast('/')

            resourceMap[
                normalizeReference(lastSegment)
            ]?.let {
                if (it.exists()) return it
            }
        }

        // Try filename as a final fallback.
        val filename = normalized.substringAfterLast('/')

        return resourceMap[filename]?.takeIf {
            it.exists()
        }
    }

    @Synchronized
    fun getResourceUrl(reference: String): String? {

        val file = resolve(reference)
            ?: return null

        if (!file.exists() || !file.isFile) {
            return null
        }

        return Uri.fromFile(file).toString()
    }

    @Synchronized
    fun getResourceDirectory(): File? {
        return currentDirectory
    }

    @Synchronized
    fun cleanupCurrent() {

        currentDirectory?.let { directory ->
            deleteRecursivelySafely(directory)
        }

        currentDirectory = null
        resourceMap.clear()
    }

    @Synchronized
    fun cleanupAll() {

        cleanupCurrent()

        if (resourceDirectory.exists()) {
            resourceDirectory.listFiles()?.forEach { file ->
                deleteRecursivelySafely(file)
            }
        }
    }

    private fun deleteRecursivelySafely(file: File) {

        if (!file.exists()) return

        if (file.isDirectory) {
            file.listFiles()?.forEach { child ->
                deleteRecursivelySafely(child)
            }
        }

        file.delete()
    }

    private fun stableIdentifier(
        part: MhtmlPart
    ): String {

        val digest = MessageDigest.getInstance("SHA-256")

        digest.update(
            part.contentId.orEmpty().toByteArray(Charsets.UTF_8)
        )

        digest.update(
            part.contentLocation.orEmpty().toByteArray(Charsets.UTF_8)
        )

        digest.update(
            part.contentType.toByteArray(Charsets.UTF_8)
        )

        digest.update(part.data)

        return digest.digest()
            .take(16)
            .joinToString("") {
                "%02x".format(it)
            }
    }

    private fun extensionFor(contentType: String): String {

        val type = contentType
            .substringBefore(";")
            .trim()
            .lowercase(Locale.ROOT)

        return when (type) {

            "image/jpeg",
            "image/jpg" -> "jpg"

            "image/png" -> "png"
            "image/gif" -> "gif"
            "image/webp" -> "webp"
            "image/svg+xml" -> "svg"
            "image/bmp" -> "bmp"

            "image/x-icon",
            "image/vnd.microsoft.icon" -> "ico"

            "text/css" -> "css"
            "text/html" -> "html"
            "text/plain" -> "txt"

            "font/woff",
            "application/font-woff" -> "woff"

            "font/woff2",
            "application/font-woff2" -> "woff2"

            "application/vnd.ms-fontobject" -> "eot"

            "font/ttf",
            "application/x-font-ttf" -> "ttf"

            "font/otf",
            "application/x-font-opentype" -> "otf"

            else -> "bin"
        }
    }

    private fun normalizeContentId(value: String): String {

        return value
            .trim()
            .removePrefix("<")
            .removeSuffix(">")
            .removePrefix("cid:")
            .trim()
            .lowercase(Locale.ROOT)
    }

    private fun normalizeLocation(value: String): String {

        return normalizeReference(value)
    }

    private fun normalizeReference(value: String): String {

        val decoded = try {
            Uri.decode(value)
        } catch (_: Exception) {
            value
        }

        val cleaned = decoded
            .trim()
            .removeSurrounding("\"")
            .removeSurrounding("'")
            .replace("\\", "/")
            .lowercase(Locale.ROOT)

        if (cleaned.startsWith("cid:")) {
            return "cid:" + normalizeContentId(cleaned)
        }

        return cleaned
            .substringBefore("#")
            .substringBefore("?")
    }
}
