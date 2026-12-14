package dev.kuml.runtime.tokenflow

import dev.kuml.runtime.KumlRuntimeJson
import dev.kuml.runtime.TraceEntry
import dev.kuml.runtime.activity.ActivityInstance
import dev.kuml.runtime.tokenflow.TestFixtures.action
import dev.kuml.runtime.tokenflow.TestFixtures.edge
import dev.kuml.runtime.tokenflow.TestFixtures.engineOf
import dev.kuml.runtime.tokenflow.TestFixtures.flowFinal
import dev.kuml.runtime.tokenflow.TestFixtures.gateway
import dev.kuml.runtime.tokenflow.TestFixtures.initial
import dev.kuml.runtime.tokenflow.TestFixtures.terminateFinal
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.maps.shouldNotContainKey
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain

/** UML-0090 / UML 2.5.1 §15.6: interrupting edges clear their interruptible region. */
class TokenFlowRegionInterruptTest :
    FunSpec({
        fun fork(id: String = "f") = gateway(id = id, family = GatewayFamily.PARALLEL, converging = false, diverging = true)

        fun join(id: String) = gateway(id = id, family = GatewayFamily.PARALLEL, converging = true, diverging = false)

        fun merge(id: String) = gateway(id = id, family = GatewayFamily.EXCLUSIVE, converging = true, diverging = false)

        fun region(
            id: String,
            members: Set<String>,
            vararg interrupting: String,
        ) = TokenFlowRegion(id = id, memberNodeIds = members, interruptingEdgeIds = interrupting.toList())

        fun specOf(
            nodes: List<TokenFlowNode>,
            edges: List<TokenFlowEdge>,
            vararg regions: TokenFlowRegion,
        ) = TokenFlowSpec.of(id = "s", name = "s", nodes = nodes, edges = edges, regions = regions.toList())

        fun weighted(
            id: String,
            from: String,
            to: String,
            weight: Int,
        ) = TokenFlowEdge(id = id, sourceNodeId = from, targetNodeId = to, weight = weight)

        fun List<TraceEntry>.interrupts() = filterIsInstance<TraceEntry.RegionInterrupted>()

        /** Starts [engine] and applies [steps] further steps, collecting the trace. */
        fun advance(
            engine: TokenFlowEngine,
            steps: Int,
        ): Pair<ActivityInstance, List<TraceEntry>> {
            val start = engine.start()
            var instance = start.instance
            val trace = start.trace.toMutableList()
            repeat(steps) {
                val step = engine.step(instance = instance)
                instance = step.instance
                trace += step.trace
            }
            return instance to trace
        }

        fun runOf(spec: TokenFlowSpec): TokenFlowStep =
            engineOf(spec = spec).use {
                val start = it.engine.start()
                val result = it.engine.run(initial = start.instance)
                TokenFlowStep(instance = result.instance, trace = start.trace + result.trace, outcome = result.outcome)
            }

        test("an interruption ends an otherwise endless loop") {
            val nodes = listOf(initial(), fork(), action(id = "L1"), merge("m"), action(id = "b"), flowFinal("x"))
            val edges =
                listOf(
                    edge(id = "i", from = "init", to = "f"),
                    edge(id = "fl", from = "f", to = "L1"),
                    edge(id = "fb", from = "f", to = "b"),
                    edge(id = "lm", from = "L1", to = "m"),
                    edge(id = "ml", from = "m", to = "L1"),
                    edge(id = "int", from = "b", to = "x"),
                )
            val limits = TokenFlowLimits(maxSteps = 50)
            engineOf(spec = specOf(nodes, edges), limits = limits).use {
                val start = it.engine.start()
                val outcome = it.engine.run(initial = start.instance).outcome
                (outcome as TokenFlowOutcome.LimitExceeded).limit shouldBe "maxSteps"
            }
            val result = runOf(specOf(nodes, edges, region("R", setOf("f", "L1", "m", "b"), "int")))
            result.outcome shouldBe TokenFlowOutcome.Terminated
            val entry = result.trace.interrupts().single()
            entry.regionId shouldBe "R"
            entry.edgeId shouldBe "int"
            entry.removedNodeIds shouldContain "m"
            entry.removedTokenCount shouldBe 1
        }

        test("an AND-join inside the region loses its arrivals") {
            val spec =
                specOf(
                    listOf(
                        initial(),
                        fork(),
                        action(id = "a"),
                        action(id = "b"),
                        action(id = "k"),
                        action(id = "d"),
                        join("j"),
                        flowFinal("x"),
                        action(id = "y"),
                    ),
                    listOf(
                        edge(id = "i", from = "init", to = "f"),
                        edge(id = "fa", from = "f", to = "a"),
                        edge(id = "fb", from = "f", to = "b"),
                        edge(id = "aj", from = "a", to = "j"),
                        edge(id = "dj", from = "d", to = "j"),
                        edge(id = "bk", from = "b", to = "k"),
                        edge(id = "int", from = "k", to = "x"),
                        edge(id = "jy", from = "j", to = "y"),
                    ),
                    region("R", setOf("a", "b", "k", "j", "d"), "int"),
                )
            engineOf(spec = spec).use {
                val (before, _) = advance(it.engine, 2)
                before.joinEdgeTokens["j"] shouldBe mapOf("aj" to 1)
                val (after, trace) = advance(it.engine, 3)
                after.joinEdgeTokens shouldNotContainKey "j"
                after.tokenCounts shouldNotContainKey "j"
                trace.interrupts().single().removedNodeIds shouldBe listOf("j")
            }
        }

        test("waiting edge tokens are removed only for edges that start inside the region") {
            val spec =
                specOf(
                    listOf(
                        initial(),
                        fork(),
                        action(id = "a"),
                        action(id = "m1"),
                        action(id = "o"),
                        action(id = "p"),
                        action(id = "k"),
                        action(id = "d"),
                        join("j"),
                        action(id = "y"),
                        action(id = "z"),
                        flowFinal("x"),
                    ),
                    listOf(
                        edge(id = "i", from = "init", to = "f"),
                        edge(id = "fa", from = "f", to = "a"),
                        edge(id = "fo", from = "f", to = "o"),
                        edge(id = "fp", from = "f", to = "p"),
                        edge(id = "fm", from = "f", to = "m1"),
                        weighted("inner", "a", "y", 3),
                        weighted("outer", "o", "z", 3),
                        edge(id = "mj", from = "m1", to = "j"),
                        edge(id = "dj", from = "d", to = "j"),
                        edge(id = "pk", from = "p", to = "k"),
                        edge(id = "int", from = "k", to = "x"),
                    ),
                    region("R", setOf("a", "m1", "p", "k", "d", "j", "z"), "int"),
                )
            engineOf(spec = spec).use {
                val (instance, trace) = advance(it.engine, 3)
                instance.edgeTokens shouldBe mapOf("outer" to 1)
                trace.interrupts().single().removedTokenCount shouldBe 2
                trace.interrupts().single().removedNodeIds shouldBe listOf("j")
            }
        }

        test("a weighted interrupting edge interrupts only at its release") {
            val spec =
                specOf(
                    listOf(initial(), fork(), action(id = "k"), flowFinal("x")),
                    listOf(
                        edge(id = "i", from = "init", to = "f"),
                        edge(id = "f1", from = "f", to = "k"),
                        edge(id = "f2", from = "f", to = "k"),
                        weighted("int", "k", "x", 2),
                    ),
                    region("R", setOf("k"), "int"),
                )
            engineOf(spec = spec).use {
                val (first, firstTrace) = advance(it.engine, 2)
                first.edgeTokens shouldBe mapOf("int" to 1)
                firstTrace.interrupts().shouldBeEmpty()
                val second = it.engine.step(instance = first)
                second.trace.interrupts().size shouldBe 1
                second.instance.tokenCounts shouldBe mapOf("x" to 2)
            }
        }

        test("the result does not depend on the order of the fork edges") {
            val nodes = listOf(initial(), fork(), action(id = "y"), flowFinal("x"))
            val head = edge(id = "i", from = "init", to = "f")
            val out = edge(id = "out", from = "f", to = "x")
            val inner = edge(id = "inner", from = "f", to = "y")
            val results =
                listOf(listOf(head, out, inner), listOf(head, inner, out)).map { edges ->
                    engineOf(spec = specOf(nodes, edges, region("R", setOf("f", "y"), "out"))).use { advance(it.engine, 1) }
                }
            results[0].first shouldBe results[1].first
            results[0].first.tokenCounts shouldBe mapOf("x" to 1)
            results[0].second.interrupts() shouldBe results[1].second.interrupts()
        }

        test("interrupting an inner region keeps outer members, interrupting the outer one clears all") {
            val nodes = listOf(initial(), fork(), action(id = "a"), action(id = "b"), action(id = "c"), flowFinal("x"))
            val edges =
                listOf(
                    edge(id = "i", from = "init", to = "f"),
                    edge(id = "fa", from = "f", to = "a"),
                    edge(id = "fb", from = "f", to = "b"),
                    edge(id = "fc", from = "f", to = "c"),
                    edge(id = "int", from = "a", to = "x"),
                )
            val inner = region("I", setOf("a", "b"), "int")
            val outer = region("O", setOf("a", "b", "c"))
            engineOf(spec = specOf(nodes, edges, outer, inner)).use {
                val (_, trace) = advance(it.engine, 2)
                trace.interrupts().single().removedNodeIds shouldBe listOf("b")
                trace.filterIsInstance<TraceEntry.ActivityActionInvoked>().map { e -> e.nodeId } shouldBe listOf("a", "c")
            }
            val outerCuts = region("O", setOf("a", "b", "c"), "int")
            engineOf(spec = specOf(nodes, edges, outerCuts, region("I", setOf("a", "b")))).use {
                val (_, trace) = advance(it.engine, 2)
                trace.interrupts().single().removedNodeIds shouldBe listOf("b", "c")
                trace.filterIsInstance<TraceEntry.ActivityActionInvoked>().map { e -> e.nodeId } shouldBe listOf("a")
            }
        }

        test("an edge listed by two regions interrupts both, in region order") {
            val spec =
                specOf(
                    listOf(initial(), action(id = "a"), flowFinal("x")),
                    listOf(edge(id = "i", from = "init", to = "a"), edge(id = "int", from = "a", to = "x")),
                    region("Z", setOf("a"), "int"),
                    region("A", setOf("a"), "int"),
                )
            val entries = runOf(spec).trace.interrupts()
            entries.map { it.regionId } shouldBe listOf("Z", "A")
            entries.map { it.removedTokenCount } shouldBe listOf(0, 0)
        }

        test("a later ready node of the region does not fire and the run is deterministic") {
            val spec =
                specOf(
                    listOf(initial(), fork(), action(id = "a"), action(id = "b"), flowFinal("x")),
                    listOf(
                        edge(id = "i", from = "init", to = "f"),
                        edge(id = "fa", from = "f", to = "a"),
                        edge(id = "fb", from = "f", to = "b"),
                        edge(id = "int", from = "a", to = "x"),
                    ),
                    region("R", setOf("a", "b"), "int"),
                )
            val first = runOf(spec)
            first.trace.filterIsInstance<TraceEntry.ActivityActionInvoked>().map { it.nodeId } shouldBe listOf("a")
            runOf(spec).trace shouldBe first.trace
        }

        test("a region whose interrupting edge is never passed changes nothing") {
            val decision = gateway(id = "dec", family = GatewayFamily.EXCLUSIVE, converging = false, diverging = true)
            val nodes = listOf(initial(), decision, action(id = "a"), action(id = "b"))
            val edges =
                listOf(
                    edge(id = "i", from = "init", to = "dec"),
                    edge(id = "no", from = "dec", to = "b", guard = "false"),
                    edge(id = "yes", from = "dec", to = "a", isDefault = true),
                )
            val plain = runOf(specOf(nodes, edges))
            val withRegion = runOf(specOf(nodes, edges, region("R", setOf("dec", "a"), "no")))
            withRegion.trace shouldBe plain.trace
            withRegion.instance shouldBe plain.instance
        }

        test("invalid interrupting edges and duplicate region ids are warnings and do not interrupt") {
            val spec =
                specOf(
                    listOf(initial(), action(id = "a"), action(id = "b"), flowFinal("x")),
                    listOf(
                        edge(id = "i", from = "init", to = "a"),
                        edge(id = "ab", from = "a", to = "b"),
                        edge(id = "bx", from = "b", to = "x"),
                    ),
                    region("R", setOf("a", "b"), "ab", "bogus", "i"),
                    region("R", setOf("b"), "bx"),
                )
            val issues = spec.validate()
            issues.filter { it.severity == TokenFlowSeverity.ERROR }.shouldBeEmpty()
            issues.map { it.code }.sorted() shouldBe
                listOf("DUPLICATE_REGION_ID", "INVALID_INTERRUPTING_EDGE", "INVALID_INTERRUPTING_EDGE", "UNKNOWN_INTERRUPTING_EDGE")
            runOf(spec).trace.interrupts().shouldBeEmpty()
        }

        test("fireNode applies the interruption") {
            val spec =
                specOf(
                    listOf(initial(), fork(), action(id = "a"), action(id = "b"), flowFinal("x")),
                    listOf(
                        edge(id = "i", from = "init", to = "f"),
                        edge(id = "fa", from = "f", to = "a"),
                        edge(id = "fb", from = "f", to = "b"),
                        edge(id = "int", from = "b", to = "x"),
                    ),
                    region("R", setOf("a", "b"), "int"),
                )
            engineOf(spec = spec).use {
                val (instance, _) = advance(it.engine, 1)
                val fired = it.engine.fireNode(instance = instance, nodeId = "b")
                fired.instance.tokenCounts shouldBe mapOf("x" to 1)
                fired.trace
                    .interrupts()
                    .single()
                    .removedNodeIds shouldBe listOf("a")
            }
        }

        test("an interrupting edge into an activity final interrupts first, then the activity ends") {
            val spec =
                specOf(
                    listOf(initial(), fork(), action(id = "a"), action(id = "b"), terminateFinal()),
                    listOf(
                        edge(id = "i", from = "init", to = "f"),
                        edge(id = "fa", from = "f", to = "a"),
                        edge(id = "fb", from = "f", to = "b"),
                        edge(id = "int", from = "a", to = "fin"),
                    ),
                    region("R", setOf("a", "b"), "int"),
                )
            val result = runOf(spec)
            result.outcome shouldBe TokenFlowOutcome.Terminated
            result.trace.interrupts().size shouldBe 1
            result.trace.filterIsInstance<TraceEntry.ActivityTerminated>().size shouldBe 1
            result.trace.filterIsInstance<TraceEntry.ActivityActionInvoked>().map { it.nodeId } shouldBe listOf("a")
        }

        test("the instance after an interruption survives a JSON round trip without new fields") {
            val spec =
                specOf(
                    listOf(initial(), fork(), action(id = "a"), action(id = "b"), flowFinal("x")),
                    listOf(
                        edge(id = "i", from = "init", to = "f"),
                        edge(id = "fa", from = "f", to = "a"),
                        edge(id = "fb", from = "f", to = "b"),
                        edge(id = "int", from = "a", to = "x"),
                    ),
                    region("R", setOf("a", "b"), "int"),
                )
            val instance = engineOf(spec = spec).use { advance(it.engine, 2).first }
            val json = KumlRuntimeJson.encodeToString(ActivityInstance.serializer(), instance)
            KumlRuntimeJson.decodeFromString(ActivityInstance.serializer(), json) shouldBe instance
            json shouldNotContain "region"
            KumlRuntimeJson.decodeFromString(ActivityInstance.serializer(), """{"tokenCounts":{"a":1},"clock":3}""") shouldBe
                ActivityInstance(tokenCounts = mapOf("a" to 1), clock = 3L)
        }
    })
