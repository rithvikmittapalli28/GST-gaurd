package com.billguard.app

import android.content.Context
import com.billguard.app.domain.model.Bill
import com.billguard.app.domain.model.BillItem
import com.billguard.app.domain.model.ExpenseCategory
import com.billguard.app.domain.repo.UserPreferencesRepository
import com.billguard.app.domain.usecase.CategorizeBillUseCase
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayInputStream

class CategorizeBillUseCaseTest {

    private val context: Context = mockk(relaxed = true)
    private val userPreferencesRepository: UserPreferencesRepository = mockk(relaxed = true)
    private lateinit var useCase: CategorizeBillUseCase

    @Before
    fun setUp() {
        val keywordsJson = """{"Groceries": ["milk", "bread"], "Medical": ["paracetamol", "capsule"]}"""
        every { context.assets.open("category_keywords.json") } returns ByteArrayInputStream(keywordsJson.toByteArray())
        useCase = CategorizeBillUseCase(context, userPreferencesRepository)
    }

    @Test
    fun testUserOverrideTakesPrecedence() = runBlocking {
        val item = BillItem("1", "b1", "Special Item", 1.0, 100.0, 100.0, 0.0, null, null, null, 100.0)
        coEvery { userPreferencesRepository.getCategoryOverride("Special Item") } returns "Education"

        val classification = useCase.categorizeItem(item, "Some Store")
        assertEquals(ExpenseCategory.EDUCATION, classification.category)
        assertEquals("OVERRIDE", classification.source)
    }

    @Test
    fun testKeywordMatchingFallback() = runBlocking {
        val item = BillItem("2", "b1", "Amul Fresh Milk 500ml", 1.0, 30.0, 30.0, 0.0, null, null, null, 30.0)
        coEvery { userPreferencesRepository.getCategoryOverride(any()) } returns null

        val classification = useCase.categorizeItem(item, null)
        assertEquals(ExpenseCategory.GROCERIES, classification.category)
        assertEquals("RULE", classification.source)
    }
}
