package com.whisperbubble.postprocess

import com.whisperbubble.data.PostProcessLevel
import com.whisperbubble.data.PostProcessProvider
import com.whisperbubble.data.PromptCatalog
import com.whisperbubble.data.UserSettings
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.QueueDispatcher
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito.doReturn
import org.mockito.Mockito.mock
import java.util.concurrent.TimeUnit

/**
 * Covers PostProcessor through the OpenAI-compatible provider, the only one with a configurable base URL.
 * Prompt wording is not asserted, only that user-provided parts reach the request.
 */
class PostProcessorTest {

    private lateinit var server: MockWebServer
    private lateinit var processor: PostProcessor

    @Before
    fun setUp() {
        server = MockWebServer()
        // A request that a test did not expect fails at once instead of waiting for the read timeout.
        server.dispatcher = QueueDispatcher().apply { setFailFast(true) }
        server.start()
        val catalog = mock(PromptCatalog::class.java)
        // Stub every level: an unstubbed call would return null into a non-null Kotlin String.
        PostProcessLevel.entries.forEach { doReturn("").`when`(catalog).systemPromptFor(it) }
        doReturn(BASE_PROMPT).`when`(catalog).systemPromptFor(PostProcessLevel.MEDIUM)
        processor = PostProcessor(catalog)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun settings() = UserSettings(
        postProcessLevel = PostProcessLevel.MEDIUM,
        postProcessProvider = PostProcessProvider.OPENAI_COMPATIBLE,
        customBaseUrl = server.url("/v1/").toString(),
        customApiKey = " test-key ",
        customLlmModel = "test-model",
        customDictionary = "Kubernetes, Helm",
        customPostProcessPrompt = "Use Oxford comma",
        allowProfanity = true
    )

    private fun okResponse(content: String) = MockResponse()
        .setResponseCode(200)
        .setBody("""{"choices":[{"message":{"content":${Json.encodeToString(String.serializer(), content)}}}]}""")

    private fun process(text: String, s: UserSettings = settings()) = runBlocking { processor.processDetailed(text, s) }

    @Test
    fun blankInputReturnsEmptyWithoutRequest() {
        val r = process("   ")
        assertEquals("", r.text)
        assertFalse(r.applied)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun levelOffReturnsTrimmedInputWithoutRequest() {
        val r = process("  hello  ", settings().copy(postProcessLevel = PostProcessLevel.OFF))
        assertEquals("hello", r.text)
        assertFalse(r.applied)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun providerNoneReturnsTrimmedInputWithoutRequest() {
        val r = process(" hello ", settings().copy(postProcessProvider = PostProcessProvider.NONE))
        assertEquals("hello", r.text)
        assertFalse(r.applied)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun missingApiKeyReturnsInputWithoutRequest() {
        val r = process("hello", settings().copy(customApiKey = "  "))
        assertEquals("hello", r.text)
        assertFalse(r.applied)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun blankBasePromptReturnsInputWithoutRequest() {
        val r = process("hello", settings().copy(postProcessLevel = PostProcessLevel.STRONG))
        assertEquals("hello", r.text)
        assertFalse(r.applied)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun missingKeyOfBuiltInProvidersSendsNoRequest() {
        listOf(PostProcessProvider.GEMINI, PostProcessProvider.OPENAI, PostProcessProvider.CLAUDE).forEach { provider ->
            val r = process(
                "hello",
                settings().copy(postProcessProvider = provider, geminiApiKey = "", openAiApiKey = "", claudeApiKey = "")
            )
            assertEquals("$provider", "hello", r.text)
            assertFalse("$provider", r.applied)
            // A network attempt (these providers use fixed hosts) would always set an error.
            assertNull("$provider", r.error)
        }
    }

    @Test
    fun blankBaseUrlReturnsInputWithoutRequest() {
        val r = process("hello", settings().copy(customBaseUrl = "  "))
        assertEquals("hello", r.text)
        assertFalse(r.applied)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun baseUrlWithoutTrailingSlashHitsSameEndpoint() {
        server.enqueue(okResponse("ok"))
        process("hello", settings().copy(customBaseUrl = server.url("/v1").toString()))
        assertEquals("/v1/chat/completions", server.takeRequest(5, TimeUnit.SECONDS)!!.path)
    }

    @Test
    fun successfulCallReturnsTrimmedModelOutput() {
        server.enqueue(okResponse("  Cleaned text.  "))
        val r = process("  hello world ")
        assertEquals("Cleaned text.", r.text)
        assertTrue(r.applied)
        assertNull(r.error)
    }

    @Test
    fun requestHasExpectedEndpointHeadersAndBody() {
        server.enqueue(okResponse("ok"))
        process("  hello world ")

        val req = server.takeRequest(5, TimeUnit.SECONDS)
        assertNotNull(req)
        req!!
        assertEquals("/v1/chat/completions", req.path)
        assertEquals("Bearer test-key", req.getHeader("Authorization"))

        val body = Json.parseToJsonElement(req.body.readUtf8()).jsonObject
        assertEquals("test-model", body.getValue("model").jsonPrimitive.content)
        val messages = body.getValue("messages").jsonArray.map { it.jsonObject }
        assertEquals(listOf("system", "user"), messages.map { it.getValue("role").jsonPrimitive.content })

        val system = messages[0].getValue("content").jsonPrimitive.content
        assertTrue(system.startsWith(BASE_PROMPT))
        assertTrue("dictionary must reach the prompt", system.contains("Kubernetes, Helm"))
        assertTrue("custom rules must reach the prompt", system.contains("Use Oxford comma"))
        assertEquals("hello world", messages[1].getValue("content").jsonPrimitive.content)
    }

    @Test
    fun profanitySettingChangesSystemPrompt() {
        server.enqueue(okResponse("ok"))
        server.enqueue(okResponse("ok"))
        process("hello", settings().copy(allowProfanity = true))
        process("hello", settings().copy(allowProfanity = false))

        fun nextSystemPrompt(): String {
            val req = server.takeRequest(5, TimeUnit.SECONDS)!!
            val body = Json.parseToJsonElement(req.body.readUtf8()).jsonObject
            return body.getValue("messages").jsonArray[0].jsonObject.getValue("content").jsonPrimitive.content
        }
        assertNotEquals(nextSystemPrompt(), nextSystemPrompt())
    }

    @Test
    fun blankModelOutputFallsBackToInputAndIsNotApplied() {
        server.enqueue(okResponse("   "))
        val r = process("hello")
        assertEquals("hello", r.text)
        assertFalse(r.applied)
    }

    @Test
    fun responseWithoutChoicesFallsBackToInputAndIsNotApplied() {
        server.enqueue(MockResponse().setResponseCode(200).setBody("{}"))
        val r = process("hello")
        assertEquals("hello", r.text)
        assertFalse(r.applied)
        assertNull(r.error)
    }

    @Test
    fun nullContentIsNotInsertedAsText() {
        // Regression: JSON null used to come back as the literal string "null".
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"choices":[{"message":{"content":null}}]}"""))
        val r = process("hello")
        assertEquals("hello", r.text)
        assertFalse(r.applied)
    }

    @Test
    fun blankModelNameFallsBackToDefault() {
        server.enqueue(okResponse("ok"))
        process("hello", settings().copy(customLlmModel = "  "))
        val body = Json.parseToJsonElement(server.takeRequest(5, TimeUnit.SECONDS)!!.body.readUtf8()).jsonObject
        assertEquals(UserSettings().customLlmModel, body.getValue("model").jsonPrimitive.content)
    }

    @Test
    fun httpErrorReturnsInputWithError() {
        server.enqueue(MockResponse().setResponseCode(500).setBody("boom"))
        val r = process(" hello ")
        assertEquals("hello", r.text)
        assertFalse(r.applied)
        assertTrue(r.error.orEmpty().contains("HTTP 500"))
    }

    @Test
    fun malformedResponseReturnsInputWithError() {
        server.enqueue(MockResponse().setResponseCode(200).setBody("not json"))
        val r = process("hello")
        assertEquals("hello", r.text)
        assertFalse(r.applied)
        assertNotNull(r.error)
    }

    private companion object {
        const val BASE_PROMPT = "BASE PROMPT"
    }
}
