package com.nrlptt.pttapp.platform.push

import androidx.test.platform.app.InstrumentationRegistry
import com.nrlptt.pttapp.model.PttKeyBinding
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PttKeyBindingStoreTest {
    @Test fun bindingAndSoftwareSwitchSurviveRecreation() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = PttKeyBindingStore(context)
        store.save(PttKeyBinding(634, "android.intent.action.PTT_DOWN", "android.intent.action.PTT_UP"))
        store.setSoftwarePttEnabled(false)
        val restored = PttKeyBindingStore(context)
        assertEquals(634, restored.load().keyCode)
        assertEquals("android.intent.action.PTT_DOWN", restored.load().downAction)
        assertEquals("android.intent.action.PTT_UP", restored.load().upAction)
        assertFalse(restored.isSoftwarePttEnabled())
        restored.clearBinding()
        restored.setSoftwarePttEnabled(true)
        assertTrue(restored.isSoftwarePttEnabled())
    }
}
