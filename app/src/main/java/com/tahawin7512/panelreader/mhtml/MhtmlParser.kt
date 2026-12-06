package com.tahawin7512.panelreader.mhtml

import android.util.Base64
import java.io.ByteArrayOutputStream
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.util.Locale

data class MhtmlPart(
    val contentType: String,
    val contentId: String?,
    val contentLocation: String?,
    val transferEncoding: String?,
    val charset: String?,
    val data: ByteArray
)

data class MhtmlDocument(
    val html: String,
    val parts: List<MhtmlPart>,
    val mainPart: MhtmlPart
)

object MhtmlParser {

    private const val DEFAULT_CHARSET = "UTF-8"

    fun parse(input: ByteArray): MhtmlDocument {
        require(input.isNotEmpty()) {
            "MHTML file is empty."
        }

        val raw = String(input, StandardCharsets.ISO_8859_1)

        val headerEnd = findHeaderBodySeparator(raw)
            ?: throw IllegalArgumentException(
                "Invalid MHTML file: MIME headers not found."
            )

        val mainHeaders = parseHeaders(
            raw.substring(0, headerEnd.first)
        )

        val body = raw.substring(headerEnd.second)

        val contentType = mainHeaders["content-type"]
            ?: throw IllegalArgumentException(
                "MHTML Content-Type is missing."
            )

        val boundary = extractParameter(
            contentType,
            "boundary"
        ) ?: throw IllegalArgumentException(
            "MHTML boundary not found."
        )

        val startContentId = extractParameter(
            contentType,
            "start"
        )?.normalizeContentId()

        val parts = parseParts(body, boundary)

        if (parts.isEmpty()) {
            throw IllegalArgumentException(
                "No MIME parts found in MHTML file."
            )
        }

        val mainPart = if (startContentId != null) {
            parts.firstOrNull {
                it.contentId.normalizeContentId() == startContentId
            }
        } else {
            null
        } ?: parts.firstOrNull {
            it.contentType.equals(
                "text/html",
                ignoreCase = true
            )
        } ?: throw IllegalArgumentException(
            "HTML document was not found inside MHTML."
        )

        val html = decodeTextPart(mainPart)

        return MhtmlDocument(
            html = html,
            parts = parts,
            mainPart = mainPart
        )
    }

    private fun parseParts(
        body: String,
        boundary: String
    ): List<MhtmlPart> {

        val result = mutableListOf<MhtmlPart>()

        val marker = "--$boundary"
        val sections = body.split(marker)

        for (section in sections) {
            var partText = section

            if (partText.isBlank()) continue

            partText = partText.trimStart('\r', '\n', ' ')

            if (partText.startsWith("--")) {
                continue
            }

            val separator = findHeaderBodySeparator(partText)
                ?: continue

            val headerText = partText.substring(
                0,
                separator.first
            )

            var bodyText = partText.substring(
                separator.second
            )

            bodyText = bodyText.trimEnd('\r', '\n')

            val headers = parseHeaders(headerText)

            val typeHeader = headers["content-type"]
                ?: "application/octet-stream"

            val transferEncoding = headers[
                "content-transfer-encoding"
            ]?.trim()?.lowercase(Locale.ROOT)

            val contentId = headers[
                "content-id"
            ]?.trim()

            val contentLocation = headers[
                "content-location"
            ]?.trim()

            val contentType = typeHeader
                .substringBefore(";")
                .trim()
                .lowercase(Locale.ROOT)

            val charsetName = extractParameter(
                typeHeader,
                "charset"
            )

            val encodedBytes = bodyText.toByteArray(
                StandardCharsets.ISO_8859_1
            )

            val decodedBytes = decodeTransferEncoding(
                encodedBytes,
                transferEncoding
            )

            result.add(
                MhtmlPart(
                    contentType = contentType,
                    contentId = contentId,
                    contentLocation = contentLocation,
                    transferEncoding = transferEncoding,
                    charset = charsetName,
                    data = decodedBytes
                )
            )
        }

        return result
    }

