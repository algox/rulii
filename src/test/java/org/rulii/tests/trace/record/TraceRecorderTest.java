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

import org.junit.jupiter.api.Test;
import org.rulii.bind.Bindings;
import org.rulii.context.RuleContext;
import org.rulii.decisiontable.Decision;
import org.rulii.decisiontable.DecisionTable;
import org.rulii.decisiontable.DecisionTableException;
import org.rulii.decisiontable.NoMatchPolicy;
import org.rulii.model.UnrulyException;
import org.rulii.model.condition.Condition;
import org.rulii.rule.Rule;
import org.rulii.rule.RuleExecutionStatus;
import org.rulii.rule.RuleResult;
import org.rulii.ruleflow.RuleFlow;
import org.rulii.ruleset.RuleSet;
import org.rulii.script.Script;
import org.rulii.annotation.Given;
import org.rulii.annotation.Then;
import org.rulii.bind.LocalBindings;
import org.rulii.trace.record.Argument;
import org.rulii.trace.record.Call;
import org.rulii.trace.record.CallKind;
import org.rulii.trace.record.Change;
import org.rulii.trace.record.DecisionTableRun;
import org.rulii.trace.record.RecordedValue;
import org.rulii.trace.record.Recording;
import org.rulii.trace.record.RuleFlowRun;
import org.rulii.trace.record.RuleRun;
import org.rulii.trace.record.RuleSetRun;
import org.rulii.trace.record.RuleTrace;
import org.rulii.trace.record.TraceEntry;
import org.rulii.trace.record.TraceInfo;
import org.rulii.trace.record.TraceListener;
import org.rulii.trace.record.TraceNode;
import org.rulii.trace.record.TraceRecorder;
import org.rulii.trace.record.TraceRecorderBuilder;
import org.rulii.trace.record.TraceWatch;
import org.rulii.validation.RuleViolations;
import org.rulii.validation.Severity;
import org.rulii.validation.rules.Validators;

import javax.script.ScriptEngine;
import javax.script.ScriptEngineManager;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.rulii.model.action.Actions.action;
import static org.rulii.model.condition.Conditions.condition;
import static org.rulii.model.function.Functions.function;
import static org.rulii.validation.rules.Validators.binding;

