package com.example.spring_ai_kotlin.service.customersupport

import ai.koog.agents.chatMemory.feature.InMemoryChatHistoryProvider
import ai.koog.agents.core.tools.ToolDescriptor
import ai.koog.agents.core.tools.reflect.ToolFromCallable
import ai.koog.agents.ext.agent.SubgraphWithTaskUtils
import ai.koog.agents.testing.tools.getMockExecutor
import ai.koog.prompt.Prompt
import ai.koog.prompt.executor.model.PromptExecutor
import ai.koog.prompt.llm.LLModel
import ai.koog.rag.base.TextDocument
import ai.koog.rag.base.storage.SearchStorage
import ai.koog.rag.base.storage.search.SearchRequest
import ai.koog.rag.base.storage.search.SearchResult
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres
import kotlinx.coroutines.test.runTest
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import kotlin.reflect.full.valueParameters
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * The customer-support agent promises to "recover from the exact graph node where it crashed". A customer whose
 * request fails inside one of its subgraphWithTask flows (here an LLM timeout in orderStatusFlow) asks again, on the
 * same session: the agent should resume and answer.
 */
class CustomerSupportResumeTest {
    private val postgres = EmbeddedPostgres.start()

    @AfterTest
    fun stopPostgres() = postgres.close()

    @Test
    fun `a customer's next request resumes after an LLM timeout inside orderStatusFlow`() = runTest {
        val service = CustomerSupportGraphService(
            promptExecutor = TimesOutOnce(orderStatusLLM(), callNumber = 3),
            chatStorage = InMemoryChatHistoryProvider(),
            dataSource = postgres.postgresDatabase,
            knowledgeBase = EmptyKnowledgeBase,
        )
        service.initSchema()

        // LLM calls: 1 classifies the request, 2 calls getOrderStatus, 3 (after its result) times out.
        assertFailsWith<IOException> { service.createAndRunAgent("Where is my order 84721?", "customer-123") }

        // Koog 1.4.0: NullPointerException at AIAgentSubgraphExt.kt:686, on this and every later request.
        assertEquals(ANSWER, service.createAndRunAgent("Where is my order 84721?", "customer-123"))
    }
}

private const val ANSWER = "Order 84721 has shipped and arrives in 2 days."

/** The LLM of one order-status request: classify it, look the order up, finish the task. */
private fun orderStatusLLM(): PromptExecutor {
    val getOrderStatus = EcommerceSupportTools().asTools().single { it.name == "getOrderStatus" }
    val orderId = getOrderStatus.callable.valueParameters.single { it.name == "orderId" }
    @Suppress("UNCHECKED_CAST")
    getOrderStatus as ToolFromCallable<Any?>
    return getMockExecutor {
        mockLLMAnswer(
            """{"intent":"ORDER_STATUS","orderId":"84721","userRequest":"Check the status of order 84721"}"""
        ) onRequestContains "Where is my order 84721?"
        mockLLMToolCall(getOrderStatus, ToolFromCallable.Args(mapOf(orderId to "84721"))) onRequestContains
            "Handle this request as an ORDER STATUS case"
        mockLLMToolCall(SubgraphWithTaskUtils.finishTool<String>(), ANSWER) onRequestContains "Shipped"
        mockLLMAnswer("unexpected request").asDefaultResponse
    }
}

/** Delegates to [delegate], but its [callNumber]th call throws, as an LLM provider that times out would. */
private class TimesOutOnce(private val delegate: PromptExecutor, private val callNumber: Int) : PromptExecutor() {
    private val calls = AtomicInteger()

    override suspend fun execute(prompt: Prompt, model: LLModel, tools: List<ToolDescriptor>) =
        if (calls.incrementAndGet() == callNumber) throw IOException("LLM provider timed out")
        else delegate.execute(prompt, model, tools)

    override fun executeStreaming(prompt: Prompt, model: LLModel, tools: List<ToolDescriptor>) =
        delegate.executeStreaming(prompt, model, tools)

    override suspend fun executeMultipleChoices(prompt: Prompt, model: LLModel, tools: List<ToolDescriptor>) =
        delegate.executeMultipleChoices(prompt, model, tools)

    override suspend fun moderate(prompt: Prompt, model: LLModel) = delegate.moderate(prompt, model)

    override fun close() = delegate.close()
}

/** A knowledge base with nothing in it. */
private object EmptyKnowledgeBase : SearchStorage<TextDocument, SearchRequest> {
    override suspend fun search(request: SearchRequest, namespace: String?): List<SearchResult<TextDocument>> =
        emptyList()
}
