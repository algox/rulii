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
package org.rulii.tests.trace;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.rulii.bind.match.ParameterMatch;
import org.rulii.context.RuleContext;
import org.rulii.decisiontable.Decision;
import org.rulii.decisiontable.DecisionTable;
import org.rulii.model.InputParameter;
import org.rulii.model.Runnable;
import org.rulii.model.UnrulyException;
import org.rulii.model.action.Action;
import org.rulii.model.condition.Condition;
import org.rulii.model.function.Function;
import org.rulii.rule.Rule;
import org.rulii.rule.RuleExecutionStatus;
import org.rulii.rule.RuleResult;
import org.rulii.ruleflow.RuleFlow;
import org.rulii.ruleflow.command.BindCommand;
import org.rulii.ruleflow.command.ForEachCommand;
import org.rulii.ruleflow.command.RuleFlowCommand;
import org.rulii.ruleset.RuleSet;
import org.rulii.script.Script;
import org.rulii.trace.CallListener;
import org.rulii.trace.ContextTracer;
import org.rulii.trace.RuliiListener;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.rulii.model.action.Actions.action;
import static org.rulii.model.condition.Conditions.condition;
import static org.rulii.model.function.Functions.function;

/**
 * Tests for the {@link CallListener} channel of {@link ContextTracer}: what each event carries, who hears it, and
 * that a run behaves the same whether a call listener listens or not.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
public class CallListenerTest {

    private final List<CallListener> registered = new ArrayList<>();

    public CallListenerTest() {
        super();
    }

    @AfterEach
    void removeGlobalListeners() {
        registered.forEach(ContextTracer::removeGlobalListener);
    }

    /** Writes each event down as text, and keeps what the events carried for closer checks. */
    private static final class Recorder implements CallListener {
        final List<String> events = new CopyOnWriteArrayList<>();
        final List<List<ParameterMatch>> matches = new CopyOnWriteArrayList<>();
        final List<Map<String, Object>> reads = new CopyOnWriteArrayList<>();
        final List<Thread> handOffThreads = new CopyOnWriteArrayList<>();
        final List<Thread> taskThreads = new CopyOnWriteArrayList<>();
        final List<Object> startedTokens = new CopyOnWriteArrayList<>();
        final List<Object> endedTokens = new CopyOnWriteArrayList<>();
        final List<Thread> runThreads = new CopyOnWriteArrayList<>();
        final List<RuleContext> runContexts = new CopyOnWriteArrayList<>();
        /** Run events are written down only when a test asks for them, so the older tests see what they always saw. */
        boolean runs;
        private int tokens;

        @Override
        public void onRunStart(RuleContext ruleContext, Runnable<?> runnable) {
            if (!runs) return;
            events.add("run start " + runnable.getName());
            runThreads.add(Thread.currentThread());
            runContexts.add(ruleContext);
        }

        @Override
        public void onRunEnd(RuleContext ruleContext, Runnable<?> runnable, Object result, Exception exception) {
            if (!runs) return;
            events.add("run end " + runnable.getName() + (exception != null ? " threw " + exception.getClass().getSimpleName() : " " + result));
        }

        @Override
        public void onCallStart(RuleContext ruleContext, Runnable<?> runnable, List<ParameterMatch> matches, List<Object> values) {
            events.add("start " + runnable.getName() + " " + values);
            this.matches.add(matches);
        }

        @Override
        public void onCallEnd(RuleContext ruleContext, Runnable<?> runnable, Object result, Exception exception) {
            events.add("end " + runnable.getName() + " " + result + (exception != null ? " threw " + exception.getMessage() : ""));
        }

        @Override
        public void onScriptReads(RuleContext ruleContext, Script<?> script, Map<String, Object> reads) {
            events.add("reads " + reads);
            this.reads.add(reads);
        }

        @Override
        public void onInputCheck(RuleContext ruleContext, Object owner, List<InputParameter<?>> parameters, RuntimeException failure) {
            events.add("inputs " + parameters.stream().map(InputParameter::name).toList() + (failure != null ? " failed" : " passed"));
        }

        @Override
        public void onDecision(RuleContext ruleContext, Map<String, Object> inputs, Decision decision) {
            events.add("decision " + inputs + " " + decision.get("discount"));
        }

        @Override
        public void onBindStart(RuleContext ruleContext, RuleFlow<?> ruleFlow, BindCommand command) {
            events.add("bind start " + ruleFlow.getName() + " " + ruleContext.getBindings().contains("t"));
        }

        @Override
        public void onBindEnd(RuleContext ruleContext, RuleFlow<?> ruleFlow, BindCommand command, Exception exception) {
            events.add("bind end " + ruleFlow.getName() + " " + ruleContext.getBindings().contains("t")
                    + (exception != null ? " threw " + exception.getMessage() : ""));
        }

        @Override
        public void onIteration(RuleContext ruleContext, RuleFlow<?> ruleFlow, ForEachCommand command, int index, Object item) {
            events.add("iteration " + index + " " + item + " " + ruleContext.getBindings().getValue(command.getElementBindingName()));
        }

        @Override
        public void onIterationEnd(RuleContext ruleContext, RuleFlow<?> ruleFlow, ForEachCommand command, int index, Exception exception) {
            events.add("after iteration " + index + " " + ruleContext.getBindings().getValue(command.getElementBindingName())
                    + (exception != null ? " threw " + exception.getMessage() : ""));
        }

        @Override
        public void onBranch(RuleContext ruleContext, RuleFlow<?> ruleFlow, RuleFlowCommand command, boolean taken) {
            events.add("branch " + ruleFlow.getName() + " " + command.getClass().getSimpleName() + " " + taken);
        }

        @Override
        public synchronized Object onHandOff(RuleContext ruleContext) {
            handOffThreads.add(Thread.currentThread());
            return "token" + (++tokens);
        }

        @Override
        public void onTaskStart(Object token) {
            taskThreads.add(Thread.currentThread());
            startedTokens.add(token);
        }

        @Override
        public void onTaskEnd(Object token) {
            endedTokens.add(token);
        }

        @Override
        public void onRuleStart(Rule rule) {
            events.add("rule " + rule.getName());
        }

        List<String> starting(String prefix) {
            return events.stream().filter(event -> event.startsWith(prefix)).toList();
        }
    }

    private static Recorder attached(RuleContext ruleContext) {
        Recorder recorder = new Recorder();
        ruleContext.getContextTracer().addCallListener(recorder);
        return recorder;
    }

    private Recorder global() {
        Recorder recorder = new Recorder();
        ContextTracer.addGlobalListener(recorder);
        registered.add(recorder);
        return recorder;
    }

    private static Rule adult() {
        return Rule.builder().name("adult")
                .given(condition((Integer age) -> age >= 18))
                .then(action((String name) -> {}))
                .build();
    }

    // --- off ------------------------------------------------------------------------------------------

    @Test
    void withoutCallListenersNothingIsWrapped() {
        RuleContext ruleContext = RuleContext.builder().build(age -> 21);
        assertFalse(ruleContext.getContextTracer().hasCallListeners());
        Supplier<String> task = () -> "x";
        assertSame(task, ruleContext.getContextTracer().carry(ruleContext, task), "no listener: the task itself");
    }

    // --- calls ----------------------------------------------------------------------------------------

    @Test
    void callsCarryTheirArgumentsAndResults() {
        RuleContext ruleContext = RuleContext.builder().build(age -> 21, name -> "Ada");
        Recorder recorder = attached(ruleContext);
        assertTrue(ruleContext.getContextTracer().hasCallListeners());

        RuleResult result = adult().run(ruleContext);

        assertEquals(RuleExecutionStatus.PASS, result.status());
        assertEquals(List.of("rule adult", "start apply [21]", "end apply true", "start run [Ada]",
                "end run null"), recorder.events);
        ParameterMatch age = recorder.matches.get(0).get(0);
        assertEquals("age", age.getDefinition().getName());
        assertEquals("age", age.getBinding().getName());
    }

    @Test
    void anUnmatchedParameterIsReportedAsSuch() {
        RuleContext ruleContext = RuleContext.builder().build(age -> 21);
        Recorder recorder = attached(ruleContext);

        Condition condition = condition((java.time.LocalDate missing) -> missing == null);
        assertTrue(condition.run(ruleContext));

        ParameterMatch missing = recorder.matches.get(0).get(0);
        assertFalse(missing.isMatched(), "no binding: the parameter got its default");
        assertEquals(List.of("start apply [null]", "end apply true"), recorder.events);
    }

    @Test
    void aFunctionReportsItsResult() {
        RuleContext ruleContext = RuleContext.builder().build(x -> 21);
        Recorder recorder = attached(ruleContext);
        Function<Integer> doubled = function((Integer x) -> x * 2);

        assertEquals(42, doubled.run(ruleContext));
        assertEquals(List.of("start apply [21]", "end apply 42"), recorder.events);
    }

    @Test
    void aFailingCallReportsItsExceptionAndFailsAsBefore() {
        Action failing = action(() -> { throw new IllegalStateException("boom"); });

        UnrulyException without = assertThrows(UnrulyException.class,
                () -> failing.run(RuleContext.builder().build()));

        RuleContext ruleContext = RuleContext.builder().build();
        Recorder recorder = attached(ruleContext);
        UnrulyException with = assertThrows(UnrulyException.class, () -> failing.run(ruleContext));

        assertEquals(without.getMessage(), with.getMessage());
        assertEquals(without.getCause().getClass(), with.getCause().getClass());
        assertEquals(2, recorder.events.size());
        assertTrue(recorder.events.get(1).startsWith("end run null threw"), recorder.events.get(1));
    }

    // --- who hears ------------------------------------------------------------------------------------

    @Test
    void anAttachedListenerHearsItsContextAndForksOnly() {
        RuleContext ruleContext = RuleContext.builder().build(age -> 21, name -> "Ada");
        Recorder recorder = attached(ruleContext);

        adult().run(RuleContext.builder().build(age -> 30, name -> "Bob"));
        assertTrue(recorder.events.isEmpty(), "another context: not heard " + recorder.events);

        adult().run(ruleContext.fork());
        assertEquals(List.of("rule adult"), recorder.starting("rule"), "a fork shares the tracer");
        assertEquals(2, recorder.starting("start").size());

        assertTrue(ruleContext.getContextTracer().removeCallListener(recorder));
        assertFalse(ruleContext.getContextTracer().hasCallListeners());
        adult().run(ruleContext);
        assertEquals(1, recorder.starting("rule").size(), "removed: nothing more");
    }


    @Test
    void aCallListenerAddedAsAPlainListenerHearsCallsToo() {
        RuleContext ruleContext = RuleContext.builder().build(age -> 21, name -> "Ada");
        Recorder recorder = new Recorder();
        ruleContext.getContextTracer().addListener(recorder);      // the RuliiListener overload
        adult().run(ruleContext);

        assertTrue(recorder.events.contains("start apply [21]"), recorder.events.toString());
        assertEquals(1, recorder.events.stream().filter("rule adult"::equals).count(), "rule events once, not twice");

        assertTrue(ruleContext.getContextTracer().removeListener(recorder));
        assertFalse(ruleContext.getContextTracer().hasCallListeners());
    }

    @Test
    void aGlobalCallListenerRemovedAsAPlainListenerLeavesTheCallPath() {
        RuliiListener plain = new Recorder();
        ContextTracer.addGlobalListener(plain);
        registered.add((CallListener) plain);
        assertTrue(RuleContext.builder().build().getContextTracer().hasCallListeners(), "added as a call listener");

        assertTrue(ContextTracer.removeGlobalListener(plain));
        assertFalse(RuleContext.builder().build().getContextTracer().hasCallListeners(),
                "no call listener left: the JVM is off the traced path");
    }
    @Test
    void aGlobalListenerHearsEveryContextUntilRemoved() {
        Recorder recorder = global();
        adult().run(RuleContext.builder().build(age -> 21, name -> "Ada"));
        assertTrue(recorder.events.contains("rule adult"));
        assertTrue(recorder.events.contains("start apply [21]"));

        ContextTracer.removeGlobalListener(recorder);
        registered.remove(recorder);
        int seen = recorder.events.size();
        adult().run(RuleContext.builder().build(age -> 21, name -> "Ada"));
        assertEquals(seen, recorder.events.size());
    }

    @Test
    void aThrowingListenerChangesNothing() {
        CallListener throwing = new CallListener() {
            @Override
            public void onCallStart(RuleContext ruleContext, Runnable<?> runnable, List<ParameterMatch> matches, List<Object> values) {
                throw new IllegalStateException("listener");
            }

            @Override
            public void onCallEnd(RuleContext ruleContext, Runnable<?> runnable, Object result, Exception exception) {
                throw new IllegalStateException("listener");
            }

            @Override
            public void onRuleStart(Rule rule) {
                throw new IllegalStateException("listener");
            }
        };
        RuleContext ruleContext = RuleContext.builder().build(age -> 12, name -> "Ada");
        ruleContext.getContextTracer().addCallListener(throwing);

        assertEquals(RuleExecutionStatus.FAIL, adult().run(ruleContext).status());
    }

    // --- scripts --------------------------------------------------------------------------------------

    @Test
    void aScriptReportsTheBindingsItRead() {
        scriptReads("js", "ctx.age >= 18");
        scriptReads("java", "ctx.age >= 18");
        scriptReads("jakarta-el", "${ctx.age >= 18}");
        scriptReads("jakarta-el", "${age >= 18}");
        scriptReads("mvel", "ctx.age >= 18");
    }

    private static void scriptReads(String language, String text) {
        Condition condition = Condition.builder().build(Script.builder().build(language, text));

        boolean without = condition.run(RuleContext.builder().build(age -> 21, name -> "Ada"));

        RuleContext ruleContext = RuleContext.builder().build(age -> 21, name -> "Ada");
        Recorder recorder = attached(ruleContext);
        boolean with = condition.run(ruleContext);

        assertTrue(without);
        assertEquals(without, with, "the same result while recording");
        assertEquals(1, recorder.reads.size(), recorder.events.toString());
        assertEquals(21, recorder.reads.get(0).get("age"));
        assertFalse(recorder.reads.get(0).containsKey("name"), "not read: not reported");
        int readsAt = recorder.events.indexOf("reads " + recorder.reads.get(0));
        assertTrue(readsAt >= 0 && recorder.events.get(readsAt + 1).startsWith("end "), "reads come before the call's end");
    }


    @Test
    void aJavaScriptsFirstRunReportsOnlyWhatItRead() {
        // Janino compiles on the first run: the names it looks up to compile (both branches) are not reads.
        Function<Object> pick = Function.builder().build(Script.builder().build("java", "ctx.flag ? ctx.a : ctx.b"));
        for (int run = 1; run <= 2; run++) {
            RuleContext ruleContext = RuleContext.builder().build(flag -> true, a -> 1, b -> 2);
            Recorder recorder = attached(ruleContext);
            assertEquals(1, pick.run(ruleContext));
            assertEquals(List.of("flag", "a"), List.copyOf(recorder.reads.get(0).keySet()), "run " + run);
        }
    }
    @Test
    void aScriptStillWritesWhileRecording() {
        scriptWrites("js", "ctx.counter = ctx.counter + 1;");
        scriptWrites("mvel", "ctx.counter = ctx.counter + 1");
    }

    private static void scriptWrites(String language, String text) {
        Action action = Action.builder().build(Script.builder().build(language, text));
        RuleContext ruleContext = RuleContext.builder().build(counter -> 1);
        Recorder recorder = attached(ruleContext);

        action.run(ruleContext);

        assertEquals(2, ruleContext.getBindings().getValue("counter", Integer.class));
        assertEquals(1, recorder.reads.get(0).get("counter"), "the value it read, before its own write");
    }

    @Test
    void aFailingScriptStillReportsItsReadsAndFailsAsBefore() {
        Condition condition = Condition.builder().build(Script.builder().build("js", "ctx.age.nope.more"));

        UnrulyException without = assertThrows(UnrulyException.class,
                () -> condition.run(RuleContext.builder().build(age -> 21)));

        RuleContext ruleContext = RuleContext.builder().build(age -> 21);
        Recorder recorder = attached(ruleContext);
        UnrulyException with = assertThrows(UnrulyException.class, () -> condition.run(ruleContext));

        assertEquals(without.getClass(), with.getClass());
        assertEquals(without.getCause().getClass(), with.getCause().getClass());
        assertEquals(21, recorder.reads.get(0).get("age"));
    }

    // --- input checks ---------------------------------------------------------------------------------

    @Test
    void aRuleSetReportsItsInputCheck() {
        RuleSet<?> ruleSet = RuleSet.builder().with("checked").param("age", Integer.class).rule(adult()).build();

        RuleContext passing = RuleContext.builder().build(age -> 21, name -> "Ada");
        Recorder recorder = attached(passing);
        ruleSet.run(passing);
        assertEquals(List.of("inputs [age] passed"), recorder.starting("inputs"));

        RuleContext failing = RuleContext.builder().build(name -> "Ada");
        Recorder failed = attached(failing);
        assertThrows(UnrulyException.class, () -> ruleSet.run(failing));
        assertEquals(List.of("inputs [age] failed"), failed.events, "nothing else: the run never started");
    }

    @Test
    void aRuleSetWithoutParametersReportsNoInputCheck() {
        RuleSet<?> ruleSet = RuleSet.builder().with("unchecked").rule(adult()).build();
        RuleContext ruleContext = RuleContext.builder().build(age -> 21, name -> "Ada");
        Recorder recorder = attached(ruleContext);
        ruleSet.run(ruleContext);
        assertTrue(recorder.starting("inputs").isEmpty());
    }

    @Test
    void aRuleFlowReportsItsInputCheck() {
        RuleFlow<RuleContext> flow = RuleFlow.builder().name("checkedFlow").param("age", Integer.class)
                .run(adult()).build();
        RuleContext ruleContext = RuleContext.builder().build(age -> 21, name -> "Ada");
        Recorder recorder = attached(ruleContext);
        flow.run(ruleContext);
        assertEquals(List.of("inputs [age] passed"), recorder.starting("inputs"));
    }

    // --- decisions ------------------------------------------------------------------------------------

    @Test
    void aDecisionTableReportsItsInputsAndDecision() {
        DecisionTable table = DecisionTable.builder().with("discounts")
                .input("tier", String.class).input("total", Integer.class)
                .output("discount", Integer.class)
                .row("GOLD", ">= 100", "20")
                .row("-", "-", "0")
                .build();

        Decision without = table.run(RuleContext.builder().build(tier -> "GOLD", total -> 150));

        RuleContext ruleContext = RuleContext.builder().build(tier -> "GOLD", total -> 150);
        Recorder recorder = attached(ruleContext);
        Decision with = table.run(ruleContext);

        assertEquals(without.<Integer>get("discount"), with.<Integer>get("discount"));
        assertEquals(List.of("decision {tier=GOLD, total=150} 20"), recorder.starting("decision"));
    }

    // --- flow steps -----------------------------------------------------------------------------------

    @Test
    void aBindStepIsReportedAroundItAndAnIterationAfterItsItemIsBound() {
        List<String> seen = new CopyOnWriteArrayList<>();
        RuleFlow<RuleContext> flow = RuleFlow.builder().name("steps")
                .bind("t", 1)
                .forEach(function(() -> List.of("a", "b")), "item",
                        body -> body.execute(action((String item) -> seen.add(item))))
                .build();
        RuleContext ruleContext = RuleContext.builder().build();
        Recorder recorder = attached(ruleContext);

        flow.run(ruleContext);

        assertEquals(List.of("bind start steps false", "bind end steps true"), recorder.starting("bind"));
        assertEquals(List.of("iteration 0 a a", "iteration 1 b b"), recorder.starting("iteration"),
                "after the item is bound, before the body");
        assertEquals(List.of("a", "b"), seen);
        int firstIteration = recorder.events.indexOf("iteration 0 a a");
        assertTrue(recorder.events.get(firstIteration + 1).startsWith("start "), "the body's call follows its iteration");
    }


    @Test
    void aWhenOrForEachStepReportsTheWayItWentOncePerEvaluation() {
        RuleFlow<RuleContext> flow = RuleFlow.builder().name("ways")
                .when(condition((Boolean go) -> go), then -> then.execute(action(() -> {})))
                .forEach(function((List<String> items) -> items), "item", body -> body.execute(action(() -> {})))
                .build();
        RuleContext full = RuleContext.builder().build(go -> true, items -> List.of("a", "b"));
        Recorder recorder = attached(full);
        flow.run(full);
        assertEquals(List.of("branch ways WhenCommand true", "branch ways ForEachCommand true"), recorder.starting("branch"),
                "once each, not once per item");
        int when = recorder.events.indexOf("branch ways WhenCommand true");
        assertTrue(recorder.events.get(when - 1).startsWith("end "), "after the condition's call: " + recorder.events);

        RuleContext empty = RuleContext.builder().build(go -> false, items -> List.of());
        Recorder emptyRecorder = attached(empty);
        flow.run(empty);
        assertEquals(List.of("branch ways WhenCommand false", "branch ways ForEachCommand false"), emptyRecorder.starting("branch"));
    }
    @Test
    void anIterationEndsAfterItsBodyWithItsBindingsStillVisible() {
        RuleFlow<RuleContext> flow = RuleFlow.builder().name("ends")
                .forEach(function(() -> List.of("a", "b")), "item",
                        body -> body.execute(action((String item) -> {})))
                .build();
        RuleContext ruleContext = RuleContext.builder().build();
        Recorder recorder = attached(ruleContext);

        flow.run(ruleContext);

        assertEquals(List.of("after iteration 0 a", "after iteration 1 b"), recorder.starting("after iteration"));
        int firstEnd = recorder.events.indexOf("after iteration 0 a");
        assertTrue(recorder.events.get(firstEnd - 1).startsWith("end "), "the end follows the body's last call: " + recorder.events);
        assertEquals("iteration 1 b b", recorder.events.get(firstEnd + 1), "the next iteration starts after the end");
    }


    @Test
    void anExitInsideAnIterationIsNotItsFailure() {
        RuleFlow<Object> flow = RuleFlow.builder().name("exits")
                .forEach(function(() -> List.of("a", "b", "c")), "item",
                        body -> body.when(condition((String item) -> item.equals("b")), then -> then.exit(function(() -> "left"))))
                .build();
        RuleContext ruleContext = RuleContext.builder().build();
        Recorder recorder = attached(ruleContext);

        assertEquals("left", flow.run(ruleContext));

        assertEquals(List.of("after iteration 0 a", "after iteration 1 b"), recorder.starting("after iteration"),
                "the exit ends the iteration and the flow; it is not reported as what the iteration threw");
    }
    @Test
    void anIterationStoppedByItsStopConditionStillEnds() {
        RuleFlow<RuleContext> flow = RuleFlow.builder().name("stopped")
                .forEach(function(() -> List.of("a", "b", "c")), "item", condition((String item) -> item.equals("a")),
                        body -> body.execute(action((String item) -> {})))
                .build();
        RuleContext ruleContext = RuleContext.builder().build();
        Recorder recorder = attached(ruleContext);

        flow.run(ruleContext);

        assertEquals(List.of("iteration 0 a a"), recorder.starting("iteration"));
        assertEquals(List.of("after iteration 0 a"), recorder.starting("after iteration"));
    }

    @Test
    void aFailingIterationEndsWithItsExceptionAndThrowsTheSameOneWithOrWithoutAListener() {
        RuleFlow<RuleContext> flow = RuleFlow.builder().name("failingLoop")
                .forEach(function(() -> List.of("a", "b")), "item",
                        body -> body.execute(action((String item) -> {
                            if (item.equals("b")) throw new IllegalStateException("bad item");
                        })))
                .build();

        Exception without = assertThrows(Exception.class, () -> flow.run(RuleContext.builder().build()));
        RuleContext ruleContext = RuleContext.builder().build();
        Recorder recorder = attached(ruleContext);
        Exception with = assertThrows(Exception.class, () -> flow.run(ruleContext));

        assertEquals(without.getClass(), with.getClass());
        assertEquals(without.getMessage(), with.getMessage());
        List<String> ends = recorder.starting("after iteration");
        assertEquals(2, ends.size(), recorder.events.toString());
        assertEquals("after iteration 0 a", ends.get(0));
        assertTrue(ends.get(1).startsWith("after iteration 1 b threw "), ends.get(1));
    }

    @Test
    void aFailingBindStepThrowsTheSameExceptionWithOrWithoutAListener() {
        // the second bind of a name already bound in the same scope fails
        RuleFlow<RuleContext> flow = RuleFlow.builder().name("failing")
                .bind("t", 1)
                .bind("t", 2)
                .build();

        Exception without = assertThrows(Exception.class, () -> flow.run(RuleContext.builder().build()));
        RuleContext ruleContext = RuleContext.builder().build();
        Recorder recorder = attached(ruleContext);
        Exception with = assertThrows(Exception.class, () -> flow.run(ruleContext));

        assertEquals(without.getClass(), with.getClass());
        assertEquals(without.getMessage(), with.getMessage());
        assertEquals(2, recorder.starting("bind end").size());
        assertFalse(recorder.starting("bind end").get(0).contains(" threw "), recorder.events.toString());
        assertTrue(recorder.starting("bind end").get(1).contains(" threw "), recorder.events.toString());
    }

    // --- runs ---------------------------------------------------------------------------------------

    private static Recorder runsOf(RuleContext ruleContext) {
        Recorder recorder = attached(ruleContext);
        recorder.runs = true;
        return recorder;
    }

    @Test
    void aRuleRunIsAnnouncedBeforeItsOwnStartAndEndedAfterIt() {
        RuleContext ruleContext = RuleContext.builder().build(age -> 21, name -> "Ada");
        Recorder recorder = runsOf(ruleContext);

        RuleResult result = adult().run(ruleContext);

        List<String> events = recorder.events;
        assertEquals("run start adult", events.get(0), events.toString());
        assertTrue(events.indexOf("rule adult") > 0, events.toString());
        assertEquals("run end adult " + result, events.get(events.size() - 1), events.toString());
        assertSame(ruleContext, recorder.runContexts.get(0));
    }

    @Test
    void aRuleSetAndATableAnnounceThemselvesAndTheirRulesNested() {
        RuleSet<?> ruleSet = RuleSet.builder().with("family").rule(adult()).build();
        RuleContext ruleContext = RuleContext.builder().build(age -> 21, name -> "Ada");
        Recorder recorder = runsOf(ruleContext);

        ruleSet.run(ruleContext);

        List<String> runs = recorder.starting("run ").stream().map(event -> String.join(" ", List.of(event.split(" ", 4)).subList(0, 3))).toList();
        assertEquals(List.of("run start family", "run start adult", "run end adult", "run end family"), runs);

        DecisionTable table = DecisionTable.builder().with("discounts")
                .input("tier", String.class).output("discount", Integer.class)
                .row("GOLD", "20")
                .build();
        RuleContext tableContext = RuleContext.builder().build(tier -> "GOLD");
        Recorder tableRecorder = runsOf(tableContext);
        Decision decision = table.run(tableContext);
        assertEquals("run start discounts", tableRecorder.starting("run ").get(0));
        List<String> tableEnds = tableRecorder.starting("run end");
        assertEquals("run end discounts " + decision, tableEnds.get(tableEnds.size() - 1), "the table ends last, after its row rules");
    }

    @Test
    void aFailedInputCheckIsInsideTheRun() {
        RuleSet<?> ruleSet = RuleSet.builder().with("checked").param("age", Integer.class).rule(adult()).build();
        RuleContext ruleContext = RuleContext.builder().build(name -> "Ada");
        Recorder recorder = runsOf(ruleContext);

        assertThrows(UnrulyException.class, () -> ruleSet.run(ruleContext));

        assertEquals(List.of("run start checked", "inputs [age] failed", "run end checked threw UnrulyException"),
                recorder.events);
    }

    @Test
    void aFlowsEarlyExitIsTheRunsResult() {
        RuleFlow<?> flow = RuleFlow.builder().name("exiting")
                .when(condition((Integer age) -> age > 20), b -> b.exit(function(() -> "early")))
                .build();
        RuleContext ruleContext = RuleContext.builder().build(age -> 21);
        Recorder recorder = runsOf(ruleContext);

        Object result = flow.run(ruleContext);

        assertEquals("early", result);
        assertEquals(List.of("run start exiting", "run end exiting early"), recorder.starting("run "));
    }

    @Test
    void aFailingRunThrowsTheSameExceptionWithOrWithoutAListenerAndItsEndCarriesIt() {
        Rule broken = Rule.builder().name("broken")
                .given(condition(() -> { throw new IllegalStateException("boom"); }))
                .build();

        Exception without = assertThrows(Exception.class, () -> broken.run(RuleContext.builder().build()));
        RuleContext ruleContext = RuleContext.builder().build();
        Recorder recorder = runsOf(ruleContext);
        Exception with = assertThrows(Exception.class, () -> broken.run(ruleContext));

        assertEquals(without.getClass(), with.getClass());
        assertEquals(without.getMessage(), with.getMessage());
        assertEquals(List.of("run end broken threw " + with.getClass().getSimpleName()), recorder.starting("run end"));
    }

    @Test
    void asyncRunsAreAnnouncedOnTheThreadThatRunsThemWithTheFork() throws Exception {
        RuleSet<?> ruleSet = RuleSet.builder().with("asyncFamily").rule(adult()).build();
        RuleFlow<?> flow = RuleFlow.builder().name("asyncFlow").run(adult()).build();
        RuleContext ruleContext = RuleContext.builder().build(age -> 21, name -> "Ada");
        Recorder recorder = runsOf(ruleContext);

        ruleSet.runAsync(ruleContext).get(10, TimeUnit.SECONDS);
        flow.runAsync(ruleContext).get(10, TimeUnit.SECONDS);

        assertTrue(recorder.events.contains("run start asyncFamily"), recorder.events.toString());
        assertTrue(recorder.events.contains("run start asyncFlow"), recorder.events.toString());
        int flowStart = recorder.starting("run start").indexOf("run start asyncFlow");
        assertNotSame(Thread.currentThread(), recorder.runThreads.get(0), "the set ran on the executor");
        assertNotSame(ruleContext, recorder.runContexts.get(0), "with the fork");
        assertNotSame(Thread.currentThread(), recorder.runThreads.get(flowStart), "the flow ran on the executor");
        assertEquals(recorder.starting("run start").size(), recorder.starting("run end").size(), recorder.events.toString());
    }

    @Test
    void aThrowingRunListenerChangesNothing() {
        CallListener throwing = new CallListener() {
            @Override
            public void onRunStart(RuleContext ruleContext, Runnable<?> runnable) {
                throw new IllegalStateException("listener");
            }

            @Override
            public void onRunEnd(RuleContext ruleContext, Runnable<?> runnable, Object result, Exception exception) {
                throw new IllegalStateException("listener");
            }
        };
        RuleResult without = adult().run(RuleContext.builder().build(age -> 21, name -> "Ada"));
        RuleContext ruleContext = RuleContext.builder().build(age -> 21, name -> "Ada");
        ruleContext.getContextTracer().addCallListener(throwing);

        RuleResult with = adult().run(ruleContext);

        assertEquals(without.status(), with.status());
    }

    // --- hand-offs ------------------------------------------------------------------------------------

    @Test
    void anAsyncRuleSetIsHandedOffWithAToken() throws Exception {
        RuleSet<?> ruleSet = RuleSet.builder().with("asyncSet").rule(adult()).build();
        RuleContext ruleContext = RuleContext.builder().build(age -> 21, name -> "Ada");
        Recorder recorder = attached(ruleContext);

        ruleSet.runAsync(ruleContext).get(10, TimeUnit.SECONDS);

        assertEquals(List.of(Thread.currentThread()), recorder.handOffThreads, "handed off on the caller's thread");
        assertEquals(List.of("token1"), recorder.startedTokens);
        assertEquals(List.of("token1"), recorder.endedTokens);
        assertTrue(recorder.events.contains("rule adult"), "the work is heard: the fork shares the tracer");
    }

    @Test
    void anAsyncRuleFlowIsHandedOffWithAToken() throws Exception {
        RuleFlow<RuleContext> flow = RuleFlow.builder().name("asyncFlow").run(adult()).build();
        RuleContext ruleContext = RuleContext.builder().build(age -> 21, name -> "Ada");
        Recorder recorder = attached(ruleContext);

        flow.runAsync(ruleContext).get(10, TimeUnit.SECONDS);

        assertEquals(List.of("token1"), recorder.startedTokens);
        assertEquals(List.of("token1"), recorder.endedTokens);
        assertTrue(recorder.events.contains("rule adult"));
    }

    @Test
    void anAsyncRunStepCarriesEachStage() {
        Rule rule = adult();
        RuleFlow<RuleContext> flow = RuleFlow.builder().name("stepsFlow")
                .asyncRun(rule, spec -> spec.as("f1"))
                .awaitAll("f1")
                .build();
        RuleContext ruleContext = RuleContext.builder().build(age -> 21, name -> "Ada");
        Recorder recorder = attached(ruleContext);

        flow.run(ruleContext);

        // the task and the failure stage, both carried; every start has its end, with the same token
        assertEquals(2, recorder.handOffThreads.size(), recorder.startedTokens.toString());
        assertEquals(recorder.startedTokens.stream().sorted().toList(), recorder.endedTokens.stream().sorted().toList());
        assertEquals(2, recorder.startedTokens.size());
        assertTrue(recorder.events.contains("rule adult"));
    }


    @Test
    void anAsyncRunStepWithItsOwnContextCarriesThroughThatContext() {
        Rule rule = adult();
        RuleContext custom = RuleContext.builder().build(age -> 30, name -> "Bea");
        RuleFlow<RuleContext> flow = RuleFlow.builder().name("customFlow")
                .asyncRun(rule, spec -> spec.as("f1").withContext(custom))
                .awaitAll("f1")
                .build();
        RuleContext caller = RuleContext.builder().build(age -> 21, name -> "Ada");
        Recorder callerRecorder = attached(caller);
        Recorder workRecorder = attached(custom);

        flow.run(caller);

        // as RuleSet.runAsync: the hand-off is told to the tracer of the context the work runs in
        assertEquals(2, workRecorder.handOffThreads.size(), workRecorder.startedTokens.toString());
        assertEquals(workRecorder.startedTokens.stream().sorted().toList(), workRecorder.endedTokens.stream().sorted().toList());
        assertTrue(workRecorder.events.contains("rule adult"), "and it sees the work itself");
        assertTrue(callerRecorder.handOffThreads.isEmpty(), "not the caller's, which never sees the work");
    }
    @Test
    void handOffsReachGlobalListenersToo() throws Exception {
        Recorder recorder = global();
        RuleSet<?> ruleSet = RuleSet.builder().with("asyncGlobal").rule(adult()).build();
        ruleSet.runAsync(RuleContext.builder().build(age -> 21, name -> "Ada")).get(10, TimeUnit.SECONDS);

        assertNotNull(recorder.startedTokens.isEmpty() ? null : recorder.startedTokens.get(0));
        assertEquals(recorder.startedTokens, recorder.endedTokens);
        assertNull(recorder.taskThreads.stream().filter(thread -> thread == null).findFirst().orElse(null));
    }
}
