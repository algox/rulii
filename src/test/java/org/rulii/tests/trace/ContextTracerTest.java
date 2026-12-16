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
import org.rulii.bind.Bindings;
import org.rulii.context.RuleContext;
import org.rulii.decisiontable.DecisionTable;
import org.rulii.rule.Rule;
import org.rulii.rule.RuleExecutionStatus;
import org.rulii.rule.RuleListener;
import org.rulii.rule.RuleResult;
import org.rulii.ruleflow.RuleFlow;
import org.rulii.ruleflow.RuleFlowListener;
import org.rulii.ruleset.RuleSet;
import org.rulii.ruleset.RuleSetExecutionStatus;
import org.rulii.ruleset.RuleSetListener;
import org.rulii.trace.ContextTracer;
import org.rulii.trace.DefaultTracer;
import org.rulii.trace.RuliiListener;
import org.rulii.trace.Tracer;
import org.rulii.bind.NamedScope;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.rulii.model.action.Actions.action;
import static org.rulii.model.condition.Conditions.condition;

/**
 * Tests for {@link ContextTracer}: every context holds one, it tells the context's own tracer first, and its global
 * listeners see every run however it was started.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
public class ContextTracerTest {

    /** Every listener a test registers globally, removed after the test so no other test sees it. */
    private final List<Object> registered = new ArrayList<>();

    public ContextTracerTest() {
        super();
    }

    @AfterEach
    void removeGlobalListeners() {
        for (Object listener : registered) {
            if (listener instanceof RuliiListener rulii) ContextTracer.removeGlobalListener(rulii);
            else if (listener instanceof RuleListener rule) ContextTracer.removeGlobalListener(rule);
            else if (listener instanceof RuleSetListener ruleSet) ContextTracer.removeGlobalListener(ruleSet);
            else if (listener instanceof RuleFlowListener ruleFlow) ContextTracer.removeGlobalListener(ruleFlow);
        }
    }

    /** Records the end of every rule, rule set and rule flow whose name starts with the prefix. */
    private static final class Recorder implements RuliiListener {
        private final String prefix;
        private final List<String> events = new CopyOnWriteArrayList<>();

        Recorder(String prefix) {
            super();
            this.prefix = prefix;
        }

        @Override
        public void onRuleEnd(Rule rule, RuleResult result) {
            if (rule.getName().startsWith(prefix)) events.add("rule:" + rule.getName() + ":" + result.status());
        }

        @Override
        public void onRuleSetEnd(RuleSet<?> ruleSet, NamedScope ruleSetScope, RuleSetExecutionStatus status) {
            if (ruleSet.getName().startsWith(prefix)) events.add("ruleSet:" + ruleSet.getName());
        }

        @Override
        public void onRuleFlowEnd(RuleFlow<?> ruleFlow, NamedScope ruleFlowScope) {
            if (ruleFlow.getName().startsWith(prefix)) events.add("ruleFlow:" + ruleFlow.getName());
        }
    }

    private Recorder global(String prefix) {
        Recorder recorder = new Recorder(prefix);
        ContextTracer.addGlobalListener((RuliiListener) recorder);
        registered.add(recorder);
        return recorder;
    }

    private static Rule passing(String name) {
        return Rule.builder().name(name).given(condition(() -> true)).build();
    }

    private static Rule failing(String name) {
        return Rule.builder().name(name).given(condition(() -> false)).build();
    }

    @Test
    void aContextHoldsAContextTracerOverTheTracerItWasGiven() {
        Tracer given = Tracer.builder().build();
        RuleContext context = RuleContext.builder().standard().traceUsing(given).build();

        ContextTracer tracer = assertInstanceOf(ContextTracer.class, context.getTracer());
        assertSame(given, tracer.getDelegate());
    }

    @Test
    void aContextBuiltWithoutATracerStillHoldsAContextTracer() {
        RuleContext context = RuleContext.builder().build();
        ContextTracer tracer = assertInstanceOf(ContextTracer.class, context.getTracer());
        assertInstanceOf(DefaultTracer.class, tracer.getDelegate());
    }

    @Test
    void wrappingIsIdempotent() {
        ContextTracer tracer = ContextTracer.wrap(Tracer.builder().build());
        assertSame(tracer, ContextTracer.wrap(tracer));

        RuleContext context = RuleContext.builder().standard().traceUsing(tracer).build();
        assertSame(tracer, context.getTracer(), "a ContextTracer is not wrapped again");
    }

    @Test
    void derivedContextsShareTheirSourcesTracer() {
        RuleContext context = RuleContext.builder().build();
        assertSame(context.getTracer(), context.fork().getTracer());
        assertSame(context.getTracer(), context.asImmutable().getTracer());
        assertSame(context.getTracer(), context.withLocalBindings().getTracer());
    }

    @Test
    void listenersAddedThroughTheContextReachTheGivenTracer() {
        Tracer given = Tracer.builder().build();
        RuleContext context = RuleContext.builder().standard().traceUsing(given).build();
        Recorder recorder = new Recorder("ctxListener");
        context.getTracer().addListener((RuliiListener) recorder);

        passing("ctxListenerRule").run(context);
        assertEquals(List.of("rule:ctxListenerRule:PASS"), recorder.events);

        assertTrue(context.getTracer().removeListener((RuliiListener) recorder));
        assertFalse(given.removeListener((RuliiListener) recorder), "removed from the given tracer itself");
    }

    @Test
    void wrapRejectsNull() {
        assertThrows(IllegalArgumentException.class, () -> ContextTracer.wrap(null));
    }

    @Test
    void aRunStartedFromBindingsReachesGlobalListeners() {
        Recorder recorder = global("fromBindings");
        passing("fromBindingsRule").run(Bindings.builder().standard());
        assertEquals(List.of("rule:fromBindingsRule:PASS"), recorder.events);
    }

    @Test
    void aCustomTracerDoesNotBypassGlobalListeners() {
        List<String> order = new CopyOnWriteArrayList<>();
        Tracer custom = new DefaultTracer() {
            @Override
            public void fireOnRuleEnd(Rule rule, RuleResult result) {
                if (rule.getName().startsWith("custom")) order.add("custom");
                super.fireOnRuleEnd(rule, result);
            }
        };
        ContextTracer.addGlobalListener(new RuleListener() {
            {
                registered.add(this);
            }

            @Override
            public void onRuleEnd(Rule rule, RuleResult result) {
                if (rule.getName().startsWith("custom")) order.add("global");
            }
        });

        passing("customRule").run(RuleContext.builder().standard().traceUsing(custom).build());
        assertEquals(List.of("custom", "global"), order,
                "the given tracer first, then the global listener, once even though the custom tracer is a DefaultTracer");
    }

    @Test
    void nestedRuleSetsFlowsAndDecisionTablesReachGlobalListeners() {
        Recorder recorder = global("nested");
        RuleSet<?> inner = RuleSet.builder().with("nestedInner").rule(failing("nestedInnerRule")).build();
        RuleSet<?> outer = RuleSet.builder().with("nestedOuter")
                .rule(passing("nestedOuterRule"))
                .rule(Rule.builder().name("nestedRunsInner").given(condition(() -> true))
                        .then(action((RuleContext ruleContext) -> inner.run(ruleContext))).build())
                .build();
        DecisionTable table = DecisionTable.builder().with("nestedTable")
                .input("tier", String.class).output("hit", String.class)
                .row("GOLD", "gold").row("-", "other")
                .build();
        RuleFlow<RuleContext> flow = RuleFlow.builder().name("nestedFlow")
                .run(outer)
                .run(table)
                .build();

        Bindings bindings = Bindings.builder().standard();
        bindings.bind("tier", "GOLD");
        flow.run(bindings);

        assertEquals(List.of(
                "rule:nestedOuterRule:PASS",
                "rule:nestedInnerRule:FAIL",
                "ruleSet:nestedInner",
                "rule:nestedRunsInner:PASS",
                "ruleSet:nestedOuter",
                "rule:nestedTable_row1:PASS",
                "ruleSet:nestedTable",
                "ruleFlow:nestedFlow"), recorder.events);
    }

    @Test
    void asyncStepsReachGlobalListeners() {
        Recorder recorder = global("async");
        RuleSet<?> ruleSet = RuleSet.builder().with("asyncSet").rule(passing("asyncRule")).build();
        RuleFlow<RuleContext> flow = RuleFlow.builder().name("asyncFlow")
                .asyncRun(ruleSet, spec -> spec.as("f"))
                .await("f")
                .build();

        flow.run(Bindings.builder().standard());

        assertEquals(List.of("rule:asyncRule:PASS", "ruleSet:asyncSet", "ruleFlow:asyncFlow"), recorder.events);
    }

    @Test
    void aThrowingGlobalListenerChangesNothing() {
        ContextTracer.addGlobalListener(new RuleListener() {
            {
                registered.add(this);
            }

            @Override
            public void onRuleEnd(Rule rule, RuleResult result) {
                throw new IllegalStateException("listener failure");
            }
        });
        Recorder after = global("throwing");

        RuleResult result = passing("throwingRule").run(Bindings.builder().standard());

        assertEquals(RuleExecutionStatus.PASS, result.status());
        assertEquals(List.of("rule:throwingRule:PASS"), after.events, "the next global listener is still told");
    }

    @Test
    void removingAGlobalListenerStopsDelivery() {
        Recorder recorder = global("removed");
        passing("removedRule").run(Bindings.builder().standard());
        assertTrue(ContextTracer.removeGlobalListener((RuliiListener) recorder));
        passing("removedRule").run(Bindings.builder().standard());

        assertEquals(List.of("rule:removedRule:PASS"), recorder.events);
        assertFalse(ContextTracer.removeGlobalListener((RuliiListener) recorder), "already removed");
    }

    @Test
    void aGlobalListenerIsRegisteredOnce() {
        Recorder recorder = global("once");
        ContextTracer.addGlobalListener((RuliiListener) recorder);

        passing("onceRule").run(Bindings.builder().standard());
        assertEquals(List.of("rule:onceRule:PASS"), recorder.events);
    }

    @Test
    void aNarrowOverloadRegistersForItsKindOnly() {
        Recorder recorder = new Recorder("narrow");
        ContextTracer.addGlobalListener((RuleSetListener) recorder);
        registered.add((RuleSetListener) recorder);

        RuleSet.builder().with("narrowSet").rule(passing("narrowRule")).build().run(Bindings.builder().standard());
        assertEquals(List.of("ruleSet:narrowSet"), recorder.events);
    }

    @Test
    void aGlobalListenerIsToldOfRunsOnManyThreads() throws Exception {
        AtomicInteger ends = new AtomicInteger();
        ContextTracer.addGlobalListener(new RuleListener() {
            {
                registered.add(this);
            }

            @Override
            public void onRuleEnd(Rule rule, RuleResult result) {
                if (rule.getName().equals("threadedRule")) ends.incrementAndGet();
            }
        });
        Rule rule = passing("threadedRule");
        ExecutorService executor = Executors.newFixedThreadPool(8);
        try {
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                futures.add(executor.submit(() -> {
                    for (int j = 0; j < 1_000; j++) rule.run(Bindings.builder().standard());
                }));
            }
            for (Future<?> future : futures) future.get();
        } finally {
            executor.shutdownNow();
        }
        assertEquals(8_000, ends.get());
    }
}
