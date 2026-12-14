package com.nrlptt.pttapp.network.fmo

import com.nrlptt.pttapp.network.aprs.AprsClient
import com.nrlptt.pttapp.network.aprs.AprsConnectionState
import com.nrlptt.pttapp.protocol.FmoBase64Url
import com.nrlptt.pttapp.protocol.FmoCborValue
import com.nrlptt.pttapp.protocol.FmoEd25519
import com.nrlptt.pttapp.protocol.FmoProtocol
import com.nrlptt.pttapp.security.fmo.FmoCertificateSlot
import com.nrlptt.pttapp.security.fmo.FmoCertificateStore
import com.nrlptt.pttapp.security.fmo.FmoIdentity
import java.security.MessageDigest
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

data class FmoBeaconConfiguration(
    val enabled: Boolean = false,
    val intervalSeconds: Int = 600,
    val rig: String = "",
    val frequencyMHz: Double = 0.0,
    val antenna: String = "",
    val heightM: Int = 0,
    val statusText: String = "",
    val latitude: Double? = null,
    val longitude: Double? = null,
) {
    fun validateForTransmission() {
        require(frequencyMHz in 20.0..500.0) { "直频频率需在 20–500 MHz 之间" }
        require(latitude != null && longitude != null && latitude in -90.0..90.0 && longitude in -180.0..180.0) { "请填写有效的经纬度后再广播" }
        validateField("电台名称", rig, 16)
        validateField("天线型号", antenna, 16)
        validateField("APRS 个性化消息", statusText, 64)
        require(heightM >= 0) { "天线高度不能小于 0" }
    }
    private fun validateField(label: String, value: String, maximum: Int) {
        require(',' !in value) { "$label 不能包含英文逗号" }
        require(value.length <= maximum) { "$label 最长 $maximum 字符" }
    }
}

interface FmoBeaconCredentialProvider {
    fun certificateBlob(): ByteArray
    fun sign(data: ByteArray): ByteArray
}
class FmoCertificateBeaconCredentials(private val store: FmoCertificateStore) : FmoBeaconCredentialProvider {
    override fun certificateBlob() = FmoProtocol.certificateBlob(store.load(FmoCertificateSlot.USER))
    override fun sign(data: ByteArray) = FmoEd25519.sign(store.load(FmoCertificateSlot.DEVICE_KEY), data)
}

object FmoBeaconPacketBuilder {
    fun latitudeText(value: Double) = coordinateText(value, true)
    fun longitudeText(value: Double) = coordinateText(value, false)
    fun makePacket(config: FmoBeaconConfiguration, identity: FmoIdentity, ssid: Int, credentials: FmoBeaconCredentialProvider, nowSeconds: Long): String {
        config.validateForTransmission()
        val source = identity.aprsCallsign(ssid)
        val latitude = latitudeText(config.latitude!!)
        val longitude = longitudeText(config.longitude!!)
        val blob = credentials.certificateBlob()
        val hash = MessageDigest.getInstance("SHA-256").digest(blob)
        val frequency = String.format(Locale.US, "%.4f", config.frequencyMHz)
        val timestamp = (nowSeconds.coerceAtLeast(0) / 600).toULong()
        val signature = credentials.sign(tbs(config, identity, ssid, latitude, longitude, hash, frequency, timestamp))
        var packet = "$source>APFMO4,TCPIP*:=${latitude}F${longitude}iFMO-V4,BEACON,CERT:${FmoBase64Url.encode(blob)},FREQ:$frequency"
        if (config.heightM > 0) packet += ",HEIGHT:${config.heightM}"
        if (config.rig.isNotEmpty()) packet += ",RIG:${config.rig}"
        if (config.antenna.isNotEmpty()) packet += ",ANT:${config.antenna}"
        packet += ",SIG:${FmoBase64Url.encode(signature)}"
        require(packet.toByteArray().size <= 512) { "BEACON 报文超过 512 字节上限" }
        return packet
    }
    fun makeStatusPacket(config: FmoBeaconConfiguration, identity: FmoIdentity, ssid: Int): String? =
        config.statusText.takeIf(String::isNotEmpty)?.let { "${identity.aprsCallsign(ssid)}>APFMO2,TCPIP*:>$it" }
    fun tbs(config: FmoBeaconConfiguration, identity: FmoIdentity, ssid: Int, latitude: String, longitude: String,
        certificateHash: ByteArray, frequency: String, timestamp: ULong): ByteArray {
        val fields = mutableListOf<FmoCborValue>(
            FmoCborValue.Text("FMO"), FmoCborValue.Unsigned(4u), FmoCborValue.Text("BEACON"),
            FmoCborValue.Text(identity.callsign.uppercase()), FmoCborValue.Unsigned(ssid.toULong()),
            FmoCborValue.Text(latitude), FmoCborValue.Text(longitude), FmoCborValue.Bytes(certificateHash), FmoCborValue.Text(frequency),
        )
        if (config.heightM > 0) fields += FmoCborValue.Unsigned(config.heightM.toULong())
        if (config.rig.isNotEmpty()) fields += FmoCborValue.Text(config.rig)
        if (config.antenna.isNotEmpty()) fields += FmoCborValue.Text(config.antenna)
        fields += FmoCborValue.Unsigned(timestamp)
        return FmoCborValue.FmoArray(fields).encode()
    }
    private fun coordinateText(value: Double, latitude: Boolean): String {
        val total = (abs(value) * 6000).roundToInt()
        val degrees = total / 6000
        val minutes = total % 6000
        val hemisphere = if (latitude) if (value >= 0) "N" else "S" else if (value >= 0) "E" else "W"
        return String.format(Locale.US, if (latitude) "%02d%02d.%02d%s" else "%03d%02d.%02d%s",
            degrees, minutes / 100, minutes % 100, hemisphere)
    }
}

class FmoBeaconSender(private val aprs: AprsClient, private val nowSeconds: () -> Long = { System.currentTimeMillis() / 1000 }) {
    var lastSentAt: Long? = null; private set
    fun sendNow(config: FmoBeaconConfiguration, identity: FmoIdentity, ssid: Int, credentials: FmoBeaconCredentialProvider): String {
        require(config.enabled) { "个人信标未启用" }
        require(aprs.state.value.uplink == AprsConnectionState.VERIFIED) { "APRS 上行尚未验证" }
        lastSentAt?.let { last -> require(nowSeconds() - last >= 60) { "距上次信标不足 60 秒，请等待 ${60 - (nowSeconds() - last)} 秒后再试" } }
        val packet = FmoBeaconPacketBuilder.makePacket(config, identity, ssid, credentials, nowSeconds())
        require(aprs.sendRawPacket(packet.toByteArray())) { "APRS 上行发送失败" }
        lastSentAt = nowSeconds()
        FmoBeaconPacketBuilder.makeStatusPacket(config, identity, ssid)?.let { aprs.sendRawPacket(it.toByteArray()) }
        return packet
    }
}
