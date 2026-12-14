package com.nrlptt.pttapp.protocol

import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

enum class AprsNetwork { FMO, NRL, APRS }
enum class AprsDeviceKind { FMO_CLIENT, FMO_SERVER, NRL_SERVER, NRL_BOX, NRL_APP, NRL_MINI_PROGRAM, NRL_IOS, NRL_DEVICE, APRS_STATION }
enum class AprsMessageKind { BROADCAST, CLIENT_BEACON, POSITION, STATUS }
enum class AprsSubtype { STATION, ONLINE, BEACON, VOCAL, EVENT, JOINT, OMCQ }

data class AprsMessage(
    val kind: AprsMessageKind,
    val network: AprsNetwork = AprsNetwork.FMO,
    val deviceKind: AprsDeviceKind = AprsDeviceKind.FMO_CLIENT,
    val version: String? = null,
    val subtype: AprsSubtype? = null,
    val callsign: String,
    val destination: String,
    val raw: String,
    val latitudeText: String? = null,
    val longitudeText: String? = null,
    val certificate: FmoCertificate? = null,
    val uid: ULong? = null,
    val host: String? = null,
    val port: Int? = null,
    val online: Int? = null,
    val total: Int? = null,
    val coverageKm: Int? = null,
    val frequencyMHz: Double? = null,
    val height: Int? = null,
    val rig: String? = null,
    val antenna: String? = null,
    val country: String? = null,
    val name: String? = null,
    val serverCode: Int? = null,
    val signature: String? = null,
    val comment: String? = null,
    val statusText: String? = null,
    val symbol: String? = null,
) {
    val latitude: Double? get() = latitudeText?.let(AprsParser::coordinate)
    val longitude: Double? get() = longitudeText?.let(AprsParser::coordinate)
}

object AprsParser {
    fun coordinate(input: String): Double? {
        val text = input.trim()
        val hemisphere = text.lastOrNull()?.uppercaseChar() ?: return null
        val (degreeCount, maximum) = when (hemisphere) {
            'N', 'S' -> 2 to 90.0
            'E', 'W' -> 3 to 180.0
            else -> return null
        }
        val body = text.dropLast(1)
        if (body.length <= degreeCount) return null
        val degreesText = body.take(degreeCount)
        val minutesText = body.drop(degreeCount)
        if (!degreesText.all(Char::isDigit) || !minutesText.all { it.isDigit() || it == '.' } ||
            minutesText.count { it == '.' } != 1 || minutesText.startsWith('.') || minutesText.endsWith('.')) return null
        val degrees = degreesText.toDoubleOrNull() ?: return null
        val minutes = minutesText.toDoubleOrNull() ?: return null
        if (minutes !in 0.0..<60.0) return null
        val value = degrees + minutes / 60
        if (value > maximum) return null
        return if (hemisphere == 'S' || hemisphere == 'W') -value else value
    }

