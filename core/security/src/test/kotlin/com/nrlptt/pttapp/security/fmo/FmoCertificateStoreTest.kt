package com.nrlptt.pttapp.security.fmo

import com.nrlptt.pttapp.protocol.FmoBase64Url
import com.nrlptt.pttapp.protocol.FmoEd25519
import java.io.File
import java.nio.file.Files
import java.util.UUID
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class FmoCertificateStoreTest {
    private lateinit var directory: File
    private lateinit var secrets: MemoryFmoSecretStorage
    private lateinit var store: FmoCertificateStore
    @Before fun setUp() {
        directory = Files.createTempDirectory("FmoCertificateStoreTest-${UUID.randomUUID()}").toFile().also { it.delete() }
        secrets = MemoryFmoSecretStorage()
        store = FmoCertificateStore(directory, secrets)
    }
    @After fun tearDown() { directory.deleteRecursively() }

    @Test fun fourSlotImportLoadsIdentityAndCertificates() {
        val f = validCertificates()
        store.importSet(f.user, f.intermediate, f.root, f.deviceKey, 1500)
        assertEquals("BD4XGT", store.validateIdentity(1500).callsign)
        assertEquals(796uL, store.validateIdentity(1500).uid)
        assertArrayEquals(f.user, store.load(FmoCertificateSlot.USER))
        assertArrayEquals(f.intermediate, store.load(FmoCertificateSlot.INTERMEDIATE))
        assertArrayEquals(f.root, store.load(FmoCertificateSlot.ROOT))
        assertArrayEquals(ByteArray(32) { it.toByte() }, store.load(FmoCertificateSlot.DEVICE_KEY))
    }

    @Test fun identityValidationCacheSurvivesRestartAndChangesWithCertificates() {
        val f = validCertificates()
        store.importSet(f.user, f.intermediate, f.root, f.deviceKey, 1500)
        assertEquals(1, store.fullValidationCount)
        store.validateIdentity(1500)
        assertEquals(1, store.fullValidationCount)
        val restarted = FmoCertificateStore(directory, secrets)
        assertEquals("BD4XGT", restarted.validateIdentity(1500).callsign)
        assertEquals(0, restarted.fullValidationCount)
        restarted.importCertificate(FmoCertificateSlot.USER, change(f.user, "iat" to 1600), 1500)
        assertEquals(1, restarted.fullValidationCount)
        restarted.validateIdentity(1500)
        assertEquals(1, restarted.fullValidationCount)
        assertKind(FmoCertErrorKind.EXPIRED) { restarted.validateIdentity(2000) }
        assertEquals(2, restarted.fullValidationCount)
    }

    @Test fun deviceSeedIsOnlyWrittenToSecretStorage() {
        val f = validCertificates()
        store.importSet(f.user, f.intermediate, f.root, f.deviceKey, 1500)
        assertEquals(setOf("cert_user.json", "cert_int.json", "cert_root.json"), directory.list()!!.toSet())
        directory.listFiles()!!.forEach { file ->
            assertFalse(file.readBytes().containsSequence(ByteArray(32) { it.toByte() }))
            assertFalse(file.readText().contains("seed"))
        }
        assertEquals(1, secrets.writeCount)
    }

    @Test fun importSetIsAtomicWhenCertificateInvalid() {
        val f = validCertificates()
        val bad = JSONObject().put("issuerSn", 1001).put("iat", 1000).put("exp", 2000)
            .put("subject", JSONObject().put("callsign", "BD4XGT").put("uid", 796)).toString().toByteArray()
        assertKind(FmoCertErrorKind.MISSING_FIELD) { store.importSet(bad, f.intermediate, f.root, f.deviceKey, 1500) }
        assertNull(secrets.savedData)
        assertFalse(directory.exists())
    }

    @Test fun expiredUserFailsValidation() {
        val f = validCertificates(); store.importSet(f.user, f.intermediate, f.root, f.deviceKey, 1500)
        assertKind(FmoCertErrorKind.EXPIRED) { store.validateIdentity(2000) }
    }

    @Test fun expiredIntermediateFailsImport() {
        val f = validCertificates()
        assertKind(FmoCertErrorKind.EXPIRED) { store.importSet(f.user, change(f.intermediate, "exp" to 1499), f.root, f.deviceKey, 1500) }
    }

    @Test fun mismatchedDevicePrivateAndPublicKeysRejected() {
        val f = validCertificates()
        val wrong = JSONObject().put("seed", FmoBase64Url.encode(ByteArray(32) { 0xff.toByte() })).toString().toByteArray()
        assertKind(FmoCertErrorKind.DEVICE_KEY_MISMATCH) { store.importSet(f.user, f.intermediate, f.root, wrong, 1500) }
        assertNull(secrets.savedData)
    }

    @Test fun userAndIntermediateFromDifferentSetsRejected() {
        val f = validCertificates()
        assertKind(FmoCertErrorKind.SET_MISMATCH) { store.importSet(change(f.user, "issuerSn" to 1002), f.intermediate, f.root, f.deviceKey, 1500) }
    }

    @Test fun intermediateAndRootFromDifferentSetsRejected() {
        val f = validCertificates()
        val root = JSONObject(String(f.root)); root.getJSONObject("subject").put("publicKey", FmoBase64Url.encode(ByteArray(32) { 0x42 }))
        assertKind(FmoCertErrorKind.SET_MISMATCH) { store.importSet(f.user, f.intermediate, root.toString().toByteArray(), f.deviceKey, 1500) }
    }

    @Test fun aprsConfigurationValidatesStoreBeforeNetworkUse() {
        val f = validCertificates(); store.importSet(f.user, f.intermediate, f.root, f.deviceKey, 1500)
        assertKind(FmoCertErrorKind.EXPIRED) { FmoAprsConfiguration("rotate.aprs2.net", store, 7, 2000) }
        val config = FmoAprsConfiguration("rotate.aprs2.net", store, 7, 1500)
        assertEquals(796uL, config.identity.uid)
        assertEquals("BD4XGT-7", config.callsign)
    }

    @Test fun callsignAndUidComeFromCertificateAndSsidIndependent() {
        val identity = FmoIdentity("bd4xgt", 796u)
        assertEquals("BD4XGT", identity.callsign)
        assertEquals("BD4XGT", identity.aprsCallsign(null))
        assertEquals("BD4XGT", identity.aprsCallsign(0))
        assertEquals("BD4XGT-15", identity.aprsCallsign(15))
        assertTrue(runCatching { identity.aprsCallsign(16) }.isFailure)
    }

    @Test fun loadAndDeleteMissingSlotsReportErrors() {
        assertKind(FmoCertErrorKind.MISSING_SLOT) { store.load(FmoCertificateSlot.USER) }
        store.delete(FmoCertificateSlot.DEVICE_KEY)
        assertNull(secrets.savedData)
        val f = validCertificates(); store.importSet(f.user, f.intermediate, f.root, f.deviceKey, 1500)
        store.delete(FmoCertificateSlot.USER)
        assertKind(FmoCertErrorKind.MISSING_SLOT) { store.load(FmoCertificateSlot.USER) }
        store.deleteAll()
        assertEquals(emptyList<String>(), directory.list()!!.toList())
        assertNull(secrets.savedData)
    }

    @Test fun singleSlotImportValidatesWithoutReplacingOnFailure() {
        val f = validCertificates(); store.importSet(f.user, f.intermediate, f.root, f.deviceKey, 1500)
        val wrong = JSONObject().put("seed", FmoBase64Url.encode(ByteArray(32) { 9 })).toString().toByteArray()
        assertKind(FmoCertErrorKind.DEVICE_KEY_MISMATCH) { store.importCertificate(FmoCertificateSlot.DEVICE_KEY, wrong, 1500) }
        assertArrayEquals(ByteArray(32) { it.toByte() }, store.load(FmoCertificateSlot.DEVICE_KEY))
    }

    @Test fun malformedJsonAndWrongCertificateTypesRejected() {
        assertKind(FmoCertErrorKind.INVALID_JSON) { store.importCertificate(FmoCertificateSlot.USER, "not json".toByteArray(), 1500) }
        val f = validCertificates()
        assertKind(FmoCertErrorKind.INVALID_CERTIFICATE) { store.importCertificate(FmoCertificateSlot.ROOT, f.intermediate, 1500) }
    }

    @Test fun privateKeyFieldsRejectedRecursively() {
        val f = validCertificates()
        val user = JSONObject(String(f.user)); user.getJSONObject("subject").put("privateKey", "bad")
        val intermediate = JSONObject(String(f.intermediate)); intermediate.put("extensions", JSONObject().put("nested", JSONObject().put("device_key", "bad")))
        val root = JSONObject(String(f.root)); root.put("extra", org.json.JSONArray().put(JSONObject().put("seed", "bad")))
        listOf(
            Triple(FmoCertificateSlot.USER, user.toString().toByteArray(), f),
            Triple(FmoCertificateSlot.INTERMEDIATE, intermediate.toString().toByteArray(), f),
            Triple(FmoCertificateSlot.ROOT, root.toString().toByteArray(), f),
        ).forEach { (slot, candidate, fixture) ->
            assertKind(FmoCertErrorKind.PRIVATE_KEY_MATERIAL) {
                store.importSet(if (slot == FmoCertificateSlot.USER) candidate else fixture.user,
                    if (slot == FmoCertificateSlot.INTERMEDIATE) candidate else fixture.intermediate,
                    if (slot == FmoCertificateSlot.ROOT) candidate else fixture.root, fixture.deviceKey, 1500)
            }
            assertNull(secrets.savedData)
            assertFalse(directory.exists())
        }
    }

    @Test fun normalSignatureAndExtensionFieldsRemainCompatible() {
        val f = validCertificates()
        store.importSet(change(f.user, "signature" to "normal"), change(f.intermediate, "extensions" to JSONObject().put("isCA", true)), change(f.root, "signature" to "root"), f.deviceKey, 1500)
        assertEquals(796uL, store.validateIdentity(1500).uid)
    }

    @Test fun rootStagingWriteFailureLeavesPreviousSuiteUsable() {
        val original = validCertificates(); store.importSet(original.user, original.intermediate, original.root, original.deviceKey, 1500)
        val replacement = validCertificates(ByteArray(32) { (it + 1).toByte() }, "BD4NEW", 999u)
        val files = FailingFileStorage().apply { failRootWrites = true }
        val failing = FmoCertificateStore(directory, secrets, files)
        assertTrue(runCatching { failing.importSet(replacement.user, replacement.intermediate, replacement.root, replacement.deviceKey, 1500) }.isFailure)
        assertOriginal(original)
        assertEquals(setOf("cert_user.json", "cert_int.json", "cert_root.json"), directory.list()!!.toSet())
    }

    @Test fun secretFailureAfterWriteRollsBackFilesAndOldSecret() {
        val original = validCertificates(); store.importSet(original.user, original.intermediate, original.root, original.deviceKey, 1500)
        val replacement = validCertificates(ByteArray(32) { (it + 1).toByte() }, "BD4NEW", 999u)
        secrets.failNextSaveAfterWrite = true
        assertTrue(runCatching { store.importSet(replacement.user, replacement.intermediate, replacement.root, replacement.deviceKey, 1500) }.isFailure)
        assertOriginal(original)
    }

    @Test fun everyImportRestoresDirectoryPermissions() {
        val f = validCertificates(); store.importSet(f.user, f.intermediate, f.root, f.deviceKey, 1500)
        java.nio.file.Files.setPosixFilePermissions(directory.toPath(), java.nio.file.attribute.PosixFilePermissions.fromString("rwxr-xr-x"))
        store.importCertificate(FmoCertificateSlot.USER, f.user, 1500)
        assertEquals("rwx------", java.nio.file.attribute.PosixFilePermissions.toString(java.nio.file.Files.getPosixFilePermissions(directory.toPath())))
    }

    @Test fun backupRestoreFailurePreservesStagingAndReportsPath() {
        val original = validCertificates(); store.importSet(original.user, original.intermediate, original.root, original.deviceKey, 1500)
        val replacement = validCertificates(ByteArray(32) { (it + 1).toByte() }, "BD4NEW", 999u)
        val files = FailingFileStorage().apply { failRootBackupRestore = true }
        val failing = FmoCertificateStore(directory, secrets, files)
        secrets.failNextSaveAfterWrite = true
        val error = runCatching { failing.importSet(replacement.user, replacement.intermediate, replacement.root, replacement.deviceKey, 1500) }.exceptionOrNull()!!
        assertTrue(error.message!!.contains("回滚未完成"))
        val staging = directory.listFiles()!!.filter { it.name.startsWith(".staging-") }.single()
        assertTrue(error.message!!.contains(staging.path))
        assertArrayEquals(original.root, staging.resolve("backup-cert_root.json").readBytes())
        assertArrayEquals(original.user, store.load(FmoCertificateSlot.USER))
        assertArrayEquals(original.intermediate, store.load(FmoCertificateSlot.INTERMEDIATE))
        assertArrayEquals(ByteArray(32) { it.toByte() }, store.load(FmoCertificateSlot.DEVICE_KEY))
    }

    @Test fun successfulCommitReportsStagingCleanupFailureWithPath() {
        val original = validCertificates(); store.importSet(original.user, original.intermediate, original.root, original.deviceKey, 1500)
        val replacement = validCertificates(ByteArray(32) { (it + 1).toByte() }, "BD4NEW", 999u)
        val failing = FmoCertificateStore(directory, secrets, FailingFileStorage().apply { failStagingRemoval = true })
        val error = runCatching { failing.importSet(replacement.user, replacement.intermediate, replacement.root, replacement.deviceKey, 1500) }.exceptionOrNull()!!
        assertTrue(error.message!!.contains("清理"))
        val staging = directory.listFiles()!!.filter { it.name.startsWith(".staging-") }.single()
        assertTrue(error.message!!.contains(staging.path))
        assertEquals("BD4NEW", failing.validateIdentity(1500).callsign)
        assertArrayEquals(ByteArray(32) { (it + 1).toByte() }, failing.load(FmoCertificateSlot.DEVICE_KEY))
    }

    private data class Fixture(val user: ByteArray, val intermediate: ByteArray, val root: ByteArray, val deviceKey: ByteArray)
    private fun validCertificates(seed: ByteArray = ByteArray(32) { it.toByte() }, callsign: String = "BD4XGT", uid: ULong = 796u): Fixture {
        val public = FmoBase64Url.encode(FmoEd25519.publicKey(seed))
        val rootKey = FmoBase64Url.encode(ByteArray(32) { 0x11 })
        val intKey = FmoBase64Url.encode(ByteArray(32) { 0x22 })
        val user = JSONObject().put("issuerSn", 1001).put("iat", 1000).put("exp", 2000)
            .put("subject", JSONObject().put("callsign", callsign).put("uid", uid.toLong()).put("publicKey", public)).toString().toByteArray()
        val intermediate = JSONObject().put("sn", 1001).put("type", "intermediateCA").put("iat", 900).put("exp", 3000)
            .put("issuer", JSONObject().put("sn", 1).put("name", "BG5ESN").put("publicKey", rootKey))
            .put("subject", JSONObject().put("name", "BG5ESN").put("publicKey", intKey)).toString().toByteArray()
        val root = JSONObject().put("sn", 1).put("type", "rootCA").put("iat", 800).put("exp", 4000)
            .put("issuer", JSONObject().put("name", "BG5ESN")).put("subject", JSONObject().put("name", "BG5ESN").put("publicKey", rootKey)).toString().toByteArray()
        val device = JSONObject().put("type", "deviceKey").put("seed", FmoBase64Url.encode(seed)).put("pubKey", public).toString().toByteArray()
        return Fixture(user, intermediate, root, device)
    }
    private fun change(data: ByteArray, vararg changes: Pair<String, Any>): ByteArray = JSONObject(String(data)).apply { changes.forEach { put(it.first, it.second) } }.toString().toByteArray()
    private fun assertKind(kind: FmoCertErrorKind, block: () -> Unit) {
        val error = runCatching(block).exceptionOrNull() as? FmoCertificateStoreException
        assertEquals(kind, error?.kind)
    }
    private fun assertOriginal(f: Fixture) {
        assertArrayEquals(f.user, store.load(FmoCertificateSlot.USER))
        assertArrayEquals(f.intermediate, store.load(FmoCertificateSlot.INTERMEDIATE))
        assertArrayEquals(f.root, store.load(FmoCertificateSlot.ROOT))
        assertArrayEquals(ByteArray(32) { it.toByte() }, store.load(FmoCertificateSlot.DEVICE_KEY))
        assertEquals("BD4XGT", store.validateIdentity(1500).callsign)
    }
    private fun ByteArray.containsSequence(sequence: ByteArray): Boolean = indices.any { start -> start + sequence.size <= size && copyOfRange(start, start + sequence.size).contentEquals(sequence) }
}

private class FailingFileStorage : FmoCertificateFileStorage {
    private val wrapped = FmoDefaultFileStorage()
    var failRootWrites = false
    var failRootBackupRestore = false
    var failStagingRemoval = false
    override fun exists(file: File) = wrapped.exists(file)
    override fun createDirectory(file: File) = wrapped.createDirectory(file)
    override fun setPermissions(permissions: Int, file: File) = wrapped.setPermissions(permissions, file)
    override fun read(file: File) = wrapped.read(file)
    override fun write(data: ByteArray, file: File) {
        if (failRootWrites && file.name == "cert_root.json") throw java.io.IOException("injected")
        wrapped.write(data, file)
    }
    override fun move(source: File, destination: File) {
        if (failRootBackupRestore && source.name == "backup-cert_root.json") throw java.io.IOException("injected")
        wrapped.move(source, destination)
    }
    override fun remove(file: File) {
        if (failStagingRemoval && file.name.startsWith(".staging-")) throw java.io.IOException("injected")
        wrapped.remove(file)
    }
}
