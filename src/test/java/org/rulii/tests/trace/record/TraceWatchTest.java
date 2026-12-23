/*
 * This software is licensed under the Apache 2 license, quoted below.
 *
 * Copyright (c) 1999-2026, Algorithmx Inc.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.rulii.tests.trace.record;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.rulii.bind.Bindings;
import org.rulii.context.RuleContext;
import org.rulii.decisiontable.Decision;
import org.rulii.decisiontable.DecisionTable;
import org.rulii.model.UnrulyException;
import org.rulii.model.condition.Condition;
import org.rulii.rule.Rule;
import org.rulii.rule.RuleExecutionStatus;
import org.rulii.rule.RuleResult;
import org.rulii.ruleflow.RuleFlow;
import org.rulii.ruleset.RuleSet;
import org.rulii.script.Script;
import org.rulii.trace.record.CallKind;
import org.rulii.trace.record.RuleRun;
import org.rulii.trace.record.RuleTrace;
import org.rulii.trace.record.TraceInfo;
import org.rulii.trace.record.TraceListener;
import org.rulii.trace.record.TraceRecorder;
import org.rulii.trace.record.TraceWatch;
import org.rulii.trace.record.WatchStats;
import org.rulii.validation.RuleViolation;
import org.rulii.validation.RuleViolations;
import org.rulii.validation.Severity;
import org.rulii.validation.rules.Validators;

import java.lang.ref.WeakReference;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.rulii.model.action.Actions.action;
import static org.rulii.model.condition.Conditions.condition;
import static org.rulii.model.function.Functions.function;
import static org.rulii.validation.rules.Validators.binding;

/**
 * Tests for {@link TraceWatch}: which runs it records, which traces it keeps, and that a watched run behaves as an
 * unwatched one.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
public class TraceWatchTest {

    private final List<TraceWatch> watches = new ArrayList<>();

    public TraceWatchTest() {
        super();
    }

    @AfterEach
    void stopWatches() {
        watches.forEach(TraceWatch::stop);
    }

    /** Keeps what the listeners were told, in order. */
    private static final class Collector implements TraceListener {
        final List<TraceInfo> started = new CopyOnWriteArrayList<>();
        final List<RuleTrace> ended = new CopyOnWriteArrayList<>();
        final List<TraceInfo> dropped = new CopyOnWriteArrayList<>();

        @Override
        public void onTraceStart(TraceInfo info) {
            started.add(info);
        }

        @Override
        public void onTraceEnd(RuleTrace trace) {
            ended.add(trace);
        }

        @Override
        public void onTraceDropped(TraceInfo info) {
            dropped.add(info);
        }

        void assertPaired() {
            assertEquals(started.size(), ended.size() + dropped.size(), "every start has one end or drop");
        }
    }

    private final Collector collector = new Collector();
    private final TraceRecorder recorder = TraceRecorder.builder().standard().values(true).listener(collector).build();

    private TraceWatch keep(TraceWatch watch) {
        watches.add(watch);
        return watch;
    }

    private static Rule big() {
        return Rule.builder().name("big")
                .given(condition((Integer amount) -> amount > 100))
                .then(action((Integer amount) -> {}))
                .build();
    }

    private static Rule broken() {
        return Rule.builder().name("broken")
                .given(condition(() -> { throw new IllegalStateException("boom"); }))
                .build();
    }

    // --- recording ------------------------------------------------------------------------------------

    @Test
    void aWatchedRunIsRecordedAndBehavesAsAnUnwatchedOne() {
        RuleResult without = big().run(RuleContext.builder().build(amount -> 500));
        keep(recorder.watch().start());

        RuleResult with = big().run(RuleContext.builder().build(amount -> 500));

        assertEquals(without.status(), with.status());
        assertEquals(1, collector.ended.size());
        RuleTrace trace = collector.ended.get(0);
        assertEquals(TraceInfo.Mode.WATCH, trace.getInfo().mode());
        assertEquals("big", trace.getInfo().name());
        assertEquals("500", trace.getStartBindings().get("amount").getText());
        RuleRun run = trace.getRuleRuns().get(0);
        assertEquals(RuleExecutionStatus.PASS, run.getStatus());
        assertEquals(List.of(CallKind.CONDITION, CallKind.ACTION), run.getCalls().stream().map(call -> call.getKind()).toList(),
                "the watch's own checks are not in the trace");
        collector.assertPaired();
    }

    @Test
    void eachTopLevelRunIsItsOwnTraceAndNestedRunsStayInside() {
        Rule inner = big();
        Rule outer = Rule.builder().name("outer")
                .given(condition(() -> true))
                .then(action((Bindings bindings) -> inner.run(Bindings.builder().standard(amount -> 500))))
                .build();
        TraceWatch watch = keep(recorder.watch().start());

        outer.run(RuleContext.builder().build());
        outer.run(RuleContext.builder().build());

        assertEquals(2, collector.ended.size());
        for (RuleTrace trace : collector.ended) {
            assertEquals(1, trace.getRoots().size(), trace.toString());
            assertEquals(1, trace.getRuleRuns("big").size(), "the nested run is inside: " + trace);
        }
        WatchStats stats = watch.getStats();
        assertEquals(2, stats.seen());
        assertEquals(2, stats.recorded());
    }

    @Test
    void aRuleSetFlowTableAndFailedInputCheckAreRecordedAsUnwatched() {
        RuleSet<?> ruleSet = RuleSet.builder().with("family").rule(big()).build();
        RuleSet<?> checked = RuleSet.builder().with("checked").param("amount", Integer.class).rule(big()).build();
        RuleFlow<?> flow = RuleFlow.builder().name("exiting")
                .when(condition((Integer amount) -> amount > 20), b -> b.exit(function(() -> "early")))
                .build();
        DecisionTable table = DecisionTable.builder().with("discounts")
                .input("tier", String.class).output("discount", Integer.class)
                .row("GOLD", "20")
                .build();
        Object setWithout = ruleSet.run(RuleContext.builder().build(amount -> 500));
        Exception checkWithout = assertThrows(UnrulyException.class, () -> checked.run(RuleContext.builder().build()));
        keep(recorder.watch().start());

        Object setWith = ruleSet.run(RuleContext.builder().build(amount -> 500));
        Exception checkWith = assertThrows(UnrulyException.class, () -> checked.run(RuleContext.builder().build()));
        Object exit = flow.run(RuleContext.builder().build(amount -> 500));
        Decision decision = table.run(RuleContext.builder().build(tier -> "GOLD"));

        assertEquals(String.valueOf(setWithout), String.valueOf(setWith));
        assertEquals(checkWithout.getMessage(), checkWith.getMessage());
        assertEquals("early", exit);
        assertEquals(20, (int) decision.<Integer>get("discount"));
        assertEquals(List.of("family", "checked", "exiting", "discounts"),
                collector.ended.stream().map(trace -> trace.getInfo().name()).toList());
        assertNotNull(collector.ended.get(1).getException(), "the failed input check is the trace's exception");
        assertEquals("early", collector.ended.get(2).getResult());
        collector.assertPaired();
    }

    @Test
    void anAsyncRunStartedOnItsOwnIsRecordedOnTheThreadThatRunsIt() throws Exception {
        RuleSet<?> ruleSet = RuleSet.builder().with("asyncFamily").rule(big()).build();
        keep(recorder.watch().start());

        ruleSet.runAsync(RuleContext.builder().build(amount -> 500)).get(10, TimeUnit.SECONDS);

        assertTrue(waitFor(() -> collector.ended.size() == 1), "delivered");
        RuleTrace trace = collector.ended.get(0);
        assertEquals("asyncFamily", trace.getInfo().name());
        assertNotEquals(Thread.currentThread().getName(), trace.getInfo().threadName());
        assertEquals(1, trace.getRuleRuns("big").size(), trace.toString());
    }

    // --- conditions -----------------------------------------------------------------------------------

    @Test
    void theStartConditionReadsTheRunsBindingsAndName() {
        TraceWatch watch = keep(recorder.watch()
                .when(condition((Integer amount, String runName) -> amount > 100 && runName.equals("big")))
                .start());

        big().run(RuleContext.builder().build(amount -> 50));
        big().run(RuleContext.builder().build(amount -> 500));
        RuleSet.builder().with("other").rule(big()).build().run(RuleContext.builder().build(amount -> 500));

        assertEquals(1, collector.ended.size());
        assertEquals("500", collector.ended.get(0).getStartBindings().get("amount").getText());
        WatchStats stats = watch.getStats();
        assertEquals(3, stats.seen());
        assertEquals(2, stats.rejected());
        assertEquals(1, stats.recorded());
        assertTrue(collector.started.size() == 1, "a rejected run is never started");
    }

    @Test
    void whatRunsInsideARunThatIsNotChosenIsPassedOverWithIt() throws Exception {
        RuleSet<?> asyncSet = RuleSet.builder().with("big").rule(big()).build();
        Rule outer = Rule.builder().name("outer")
                .given(condition(() -> true))
                .then(action((Bindings bindings) -> {
                    big().run(Bindings.builder().standard(amount -> 500));
                    try {
                        asyncSet.runAsync(RuleContext.builder().build(amount -> 500)).get(10, TimeUnit.SECONDS);
                    } catch (Exception e) {
                        throw new IllegalStateException(e);
                    }
                }))
                .build();
        TraceWatch watch = keep(recorder.watch().when(condition((String runName) -> runName.equals("big"))).start());

        outer.run(RuleContext.builder().build());

        assertTrue(collector.ended.isEmpty(), "neither the nested run nor the handed-off one: " + collector.ended);
        WatchStats stats = watch.getStats();
        assertEquals(1, stats.seen(), "only the outer run is a top-level run");
        assertEquals(1, stats.rejected());

        big().run(RuleContext.builder().build(amount -> 500));
        assertEquals(1, collector.ended.size(), "the thread is free again afterwards");
    }

    @Test
    void theStartConditionSeesTheRunTargetAndCannotChangeTheRun() {
        List<String> seen = new CopyOnWriteArrayList<>();
        keep(recorder.watch()
                .when(condition((Rule runTarget, Bindings bindings) -> {
                    try {
                        bindings.setValue("amount", 1);
                        seen.add("changed");
                    } catch (RuntimeException e) {
                        seen.add("refused");
                    }
                    return runTarget.getName().equals("big");
                }))
                .start());

        RuleContext ruleContext = RuleContext.builder().build(amount -> 500);
        big().run(ruleContext);

        assertEquals(List.of("refused"), seen, "the condition sees the bindings read-only");
        assertEquals(1, collector.ended.size());
        assertEquals(500, ruleContext.getBindings().getValue("amount", Integer.class));
    }

    @Test
    void theKeepConditionReadsTheOutcome() {
        TraceWatch watch = keep(recorder.watch()
                .keepIf(condition((Exception exception, Duration duration, String runName) ->
                        exception != null && !duration.isNegative() && runName.equals("broken")))
                .start());

        big().run(RuleContext.builder().build(amount -> 500));
        assertThrows(UnrulyException.class, () -> broken().run(RuleContext.builder().build()));

        assertEquals(List.of("broken"), collector.ended.stream().map(trace -> trace.getInfo().name()).toList());
        assertEquals(List.of("big"), collector.dropped.stream().map(TraceInfo::name).toList());
        WatchStats stats = watch.getStats();
        assertEquals(1, stats.kept());
        assertEquals(1, stats.dropped());
        collector.assertPaired();
    }

    @Test
    void theKeepConditionReadsViolationsAndResult() {
        Rule complain = Rule.builder().name("complain")
                .given(condition((Integer amount) -> amount < 100))
                .otherwise(action((RuleViolations ruleViolations) -> ruleViolations.add("complain", "too.big")))
                .build();
        keep(recorder.watch()
                .keepIf(condition((List<RuleViolation> violations, RuleResult result) ->
                        !violations.isEmpty() && result.status() == RuleExecutionStatus.FAIL))
                .start());

        complain.run(RuleContext.builder().build(amount -> 50, ruleViolations -> new RuleViolations()));
        complain.run(RuleContext.builder().build(amount -> 500, ruleViolations -> new RuleViolations()));

        assertEquals(1, collector.ended.size());
        assertEquals("too.big", collector.ended.get(0).getViolations().get(0).getErrorCode());
        assertEquals(1, collector.dropped.size());
    }


    @Test
    void theKeepConditionSeesAValidatingRuleSetsViolations() {
        RuleSet<?> signup = RuleSet.builder().with("watchedSignup").validating()
                .rule(Validators.notNull(binding("name")).severity(Severity.WARNING).build())
                .build();
        keep(recorder.watch()
                .keepIf(condition((List<RuleViolation> violations) -> !violations.isEmpty()))
                .start());

        Bindings warned = Bindings.builder().standard();
        warned.bind("name", String.class, null);
        signup.run(RuleContext.builder().build(warned));
        Bindings clean = Bindings.builder().standard();
        clean.bind("name", String.class, "Ann");
        signup.run(RuleContext.builder().build(clean));

        assertEquals(1, collector.ended.size(), "the warned run is kept: the set bound its own ruleViolations");
        assertEquals(1, collector.dropped.size());
    }
    @Test
    void aScriptConditionWorks() {
        Condition when = Condition.builder().build(Script.builder().build("java", "ctx.amount > 100"));
        keep(recorder.watch().when(when).start());

        big().run(RuleContext.builder().build(amount -> 50));
        big().run(RuleContext.builder().build(amount -> 500));

        assertEquals(1, collector.ended.size());
        assertEquals("500", collector.ended.get(0).getStartBindings().get("amount").getText());
    }

    @Test
    void aFailingConditionChangesNothingAndIsCounted() {
        RuleResult without = big().run(RuleContext.builder().build(amount -> 500));
        TraceWatch watch = keep(recorder.watch()
                .when(condition(() -> { throw new IllegalStateException("when"); }))
                .keepIf(condition(() -> { throw new IllegalStateException("keep"); }))
                .start());

        RuleResult with = big().run(RuleContext.builder().build(amount -> 500));

        assertEquals(without.status(), with.status());
        assertTrue(collector.started.isEmpty());
        WatchStats stats = watch.getStats();
        assertEquals(1, stats.rejected());
        assertEquals(1, stats.conditionFailures());
    }

    @Test
    void aFailingKeepConditionDropsTheTrace() {
        TraceWatch watch = keep(recorder.watch()
                .keepIf(condition(() -> { throw new IllegalStateException("keep"); }))
                .start());

        big().run(RuleContext.builder().build(amount -> 500));

        assertTrue(collector.ended.isEmpty());
        assertEquals(1, collector.dropped.size());
        assertEquals(1, watch.getStats().conditionFailures());
        collector.assertPaired();
    }

    // --- guards ---------------------------------------------------------------------------------------

    @Test
    void samplingTakesOneRunInN() {
        TraceWatch watch = keep(recorder.watch().sample(3).start());

        for (int i = 0; i < 7; i++) big().run(RuleContext.builder().build(amount -> 500));

        WatchStats stats = watch.getStats();
        assertEquals(7, stats.seen());
        assertEquals(3, stats.recorded(), "the 1st, 4th and 7th");
        assertEquals(4, stats.sampledOut());
        assertEquals(3, collector.ended.size());
    }

    @Test
    void runsBeyondTheLimitInFlightAreSkippedAndCounted() throws Exception {
        CountDownLatch inside = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        Rule slow = Rule.builder().name("slow")
                .given(condition(() -> true))
                .then(action(() -> {
                    inside.countDown();
                    try {
                        release.await(10, TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }))
                .build();
        TraceWatch watch = keep(recorder.watch().maxInFlight(1).start());
        ExecutorService executor = Executors.newSingleThreadExecutor();

        try {
            Future<?> first = executor.submit(() -> slow.run(RuleContext.builder().build()));
            assertTrue(inside.await(10, TimeUnit.SECONDS));
            RuleResult second = big().run(RuleContext.builder().build(amount -> 500));
            release.countDown();
            first.get(10, TimeUnit.SECONDS);

            assertEquals(RuleExecutionStatus.PASS, second.status(), "the skipped run still runs");
            WatchStats stats = watch.getStats();
            assertEquals(1, stats.overLimit());
            assertEquals(1, stats.recorded());
            assertEquals(List.of("slow"), collector.ended.stream().map(trace -> trace.getInfo().name()).toList());
        } finally {
            release.countDown();
            executor.shutdownNow();
        }
    }

    @Test
    void concurrentWatchedRunsDoNotMix() throws Exception {
        Rule tagged = Rule.builder().name("tagged")
                .given(condition((Integer id) -> id >= 0))
                .then(action((Integer id) -> {}))
                .build();
        keep(recorder.watch().maxInFlight(64).start());
        ExecutorService executor = Executors.newFixedThreadPool(8);

        try {
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < 40; i++) {
                int id = i;
                futures.add(executor.submit(() -> tagged.run(RuleContext.builder().build(Bindings.builder().standard(idValue(id))))));
            }
            for (Future<?> future : futures) future.get(10, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
        }

        assertEquals(40, collector.ended.size());
        for (RuleTrace trace : collector.ended) {
            String id = trace.getStartBindings().get("id").getText();
            assertEquals(1, trace.getRuleRuns().size(), trace.toString());
            assertEquals(id, trace.getRuleRuns().get(0).getCalls().get(0).getArgument("id").value().getText(),
                    "each trace holds its own run");
        }
    }

    private static org.rulii.bind.BindingDeclaration<Integer> idValue(int value) {
        return id -> value;
    }

    // --- scope and stop -------------------------------------------------------------------------------

    @Test
    void aContextWatchSeesThatContextAndItsForksOnly() throws Exception {
        RuleContext watched = RuleContext.builder().build(amount -> 500);
        keep(recorder.watch().start(watched));
        RuleSet<?> ruleSet = RuleSet.builder().with("asyncFamily").rule(big()).build();

        big().run(watched);
        big().run(RuleContext.builder().build(amount -> 500));
        ruleSet.runAsync(watched).get(10, TimeUnit.SECONDS);

        assertTrue(waitFor(() -> collector.ended.size() == 2), collector.ended.toString());
        assertEquals(List.of("big", "asyncFamily"), collector.ended.stream().map(trace -> trace.getInfo().name()).toList());
    }

    @Test
    void stopLeavesNothingRegisteredAndEndsATraceInFlight() {
        TraceWatch[] holder = new TraceWatch[1];
        Rule stopping = Rule.builder().name("stopping")
                .given(condition(() -> true))
                .then(action(() -> holder[0].stop()))
                .build();
        holder[0] = keep(recorder.watch().start());

        RuleResult result = stopping.run(RuleContext.builder().build());

        assertEquals(RuleExecutionStatus.PASS, result.status(), "the run goes on");
        assertTrue(holder[0].isStopped());
        assertEquals(1, collector.ended.size());
        assertFalse(collector.ended.get(0).getRuleRuns().get(0).isFinished(), "ended while the rule ran");
        assertFalse(RuleContext.builder().build().getContextTracer().hasCallListeners(), "nothing left registered");
        assertDoesNotThrow(() -> holder[0].stop());

        big().run(RuleContext.builder().build(amount -> 500));
        assertEquals(1, collector.ended.size(), "nothing recorded after the stop");
    }

    private static boolean waitFor(java.util.function.BooleanSupplier condition) throws InterruptedException {
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (System.nanoTime() < until) {
            if (condition.getAsBoolean()) return true;
            Thread.sleep(5);
        }
        return condition.getAsBoolean();
    }

    // --- work handed off and not waited for ------------------------------------------------------------

    private static void awaitLatch(CountDownLatch latch) {
        try {
            if (!latch.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("timed out");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private static boolean collected(WeakReference<?> ref) throws InterruptedException {
        for (int i = 0; i < 40 && ref.get() != null; i++) {
            System.gc();
            Thread.sleep(25);
        }
        return ref.get() == null;
    }

    @Test
    void workHandedOffAndNotAwaitedLeavesNothingOnItsThread() throws Exception {
        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            CountDownLatch started = new CountDownLatch(1);
            CountDownLatch release = new CountDownLatch(1);
            Rule slow = Rule.builder().name("slow").given(condition(() -> true))
                    .then(action(() -> { started.countDown(); awaitLatch(release); })).build();
            RuleFlow<?> flow = RuleFlow.builder().name("handsOff")
                    .asyncRun(slow)
                    .execute(action(() -> awaitLatch(started)))
                    .build();
            Collector own = new Collector();
            TraceWatch watch = keep(TraceRecorder.builder().standard().values(true).listener(own).build().watch().start());

            RuleContext context = RuleContext.builder().standard().executeUsing(pool).build();
            WeakReference<RuleContext> contextRef = new WeakReference<>(context);
            flow.run(context);
            context = null;
            release.countDown();
            pool.submit(() -> { }).get(10, TimeUnit.SECONDS);   // the handed-off task has ended

            assertEquals(1, own.ended.size());
            watch.stop();
            own.ended.clear();
            // Before 2.4.0 the task's frames stayed on the pool thread, holding the recording and its context.
            assertTrue(collected(contextRef), "nothing keeps the run's context once its work has ended");
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void workHandedOffAndNotAwaitedStaysInItsRunsTrace() throws Exception {
        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            CountDownLatch inSecond = new CountDownLatch(1);
            CountDownLatch release = new CountDownLatch(1);
            var builder = RuleSet.builder().with("later");
            for (int i = 1; i <= 5; i++) {
                int n = i;
                builder.rule(Rule.builder().name("r" + n).given(condition(() -> true))
                        .then(action(() -> { if (n == 2) { inSecond.countDown(); awaitLatch(release); } })).build());
            }
            RuleSet<?> later = builder.build();
            RuleFlow<?> flow = RuleFlow.builder().name("outer")
                    .asyncRun(later)
                    .execute(action(() -> awaitLatch(inSecond)))
                    .build();
            Collector own = new Collector();
            TraceWatch watch = keep(TraceRecorder.builder().standard().values(true).listener(own).build().watch().start());

            flow.run(RuleContext.builder().standard().executeUsing(pool).build());
            release.countDown();
            pool.submit(() -> { }).get(10, TimeUnit.SECONDS);

            // Before 2.4.0 rules r3 to r5 became top-level runs of their own: [outer, r3, r4, r5].
            assertEquals(List.of("outer"), own.ended.stream().map(trace -> trace.getInfo().name()).toList());
            assertEquals(1, watch.getStats().recorded());
            RuleTrace trace = own.ended.get(0);
            assertEquals(1, trace.getRuleSetRuns("later").size());
            assertFalse(trace.getRuleSetRuns("later").get(0).isFinished(), "still running when the run ended");
            own.assertPaired();
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void workHandedOffAndAwaitedIsWhollyInTheTrace() throws Exception {
        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            Rule quick = Rule.builder().name("quick").given(condition(() -> true)).build();
            RuleFlow<?> flow = RuleFlow.builder().name("waits")
                    .asyncRun(quick, spec -> spec.as("f"))
                    .await("f")
                    .build();
            Collector own = new Collector();
            keep(TraceRecorder.builder().standard().values(true).listener(own).build().watch().start());

            flow.run(RuleContext.builder().standard().executeUsing(pool).build());

            assertEquals(1, own.ended.size());
            List<RuleRun> runs = own.ended.get(0).getRuleRuns("quick");
            assertEquals(1, runs.size());
            assertTrue(runs.get(0).isFinished());
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void leavingTheBlockStopsTheWatch() {
        TraceWatch left;
        try (TraceWatch watch = TraceRecorder.builder().standard().build().watch().start()) {
            left = watch;
            assertTrue(RuleContext.builder().build().getContextTracer().hasCallListeners());
        }

        assertTrue(left.isStopped());
        assertFalse(RuleContext.builder().build().getContextTracer().hasCallListeners());
        assertDoesNotThrow(left::close);
    }
}
