# Koog: an agent resumed inside `subgraphWithTask` fails with `NullPointerException`

This is Koog's own [`examples/spring-ai-kotlin`](https://github.com/JetBrains/koog/tree/db0285d23d526dad34154146b2adc500967c23b6/examples/spring-ai-kotlin)
customer-support agent, upgraded to Koog 1.4.0, with one test added.

The agent installs `Persistence` with the comment *"The agent will recover from the exact graph node where it crashed"*,
and its strategy handles each request in a `subgraphWithTask` flow. When a request fails inside one of those flows and
the customer asks again on the same session, Koog resumes the flow from its checkpoint and then throws a
`NullPointerException` when the flow finishes. Every later request on that session fails the same way.

## Run it

Needs JDK 21. No Docker, database or API key: the test uses Koog's mock LLM and an embedded PostgreSQL.

```shell
./gradlew test --tests '*CustomerSupportResumeTest*'
```

`CustomerSupportResumeTest` builds the example's `CustomerSupportGraphService` with its PostgreSQL checkpoint store
(`PostgresJdbcPersistenceStorageProvider`). The customer asks "Where is my order 84721?":

1. The LLM classifies the request, and `orderStatusFlow` calls `getOrderStatus`.
2. The next LLM call, inside `orderStatusFlow`, times out (the test's `TimesOutOnce` executor throws an `IOException`).
3. The customer asks again, on the same session, `customer-123`.

**Expected:** the second request resumes inside `orderStatusFlow` and returns the answer.

**Actual (Koog 1.4.0):** Koog logs `Restoring checkpoint: … to node …/ecommerce_support_level1/orderStatusFlow/callToolsHacked`,
then:

```
java.lang.NullPointerException
	at ai.koog.agents.ext.agent.AIAgentSubgraphExtKt$setupSubgraphWithTask$finalizeTask$2$1.invokeSuspend(AIAgentSubgraphExt.kt:686)
	at ai.koog.agents.ext.agent.AIAgentSubgraphExtKt$setupSubgraphWithTask$finalizeTask$2.invokeSuspend(AIAgentSubgraphExt.kt:676)
	...
```

## What changed from the example

One commit each, so `git log -p` shows them:

1. **The example, verbatim** from JetBrains/koog@`db0285d` (`develop`), with Koog's license.
2. **Upgrade to Koog 1.4.0**, with only the changes the upgrade forces: new artifacts and versions, the
   `SimilaritySearchStrategy` package, the `SearchStorage<TextDocument, SearchRequest>` type, and removing the
   deep-research service, which uses planner classes Koog 1.x no longer has.
3. **Pass the session ID, and the test.** `CustomerSupportGraphService.createAndRunAgent(userPrompt, sessionId)`
   called `agent.run(userPrompt)`, dropping the `sessionId` that `ChatController` passes (`"customer-123"`). Without
   it, `run` generates a new session ID on each call, so the agent never resumes from a checkpoint: it starts every
   request over. The fix is `agent.run(userPrompt, sessionId)`.

With the example's original `agent.run(userPrompt)`, the test passes: the second request starts over, so it never
reaches the bug, and the example never recovers from a failure either.

## Cause

`setupSubgraphWithTask` (`AIAgentSubgraphExt.kt`) saves the tools to restore in the agent's storage when the subgraph
starts, and reads them back when it finishes:

```kotlin
val originalToolsKey = createStorageKey<List<ToolDescriptor>>("all-available-tools")
storage.set(originalToolsKey, tools)    // setupTask, line 656
tools = storage.get(originalToolsKey)!! // finalizeTask, line 686
```

Checkpoints include the agent's storage, but `AIAgentStorageImpl.toSerializedMap` drops any value the serializer can't
encode, without logging anything, and `ToolDescriptor` isn't serializable. So the tool list never reaches the
checkpoint. A resumed agent's storage has no `all-available-tools` entry, and the `!!` throws.

## License

Apache License 2.0, as Koog (see `LICENSE`). The example's code is JetBrains'; the changes are described above.
