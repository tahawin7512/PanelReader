package com.tahawin7512.panelreader.mhtml

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.Locale

class MhtmlResourceManager(
    context: Context
) {

    private val appContext = context.applicationContext

    private val resourceDirectory: File =
        File(
            appContext.cacheDir,
            "mhtml_resources"
        )

    private var currentDirectory: File? = null

    private val resourceMap =
        mutableMapOf<String, File>()

    @Synchronized
    fun prepare(
        document: MhtmlDocument
    ): File {

        cleanupCurrent()

        if (!resourceDirectory.exists()) {
            if (!resourceDirectory.mkdirs()) {
                throw IOException(
                    "Could not create MHTML resource directory."
                )
            }
        }

        val directory = File(
            resourceDirectory,
            "document_${System.currentTimeMillis()}"
        )

        if (!directory.mkdirs()) {
            throw IOException(
                "Could not create document resource directory."
            )
        }

        currentDirectory = directory
        resourceMap.clear()

        for (part in document.parts) {

            if (part === document.mainPart) {
                continue
            }

            val file = writeResource(
                directory,
                part
            )

            registerAliases(
                part,
                file
            )
        }

        return directory
    }

    private fun writeResource(
        directory: File,
        part: MhtmlPart
    ): File {

        val extension = extensionFor(
            part.contentType
        )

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

        part.contentId
            ?.let { contentId ->
                val normalized = normalizeContentId(
                    contentId
                )

                if (normalized.isNotBlank()) {
                    resourceMap[
                        "cid:$normalized"
                    ] = file

                    resourceMap[
                        normalized
                    ] = file
                }
            }

        part.contentLocation
            ?.let { location ->

                val normalized = normalizeLocation(
                    location
                )

                if (normalized.isNotBlank()) {
                    resourceMap[
                        normalized
                    ] = file
                }

                val path = try {
                    Uri.parse(location).lastPathSegment
                } catch (_: Exception) {
                    null
                }

                if (!path.isNullOrBlank()) {
                    resourceMap[
                        path.lowercase(Locale.ROOT)
                    ] = file
                }
            }
    }

    @Synchronized
    fun resolve(
        reference: String
    ): File? {

        val value = reference.trim()

        if (value.isBlank()) {
            return null
        }

        val normalized = normalizeReference(value)

        return resourceMap[normalized]
            ?: resourceMap[
                normalized.substringAfterLast('/')
            ]
    }

    @Synchronized
    fun getResourceUrl(
        reference: String
    ): String? {

        val file = resolve(reference)
            ?: return null

        if (!file.exists()) {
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
            resourceDirectory.listFiles()?.forEach {
                deleteRecursivelySafely(it)
            }
        }
    }

    private fun deleteRecursivelySafely(
        file: File
    ) {

        if (!file.exists()) return

        if (file.isDirectory) {
            file.listFiles()?.forEach {
                deleteRecursivelySafely(it)
            }
        }

        file.delete()
    }

    private fun stableIdentifier(
        part: MhtmlPart
    ): String {

        val source = listOf(
            part.contentId.orEmpty(),
            part.contentLocation.orEmpty(),
            part.contentType
        ).joinToString("|")

        val digest = MessageDigest.getInstance(
            "SHA-256"
        ).digest(
            source.toByteArray(Charsets.UTF_8)
        )

        return digest.take(12).joinToString("") {
            "%02x".format(it)
        }
    }

    private fun extensionFor(
        contentType: String
    ): String {

        return when (
            contentType.lowercase(Locale.ROOT)
        ) {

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

            "font/woff" -> "woff"
            "font/woff2" -> "woff2"
            "application/font-woff" -> "woff"
            "application/font-woff2" -> "woff2"
            "application/vnd.ms-fontobject" -> "eot"
            "font/ttf",
            "application/x-font-ttf" -> "ttf"
            "font/otf",
            "application/x-font-opentype" -> "otf"

            else -> "bin"
        }
    }

    private fun normalizeContentId(
        value: String
    ): String {

        return value
            .trim()
            .removePrefix("<")
            .removeSuffix(">")
            .removePrefix("cid:")
            .lowercase(Locale.ROOT)
    }

    private fun normalizeLocation(
        value: String
    ): String {

        return value
            .trim()
            .replace("\\", "/")
            .lowercase(Locale.ROOT)
    }

    private fun normalizeReference(
        value: String
    ): String {

        val decoded = try {
            Uri.decode(value)
        } catch (_: Exception) {
            value
        }

        return decoded
            .trim()
            .removeSurrounding("\"")
            .removeSurrounding("'")
            .replace("\\", "/")
            .lowercase(Locale.ROOT)
            .let {
                if (it.startsWith("cid:")) {
                    "cid:" + normalizeContentId(it)
                } else {
                    it
                }
            }
    }
}
