package com.billguard.app

import android.content.Context
import com.billguard.app.domain.model.GstinRecord
import com.billguard.app.domain.repo.GstinRepository
import com.billguard.app.domain.usecase.ValidateGstinUseCase
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayInputStream

class ValidateGstinUseCaseTest {

    private val context: Context = mockk(relaxed = true)
    private val gstinRepository: GstinRepository = mockk(relaxed = true)
    private lateinit var useCase: ValidateGstinUseCase

    @Before
    fun setUp() {
        val stateCodesJson = """{"29": "Karnataka", "27": "Maharashtra", "36": "Telangana"}"""
        every { context.assets.open("state_codes.json") } returns ByteArrayInputStream(stateCodesJson.toByteArray())
        useCase = ValidateGstinUseCase(context, gstinRepository)
    }

    @Test
    fun testValidGstinMod36Checksum() {
        // Known valid GSTIN format & checksum: 29AAAAA0000A1ZY
        val isValid = useCase.verifyMod36Checksum("29AAAAA0000A1ZY")
        assertTrue("Expected valid GSTIN checksum to pass", isValid)
    }

    @Test
    fun testInvalidGstinMod36Checksum() {
        // Corrupted check character: 29AAAAA0000A1Z9 instead of ZY
        val isValid = useCase.verifyMod36Checksum("29AAAAA0000A1Z9")
        assertFalse("Expected corrupted GSTIN checksum to fail", isValid)
    }

    @Test
    fun testFullValidation_ValidGstin() = runBlocking {
        val gstin = "29AAAAA0000A1ZY"
        coEvery { gstinRepository.getCachedGstin(gstin) } returns GstinRecord(
            gstin = gstin,
            legalName = "SMART ENTERPRISES",
            tradeName = "Smart Store",
            status = "Active",
            registrationType = "Regular",
            stateCode = "29",
            stateName = "Karnataka"
        )

        val result = useCase(gstin, "Smart Store")
        assertTrue(result.isValidFormat)
        assertTrue(result.isChecksumValid)
        assertTrue(result.isValidStateCode)
        assertEquals("Karnataka", result.stateName)
        assertNotNull(result.record)
        assertTrue(result.storeNameMatchScore > 0.4f)
    }

    @Test
    fun testFullValidation_InvalidFormat() = runBlocking {
        val result = useCase("INVALID_GSTIN_123", "Store")
        assertFalse(result.isValidFormat)
        assertFalse(result.isChecksumValid)
    }
}
