package com.nrlptt.pttapp.security

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class KeystoreSecretStoreTest {
    @Test fun androidKeystorePersistsCiphertextAcrossInstances() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val alias = "test-${System.nanoTime()}"
        val root = File(context.noBackupFilesDir, alias).apply { mkdirs() }
        try {
            val first = KeystoreAesGcmSecretStore(context, root, alias)
            first.put("nrl/server", "password", "private".toByteArray())
            assertTrue(root.walkTopDown().filter { it.isFile }.none { it.readBytes().toString(Charsets.ISO_8859_1).contains("private") })
            val restored = KeystoreAesGcmSecretStore(context, root, alias)
            assertArrayEquals("private".toByteArray(), restored.get("nrl/server", "password"))
            restored.clearNamespace("nrl/server")
        } finally {
            root.deleteRecursively()
            KeystoreAesGcmSecretStore.deleteKey(alias)
        }
    }
}
