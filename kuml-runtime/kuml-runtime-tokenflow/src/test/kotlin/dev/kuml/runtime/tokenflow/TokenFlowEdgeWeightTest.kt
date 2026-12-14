package dev.kuml.runtime.tokenflow

import dev.kuml.runtime.TraceEntry
import dev.kuml.runtime.activity.ActivityInstance
import dev.kuml.runtime.activity.totalTokens
import dev.kuml.runtime.tokenflow.TestFixtures.action
import dev.kuml.runtime.tokenflow.TestFixtures.engineOf
import dev.kuml.runtime.tokenflow.TestFixtures.gateway
import dev.kuml.runtime.tokenflow.TestFixtures.initial
import dev.kuml.runtime.tokenflow.TestFixtures.spec
import dev.kuml.runtime.tokenflow.TestFixtures.terminateFinal
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf

/** UML-0092: edge weight in the token-flow engine. */
class TokenFlowEdgeWeightTest :
    FunSpec({
        fun edge(
            id: String,
            from: String,
            to: String,
            weight: Int = 1,
            weightAll: Boolean = false,
        ) = TokenFlowEdge(id = id, sourceNodeId = from, targetNodeId = to, weight = weight, weightAll = weightAll)

        fun fork(id: String) = gateway(id = id, family = GatewayFamily.PARALLEL, converging = false, diverging = true)

        fun merge(id: String) = gateway(id = id, family = GatewayFamily.EXCLUSIVE, converging = true, diverging = false)

        fun run(
            spec: TokenFlowSpec,
            limits: TokenFlowLimits = TokenFlowLimits(),
        ): TokenFlowStep =
            engineOf(spec = spec, limits = limits).use { sandbox ->
                val start = sandbox.engine.start()
                val rest = sandbox.engine.run(initial = start.instance)
                TokenFlowStep(instance = rest.instance, trace = start.trace + rest.trace, outcome = rest.outcome)
            }

        fun chain(e: TokenFlowEdge) =
            spec(
                nodes = listOf(initial(), action(id = "a"), action(id = "b")),
                edges = listOf(edge("e0", "init", "a"), e),
            )

        /** fork -> three branches -> merge -> B, the edge into B has the given weight. */
        fun funnel(weight: Int) =
            spec(
                nodes = listOf(initial(), fork("f"), action(id = "x"), action(id = "y"), action(id = "z"), merge("m"), action(id = "b")),
                edges =
                    listOf(
                        edge("e0", "init", "f"),
                        edge("fx", "f", "x"),
                        edge("fy", "f", "y"),
                        edge("fz", "f", "z"),
                        edge("xm", "x", "m"),
                        edge("ym", "y", "m"),
                        edge("zm", "z", "m"),
                        edge("mb", "m", "b", weight = weight),
                    ),
            )

        fun TokenFlowStep.invocations(nodeId: String) =
            trace.filterIsInstance<TraceEntry.ActivityActionInvoked>().count { it.nodeId == nodeId }

        test("weight 1 and weightAll give the same trace as no weight") {
            val base = run(chain(edge("e1", "a", "b")))
            run(chain(edge("e1", "a", "b", weight = 1))).trace shouldBe base.trace
            val all = run(chain(edge("e1", "a", "b", weightAll = true)))
            all.trace shouldBe base.trace
            all.outcome shouldBe base.outcome
        }

        test("the target runs only after the weight is reached and then once per token") {
            val result = run(funnel(weight = 3))
            result.outcome shouldBe TokenFlowOutcome.Terminated
            result.invocations("b") shouldBe 3
            result.instance.edgeTokens shouldBe emptyMap()
            val firstB = result.trace.indexOfFirst { it is TraceEntry.TokenPlaced && it.nodeId == "b" }
            val lastMergeConsume = result.trace.indexOfLast { it is TraceEntry.TokenConsumed && it.nodeId == "m" }
            (firstB > lastMergeConsume - 1) shouldBe true
        }

        test("a weight that is never reached is a deadlock that names the edge") {
            val result = run(chain(edge("e1", "a", "b", weight = 2)))
            val outcome = result.outcome.shouldBeInstanceOf<TokenFlowOutcome.Blocked>()
            outcome.reason shouldContain "Tokens waiting on weighted edges: e1=1 of 2."
            result.instance.isTerminated shouldBe false
            result.instance.totalTokens shouldBe 1
            result.invocations("b") shouldBe 0
        }

        test("a terminate final clears the waiting tokens") {
            val s =
                spec(
                    nodes = listOf(initial(), fork("f"), action(id = "a"), action(id = "b"), terminateFinal()),
                    edges =
                        listOf(
                            edge("e0", "init", "f"),
                            edge("fa", "f", "a"),
                            edge("ff", "f", "fin"),
                            edge("ab", "a", "b", weight = 5),
                        ),
                )
            val result = run(s)
            result.outcome shouldBe TokenFlowOutcome.Terminated
            result.instance.edgeTokens shouldBe emptyMap()
        }

        test("an OR-join waits while a token waits on a weighted edge upstream") {
            val s =
                spec(
                    nodes =
                        listOf(
                            initial(),
                            fork("f"),
                            action(id = "x"),
                            action(id = "y"),
                            gateway(id = "j", family = GatewayFamily.INCLUSIVE, converging = true, diverging = false),
                            action(id = "b"),
                        ),
                    edges =
                        listOf(
                            edge("e0", "init", "f"),
                            edge("fx", "f", "x"),
                            edge("fy", "f", "y"),
                            edge("xj", "x", "j"),
                            edge("yj", "y", "j", weight = 2),
                            edge("jb", "j", "b"),
                        ),
                )
            val result = run(s)
            result.outcome.shouldBeInstanceOf<TokenFlowOutcome.Blocked>()
            result.invocations("b") shouldBe 0
        }

        test("weighted edges into an AND-join count every released token") {
            val s =
                spec(
                    nodes =
                        listOf(
                            initial(),
                            fork("f"),
                            action(id = "x1"),
                            action(id = "x2"),
                            action(id = "y1"),
                            action(id = "y2"),
                            merge("mx"),
                            merge("my"),
                            gateway(id = "j", family = GatewayFamily.PARALLEL, converging = true, diverging = false),
                            action(id = "b"),
                        ),
                    edges =
                        listOf(
                            edge("e0", "init", "f"),
                            edge("f1", "f", "x1"),
                            edge("f2", "f", "x2"),
                            edge("f3", "f", "y1"),
                            edge("f4", "f", "y2"),
                            edge("a1", "x1", "mx"),
                            edge("a2", "x2", "mx"),
                            edge("a3", "y1", "my"),
                            edge("a4", "y2", "my"),
                            edge("mxj", "mx", "j", weight = 2),
                            edge("myj", "my", "j", weight = 2),
                            edge("jb", "j", "b"),
                        ),
                )
            val result = run(s)
            result.outcome shouldBe TokenFlowOutcome.Terminated
            result.invocations("b") shouldBe 2
            result.instance.tokenCounts shouldBe emptyMap()
            result.instance.joinEdgeTokens["j"] shouldBe null
        }

        test("a huge weight fed by a loop ends in a limit, quickly and bounded") {
            val s =
                spec(
                    nodes = listOf(initial(), merge("m"), fork("f"), action(id = "sink")),
                    edges =
                        listOf(
                            edge("e0", "init", "m"),
                            edge("mf", "m", "f"),
                            edge("back", "f", "m"),
                            edge("out", "f", "sink", weight = TokenFlowEdge.MAX_WEIGHT),
                        ),
                )
            for (limits in listOf(TokenFlowLimits(), TokenFlowLimits.Strict)) {
                val started = System.nanoTime()
                val result = run(s, limits)
                result.outcome.shouldBeInstanceOf<TokenFlowOutcome.LimitExceeded>()
                ((System.nanoTime() - started) < 2_000_000_000L) shouldBe true
                (result.trace.size <= limits.maxTraceEntries) shouldBe true
                (result.instance.totalTokens <= limits.maxTokens + 2) shouldBe true
            }
        }

        test("waiting tokens are not enabled and cannot be fired") {
            engineOf(spec = chain(edge("e1", "a", "b", weight = 2))).use { sandbox ->
                val instance = ActivityInstance(edgeTokens = mapOf("e1" to 1))
                sandbox.engine.enabledNodes(instance) shouldBe emptyList()
                sandbox.engine
                    .fireNode(instance = instance, nodeId = "b")
                    .outcome
                    .shouldBeInstanceOf<TokenFlowOutcome.Failed>()
            }
        }

        test("an edge refuses impossible weights") {
            shouldThrow<IllegalArgumentException> { edge("e", "a", "b", weight = 0) }
            shouldThrow<IllegalArgumentException> { edge("e", "a", "b", weight = -1) }
            shouldThrow<IllegalArgumentException> { edge("e", "a", "b", weight = 1_000_001) }
            shouldThrow<IllegalArgumentException> { edge("e", "a", "b", weight = 2, weightAll = true) }
        }
    })
