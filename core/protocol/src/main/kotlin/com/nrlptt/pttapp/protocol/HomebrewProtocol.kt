package com.nrlptt.pttapp.protocol

import java.security.MessageDigest
import java.util.Locale

data class HomebrewConfiguration(
    val essid: Long,
    val callsign: String,
    val rxFrequency: Long = 433_800_000L,
    val txFrequency: Long = 438_800_000L,
    val txPower: Int = 1,
    val colorCode: Int = 1,
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val height: Int = 0,
    val location: String = "China",
    val description: String = "MMDVM",
    val slots: String = "3",
    val url: String = "www.qrz.com",
    val softwareId: String = "20250101_Pi-Star",
    val packageId: String = "MMDVM_MMDVM_HS_Dual_Hat",
)

sealed interface HomebrewPacket {
    class Acknowledgement(val salt: ByteArray) : HomebrewPacket {
        override fun equals(other: Any?): Boolean = other is Acknowledgement && salt.contentEquals(other.salt)
        override fun hashCode(): Int = salt.contentHashCode()
    }
    data object Pong : HomebrewPacket
    data object NegativeAcknowledgement : HomebrewPacket
    data object MasterClosed : HomebrewPacket
    class Dmrd(val data: ByteArray) : HomebrewPacket {
        override fun equals(other: Any?): Boolean = other is Dmrd && data.contentEquals(other.data)
        override fun hashCode(): Int = data.contentHashCode()
    }
}

object HomebrewProtocol {
    fun essid(dmrId: Long, extension: Int): Long {
        require(dmrId in 0..0xffffffffL && extension in 0..100)
        if (extension == 0) return dmrId
        val value = dmrId * 100 + extension - 1
        require(value in 0..0xffffffffL) { "ESSID overflow" }
        return value
    }

    fun rptl(essid: Long) = tagged("RPTL", essid)

    fun rptk(essid: Long, salt: ByteArray, password: String): ByteArray {
        require(salt.size == 4) { "Salt must contain four bytes" }
        val digest = MessageDigest.getInstance("SHA-256").digest(salt + password.toByteArray())
        return tagged("RPTK", essid) + digest
    }

    fun rptc(configuration: HomebrewConfiguration): ByteArray {
        var packet = tagged("RPTC", configuration.essid)
        fun field(value: String, count: Int) { packet += fixed(value, count) }
        field(configuration.callsign, 8)
        field(String.format(Locale.US, "%09d", configuration.rxFrequency), 9)
        field(String.format(Locale.US, "%09d", configuration.txFrequency), 9)
        field(String.format(Locale.US, "%02d", configuration.txPower), 2)
        field(String.format(Locale.US, "%02d", configuration.colorCode), 2)
        field(decimal(configuration.latitude, 8), 8)
        field(decimal(configuration.longitude, 9), 9)
        field(String.format(Locale.US, "%03d", configuration.height), 3)
        field(configuration.location, 20)
        field(configuration.description, 19)
        field(configuration.slots, 1)
        field(configuration.url, 124)
        field(configuration.softwareId, 40)
        field(configuration.packageId, 40)
        return packet
    }

    fun rptPing(essid: Long) = tagged("RPTPING", essid)
    fun rptClose(essid: Long) = tagged("RPTCL", essid)
    fun rptOptions(essid: Long, options: String): ByteArray {
        val bytes = options.toByteArray(Charsets.UTF_8)
        require(bytes.size <= 65_499) { "Options packet is too large" }
        return tagged("RPTO", essid) + bytes
    }

    fun parse(data: ByteArray): HomebrewPacket = when {
        data.size in listOf(6, 10) && data.text(6) == "RPTACK" ->
            HomebrewPacket.Acknowledgement(if (data.size == 10) data.copyOfRange(6, 10) else ByteArray(0))
        data.size == 11 && data.text(7) == "MSTPONG" -> HomebrewPacket.Pong
        data.size == 10 && data.text(6) == "MSTNAK" -> HomebrewPacket.NegativeAcknowledgement
        data.size == 9 && data.text(5) == "MSTCL" -> HomebrewPacket.MasterClosed
        data.size == 55 && data.text(4) == "DMRD" -> HomebrewPacket.Dmrd(data)
        data.size == 53 && data.text(4) == "DMRD" -> HomebrewPacket.Dmrd(data + byteArrayOf(0, 0))
        else -> throw IllegalArgumentException("Malformed Homebrew packet")
    }

    private fun ByteArray.text(count: Int): String = if (size >= count) String(this, 0, count, Charsets.US_ASCII) else ""

    private fun tagged(tag: String, essid: Long): ByteArray {
        require(essid in 0..0xffffffffL) { "ESSID overflow" }
        return tag.toByteArray(Charsets.US_ASCII) + byteArrayOf(
            (essid shr 24).toByte(), (essid shr 16).toByte(), (essid shr 8).toByte(), essid.toByte(),
        )
    }

    private fun fixed(value: String, count: Int): ByteArray {
        val source = value.toByteArray(Charsets.UTF_8)
        return source.copyOf(count).also { if (source.size < count) it.fill(0x20, source.size, count) }
    }

    private fun decimal(value: Double, width: Int): String =
        String.format(Locale.US, "%0${width}f", value).take(width)
}