    fun decodeText(data: ByteArray): String {
        val utf8 = runCatching {
            Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(data)).toString()
        }.getOrNull()
        if (utf8 != null) return utf8
        return runCatching { String(data, charset("GB18030")) }.getOrElse { String(data, Charsets.UTF_8) }
    }

    fun parse(line: ByteArray): AprsMessage? {
        var data = line
        while (data.lastOrNull()?.toInt() == 10 || data.lastOrNull()?.toInt() == 13) data = data.copyOf(data.size - 1)
        if (data.isEmpty() || data[0].toInt() == 35) return null
        val greater = data.indexOf(62)
        val colon = data.indexOf(58)
        if (greater <= 0 || colon <= greater + 1) return null
        val callsign = decodeText(data.copyOfRange(0, greater))
        val route = data.copyOfRange(greater + 1, colon)
        val comma = route.indexOf(44).let { if (it < 0) route.size else it }
        val destination = decodeText(route.copyOf(comma))
        val body = data.copyOfRange(colon + 1, data.size)
        val raw = decodeText(data)
        val upperDestination = destination.uppercase()
        if (upperDestination.startsWith("NRL")) {
            val kind = nrlKind(upperDestination)
            if (body.firstOrNull()?.toInt() == 62) return AprsMessage(AprsMessageKind.STATUS, AprsNetwork.NRL, kind, callsign = callsign, destination = destination, raw = raw, statusText = decodeText(body.dropBytes(1)))
            val position = parsePosition(body)
            if (position.latitude == null || position.longitude == null) return null
            return AprsMessage(AprsMessageKind.POSITION, AprsNetwork.NRL, kind, callsign = callsign, destination = destination, raw = raw,
                latitudeText = position.latitude, longitudeText = position.longitude,
                comment = decodeText(body.dropBytes(position.commentStart)).trim(), symbol = position.symbol)
        }
        if (body.firstOrNull()?.toInt() == 62 && destination.startsWith("APFMO")) {
            return AprsMessage(AprsMessageKind.STATUS, callsign = callsign, destination = destination, raw = raw, statusText = decodeText(body.dropBytes(1)))
        }
        val position = parsePosition(body)
        if (destination == "APFMO2") {
            val comment = decodeText(body.dropBytes(position.commentStart))
            return AprsMessage(AprsMessageKind.CLIENT_BEACON, callsign = callsign, destination = destination, raw = raw,
                latitudeText = position.latitude, longitudeText = position.longitude, uid = extractUid(comment), comment = comment, symbol = position.symbol)
        }
        val marker = findMarker(body)
        if (marker == null) {
            val text = decodeText(body)
            val uid = extractUid(text)
            if (uid != null) return AprsMessage(AprsMessageKind.POSITION, version = "legacy", callsign = callsign, destination = destination, raw = raw,
                latitudeText = position.latitude, longitudeText = position.longitude, uid = uid, symbol = position.symbol)
            if (upperDestination.startsWith("APFMO") && position.latitude != null && position.longitude != null) {
                val comment = decodeText(body.dropBytes(position.commentStart)).trim()
                return AprsMessage(AprsMessageKind.CLIENT_BEACON, callsign = callsign, destination = destination, raw = raw,
                    latitudeText = position.latitude, longitudeText = position.longitude, uid = extractUid(comment), comment = comment, symbol = position.symbol)
            }
            if (body.firstOrNull()?.toInt() == 62) return AprsMessage(AprsMessageKind.STATUS, AprsNetwork.APRS, AprsDeviceKind.APRS_STATION,
                callsign = callsign, destination = destination, raw = raw, statusText = decodeText(body.dropBytes(1)))
            if (position.latitude != null && position.longitude != null) return AprsMessage(AprsMessageKind.POSITION, AprsNetwork.APRS, AprsDeviceKind.APRS_STATION,
                callsign = callsign, destination = destination, raw = raw, latitudeText = position.latitude, longitudeText = position.longitude,
                comment = decodeText(body.dropBytes(position.commentStart)).trim(), symbol = position.symbol)
            return null
        }
        val comment = body.dropBytes(marker.second)
        return if (marker.first == "FMO-V4") parseV4(comment, callsign, destination, raw, position)
        else parseLegacy(comment, callsign, destination, raw, position)
    }

    private data class Position(val latitude: String? = null, val longitude: String? = null, val symbol: String? = null, val commentStart: Int = 0)
    private fun parsePosition(body: ByteArray): Position {
        if (body.isEmpty()) return Position()
        val start = when (body[0].toInt()) {
            33, 61 -> 1
            47, 64 -> if (body.size >= 27) 8 else return Position()
            else -> return Position()
        }
        if (body.size < start + 19) return Position()
        var index = start
        val latitude = coordinateToken(body, start, 2, setOf(78, 83)) ?: return Position()
        index += latitude.length
        if (index >= body.size) return Position()
        val table = body[index].toInt() and 0xff
        var longitude = coordinateToken(body, index + 1, 3, setOf(69, 87))
        var longitudeIndex = index + 1
        var hasTable = true
        if (longitude == null) {
            hasTable = false
            longitudeIndex = index
            longitude = coordinateToken(body, index, 3, setOf(69, 87))
        }
        if (longitude == null) return Position()
        longitudeIndex += longitude.length
        if (longitudeIndex >= body.size) return Position()
        val code = body[longitudeIndex].toInt() and 0xff
        val symbol = if (hasTable && table in 33..126 && code in 33..126) "${table.toChar()}${code.toChar()}"
        else if (code in 33..126) "/${code.toChar()}" else null
        return Position(latitude, longitude, symbol, longitudeIndex + 1)
    }

    private fun coordinateToken(body: ByteArray, start: Int, degrees: Int, hemispheres: Set<Int>): String? {
        var index = start
        if (index + degrees >= body.size) return null
        repeat(degrees) { if (!isDigit(body[index + it].toInt())) return null }
        index += degrees
        if (index + 4 >= body.size || !isDigit(body[index].toInt()) || !isDigit(body[index + 1].toInt()) || body[index + 2].toInt() != 46) return null
        index += 3
        val fraction = index
        while (index < body.size && isDigit(body[index].toInt())) index++
        if (index == fraction || index >= body.size || (body[index].toInt() and 0xff) !in hemispheres) return null
        index++
        val token = String(body, start, index - start, Charsets.US_ASCII)
        return token.takeIf { coordinate(it) != null }
    }

    private fun parseV4(comment: ByteArray, callsign: String, destination: String, raw: String, position: Position): AprsMessage {
        val comma = comment.indexOf(44)
        val tokens = if (comma < 0) emptyList() else split(comment.copyOfRange(comma + 1, comment.size))
        var subtype: AprsSubtype? = null
        val extras = mutableListOf<ByteArray>()
        var certificate: FmoCertificate? = null
        var host: String? = null
        var port: Int? = null
        var online: Int? = null
        var total: Int? = null
        var coverage: Int? = null
        var frequency: Double? = null
        var height: Int? = null
        var rig: String? = null
        var antenna: String? = null
        var serverCode: Int? = null
        var signature: String? = null
        tokens.forEachIndexed { offset, token ->
            val text = decodeText(token)
            if (offset == 0 && runCatching { AprsSubtype.valueOf(text) }.getOrNull() != null) subtype = AprsSubtype.valueOf(text)
            else if (text.startsWith("CERT:")) certificate = runCatching { FmoCertificate.decode(text.removePrefix("CERT:")) }.getOrNull()
            else if (text.startsWith("SIG:")) signature = text.removePrefix("SIG:")
            else if (text.startsWith("FREQ:")) frequency = text.removePrefix("FREQ:").toDoubleOrNull()
            else if (text.startsWith("HEIGHT:")) height = text.removePrefix("HEIGHT:").toIntOrNull()
            else if (text.startsWith("RIG:")) rig = text.removePrefix("RIG:")
            else if (text.startsWith("ANT:")) antenna = text.removePrefix("ANT:")
            else if (text.startsWith("SH:")) host = text.removePrefix("SH:")
            else if (token.size in 3..6 && token[0].toInt() == 80 && text.drop(1).all(Char::isDigit)) port = text.drop(1).toIntOrNull()
            else if (text.matches(Regex("F\\d+KM"))) coverage = text.drop(1).dropLast(2).toIntOrNull()
            else if (text.matches(Regex("U\\d+/\\d+"))) {
                online = text.removePrefix("U").substringBefore('/').toIntOrNull()
                total = text.substringAfter('/').toIntOrNull()
            } else if (token.size > 1 && token[0].toInt() == 83 && text.drop(1).all(Char::isDigit)) serverCode = text.drop(1).toIntOrNull()
            else extras += token
        }
        var country: String? = null
        var name: String? = null
        if (subtype == AprsSubtype.STATION) {
            if (extras.firstOrNull()?.let(::isCountry) == true) country = decodeText(extras.removeAt(0))
            if (extras.firstOrNull()?.let { !isHost(it) } == true) name = decodeText(extras.removeAt(0))
            if (host == null && extras.firstOrNull()?.let(::isHost) == true) host = decodeText(extras.removeAt(0))
        } else if (host == null) host = extras.firstOrNull(::isHost)?.let(::decodeText)
        return AprsMessage(AprsMessageKind.BROADCAST, deviceKind = if (subtype == AprsSubtype.STATION || host != null) AprsDeviceKind.FMO_SERVER else AprsDeviceKind.FMO_CLIENT, version = "FMO-V4", subtype = subtype, callsign = callsign, destination = destination, raw = raw,
            latitudeText = position.latitude, longitudeText = position.longitude, certificate = certificate, uid = certificate?.uid,
            host = host, port = port, online = online, total = total, coverageKm = coverage, frequencyMHz = frequency,
            height = height, rig = rig, antenna = antenna, country = country, name = name, serverCode = serverCode, signature = signature, symbol = position.symbol)
    }

    private fun parseLegacy(comment: ByteArray, callsign: String, destination: String, raw: String, position: Position): AprsMessage {
        val comma = comment.indexOf(44)
        val tokens = if (comma < 0) emptyList() else split(comment.copyOfRange(comma + 1, comment.size))
        var subtype: AprsSubtype? = null
        var host: String? = null
        var port: Int? = null
        var frequency: Double? = null
        var height: Int? = null
        var rig: String? = null
        var antenna: String? = null
        tokens.forEach { token ->
            val text = decodeText(token)
            val parsed = runCatching { AprsSubtype.valueOf(text) }.getOrNull()
            if (parsed in listOf(AprsSubtype.OMCQ, AprsSubtype.VOCAL, AprsSubtype.ONLINE, AprsSubtype.BEACON)) subtype = parsed
            else if (text.startsWith("SH:")) host = text.removePrefix("SH:")
            else if (token.size in 3..6 && token[0].toInt() == 80 && text.drop(1).all(Char::isDigit)) port = text.drop(1).toIntOrNull()
            else if (text.startsWith("FREQ:")) frequency = text.removePrefix("FREQ:").toDoubleOrNull()
            else if (text.startsWith("HEIGHT:")) height = text.removePrefix("HEIGHT:").toIntOrNull()
            else if (text.startsWith("RIG:")) rig = text.removePrefix("RIG:")
            else if (text.startsWith("ANT:")) antenna = text.removePrefix("ANT:")
        }
        return AprsMessage(AprsMessageKind.BROADCAST, deviceKind = if (subtype == AprsSubtype.STATION || host != null) AprsDeviceKind.FMO_SERVER else AprsDeviceKind.FMO_CLIENT, version = "legacy", subtype = subtype, callsign = callsign, destination = destination, raw = raw,
            latitudeText = position.latitude, longitudeText = position.longitude, host = host, port = port, frequencyMHz = frequency,
            height = height, rig = rig, antenna = antenna, symbol = position.symbol)
    }

    private fun nrlKind(destination: String) = when (destination) {
        "NRLSRV" -> AprsDeviceKind.NRL_SERVER
        "NRLBOX" -> AprsDeviceKind.NRL_BOX
        "NRLAPP" -> AprsDeviceKind.NRL_APP
        "NRLMP" -> AprsDeviceKind.NRL_MINI_PROGRAM
        "NRLIOS" -> AprsDeviceKind.NRL_IOS
        else -> AprsDeviceKind.NRL_DEVICE
    }
    private fun findMarker(body: ByteArray): Pair<String, Int>? = listOf("FMO-V4", "FMO-CLIENT", "FMO-STATION").mapNotNull { name ->
        val index = String(body, Charsets.ISO_8859_1).indexOf(name)
        if (index < 0) null else name to index
    }.minByOrNull(Pair<String, Int>::second)
    private fun extractUid(text: String): ULong? = Regex("\\.FMO\\s+(\\d+)").find(text)?.groupValues?.get(1)?.toULongOrNull()
    private fun split(data: ByteArray): List<ByteArray> {
        val result = mutableListOf<ByteArray>()
        var start = 0
        data.indices.filter { data[it].toInt() == 44 }.forEach { result += data.copyOfRange(start, it); start = it + 1 }
        result += data.copyOfRange(start, data.size)
        return result
    }
    private fun isCountry(data: ByteArray) = data.size == 2 && data.all { it.toInt() in 65..90 }
    private fun isHost(data: ByteArray): Boolean {
        val text = String(data, Charsets.UTF_8)
        val labels = text.split('.')
        if (labels.size < 2) return false
        if (labels.all { it.all(Char::isDigit) }) return labels.size == 4 && labels.all { (it.toIntOrNull() ?: -1) in 0..255 }
        val top = labels.last()
        if (top.length < 2 || !top.all { it.code <= 127 && it.isLetter() }) return false
        return labels.all { label -> label.isNotEmpty() && label.all { it.code <= 127 && (it.isLetterOrDigit() || it == '-') } }
    }
    private fun ByteArray.indexOf(byte: Int): Int = indices.firstOrNull { (this[it].toInt() and 0xff) == byte } ?: -1
    private fun ByteArray.dropBytes(count: Int) = copyOfRange(count.coerceAtMost(size), size)
    private fun isDigit(value: Int) = value in 48..57
}

class AprsLineDecoder(private val maxLineLength: Int = 4096) {
    private var buffer = ByteArray(0)
    fun append(data: ByteArray): List<ByteArray> {
        val lines = mutableListOf<ByteArray>()
        data.forEach { byte ->
            if (byte.toInt() == 10) {
                if (buffer.lastOrNull()?.toInt() == 13) buffer = buffer.copyOf(buffer.size - 1)
                lines += buffer
                buffer = ByteArray(0)
            } else {
                buffer += byte
                if (buffer.size > maxLineLength) {
                    buffer = ByteArray(0)
                    throw IllegalArgumentException("APRS 行超过 $maxLineLength 字节上限，连接将重建")
                }
            }
        }
        return lines
    }
}
