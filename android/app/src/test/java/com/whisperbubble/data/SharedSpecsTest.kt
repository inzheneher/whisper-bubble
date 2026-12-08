package com.whisperbubble.data

import com.whisperbubble.testutil.SharedSpecs
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Validates shared/models.json and shared/prompts.json against the Android data classes. */
class SharedSpecsTest {

    // Strict on purpose: a misspelled key in shared/*.json must fail here, not fall back to a default.
    private val json = Json

    private val prompts: PromptCatalogFile by lazy {
        json.decodeFromString<PromptCatalogFile>(SharedSpecs.file("prompts.json").readText())
    }

    private val models: List<WhisperModelInfo> by lazy {
        json.decodeFromString<ModelCatalogFile>(SharedSpecs.file("models.json").readText()).models
    }

    @Test
    fun promptsDefineExactlyTheKnownLevels() {
        assertEquals(PostProcessLevel.entries.map { it.key }.toSet(), prompts.levels.keys)
    }

    @Test
    fun activeLevelsHaveNonBlankSystemPrompt() {
        PostProcessLevel.entries
            .filter { it != PostProcessLevel.OFF }
            .forEach { level ->
                val spec = prompts.levels.getValue(level.key)
                assertTrue("blank systemPrompt for ${level.key}", spec.systemPrompt.isNotBlank())
                assertTrue("blank label for ${level.key}", spec.label.isNotBlank())
                assertTrue("blank shortDescription for ${level.key}", spec.shortDescription.isNotBlank())
            }
    }

    @Test
    fun offLevelHasBlankSystemPrompt() {
        assertTrue(prompts.levels.getValue(PostProcessLevel.OFF.key).systemPrompt.isBlank())
    }

    @Test
    fun modelCatalogIsNotEmpty() {
        assertTrue(models.isNotEmpty())
    }

    @Test
    fun modelIdsAndFilenamesAreUnique() {
        assertEquals("duplicate id", models.size, models.map { it.id }.toSet().size)
        assertEquals("duplicate filename", models.size, models.map { it.filename }.toSet().size)
    }

    @Test
    fun modelEntriesAreWellFormed() {
        models.forEach { m ->
            assertTrue("${m.id}: url must be https", m.url.startsWith("https://"))
            assertTrue("${m.id}: url must end with /${m.filename}", m.url.endsWith("/${m.filename}"))
            assertTrue("${m.id}: filename must end with .bin", m.filename.endsWith(".bin"))
            // ModelCatalog.isDownloaded() treats files <= 1 MiB as incomplete.
            assertTrue("${m.id}: sizeBytes must exceed 1 MiB", m.sizeBytes > 1024L * 1024L)
            assertTrue("${m.id}: blank name", m.name.isNotBlank())
        }
    }

    @Test
    fun exactlyOneModelIsRecommended() {
        assertEquals(1, models.count { it.recommended })
    }

    @Test
    fun defaultSelectedModelExistsInCatalog() {
        val defaultId = UserSettings().selectedModelId
        assertTrue("default model '$defaultId' missing from models.json", models.any { it.id == defaultId })
    }

    @Test
    fun sizeMbRoundsDown() {
        val info = WhisperModelInfo(
            id = "x", name = "x", filename = "x.bin", url = "https://example.com/x.bin",
            sizeBytes = 3L * 1024 * 1024 + 5
        )
        assertEquals(3, info.sizeMb)
    }
}
