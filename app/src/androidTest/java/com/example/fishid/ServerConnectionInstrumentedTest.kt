package com.example.fishid

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.fishid.data.local.TokenManager
import com.example.fishid.data.remote.ApiNetworkException
import com.example.fishid.data.remote.RetrofitClient
import com.example.fishid.data.repository.AuthRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ServerConnectionInstrumentedTest {

    private lateinit var context: Context
    private lateinit var tokenManager: TokenManager

    @Before
    fun setup() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        tokenManager = TokenManager(context)
        tokenManager.clearSession()
        tokenManager.resetBaseUrlToAuto()
    }

    @Test
    fun physicalDeviceDoesNotUseEmulatorHostAndReachesLaravel() = runBlocking {
        assertFalse("Physical device must not detect as emulator", tokenManager.isEmulatorDevice())
        val baseUrl = tokenManager.getBaseUrl()
        assertEquals("http://127.0.0.1:8000/api/", baseUrl)
        assertFalse(tokenManager.getCandidateBaseUrls().any { it.contains("10.0.2.2") })

        val health = RetrofitClient.probeHealth(baseUrl)
        assertTrue("Expected /api/kesehatan to succeed: ${health.exceptionOrNull()?.message}", health.isSuccess)
        assertTrue(health.getOrThrow().databaseConnected)
    }

    @Test
    fun registerDuplicateLoginAndServerDownRecoveryWorkOnRealDevice() = runBlocking {
        val api = RetrofitClient.create(
            tokenProvider = { tokenManager.getToken() },
            baseUrlProvider = { tokenManager.getBaseUrl() },
            candidateBaseUrlsProvider = { tokenManager.getCandidateBaseUrls() },
            onWorkingBaseUrlFound = { tokenManager.rememberWorkingBaseUrl(it) }
        )
        val authRepo = AuthRepository(api, tokenManager)

        val uniqueEmail = "android.uji.${System.currentTimeMillis()}@fishyid.test"
        val password = "FishyTest123!"

        // 1. Register succeeds
        val regResult = authRepo.register("Pembudidaya Android", uniqueEmail, password, "08123450001")
        assertTrue("Expected register success: ${regResult.exceptionOrNull()?.message}", regResult.isSuccess)
        assertTrue(tokenManager.isLoggedIn())

        // 2. Duplicate email returns validation error (NOT network error)
        val dupResult = authRepo.register("Pembudidaya Duplikat", uniqueEmail, password, null)
        assertTrue(dupResult.isFailure)
        val dupErr = dupResult.exceptionOrNull()!!
        assertFalse(dupErr is ApiNetworkException)
        assertTrue("Expected duplicate email error, got: ${dupErr.message}", dupErr.message!!.contains("Email sudah digunakan"))

        // 3. Logout then login with created account succeeds
        authRepo.logout()
        assertFalse(tokenManager.isLoggedIn())
        val loginResult = authRepo.login(uniqueEmail, password)
        assertTrue("Expected login success: ${loginResult.exceptionOrNull()?.message}", loginResult.isSuccess)
        assertTrue(tokenManager.isLoggedIn())

        // 4. Server down / unreachable port gives clear connection error (not timeout & not "Mode offline aktif")
        tokenManager.saveBaseUrl("http://127.0.0.1:8099/api/")
        val downResult = authRepo.login(uniqueEmail, password)
        assertTrue(downResult.isFailure)
        val downErr = downResult.exceptionOrNull()!!
        assertTrue("Expected ApiNetworkException, got: ${downErr::class.java.simpleName}: ${downErr.message}", downErr is ApiNetworkException)
        assertFalse("Auth error must not mention Mode offline aktif: ${downErr.message}", downErr.message!!.contains("Mode offline aktif"))
        assertFalse("Local refused port must not falsely report timeout: ${downErr.message}", downErr.message!!.contains("timeout"))

        // 5. Server active again (reset to working port 8000) reconnects cleanly
        tokenManager.resetBaseUrlToAuto()
        val recoveredResult = authRepo.login(uniqueEmail, password)
        assertTrue("Expected recovery login success: ${recoveredResult.exceptionOrNull()?.message}", recoveredResult.isSuccess)

        tokenManager.clearSession()
    }
}
