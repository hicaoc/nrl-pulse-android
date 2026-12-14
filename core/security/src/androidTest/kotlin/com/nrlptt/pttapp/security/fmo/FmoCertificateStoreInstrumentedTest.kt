package com.nrlptt.pttapp.security.fmo

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nrlptt.pttapp.security.KeystoreAesGcmSecretStore
import java.io.File
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FmoCertificateStoreInstrumentedTest {
    @Test fun deviceSeedSurvivesStoreRecreationWithoutPlaintextFile() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(context.cacheDir, "fmo-keystore-test").apply { deleteRecursively() }
        val secrets = KeystoreAesGcmSecretStore(context)
        val seed = ByteArray(32) { (it * 7 + 3).toByte() }
        try {
            FmoCertificateStore(directory, KeystoreFmoSecretStorage(secrets)).saveGeneratedDeviceSeed(seed)
            val restored = FmoCertificateStore(directory, KeystoreFmoSecretStorage(secrets))
            assertArrayEquals(seed, restored.load(FmoCertificateSlot.DEVICE_KEY))
            assertFalse(File(directory, "cert_devicekey.json").exists())
        } finally {
            restoredSecrets(secrets)
            directory.deleteRecursively()
        }
    }

    private fun restoredSecrets(secrets: KeystoreAesGcmSecretStore) {
        KeystoreFmoSecretStorage(secrets).delete()
    }
}
