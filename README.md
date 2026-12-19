# A Koog agent resumed inside `subgraphWithTask` fails with a NullPointerException

This repository is Koog's
[`examples/spring-ai-kotlin`](https://github.com/JetBrains/koog/tree/db0285d23d526dad34154146b2adc500967c23b6/examples/spring-ai-kotlin)
customer-support agent, upgraded to Koog 1.4.0, with one test added.

The agent installs `Persistence` under the comment *"The agent will recover from the exact graph node where it crashed"*.
Its strategy handles each request in a `subgraphWithTask` flow. Suppose a request fails inside one of those flows, and
the customer asks again on the same session. Koog resumes the flow from its checkpoint, then throws a
`NullPointerException` when the flow finishes. Every later request on that session fails the same way.

## Run it

The test needs JDK 21. It needs no Docker, database or API key, because it uses Koog's mock LLM and an embedded
PostgreSQL.

```shell
./gradlew test --tests '*CustomerSupportResumeTest*'
```

`CustomerSupportResumeTest` builds the example's `CustomerSupportGraphService` with the example's checkpoint store,
`PostgresJdbcPersistenceStorageProvider`. A customer then asks "Where is my order 84721?" twice:

1. The LLM classifies the request, and `orderStatusFlow` calls `getOrderStatus`.
2. The next LLM call, inside `orderStatusFlow`, times out. The test's `TimesOutOnce` executor throws an `IOException`.
3. The customer asks again on the same session, `customer-123`.

The second request should resume inside `orderStatusFlow` and return the answer. With Koog 1.4.0, Koog logs
`Restoring checkpoint: … to node …/ecommerce_support_level1/orderStatusFlow/callToolsHacked` and then throws this
exception:

```
java.lang.NullPointerException
	at ai.koog.agents.ext.agent.AIAgentSubgraphExtKt$setupSubgraphWithTask$finalizeTask$2$1.invokeSuspend(AIAgentSubgraphExt.kt:686)
	at ai.koog.agents.ext.agent.AIAgentSubgraphExtKt$setupSubgraphWithTask$finalizeTask$2.invokeSuspend(AIAgentSubgraphExt.kt:676)
	...
```

## What changed from the example

Each change is a separate commit, so `git log -p` shows them one at a time.

1. The first commit copies the example unchanged from JetBrains/koog@`db0285d`, on the `develop` branch, and adds
   Koog's license.
2. The second commit upgrades the example to Koog 1.4.0, with only the changes the upgrade forces:
   - It adds the artifacts that Koog moved out of `koog-agents`.
   - It imports `SimilaritySearchStrategy` from its new package.
   - It uses the new `SearchStorage<TextDocument, SearchRequest>` type.
   - It removes the deep-research service, which uses planner classes that Koog 1.x no longer has.
3. The third commit passes the session ID to the agent and adds the test. In the example,
   `createAndRunAgent(userPrompt, sessionId)` calls `agent.run(userPrompt)`. It ignores the `sessionId` that
   `ChatController` passes, `"customer-123"`. Without a session ID, `run` generates a new one on each call. The agent
   then never finds a checkpoint to resume from, and every request starts over. The commit changes the call to
   `agent.run(userPrompt, sessionId)`.

With the example's original `agent.run(userPrompt)`, the test passes. The second request starts over, so it never
reaches the bug. For the same reason, the original example never recovers from a failure.

## Cause

When the subgraph starts, `setupSubgraphWithTask` in `AIAgentSubgraphExt.kt` saves the list of tools in the agent's
storage. When the subgraph finishes, it reads the list back:

```kotlin
val originalToolsKey = createStorageKey<List<ToolDescriptor>>("all-available-tools")
storage.set(originalToolsKey, tools)    // setupTask, line 656
tools = storage.get(originalToolsKey)!! // finalizeTask, line 686
```

Checkpoints include the agent's storage. `AIAgentStorageImpl.toSerializedMap` drops any value that the serializer can't
encode, and it logs nothing when it does. `ToolDescriptor` isn't serializable, so the tool list never reaches the
checkpoint. A resumed agent's storage has no `all-available-tools` entry, and the `!!` throws.

## License

This repository uses the Apache License 2.0, the same license as Koog. See `LICENSE`. JetBrains wrote the example's
code, and the three commits above describe the changes.