/**
 * Tests for {@link TraceRecorder}: what a trace holds, where async and nested work goes, that recordings do not mix,
 * and that a run behaves the same recorded or not.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
public class TraceRecorderTest {

    private static final TraceRecorder PLAIN = TraceRecorder.builder().standard().build();
    private static final TraceRecorder VALUES = TraceRecorder.builder().standard().values(true).build();

    public TraceRecorderTest() {
        super();
    }

    private static Rule adult() {
        return Rule.builder().name("adult")
                .given(condition((Integer age) -> age >= 18))
                .then(action((StringBuilder log) -> log.append("adult")))
                .otherwise(action((StringBuilder log) -> log.append("minor")))
                .build();
    }

    private static List<String> lines(RuleTrace trace) {
        return trace.toString().lines().toList();
    }

    // --- runs -----------------------------------------------------------------------------------------

    @Test
    void aRuleRunIsRecordedWithoutCallsWhenValuesAreOff() {
        RuleTrace trace = PLAIN.run(adult(), age -> 21, log -> new StringBuilder());

        assertEquals(1, trace.getEntries().size());
        RuleRun run = (RuleRun) trace.getEntries().get(0);
        assertEquals("adult", run.getName());
        assertEquals(RuleExecutionStatus.PASS, run.getStatus());
        assertEquals(Boolean.TRUE, run.getCondition());
        assertTrue(run.isThenRun());
        assertFalse(run.isOtherwiseRun());
        assertTrue(run.isFinished());
        assertNotNull(run.getDuration());
        assertTrue(run.getCalls().isEmpty(), "no calls without values");
        assertFalse(trace.isValuesRecorded());
        assertInstanceOf(RuleResult.class, trace.getResult());
        assertNull(trace.getResultValue());
        assertNull(trace.getException());
        assertEquals(TraceInfo.Mode.RUN, trace.getInfo().mode());
        assertEquals("adult", trace.getInfo().name());
    }

    @Test
    void callsAreRecordedWithTheirKindArgumentsAndResult() {
        RuleTrace trace = VALUES.run(adult(), age -> 15, log -> new StringBuilder());

        RuleRun run = trace.getRuleRuns("adult").get(0);
        assertEquals(RuleExecutionStatus.FAIL, run.getStatus());
        List<Call> calls = run.getCalls();
        assertEquals(List.of(CallKind.CONDITION, CallKind.OTHERWISE), calls.stream().map(Call::getKind).toList());

        Call condition = calls.get(0);
        Argument age = condition.getArgument("age");
        assertEquals("age", age.bindingName());
        assertEquals("15", age.value().getText());
        assertEquals(Integer.class.getName(), age.value().getTypeName());
        assertEquals("false", condition.getResult().getText());
        assertTrue(condition.isFinished());

        Call otherwise = calls.get(1);
        assertTrue(otherwise.isAction());
        assertNull(otherwise.getResult(), "an action has no result");
        assertTrue(lines(trace).stream().anyMatch(line -> line.contains("condition") && line.contains("age=15") && line.contains("-> false")),
                trace.toString());
    }

    @Test
    void anUnmatchedParameterIsRecordedAsDefaulted() {
        Condition condition = condition((String missing) -> missing == null);
        RuleTrace trace = VALUES.run(condition, age -> 1);

        Call call = (Call) trace.getRoots().get(0);
        assertEquals(CallKind.OTHER, call.getKind(), "run on its own");
        Argument missing = call.getArgument("missing");
        assertTrue(missing.isDefaulted());
        assertTrue(missing.value().isNull());
        assertEquals("true", call.getResult().getText());
        assertEquals("true", trace.getResultValue().getText());
    }

    @Test
    void anActionsChangesAreRecorded() {
        Rule rule = Rule.builder().name("approve")
                .given(condition(() -> true))
                .then(action((Bindings bindings, StringBuilder log) -> {
                    bindings.bind("approved", true);
                    log.append("done");
                }))
                .build();

        RuleTrace trace = VALUES.run(rule, log -> new StringBuilder("start"));

        Call then = trace.getRuleRuns().get(0).getCalls().get(1);
        assertEquals(CallKind.ACTION, then.getKind());
        List<String> changes = then.getChanges().stream().map(Change::toString).toList();
        assertTrue(changes.contains("log: \"start\" -> \"startdone\"") || changes.contains("log: start -> startdone"), changes.toString());
        Change approved = then.getChanges().stream().filter(change -> change.name().equals("approved")).findFirst().orElseThrow();
        assertTrue(approved.isBound());
        assertEquals("true", approved.after().getText());
    }

    /** Equal by id; prints its identity, so two equal tokens print differently. */
    static final class Token {
        final String id;

        Token(String id) {
            this.id = id;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Token token && token.id.equals(id);
        }

        @Override
        public int hashCode() {
            return id.hashCode();
        }
    }

    /** Equal by value; always prints the same text. */
    record Label(String value) {
        @Override
        public String toString() {
            return "label";
        }
    }

    @Test
    void aChangeIsDecidedByEqualsForANewObjectAndByTextForTheSameObject() {
        Rule rule = Rule.builder().name("rebind")
                .given(condition(() -> true))
                .then(action((Bindings bindings, StringBuilder log) -> {
                    bindings.setValue("token", new Token("a"));   // a new object, equal: no change
                    bindings.setValue("label", new Label("y"));   // a new object, not equal, same text: a change
                    log.append("x");                                // the same object, changed in place: a change
                }))
                .build();

        RuleTrace trace = VALUES.run(rule, token -> new Token("a"), label -> new Label("x"), log -> new StringBuilder());

        List<String> changed = trace.getRuleRuns().get(0).getCalls().get(1).getChanges().stream().map(Change::name).toList();
        assertEquals(List.of("label", "log"), changed);
    }

    /** Equal and hashed by id and balance; prints only the id. */
    static final class Account {
        final String id;
        int balance;

        Account(String id, int balance) {
            this.id = id;
            this.balance = balance;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Account account && account.id.equals(id) && account.balance == balance;
        }

        @Override
        public int hashCode() {
            return Objects.hash(id, balance);
        }

        @Override
        public String toString() {
            return "Account " + id;
        }
    }

    @Test
    void theSameObjectChangedInPlaceIsCaughtByItsHashCodeWhenTheTextDoesNotShowIt() {
        Rule rule = Rule.builder().name("deposit")
                .given(condition(() -> true))
                .then(action((Account account, Account untouched, StringBuilder log) -> {
                    account.balance += 50;      // not in the text, in the hash code: a change
                    log.append("x");            // identity hash code, never changes: the text decides, a change
                }))
                .build();

        RuleTrace trace = VALUES.run(rule, account -> new Account("A1", 10), untouched -> new Account("B2", 5),
                log -> new StringBuilder());

        List<Change> changes = trace.getRuleRuns().get(0).getCalls().get(1).getChanges();
        assertEquals(List.of("account", "log"), changes.stream().map(Change::name).toList(), trace.toString());
        Change account = changes.get(0);
        assertEquals("Account A1", account.before().getText(), "the text is the same on both sides");
        assertEquals("Account A1", account.after().getText());
    }

    /** Prints its text; its hash code throws. */
    static final class Unhashable {
        final String text;

        Unhashable(String text) {
            this.text = text;
        }

        @Override
        public int hashCode() {
            throw new IllegalStateException("no hash");
        }

        @Override
        public String toString() {
            return text;
        }
    }

    @Test
    void aValueWithAThrowingHashCodeLosesTheBindingsButNotTheRun() {
        List<String> seen = new ArrayList<>();
        Rule rule = Rule.builder().name("odd")
                .given(condition((Integer age) -> age > 1))
                .then(action((Bindings bindings, Unhashable odd) -> {
                    seen.add(odd.text);
                    bindings.bind("added", 1);
                }))
                .build();

        RuleTrace trace = VALUES.run(rule, age -> 5, odd -> new Unhashable("u"));

        assertNull(trace.getException(), trace.toString());
        assertEquals(List.of("u"), seen, "the run is not affected");
        assertEquals(RuleExecutionStatus.PASS, trace.getRuleRuns().get(0).getStatus());
        assertTrue(trace.getStartBindings().isEmpty(), "the engine cannot walk these bindings");
        assertTrue(trace.getEndBindings().isEmpty());
        Call action = trace.getRuleRuns().get(0).getCalls().get(1);
        assertEquals("u", action.getArgument("odd").value().getText(), "arguments are still recorded");
        assertTrue(action.getChanges().isEmpty(), "binding changes are lost");
    }

    @Test
    void aShadowedNameIsRecordedWithItsInnerValue() {
        RuleFlow<?> flow = RuleFlow.builder().name("shadow")
                .bind("total", 2)       // the flow's scope shadows the caller's total
                .execute(action((Bindings bindings, Integer total) -> bindings.setValue("total", total + 1)))
                .build();

        RuleTrace trace = VALUES.run(flow, total -> 1);

        Call step = trace.getRuleFlowRuns("shadow").get(0).getCalls().stream()
                .filter(call -> call.getKind() == CallKind.STEP).findFirst().orElseThrow();
        assertEquals("2", step.getArgument("total").value().getText(), trace.toString());
        assertEquals(List.of("total: 2 -> 3"), step.getChanges().stream().map(Change::toString).toList(), trace.toString());
        assertEquals("1", trace.getEndBindings().get("total").getText(), "the caller's own is untouched");
    }

    @Test
    void violationsAreLeftOutOfSnapshotsAndChangesAndPrintShort() {
        Rule rule = Rule.builder().name("complain")
                .given(condition(() -> false))
                .otherwise(action((RuleViolations ruleViolations) -> ruleViolations.add("complain", "bad")))
                .build();

        RuleTrace trace = VALUES.run(rule, ruleViolations -> new RuleViolations(), age -> 1);

        assertFalse(trace.getStartBindings().containsKey("ruleViolations"));
        assertFalse(trace.getEndBindings().containsKey("ruleViolations"));
        Call otherwise = trace.getRuleRuns().get(0).getCalls().get(1);
        assertTrue(otherwise.getChanges().isEmpty(), otherwise.getChanges().toString());
        assertEquals("RuleViolations(0)", otherwise.getArgument("ruleViolations").value().getText());
        assertEquals(List.of("bad"), codes(trace.getRuleRuns().get(0)), "recorded on the rule instead");
    }

    @Test
    void argumentsCarryTheirDeclaredTypeInFull() {
        Condition condition = condition((List<String> names, Integer age) -> true);

        RuleTrace trace = VALUES.run(condition, names -> List.of("a"), age -> 1);

        Call call = (Call) trace.getRoots().get(0);
        assertEquals("java.util.List", call.getArgument("names").typeName(), "a lambda's generics are erased");
        assertEquals("java.lang.Integer", call.getArgument("age").typeName());
        assertTrue(call.getArgument("names").value().getTypeName().startsWith("java.util.ImmutableCollections"),
                "the value keeps its runtime class");
    }

    @Test
    void theJsonLeavesOutNullFalseAndEmptyFields() {
        String json = VALUES.run(adult(), age -> 21, log -> new StringBuilder()).toJson();

        assertFalse(json.contains("\"truncated\":false"), json);
        assertFalse(json.contains("\"masked\""), json);
        assertFalse(json.contains(":null"), json);
        assertFalse(json.contains(":[]"), json);
        assertFalse(json.contains("\"finished\""), json);
        assertTrue(json.contains("\"condition\":true"), "a known yes/no is written");
        assertTrue(json.contains("\"durationNanos\""), json);
    }

    @Test
    void valuesAreMaskedByNameAndTypeAndCut() {
        record Secret(String value) {}
        TraceRecorder recorder = TraceRecorder.builder().standard().values(true).references(true)
                .mask("password").maskType(Secret.class).maxValueLength(5).build();
        Condition condition = condition((String password, Secret secret, String text) -> true);

        RuleTrace trace = recorder.run(condition, password -> "hunter2", secret -> new Secret("s"), text -> "abcdefghij");

        Call call = (Call) trace.getRoots().get(0);
        RecordedValue password = call.getArgument("password").value();
        assertTrue(password.isMasked());
        assertEquals(RecordedValue.MASK, password.getText());
        assertNull(password.getValue(), "a masked value is never kept");
        assertTrue(call.getArgument("secret").value().isMasked());
        RecordedValue text = call.getArgument("text").value();
        assertEquals("abcde", text.getText());
        assertTrue(text.isTruncated());
        assertEquals("abcdefghij", text.getValue(), "references keep the value itself");
        assertFalse(trace.toString().contains("hunter2"));
        assertFalse(trace.toJson().contains("hunter2"));
    }

    @Test
    void aThrowingToStringIsRecordedAsSuch() {
        Object nasty = new Object() {
            @Override
            public String toString() {
                // Throw only for the recorder: the engine's debug logging (on in tests) prints values too.
                boolean recorder = StackWalker.getInstance().walk(frames -> frames.anyMatch(frame ->
                        frame.getClassName().equals("org.rulii.trace.record.RecordedValue")));
                if (recorder) throw new IllegalStateException("no text");
                return "nasty";
            }
        };
        RuleTrace trace = VALUES.run(condition((Object thing) -> true), thing -> nasty);

        RecordedValue thing = ((Call) trace.getRoots().get(0)).getArgument("thing").value();
        assertTrue(thing.isToStringFailed());
        assertTrue(thing.getText().contains("no text"));
    }

    @Test
    void theRunNeverThrows() {
        Rule rule = Rule.builder().name("broken")
                .given(condition(() -> { throw new IllegalStateException("boom"); }))
                .build();

        RuleTrace trace = VALUES.run(rule);

        assertInstanceOf(UnrulyException.class, trace.getException());
        assertNull(trace.getResult());
        RuleRun run = trace.getRuleRuns().get(0);
        assertNotNull(run.getException());
        Call condition = run.getCalls().get(0);
        assertNotNull(condition.getException());
        assertNull(condition.getResult());
        assertTrue(trace.toString().contains("exception: UnrulyException"), trace.toString());
    }

    @Test
    void aRecordedRunBehavesAsAnUnrecordedOne() {
        Rule rule = adult();
        StringBuilder plain = new StringBuilder();
        RuleResult without = rule.run(age -> 21, log -> plain);
        StringBuilder recorded = new StringBuilder();
        RuleTrace trace = VALUES.run(rule, age -> 21, log -> recorded);

        assertEquals(without.status(), trace.<RuleResult>getResult().status());
        assertEquals(plain.toString(), recorded.toString());
    }

    @Test
    void violationsAreCopiedFromTheContext() {
        RuleViolations violations = new RuleViolations();
        Rule rule = Rule.builder().name("complain")
                .given(condition(() -> false))
                .otherwise(action((RuleViolations ruleViolations) ->
                        ruleViolations.add("complain", "bad")))
                .build();

        RuleTrace trace = PLAIN.run(rule, ruleViolations -> violations);

        assertEquals(1, trace.getViolations().size());
        assertEquals("bad", trace.getViolations().get(0).getErrorCode());
        assertTrue(trace.toString().contains("bad (complain)"), trace.toString());
    }

    // --- rule sets, tables and flows ------------------------------------------------------------------

    @Test
    void aRuleSetsHooksAndInputCheckAreRecorded() {
        RuleSet<?> ruleSet = RuleSet.builder().with("checks").param("age", Integer.class)
                .initializer(action((StringBuilder log) -> log.append("init")))
                .rule(adult())
                .finalizer(action((StringBuilder log) -> log.append("end")))
                .build();

        RuleTrace trace = VALUES.run(ruleSet, age -> 21, log -> new StringBuilder());

        RuleSetRun run = trace.getRuleSetRuns("checks").get(0);
        assertTrue(run.getInputCheck().passed());
        assertEquals("21", run.getInputCheck().inputs().get(0).value().getText());
        assertTrue(run.isInitializerRun());
        assertTrue(run.isFinalizerRun());
        assertEquals(1, run.getRuleRuns().size());
        List<CallKind> kinds = run.getCalls().stream().map(Call::getKind).toList();
        assertTrue(kinds.contains(CallKind.INITIALIZER), kinds.toString());
        assertTrue(kinds.contains(CallKind.FINALIZER), kinds.toString());
        assertSame(run, run.getRuleRuns().get(0).getParent());
    }

    @Test
    void aFailedInputCheckIsRecordedAsARun() {
        RuleSet<?> ruleSet = RuleSet.builder().with("needsAge").param("age", Integer.class).rule(adult()).build();

        RuleTrace trace = VALUES.run(ruleSet, name -> "Ada");

        RuleSetRun run = trace.getRuleSetRuns("needsAge").get(0);
        assertFalse(run.getInputCheck().passed());
        assertNotNull(run.getException());
        assertTrue(run.getRuleRuns().isEmpty());
        assertNotNull(trace.getException());
        assertTrue(trace.toString().contains("input check failed"), trace.toString());
    }

    @Test
    void aDecisionTableRecordsInputsAndMatchedRowsButNotItsMachinery() {
        DecisionTable table = DecisionTable.builder().with("discounts")
                .input("tier", String.class).input("total", Integer.class)
                .output("discount", Integer.class)
                .row("GOLD", ">= 100", "20")
                .row("-", "-", "0")
                .build();

        RuleTrace trace = VALUES.run(table, tier -> "GOLD", total -> 150);

        DecisionTableRun run = trace.getDecisionTableRuns().get(0);
        assertEquals("decisionTable", run.getKind());
        assertTrue(run.isDecided());
        assertEquals("\"GOLD\"", run.getInputs().get("tier").toString());
        assertEquals("150", run.getInputs().get("total").getText());
        assertEquals(1, run.getMatchedRows().size());
        assertEquals("20", run.getMatchedRows().get(0).outputs().get("discount").getText());
        assertEquals(1, run.getMatchedRows().get(0).number());
        assertTrue(run.getCalls().isEmpty(), "the table's own initializer, stop condition and result are not calls");
        for (RuleRun row : run.getRuleRuns()) assertTrue(row.getCalls().isEmpty(), "rows keep pass/fail only");
        assertEquals(20, trace.<Decision>getResult().<Integer>get("discount"));
        assertTrue(trace.toString().contains("matched "), trace.toString());
    }

    @Test
    void aFailingDecisionTableRecordsItsException() {
        DecisionTable table = DecisionTable.builder().with("strictDiscounts").noMatch(NoMatchPolicy.ERROR)
                .input("tier", String.class).output("discount", Integer.class).row("GOLD", "20").build();

        RuleTrace trace = VALUES.run(table, tier -> "NONE");

        DecisionTableRun run = trace.getDecisionTableRuns().get(0);
        assertInstanceOf(DecisionTableException.class, run.getException().getCause(), "as for any rule set: the exception its error handler was given");
        assertTrue(trace.toString().contains("error: "), trace.toString());
    }

    @Test
    void aDecisionTablesUserInitializerIsRecordedButItsOwnStartStepIsNot() {
        DecisionTable table = DecisionTable.builder().with("withInit")
                .input("x", Integer.class).output("y", Integer.class)
                .row("1", "10")
                .initializer(action((StringBuilder log) -> log.append("init")))
                .build();

        RuleTrace trace = VALUES.run(table, x -> 1, log -> new StringBuilder());

        DecisionTableRun run = trace.getDecisionTableRuns().get(0);
        List<Call> calls = run.getCalls();
        assertEquals(List.of(CallKind.INITIALIZER), calls.stream().map(Call::getKind).toList(), trace.toString());
        assertEquals("\"\"", calls.get(0).getArgument("log").value().toString(), "the user's initializer");
        assertEquals("\"init\"", calls.get(0).getChanges().get(0).after().toString());
    }


    @Test
    void anExitInsideAForEachIsAnEarlyExitNotAFailedIteration() {
        RuleFlow<Object> flow = RuleFlow.builder().name("exitsEarly")
                .forEach(function(() -> List.of("a", "b", "c")), "item",
                        body -> body.when(condition((String item) -> item.equals("b")), then -> then.exit(function(() -> "left"))))
                .build();

        RuleTrace trace = VALUES.run(flow, RuleContext.builder().build());

        RuleFlowRun run = trace.getRuleFlowRuns().get(0);
        assertTrue(run.isEarlyExit(), trace.toString());
        assertNull(trace.getException(), trace.toString());
        List<Call> iterations = run.getCalls().stream().filter(c -> c.getKind() == CallKind.ITERATION).toList();
        assertEquals(2, iterations.size(), trace.toString());
        assertTrue(iterations.stream().allMatch(c -> c.getException() == null), "no iteration failed: " + trace);
    }
    @Test
    void eachRuleRecordsTheViolationsItAdded() {
        Rule first = Rule.builder().name("first").given(condition(() -> false))
                .otherwise(action((RuleViolations ruleViolations) -> ruleViolations.add("first", "first.bad")))
                .build();
        Rule second = Rule.builder().name("second").given(condition(() -> true)).build();
        Rule third = Rule.builder().name("third").given(condition(() -> false))
                .otherwise(action((RuleViolations ruleViolations) -> {
                    ruleViolations.add("third", "third.bad");
                    ruleViolations.add("third", "third.worse");
                }))
                .build();
        RuleSet<?> ruleSet = RuleSet.builder().with("checks").rule(first).rule(second).rule(third).build();

        for (TraceRecorder recorder : List.of(PLAIN, VALUES)) {
            RuleViolations violations = new RuleViolations();
            violations.add("earlier", "earlier.bad");
            RuleTrace trace = recorder.run(ruleSet, ruleViolations -> violations);

            assertEquals(List.of("first.bad"), codes(trace.getRuleRuns("first").get(0)), "values " + recorder.isValues());
            assertEquals(List.of(), codes(trace.getRuleRuns("second").get(0)));
            assertEquals(List.of("third.bad", "third.worse"), codes(trace.getRuleRuns("third").get(0)));
            assertEquals(4, trace.getViolations().size(), "the run's: all of them, the earlier one included");
            assertTrue(trace.toString().contains("2 violations: third.bad, third.worse"), trace.toString());
        }
    }


    private static RuleSet<?> signup() {
        return RuleSet.builder().with("signup").validating()
                .rule(Validators.notNull(binding("email")).build())
                .rule(Validators.notNull(binding("name")).severity(Severity.WARNING).build())
                .build();
    }

    private static RuleContext signupContext(String email, String name) {
        Bindings bindings = Bindings.builder().standard();
        bindings.bind("email", String.class, email);
        bindings.bind("name", String.class, name);
        return RuleContext.builder().build(bindings);
    }

    @Test
    void aValidatingRuleSetsViolationsAreInItsTrace() {
        // The set binds its own ruleViolations, gone with its scope: the trace has what its rules added.
        RuleTrace failed = PLAIN.run(signup(), signupContext(null, null));
        assertNotNull(failed.getException());
        assertEquals(2, failed.getViolations().size(), failed.toString());
        assertEquals(Severity.WARNING, failed.getViolations().get(1).getSeverity());

        RuleTrace warned = PLAIN.run(signup(), signupContext("a@b.c", null));
        assertNull(warned.getException());
        assertEquals(1, warned.getViolations().size(), "a warning is kept although the set passed");

        RuleTrace captured = PLAIN.capture(() -> signup().run(signupContext("a@b.c", null)));
        assertEquals(1, captured.getViolations().size(), "a capture has what its rules added");

        RuleViolations bound = new RuleViolations();
        bound.add("earlier", "earlier.bad");
        RuleContext withBinding = signupContext("a@b.c", null);
        withBinding.getBindings().bind("ruleViolations", RuleViolations.class, bound);
        assertEquals(2, PLAIN.run(signup(), withBinding).getViolations().size(), "a caller's binding is read, as before");

        assertNull(PLAIN.run(signup(), signupContext("a@b.c", "Ann")).getViolations(), "none added, none bound");
    }
    private static List<String> codes(RuleRun run) {
        return run.getViolations().stream().map(org.rulii.validation.RuleViolation::getErrorCode).toList();
    }

    @Test
    void aFlowsStepsWhenAndEarlyExitAreRecorded() {
        RuleFlow<?> flow = RuleFlow.builder().name("flow")
                .run(adult())
                .when(condition((Integer age) -> age > 20), b -> b.exit(function(() -> "early")))
                .build();

        RuleTrace trace = VALUES.run(flow, age -> 21, log -> new StringBuilder());

        RuleFlowRun run = trace.getRuleFlowRuns("flow").get(0);
        assertTrue(run.isEarlyExit());
        assertEquals("\"early\"", run.getEarlyExitResult().toString());
        assertEquals(1, run.getEntries().size());
        List<CallKind> kinds = run.getCalls().stream().map(Call::getKind).toList();
        assertTrue(kinds.contains(CallKind.WHEN), kinds.toString());
        assertFalse(run.getCommands().isEmpty());
    }

    @Test
    void bindStepsAndIterationsAreRecorded() {
        RuleFlow<?> flow = RuleFlow.builder().name("orders")
                .bind("total", 0)
                .forEach(function(() -> List.of(5, 7)), "amount",
                        body -> body.execute(action((Bindings bindings, Integer amount, Integer total) ->
                                bindings.setValue("total", total + amount))))
                .build();

        RuleTrace trace = VALUES.run(flow);

        RuleFlowRun run = trace.getRuleFlowRuns("orders").get(0);
        List<Call> calls = run.getCalls();
        assertEquals(List.of(CallKind.BIND, CallKind.FOR_EACH, CallKind.ITERATION, CallKind.ITERATION),
                calls.stream().map(Call::getKind).toList(), trace.toString());

        Call bind = calls.get(0);
        assertNull(bind.getRunnable());
        assertEquals("total bound: 0", bind.getChanges().get(0).toString());

        Call second = calls.get(3);
        assertEquals("1", second.getArgument("index").value().getText());
        assertEquals("7", second.getArgument("amount").value().getText());
        assertTrue(second.isFinished());
        assertEquals(List.of(CallKind.STEP), second.getCalls().stream().map(Call::getKind).toList(),
                "the body's step is the iteration's child and keeps its kind");
        assertEquals("total: 5 -> 12", second.getCalls().get(0).getChanges().get(0).toString());

        List<String> lines = lines(trace);
        int iteration = indexOfStripped(lines, "iteration(index=1, amount=7)");
        assertTrue(iteration >= 0, trace.toString());
        assertTrue(indent(lines.get(iteration + 1)) > indent(lines.get(iteration)), "the body is indented under it: " + trace);
        assertTrue(lines.stream().anyMatch(line -> line.strip().equals("bind")), trace.toString());
    }

    @Test
    void aRuleRunAndTheStopConditionInsideAnIterationAreItsChildren() {
        Rule positive = Rule.builder().name("positive")
                .given(condition((Integer amount) -> amount > 0))
                .build();
        RuleFlow<?> flow = RuleFlow.builder().name("loop")
                .forEach(function(() -> List.of(5, -1, 9)), "amount", condition((Integer amount) -> amount < 0),
                        body -> body.run(positive))
                .build();

        RuleTrace trace = VALUES.run(flow);

        RuleFlowRun run = trace.getRuleFlowRuns("loop").get(0);
        List<Call> iterations = run.getCalls().stream().filter(call -> call.getKind() == CallKind.ITERATION).toList();
        assertEquals(2, iterations.size(), "stopped after the second: " + trace);
        assertTrue(run.getEntries().isEmpty(), "the rule runs hang under the iterations: " + trace);

        for (Call iteration : iterations) {
            assertEquals(1, iteration.getEntries().size(), trace.toString());
            assertInstanceOf(RuleRun.class, iteration.getEntries().get(0));
            assertEquals(1, iteration.getCalls().size(), "the stop condition's call: " + trace);
        }
        assertEquals(2, trace.getRuleRuns("positive").size());
        assertEquals("-1", iterations.get(1).getArgument("amount").value().getText());
    }

    @Test
    void aFailingIterationCarriesItsException() {
        RuleFlow<?> flow = RuleFlow.builder().name("failingLoop")
                .forEach(function(() -> List.of(1, 2)), "amount",
                        body -> body.execute(action((Integer amount) -> {
                            if (amount == 2) throw new IllegalStateException("bad amount");
                        })))
                .build();

        RuleTrace trace = VALUES.run(flow);

        List<Call> iterations = trace.getRuleFlowRuns("failingLoop").get(0).getCalls().stream()
                .filter(call -> call.getKind() == CallKind.ITERATION).toList();
        assertEquals(2, iterations.size(), trace.toString());
        assertNull(iterations.get(0).getException());
        assertNotNull(iterations.get(1).getException(), trace.toString());
        assertTrue(iterations.get(1).isFinished());
    }

    private static int indexOfStripped(List<String> lines, String text) {
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).strip().equals(text)) return i;
        }
        return -1;
    }

    private static int indent(String line) {
        return line.length() - line.stripLeading().length();
    }

    @Test
    void aRecordedFlowBindsAndLoopsAsAnUnrecordedOne() {
        RuleFlow<?> flow = RuleFlow.builder().name("orders")
                .bind("total", 0)
                .forEach(function(() -> List.of(5, 7, 9)), "amount",
                        body -> body.execute(action((Bindings bindings, Integer amount, Integer total) ->
                                bindings.setValue("total", total + amount))))
                .returning(function((Integer total) -> total))
                .build();

        Object without = flow.run(RuleContext.builder().build());
        RuleTrace trace = VALUES.run(flow);

        assertEquals(21, without);
        assertEquals(without, trace.getResult());
        assertEquals("21", trace.getResultValue().getText());
        assertFalse(trace.getEndBindings().containsKey("total"), "bound in the flow's own scope, gone at the end");
    }

    @Test
    void scriptReadsAreRecorded() {
        Condition condition = Condition.builder().build(Script.builder().build("java", "ctx.age >= 18"));

        RuleTrace trace = VALUES.run(condition, age -> 21, name -> "Ada");

        Call call = (Call) trace.getRoots().get(0);
        assertEquals("java", call.getScriptLanguage());
        assertEquals("21", call.getScriptReads().get("age").getText());
        assertFalse(call.getScriptReads().containsKey("name"), "only what it read");
        assertEquals("true", call.getResult().getText());
    }

    // --- nesting and threads --------------------------------------------------------------------------

    @Test
    void aRunNestedInAnActionWithAFreshContextGoesUnderTheAction() {
        Rule inner = Rule.builder().name("inner").given(condition(() -> true)).build();
        Rule outer = Rule.builder().name("outer")
                .given(condition(() -> true))
                .then(action((Bindings bindings) -> inner.run(bindings)))
                .build();

        RuleTrace trace = VALUES.run(outer);

        Call action = trace.getRuleRuns("outer").get(0).getCalls().get(1);
        assertEquals(CallKind.ACTION, action.getKind());
        assertEquals("inner", action.getEntries().get(0).getName(), trace.toString());
        assertEquals(2, trace.getRuleRuns().size());
    }

    @Test
    void anAsyncRuleSetGoesWhereItWasHandedOff() {
        RuleSet<?> inner = RuleSet.builder().with("inner").rule(adult()).build();
        Rule outer = Rule.builder().name("outer")
                .given(condition(() -> true))
                .then(action((RuleContext ruleContext) -> {
                    try {
                        inner.runAsync(ruleContext).get(10, TimeUnit.SECONDS);
                    } catch (Exception e) {
                        throw new IllegalStateException(e);
                    }
                }))
                .build();

        RuleTrace trace = VALUES.run(outer, age -> 21, log -> new StringBuilder());

        Call action = trace.getRuleRuns("outer").get(0).getCalls().get(1);
        RuleSetRun async = (RuleSetRun) action.getEntries().get(0);
        assertEquals("inner", async.getName());
        assertNotEquals(Thread.currentThread().getName(), async.getThreadName());
        assertEquals(1, async.getRuleRuns().size());
        assertTrue(async.isFinished());
        assertTrue(trace.toString().contains("[" + async.getThreadName() + "]"), trace.toString());
    }

    @Test
    void anAsyncRunStepGoesUnderItsFlow() {
        RuleFlow<RuleContext> flow = RuleFlow.builder().name("stepsFlow")
                .asyncRun(adult(), spec -> spec.as("f1"))
                .awaitAll("f1")
                .build();

        RuleTrace trace = VALUES.run(flow, age -> 21, log -> new StringBuilder());

        RuleFlowRun run = trace.getRuleFlowRuns("stepsFlow").get(0);
        assertEquals(1, run.getEntries().size(), trace.toString());
        RuleRun step = (RuleRun) run.getEntries().get(0);
        assertNotEquals(run.getThreadName(), step.getThreadName());
        assertEquals(1, trace.getEntries().size(), "nothing at the top but the flow");
    }

    @Test
    void capturesOnTwoThreadsDoNotMix() throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch together = new CountDownLatch(2);

        try {
            List<Future<RuleTrace>> traces = new ArrayList<>();
            for (String name : List.of("left", "right")) {
                Rule rule = Rule.builder().name(name).given(condition(() -> true)).build();
                traces.add(executor.submit(() -> VALUES.capture(() -> {
                    together.countDown();
                    together.await(10, TimeUnit.SECONDS);
                    for (int i = 0; i < 200; i++) rule.run(RuleContext.builder().build());
                })));
            }

            for (int i = 0; i < 2; i++) {
                RuleTrace trace = traces.get(i).get(30, TimeUnit.SECONDS);
                String name = i == 0 ? "left" : "right";
                assertEquals(200, trace.getRuleRuns().size());
                assertTrue(trace.getRuleRuns().stream().allMatch(run -> run.getName().equals(name)));
                assertEquals(TraceInfo.Mode.CAPTURE, trace.getInfo().mode());
            }
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void attachRecordsTheContextAndItsForksOnAnyThreadButNotOthers() throws Exception {
        Rule rule = adult();
        RuleContext ruleContext = RuleContext.builder().build(age -> 21, log -> new StringBuilder());
        Recording recording = VALUES.attach(ruleContext);

        rule.run(ruleContext);
        RuleContext fork = ruleContext.fork();
        Thread other = new Thread(() -> rule.run(fork), "forked");
        other.start();
        other.join(10_000);
        rule.run(RuleContext.builder().build(age -> 5, log -> new StringBuilder()));

        RuleTrace trace = recording.stop();

        assertTrue(recording.isStopped());
        assertEquals(2, trace.getRuleRuns().size(), trace.toString());
        assertEquals("forked", trace.getRuleRuns().get(1).getThreadName());
        assertEquals(2, trace.getRuleRuns().get(1).getCalls().size(), "calls recorded exactly once");
        assertThrows(IllegalStateException.class, recording::stop);
        assertFalse(ruleContext.getContextTracer().hasCallListeners(), "nothing left registered");
    }

    @Test
    void aRecordingClosedAfterStopEndsOnce() {
        List<RuleTrace> ended = new ArrayList<>();
        TraceRecorder recorder = TraceRecorder.builder().standard().listener(new TraceListener() {
            @Override
            public void onTraceEnd(RuleTrace trace) {
                ended.add(trace);
            }
        }).build();
        RuleContext ruleContext = RuleContext.builder().build(age -> 21, log -> new StringBuilder());

        RuleTrace trace;
        try (Recording recording = recorder.attach(ruleContext)) {
            adult().run(ruleContext);
            trace = recording.stop();
        }

        assertEquals(1, ended.size());
        assertSame(trace, ended.get(0));
    }

    @Test
    void anExceptionInTheBlockStillEndsTheRecording() {
        List<RuleTrace> ended = new ArrayList<>();
        TraceRecorder recorder = TraceRecorder.builder().standard().listener(new TraceListener() {
            @Override
            public void onTraceEnd(RuleTrace trace) {
                ended.add(trace);
            }
        }).build();
        RuleContext ruleContext = RuleContext.builder().build(age -> 21, log -> new StringBuilder());

        assertThrows(UnsupportedOperationException.class, () -> {
            try (Recording recording = recorder.attach(ruleContext)) {
                assertTrue(ruleContext.getContextTracer().hasCallListeners());
                adult().run(ruleContext);
                throw new UnsupportedOperationException("the code being recorded");
            }
        });

        assertEquals(1, ended.size());
        assertEquals(1, ended.get(0).getRuleRuns().size());
        assertFalse(ruleContext.getContextTracer().hasCallListeners(), "nothing left registered");
    }

    // --- limits, listeners, output --------------------------------------------------------------------

    @Test
    void limitsMarkTheTraceTruncated() {
        TraceRecorder small = TraceRecorder.builder().standard().values(true).maxNodes(3).build();
        RuleSet<?> ruleSet = RuleSet.builder().with("many").rule(adult()).rule(Rule.builder().name("second")
                .given(condition(() -> true)).build()).build();

        RuleTrace trace = small.run(ruleSet, age -> 21, log -> new StringBuilder());

        assertTrue(trace.isTruncated());
        assertTrue(count(trace.getRoots()) <= 3, trace.toString());

        TraceRecorder shallow = TraceRecorder.builder().standard().values(true).maxDepth(1).build();
        RuleTrace shallowTrace = shallow.run(ruleSet, age -> 21, log -> new StringBuilder());
        assertTrue(shallowTrace.isTruncated());
        assertTrue(shallowTrace.getRuleRuns().stream().allMatch(run -> run.getCalls().isEmpty()));
        assertEquals(2, shallowTrace.getRuleRuns().size());
    }

    private static int count(List<TraceNode> nodes) {
        int result = 0;
        for (TraceNode node : nodes) result += 1 + count(node.getChildren());
        return result;
    }

    @Test
    void listenersHearStartAndEndAndCannotBreakTheRun() {
        List<Object> heard = new CopyOnWriteArrayList<>();
        TraceRecorder recorder = TraceRecorder.builder().standard()
                .listener(new TraceListener() {
                    @Override
                    public void onTraceStart(TraceInfo info) {
                        heard.add(info);
                        throw new IllegalStateException("listener bug");
                    }

                    @Override
                    public void onTraceEnd(RuleTrace trace) {
                        heard.add(trace);
                        throw new IllegalStateException("listener bug");
                    }
                })
                .build();

        RuleTrace trace = recorder.run(adult(), age -> 21, log -> new StringBuilder());

        assertNull(trace.getException());
        assertEquals(2, heard.size());
        assertEquals(((TraceInfo) heard.get(0)).id(), trace.getInfo().id());
        assertSame(trace, heard.get(1));
    }

    @Test
    void theJsonParsesAndCarriesTheTree() throws Exception {
        System.setProperty("polyglot.engine.WarnInterpreterOnly", "false");
        RuleTrace trace = VALUES.run(adult(), age -> 21, log -> new StringBuilder("quote \" and \\ and\nnewline"));
        String json = trace.toJson();

        ScriptEngine engine = new ScriptEngineManager().getEngineByName("graal.js");
        engine.put("text", json);
        assertEquals(RuleTrace.JSON_FORMAT, engine.eval("JSON.parse(text).format"));
        assertEquals("adult", engine.eval("JSON.parse(text).nodes[0].name"));
        assertEquals("CONDITION", engine.eval("JSON.parse(text).nodes[0].children[0].kind"));
        assertEquals("21", engine.eval("JSON.parse(text).nodes[0].children[0].arguments[0].value.text"));
        assertEquals("21", engine.eval("JSON.parse(text).startBindings.age.text"));
    }

    @Test
    void referencesKeepTheBindingsAndDecision() {
        TraceRecorder recorder = TraceRecorder.builder().standard().references(true).build();
        assertTrue(recorder.isValues(), "references turn values on");
        DecisionTable table = DecisionTable.builder().with("t").input("x", Integer.class).output("y", Integer.class)
                .row("1", "10").build();

        RuleTrace trace = recorder.run(table, x -> 1);

        assertNotNull(trace.getBindings());
        assertEquals(1, (int) trace.getBindings().getValue("x", Integer.class));
        assertNotNull(trace.getDecisionTableRuns().get(0).getDecision());
        assertNull(VALUES.run(table, x -> 1).getBindings(), "no references: no bindings");
    }

    /** The printed trace and the JSON, for each of values off and on. */
    private static void assertHidden(String secret, java.util.function.Function<TraceRecorder, RuleTrace> work,
                                     java.util.function.UnaryOperator<TraceRecorderBuilder> masks) {
        for (boolean values : new boolean[] {false, true}) {
            RuleTrace open = work.apply(TraceRecorder.builder().standard().values(values).build());
            assertTrue((open + open.toJson()).contains(secret), "says it without the mask, values " + values + ": " + open);
            RuleTrace trace = work.apply(masks.apply(TraceRecorder.builder().standard().values(values)).build());
            assertFalse(trace.toString().contains(secret), trace.toString());
            assertFalse(trace.toJson().contains(secret), trace.toJson());
            assertTrue((trace + trace.toJson()).contains(RecordedValue.MASK), trace.toString());
        }
    }

    @Test
    void anExceptionMessageDoesNotShowAMaskedValue() {
        Rule rule = Rule.builder().name("login").given(condition((String password) -> {
            throw new IllegalStateException("Wrong password " + password);
        })).build();

        assertHidden("hunter2", r -> r.run(rule, password -> "hunter2"), b -> b.mask("password"));
        assertHidden("hunter2", r -> r.capture(() -> rule.run(password -> "hunter2")), b -> b.mask("password"));
        assertHidden("hunter2", r -> r.run(rule, password -> "hunter2"), b -> b.maskType(String.class));
        assertHidden("hunter2", r -> r.run(rule, secret -> "hunter2"), b -> b.mask("secret"));
    }

    @Test
    void aMessageOfAParameterThatMatchedTwiceDoesNotShowAMaskedValue() {
        Rule rule = Rule.builder().name("login").given(condition((String text) -> true)).build();

        assertHidden("hunter2", r -> r.capture(() -> rule.run(password -> "hunter2", other -> "x")), b -> b.mask("password"));
    }

    @Test
    void aViolationDoesNotShowAMaskedValue() {
        RuleSet<?> checks = RuleSet.builder().with("checks").validating()
                .rule(Validators.email(Validators.binding("email")).build()).build();

        assertHidden("ann.example", r -> r.run(checks, email -> "ann.example"), b -> b.mask("email"));
        assertHidden("ann.example", r -> r.capture(() -> checks.run(email -> "ann.example")), b -> b.mask("email"));
    }

    @Test
    void aFlowsHandledExceptionDoesNotShowAMaskedValue() {
        Rule rule = Rule.builder().name("login").given(condition((String password) -> {
            throw new IllegalStateException("Wrong password " + password);
        })).build();
        RuleFlow<?> flow = RuleFlow.builder().name("flow").run(rule)
                .onException(Exception.class, h -> h.execute(action((Exception ex) -> {}))).build();

        assertHidden("hunter2", r -> r.run(flow, password -> "hunter2"), b -> b.mask("password"));
    }

    @Test
    void aWatchedTraceDoesNotShowAMaskedValue() {
        Rule rule = Rule.builder().name("login").given(condition((String text) -> true)).build();
        Rule outer = Rule.builder().name("outer").given(condition(() -> true))
                .then(action(() -> rule.run(password -> "hunter2", other -> "x"))).build();
        List<RuleTrace> traces = new ArrayList<>();
        TraceRecorder recorder = TraceRecorder.builder().standard().mask("password").listener(new TraceListener() {
            @Override
            public void onTraceEnd(RuleTrace trace) {
                traces.add(trace);
            }
        }).build();

        try (TraceWatch ignored = recorder.watch().start()) {
            assertThrows(UnrulyException.class, outer::run);
        }

        assertEquals(1, traces.size());
        assertTrue(traces.get(0).toString().contains("value = ****"), traces.get(0).toString());
        assertFalse(traces.get(0).toString().contains("hunter2"), traces.get(0).toString());
        assertFalse(traces.get(0).toJson().contains("hunter2"), traces.get(0).toJson());
    }

    /** Its hash code goes round in circles, as that of two objects that hold each other does. */
    private static final class Circular {
        @Override
        public int hashCode() {
            return 31 * hashCode() + 1;
        }

        @Override
        public String toString() {
            return "circular";
        }
    }

    @Test
    void aMaskDoesNotHashTheOtherValues() {
        Rule rule = Rule.builder().name("login").given(condition((String password) -> {
            if (password.startsWith("bad")) throw new IllegalStateException("Wrong password " + password);
            return true;
        })).build();
        List<RuleTrace> traces = new ArrayList<>();
        TraceRecorder recorder = TraceRecorder.builder().standard().mask("password").listener(new TraceListener() {
            @Override
            public void onTraceEnd(RuleTrace trace) {
                traces.add(trace);
            }
        }).build();

        assertNull(recorder.run(rule, password -> "good", customer -> new Circular()).getException());
        RuleTrace trace = recorder.run(rule, password -> "bad-hunter2", customer -> new Circular());
        assertTrue(trace.toString().contains("Wrong password ****"), trace.toString());

        traces.clear();
        try (TraceWatch watch = recorder.watch().maxInFlight(1).start()) {
            for (int i = 0; i < 3; i++) rule.run(password -> "good", customer -> new Circular());
            assertEquals(0, watch.getStats().overLimit());
        }
        assertEquals(3, traces.size());
    }

    @Test
    void aMaskedValueWithoutATextDoesNotFailTheRun() {
        boolean[] fails = new boolean[1];
        Object odd = new Object() {
            @Override
            public String toString() {
                if (fails[0]) throw new AssertionError("no text");
                return "odd";
            }
        };
        Rule rule = Rule.builder().name("login").given(condition(() -> true)).build();

        RuleContext ruleContext = RuleContext.builder().build(password -> odd);
        fails[0] = true;

        assertNull(TraceRecorder.builder().standard().mask("password").build().run(rule, ruleContext).getException());
    }

    @Test
    void aMessageOfRuliiDoesNotShowAMaskedNumber() {
        RuleSet<?> checks = RuleSet.builder().with("checks").validating()
                .rule(Validators.max(Validators.binding("salary"), 1_000L).build()).build();

        String salary = String.format("%,d", 1_234_567);
        assertHidden(salary, r -> r.run(checks, bindingsOf("salary", 1_234_567)), b -> b.mask("salary"));
        assertHidden(salary, r -> r.capture(() -> checks.run(bindingsOf("salary", 1_234_567))), b -> b.maskType(Integer.class));
    }

    @Test
    void aListOfViolationsDoesNotShowAMaskedValue() {
        RuleSet<?> checks = RuleSet.builder().with("checks")
                .param("ruleViolations", RuleViolations.class, function(() -> new RuleViolations()))
                .rule(Validators.email(Validators.binding("email")).build())
                .resultExtractor(function((RuleViolations ruleViolations) -> ruleViolations.getViolations())).build();

        assertHidden("ann.example", r -> r.run(checks, email -> "ann.example"), b -> b.mask("email"));
    }

    @org.rulii.annotation.Rule
    public static class LocalSecretRule {

        public LocalSecretRule() {
            super();
        }

        @Given
        public boolean remembers(LocalBindings localBindings) {
            localBindings.bind("ssn", "123-45-6789");
            return true;
        }

        @Then
        public void fails(LocalBindings localBindings) {
            throw new IllegalStateException("bad ssn " + localBindings.getValue("ssn"));
        }
    }

    @Test
    void aValueInTheLocalBindingsIsMaskedToo() {
        Rule rule = Rule.builder().build(LocalSecretRule.class);

        assertHidden("123-45-6789", r -> r.run(rule, x -> 1), b -> b.mask("ssn"));
    }

    @Test
    void aValueBoundAndQuotedInOneActionIsMasked() {
        Rule throwing = Rule.builder().name("fetch").given(condition(() -> true)).then(action((Bindings bindings) -> {
            bindings.bind("token", "tok-99");
            throw new IllegalStateException("bad token tok-99");
        })).build();
        Rule binding = Rule.builder().name("fetch").given(condition(() -> true)).then(action((Bindings bindings) -> {
            bindings.bind("aFailure", new IllegalStateException("bad token tok-99"));
            bindings.bind("token", "tok-99");
        })).build();

        assertHidden("tok-99", r -> r.run(throwing, x -> 1), b -> b.mask("token"));
        RuleTrace trace = TraceRecorder.builder().standard().values(true).mask("token").build().run(binding, x -> 1);
        assertFalse((trace + trace.toJson()).contains("tok-99"), trace.toString());
    }

    @Test
    void aMaskedArrayAndAMaskedConstantAreHidden() {
        Rule rule = Rule.builder().name("login").given(condition((String[] ssns) -> {
            throw new IllegalStateException("bad " + java.util.Arrays.toString(ssns));
        })).build();
        RuleSet<?> checks = RuleSet.builder().with("checks").validating()
                .rule(Validators.pattern(Validators.value("4111-1111"), "[a-z]+").build()).build();

        assertHidden("123-45", r -> r.run(rule, ssns -> new String[] {"123-45", "987-65"}), b -> b.mask("ssns"));
        assertHidden("4111-1111", r -> r.run(checks, x -> 1), b -> b.maskType(String.class));
    }

    private static Bindings bindingsOf(String name, Object value) {
        Bindings result = Bindings.builder().standard();
        result.bind(name, value);
        return result;
    }

    @Test
    void aShortMaskedValueIsHiddenAsAWordOnlyAndTheExceptionIsLeftAlone() {
        Rule rule = Rule.builder().name("rule17").given(condition((Integer pin) -> {
            throw new IllegalStateException("pin 17, not 170 or x17: [17]");
        })).build();

        RuleTrace trace = TraceRecorder.builder().standard().mask("pin").build().run(rule, pin -> 17);

        assertTrue(trace.toString().contains("Rule(rule17)"), trace.toString());
        assertTrue(trace.toString().contains("pin ****, not 170 or x17: [****]"), trace.toString());
        assertEquals("pin 17, not 170 or x17: [17]", trace.getException().getCause().getCause().getMessage());
    }

    @Test
    void withTooManyMaskedValuesWholeMessagesAreHidden() {
        RuleContext ruleContext = RuleContext.builder().build(Bindings.builder().standard());
        Rule rule = Rule.builder().name("login").given(condition((String password) -> {
            if (password.equals("p1100")) throw new IllegalStateException("Wrong: " + password);
            return true;
        })).build();
        Recording recording = TraceRecorder.builder().standard().mask("password").build().attach(ruleContext);
        ruleContext.getBindings().bind("password", "p0");
        for (int i = 0; i <= 1_100; i++) {
            ruleContext.getBindings().setValue("password", "p" + i);
            try {
                rule.run(ruleContext);
            } catch (UnrulyException e) {
                assertEquals(1_100, i);
            }
        }

        RuleTrace trace = recording.stop();

        assertFalse(trace.toString().contains("p1100"));
        assertTrue(trace.toString().contains("error: UnrulyException: **** <- IllegalStateException: ****"));
    }

    @Test
    void theBindingsAtStartAndEndAreRecorded() {
        TraceRecorder recorder = TraceRecorder.builder().standard().values(true).mask("password").build();
        Rule rule = Rule.builder().name("approve")
                .given(condition(() -> true))
                .then(action((Bindings bindings, StringBuilder log) -> {
                    bindings.bind("approved", true);
                    log.append("done");
                }))
                .build();
        RuleContext ruleContext = RuleContext.builder().build(age -> 21, password -> "hunter2", log -> new StringBuilder());

        RuleTrace trace = recorder.run(rule, ruleContext);

        assertEquals(List.of("age", "log", "password"), List.copyOf(trace.getStartBindings().keySet()),
                "every binding, by name, no reserved ones");
        assertEquals("21", trace.getStartBindings().get("age").getText());
        assertTrue(trace.getStartBindings().get("password").isMasked());
        assertEquals("\"\"", trace.getStartBindings().get("log").toString(), "as it was before the run");
        assertEquals("\"done\"", trace.getEndBindings().get("log").toString(), "as the run left it");
        assertEquals("true", trace.getEndBindings().get("approved").getText());
        assertFalse(trace.getStartBindings().containsKey("approved"));
        List<String> lines = lines(trace);
        assertTrue(lines.get(0).startsWith("bindings at start: age=21, log=\"\", password=****"), trace.toString());
        assertTrue(lines.stream().anyMatch(line -> line.startsWith("bindings at end: ") && line.contains("approved=true")),
                trace.toString());
        assertFalse(trace.toString().contains("hunter2"));
    }

    @Test
    void attachTakesTheBindingsWhenAttachedAndWhenStopped() {
        RuleContext ruleContext = RuleContext.builder().build(age -> 21, log -> new StringBuilder());
        Recording recording = VALUES.attach(ruleContext);
        adult().run(ruleContext);
        RuleTrace trace = recording.stop();

        assertEquals("\"\"", trace.getStartBindings().get("log").toString());
        assertEquals("\"adult\"", trace.getEndBindings().get("log").toString());
    }

    @Test
    void noBindingsWithoutValuesOrWithoutAContext() {
        RuleTrace plain = PLAIN.run(adult(), age -> 21, log -> new StringBuilder());
        assertNull(plain.getStartBindings());
        assertNull(plain.getEndBindings());
        assertFalse(plain.toString().contains("bindings at"));

        RuleTrace captured = VALUES.capture(() -> adult().run(age -> 21, log -> new StringBuilder()));
        assertNull(captured.getStartBindings());
        assertNull(captured.getEndBindings());
    }

    @Test
    void nothingStaysRegisteredAfterARecording() {
        RuleContext ruleContext = RuleContext.builder().build(age -> 21, log -> new StringBuilder());
        VALUES.run(adult(), ruleContext);
        assertFalse(ruleContext.getContextTracer().hasCallListeners());
        VALUES.capture(() -> adult().run(age -> 21, log -> new StringBuilder()));
        assertFalse(RuleContext.builder().build().getContextTracer().hasCallListeners());
    }

    @Test
    void aTraceKeepsNoEntryOutsideTheRecordedThread() throws Exception {
        Rule rule = adult();
        CountDownLatch running = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(1);
        Thread other = new Thread(() -> {
            running.countDown();
            for (int i = 0; i < 100; i++) rule.run(age -> 21, log -> new StringBuilder());
            done.countDown();
        });

        RuleTrace trace = VALUES.capture(() -> {
            other.start();
            running.await(10, TimeUnit.SECONDS);
            done.await(10, TimeUnit.SECONDS);
            rule.run(age -> 21, log -> new StringBuilder());
        });

        assertEquals(1, trace.getRuleRuns().size());
        TraceEntry only = trace.getEntries().get(0);
        assertEquals(Thread.currentThread().getName(), only.getThreadName());
    }
}
