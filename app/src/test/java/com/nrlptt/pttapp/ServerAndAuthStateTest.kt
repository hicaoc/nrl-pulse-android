package com.nrlptt.pttapp

import com.nrlptt.pttapp.model.AppAction
import com.nrlptt.pttapp.model.AppStateReducer
import com.nrlptt.pttapp.model.AppUiState
import com.nrlptt.pttapp.model.ServerProfile
import com.nrlptt.pttapp.model.customServer
import com.nrlptt.pttapp.model.displayName
import com.nrlptt.pttapp.model.hasSelectedServer
import com.nrlptt.pttapp.model.shouldShowTopLoginButton
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerAndAuthStateTest {
    @Test fun defaultServerNameUsesLocaleButCustomNamesArePreserved() {
        assertEquals("Select Server", ServerProfile().displayName("Select Server"))
        assertEquals("选择服务器", ServerProfile(name = "Select Server").displayName("选择服务器"))
        assertEquals("My Server", customServer(null, "My Server", "host", "60050", "https://example.com")!!.displayName("Select Server"))
    }

    @Test fun customServerValidationNormalizesAndRejectsInvalidInput() {
        val server = customServer(null, " Local ", " 127.0.0.1 ", "60050", "http://127.0.0.1:8080/")!!
        assertEquals("Local", server.name)
        assertEquals("127.0.0.1", server.udpHost)
        assertEquals(60050, server.udpPort)
        assertEquals("http://127.0.0.1:8080", server.apiUrl)
        assertTrue(server.isCustom)
        assertNull(customServer(null, "", "", "60050", "https://example.com"))
        assertNull(customServer(null, "", "host", "0", "https://example.com"))
        assertNull(customServer(null, "", "host", "65536", "https://example.com"))
        assertNull(customServer(null, "", "host", "60050", "ftp://example.com"))
    }

    @Test fun customServerUpdateAndDeletePreserveSelectionRules() {
        val original = customServer(null, "One", "one.example", "60050", "https://one.example")!!
        val replacement = customServer(null, "Two", "two.example", "60051", "https://two.example")!!
        var state = AppStateReducer.reduce(AppUiState(), AppAction.AddServer(original))
        state = AppStateReducer.reduce(state, AppAction.SelectServer(original))
        state = AppStateReducer.reduce(state, AppAction.UpdateServer(original.id, replacement))
        assertEquals(replacement, state.selectedServer)
        assertEquals(listOf(replacement), state.servers)
        state = AppStateReducer.reduce(state, AppAction.DeleteServer(replacement.id))
        assertTrue(state.servers.isEmpty())
        assertEquals(ServerProfile(), state.selectedServer)
        assertFalse(state.isLoggedIn)
    }

    @Test fun legalGuestLoginAndLoadingStatesAreExplicit() {
        var state = AppStateReducer.reduce(AppUiState(), AppAction.SetLegalConsent(true))
        assertTrue(state.hasAcceptedLegal)
        state = AppStateReducer.reduce(state.copy(isLoggedIn = true), AppAction.GuestLogin("bg4ham", 7))
        assertFalse(state.isLoggedIn)
        assertTrue(state.isGuestMode)
        state = AppStateReducer.reduce(state, AppAction.Login("user", "password", true))
        assertTrue(state.isLoggingIn)
        state = AppStateReducer.reduce(state.copy(isLoggingIn = false, errorMessage = "old"), AppAction.LoginWithOidcCredentials("BG1ABC", "secret"))
        assertTrue(state.isLoggingIn)
        assertNull(state.errorMessage)
        state = AppStateReducer.reduce(state.copy(isLoggingIn = false, errorMessage = "old"), AppAction.LoginWithLongToken("hamid_pat_123"))
        assertTrue(state.isLoggingIn)
        assertNull(state.errorMessage)
        state = AppStateReducer.reduce(state.copy(isLoggingIn = false, errorMessage = "old"), AppAction.LoginWithDeviceMac("BG1ABC", "secret"))
        assertTrue(state.isLoggingIn)
        assertNull(state.errorMessage)
        state = AppStateReducer.reduce(state, AppAction.RefreshServers)
        assertTrue(state.isLoadingServers)
    }

    @Test fun topLoginButtonHiddenWithoutServerOrWhenServerLoggedIn() {
        val unselectedDefault = AppUiState()
        assertFalse(unselectedDefault.selectedServer.hasSelectedServer())
        assertFalse(unselectedDefault.shouldShowTopLoginButton())

        val unselectedLoadedFromPrefs = AppUiState(
            selectedServer = ServerProfile(id = "nrl.xzfer.com:60050", name = "选择服务器", udpHost = "nrl.xzfer.com"),
        )
        assertFalse(unselectedLoadedFromPrefs.selectedServer.hasSelectedServer())
        assertFalse(unselectedLoadedFromPrefs.shouldShowTopLoginButton())

        val selectedUnlogged = AppUiState(
            selectedServer = ServerProfile(id = "nrl.example:60050", name = "NRL 主服", udpHost = "nrl.example"),
            isLoggedIn = false,
        )
        assertTrue(selectedUnlogged.selectedServer.hasSelectedServer())
        assertTrue(selectedUnlogged.shouldShowTopLoginButton())

        assertFalse(selectedUnlogged.copy(isLoggedIn = true).shouldShowTopLoginButton())
        assertFalse(selectedUnlogged.copy(savedLoginHosts = setOf("nrl.example")).shouldShowTopLoginButton())

        val customUnlogged = AppUiState(
            selectedServer = customServer(null, "My Server", "127.0.0.1", "60050", "http://127.0.0.1:8080")!!,
        )
        assertTrue(customUnlogged.shouldShowTopLoginButton())
        assertFalse(customUnlogged.copy(savedLoginHosts = setOf("127.0.0.1")).shouldShowTopLoginButton())
    }
}
