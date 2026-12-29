package com.sintonia.iptv.domain.security

import com.sintonia.iptv.data.local.CategoryEntity
import com.sintonia.iptv.data.local.CategoryPreferenceEntity
import com.sintonia.iptv.data.local.ContentType
import com.sintonia.iptv.data.repository.CurationRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ParentalLockAndCurationTest {

    @Test
    fun `pin hashing verifies valid pin and rejects invalid pin`() {
        val salt = ParentalLockManager.generateSalt()
        val hash = ParentalLockManager.hashPin("4821", salt)

        assertTrue(ParentalLockManager.isValidPinFormat("4821"))
        assertFalse(ParentalLockManager.isValidPinFormat("482"))
        assertFalse(ParentalLockManager.isValidPinFormat("abcd"))
        assertTrue(ParentalLockManager.verifyHash("4821", salt, hash))
        assertFalse(ParentalLockManager.verifyHash("1234", salt, hash))
    }

    @Test
    fun `detects likely adult category names`() {
        assertTrue(ParentalLockManager.isLikelyAdultCategory("Canais Adultos +18"))
        assertTrue(ParentalLockManager.isLikelyAdultCategory("XXX 24h"))
        assertTrue(ParentalLockManager.isLikelyAdultCategory("Filmes +18"))
        assertTrue(ParentalLockManager.isLikelyAdultCategory("18+"))
        assertFalse(ParentalLockManager.isLikelyAdultCategory("Esporte 118+"))
        assertFalse(ParentalLockManager.isLikelyAdultCategory("Esportes ao vivo"))
        assertFalse(ParentalLockManager.isLikelyAdultCategory("Infantil"))
    }

    @Test
    fun `curation orders pinned first hides hidden and respects custom order`() {
        val cats = listOf(
            CategoryEntity(1, ContentType.LIVE, "c1", "Notícias", 0),
            CategoryEntity(1, ContentType.LIVE, "c2", "Esportes", 1),
            CategoryEntity(1, ContentType.LIVE, "c3", "Adultos", 2),
            CategoryEntity(1, ContentType.LIVE, "c4", "Filmes", 3)
        )
        val prefs = listOf(
            CategoryPreferenceEntity(1, 1, ContentType.LIVE, "c3", isHidden = true, isLocked = true),
            CategoryPreferenceEntity(1, 1, ContentType.LIVE, "c4", isPinned = true, customOrder = 5),
            CategoryPreferenceEntity(1, 1, ContentType.LIVE, "c2", customOrder = 0),
            CategoryPreferenceEntity(1, 1, ContentType.LIVE, "c1", customOrder = 1)
        )

        val visible = CurationRepository.applyPreferences(cats, prefs, includeHidden = false)
        assertEquals(listOf("c4", "c2", "c1"), visible.map { it.category.categoryId })

        val all = CurationRepository.applyPreferences(cats, prefs, includeHidden = true)
        assertEquals(4, all.size)
        assertTrue(all.first { it.category.categoryId == "c3" }.isLocked)
    }
}