    private fun decodeTransferEncoding(
        input: ByteArray,
        encoding: String?
    ): ByteArray {

        return when (encoding?.lowercase(Locale.ROOT)) {

            "base64" -> {
                val text = String(
                    input,
                    StandardCharsets.ISO_8859_1
                ).filterNot {
                    it.isWhitespace()
                }

                try {
                    Base64.decode(
                        text,
                        Base64.DEFAULT
                    )
                } catch (_: IllegalArgumentException) {
                    Base64.decode(
                        text,
                        Base64.NO_WRAP
                    )
                }
            }

            "quoted-printable" -> {
                decodeQuotedPrintable(input)
            }

            else -> input
        }
    }

    private fun decodeQuotedPrintable(
        input: ByteArray
    ): ByteArray {

        val output = ByteArrayOutputStream()
        var index = 0

        while (index < input.size) {

            val current = input[index].toInt() and 0xFF

            if (current == '='.code) {

                if (
                    index + 1 < input.size &&
                    input[index + 1] == '\r'.code.toByte()
                ) {
                    index += 2

                    if (
                        index < input.size &&
                        input[index] == '\n'.code.toByte()
                    ) {
                        index++
                    }

                    continue
                }

                if (
                    index + 1 < input.size &&
                    input[index + 1] == '\n'.code.toByte()
                ) {
                    index += 2
                    continue
                }

                if (index + 2 < input.size) {

                    val high = hexValue(
                        input[index + 1].toInt().toChar()
                    )

                    val low = hexValue(
                        input[index + 2].toInt().toChar()
                    )

                    if (high >= 0 && low >= 0) {
                        output.write(
                            (high shl 4) or low
                        )
                        index += 3
                        continue
                    }
                }
            }

            output.write(current)
            index++
        }

        return output.toByteArray()
    }

    private fun hexValue(char: Char): Int {
        return when (char) {
            in '0'..'9' -> char.code - '0'.code
            in 'A'..'F' -> char.code - 'A'.code + 10
            in 'a'..'f' -> char.code - 'a'.code + 10
            else -> -1
        }
    }

    private fun decodeTextPart(
        part: MhtmlPart
    ): String {

        val charset = try {
            Charset.forName(
                part.charset ?: DEFAULT_CHARSET
            )
        } catch (_: Exception) {
            StandardCharsets.UTF_8
        }

        return String(part.data, charset)
    }

    private fun parseHeaders(
        headerText: String
    ): Map<String, String> {

        val result = mutableMapOf<String, String>()

        val normalized = headerText
            .replace("\r\n", "\n")
            .replace("\r", "\n")

        val unfolded = normalized.replace(
            Regex("\n[ \\t]+"),
            " "
        )

        for (line in unfolded.split("\n")) {

            val separator = line.indexOf(':')

            if (separator <= 0) continue

            val name = line.substring(
                0,
                separator
            ).trim().lowercase(Locale.ROOT)

            val value = line.substring(
                separator + 1
            ).trim()

            result[name] = value
        }

        return result
    }

    private fun extractParameter(
        header: String,
        parameterName: String
    ): String? {

        val pattern = Regex(
            "(?:^|;)\\s*" +
                Regex.escape(parameterName) +
                "\\s*=\\s*(\"[^\"]*\"|'[^']*'|[^;\\s]*)",
            RegexOption.IGNORE_CASE
        )

        val match = pattern.find(header)
            ?: return null

        return match.groupValues[1]
            .trim()
            .removeSurrounding("\"")
            .removeSurrounding("'")
            .takeIf { it.isNotBlank() }
    }

    private fun findHeaderBodySeparator(
        text: String
    ): Pair<Int, Int>? {

        val crlf = text.indexOf("\r\n\r\n")

        if (crlf >= 0) {
            return Pair(crlf, crlf + 4)
        }

        val lf = text.indexOf("\n\n")

        if (lf >= 0) {
            return Pair(lf, lf + 2)
        }

        return null
    }

    private fun String?.normalizeContentId(): String? {
        return this
            ?.trim()
            ?.removePrefix("<")
            ?.removeSuffix(">")
            ?.removePrefix("cid:")
            ?.trim()
            ?.lowercase(Locale.ROOT)
    }
}
