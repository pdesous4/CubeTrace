package io.github.pdesous4.cubetrace.core.parse

import io.github.pdesous4.cubetrace.core.model.Session
import io.github.pdesous4.cubetrace.core.export.looksLikeCubeTrace
import io.github.pdesous4.cubetrace.core.export.parseCubeTrace
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import java.time.ZoneId

/** An import failed. [message] is readable and safe to show the user. */
class ImportException(message: String) : Exception(message)

/**
 * Detect the format of a timer export and parse it into sessions.
 *
 * @param fileName used to name sessions from formats that have no session names (CSV).
 * @param zone time zone for dates written without one.
 * @throws ImportException with a readable message on failure.
 */
fun importText(text: String, fileName: String = "Imported", zone: ZoneId = ZoneId.systemDefault()): List<Session> {
    val trimmed = text.removePrefix("﻿").trim()
    if (trimmed.isEmpty()) throw ImportException("The file is empty.")
    val baseName = fileName.substringBeforeLast('.').ifEmpty { fileName }

    if (trimmed.startsWith("{")) {
        val data: JsonElement = try {
            Json.parseToJsonElement(trimmed)
        } catch (e: Exception) {
            throw ImportException("This looks like JSON but could not be parsed.")
        }
        if (looksLikeCubeTrace(data)) {
            val sessions = try {
                parseCubeTrace(data)
            } catch (e: Exception) {
                throw ImportException("This CubeTrace export is damaged or from a newer version.")
            }
            if (sessions.all { it.solves.isEmpty() }) throw ImportException("The CubeTrace export has no solves.")
            return sessions.filter { it.solves.isNotEmpty() }
        }
        if (looksLikeCsTimer(data)) {
            val sessions = parseCsTimer(data as JsonObject)
            if (sessions.isEmpty()) throw ImportException("The csTimer export has no solves.")
            return sessions
        }
        throw ImportException("Unrecognised JSON format. Supported: csTimer and CubeTrace exports.")
    }

    val rows = parseDelimited(trimmed, detectDelimiter(trimmed))
    if (looksLikeTwisty(rows)) return parseTwisty(rows)
    return parseCsv(rows, baseName, zone)
}
