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
package org.rulii.tests.ruleset;

import org.junit.jupiter.api.Test;
import org.rulii.bind.Bindings;
import org.rulii.context.RuleContext;
import org.rulii.model.condition.Condition;
import org.rulii.rule.Rule;
import org.rulii.ruleflow.RuleFlow;
import org.rulii.ruleset.RuleSet;
import org.rulii.ruleset.RuleSetConditions;
import org.rulii.ruleset.RuleSetExecutionStatus;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.rulii.model.action.Actions.action;
import static org.rulii.model.condition.Conditions.condition;
import static org.rulii.model.function.Functions.function;

/**
 * The conditions of {@link RuleSetConditions} in a rule set that runs inside another rule set's run,
 * on the same {@link RuleContext}: each must read the rule set it belongs to (the innermost run), not
 * fail because the outer run's status and rule set are visible too. Outside a run, a status or rule set
 * bound under another name is still found by type, as before 2.4.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
class RuleSetConditionsNestedTest {

    RuleSetConditionsNestedTest() {
        super();
    }

    private static Rule passing(String name) {
        return Rule.builder().name(name).given(condition(() -> true)).build();
    }

    private static Rule failing(String name) {
        return Rule.builder().name(name).given(condition(() -> false)).build();
    }

    private static Rule skipped(String name) {
        return Rule.builder().name(name).preCondition(condition(() -> false)).given(condition(() -> true)).build();
    }

    /**
     * Runs {@code inner} from a rule of an outer rule set, after the outer run has already passed and
     * failed rules of its own, so a condition that read the outer run would see different counts.
     */
    private static RuleSetExecutionStatus nested(RuleSet<RuleSetExecutionStatus> inner) {
        AtomicReference<RuleSetExecutionStatus> result = new AtomicReference<>();
        RuleSet<?> outer = RuleSet.builder().with("Outer")
                .rule(passing("OuterPass1"))
                .rule(passing("OuterPass2"))
                .rule(failing("OuterFail"))
                .rule(Rule.builder().name("RunsInner").given(condition(() -> true))
                        .then(action((RuleContext ruleContext) -> result.set(inner.run(ruleContext))))
                        .build())
                .build();
        outer.run(RuleContext.builder().standard().build());
        assertNotNull(result.get(), "the inner rule set ran");
        return result.get();
    }

    private static RuleSet<RuleSetExecutionStatus> inner(Condition stopCondition, Rule... rules) {
        var builder = RuleSet.builder().with("Inner").stopCondition(stopCondition);
        for (Rule rule : rules) builder.rule(rule);
        return builder.build();
    }

    private static RuleSet<RuleSetExecutionStatus> innerWithPreCondition(Condition preCondition, Rule... rules) {
        var builder = RuleSet.builder().with("Inner").preCondition(preCondition);
        for (Rule rule : rules) builder.rule(rule);
        return builder.build();
    }

    @Test
    void stopWhenOnePassesStopsTheInnerRun() {
        RuleSetExecutionStatus status = nested(inner(RuleSetConditions.stopWhenOnePasses(),
                passing("A"), passing("B"), passing("C")));
        assertEquals(1, status.size(), "stops after the inner run's first pass, though the outer run had passed two");
    }

    @Test
    void stopOnPassCountCountsTheInnerRunOnly() {
        RuleSetExecutionStatus status = nested(inner(RuleSetConditions.stopOnPassCount(2),
                passing("A"), failing("B"), passing("C"), passing("D")));
        assertEquals(3, status.size());
    }

    @Test
    void stopWhenOneFailsStopsTheInnerRun() {
        RuleSetExecutionStatus status = nested(inner(RuleSetConditions.stopWhenOneFails(),
                passing("A"), failing("B"), passing("C")));
        assertEquals(2, status.size(), "the outer run's failure does not count");
    }

    @Test
    void stopOnSkipCountCountsTheInnerRunOnly() {
        RuleSetExecutionStatus status = nested(inner(RuleSetConditions.stopOnSkipCount(1),
                passing("A"), skipped("B"), passing("C")));
        assertEquals(2, status.size());
    }

    @Test
    void stopWhenOneFailsOrSkippedStopsTheInnerRun() {
        RuleSetExecutionStatus status = nested(inner(RuleSetConditions.stopWhenOneFailsOrSkipped(),
                passing("A"), passing("B"), skipped("C"), passing("D")));
        assertEquals(3, status.size());
    }

    @Test
    void allMustPassChecksTheInnerRulesOnly() {
        // the outer rule set has a failing rule: reading it would refuse the inner run
        RuleSetExecutionStatus status = nested(innerWithPreCondition(RuleSetConditions.allMustPass(),
                passing("A"), passing("B")));
        assertTrue(status.isPreConditionCheck());
        assertEquals(2, status.size());
    }

    @Test
    void oneMustPassChecksTheInnerRulesOnly() {
        // the outer rule set has passing rules: reading it would let the inner run go ahead
        RuleSetExecutionStatus status = nested(innerWithPreCondition(RuleSetConditions.oneMustPass(),
                failing("A"), failing("B")));
        assertFalse(status.isPreConditionCheck());
        assertEquals(0, status.size());
    }

    @Test
    void noneCanPassChecksTheInnerRulesOnly() {
        RuleSetExecutionStatus status = nested(innerWithPreCondition(RuleSetConditions.noneCanPass(),
                failing("A"), failing("B")));
        assertTrue(status.isPreConditionCheck());
        assertEquals(2, status.size());
    }

    @Test
    void onlyOneCanPassChecksTheInnerRulesOnly() {
        RuleSetExecutionStatus status = nested(innerWithPreCondition(RuleSetConditions.onlyOneCanPass(),
                passing("A"), failing("B")));
        assertTrue(status.isPreConditionCheck());
        assertEquals(2, status.size());
    }

    @Test
    void aCallersOwnStatusBindingDoesNotCollide() {
        RuleSet<RuleSetExecutionStatus> earlierSet = RuleSet.builder().with("Earlier").rule(passing("E")).build();
        RuleSetExecutionStatus earlier = earlierSet.run(RuleContext.builder().standard().build());
        RuleContext context = RuleContext.builder().standard().build();
        context.getBindings().bind("previousStatus", earlier);
        RuleSetExecutionStatus status = inner(RuleSetConditions.stopWhenOnePasses(), passing("A"), passing("B")).run(context);
        assertEquals(1, status.size());
    }

    @Test
    void theOuterRunStillReadsItsOwnStatusAfterTheInnerRun() {
        AtomicReference<RuleSetExecutionStatus> innerStatus = new AtomicReference<>();
        RuleSet<RuleSetExecutionStatus> inner = inner(RuleSetConditions.stopWhenOnePasses(), passing("A"), passing("B"));
        RuleSet<RuleSetExecutionStatus> outer = RuleSet.builder().with("Outer")
                .stopCondition(RuleSetConditions.stopOnPassCount(2))
                .rule(Rule.builder().name("RunsInner").given(condition(() -> true))
                        .then(action((RuleContext ruleContext) -> innerStatus.set(inner.run(ruleContext))))
                        .build())
                .rule(passing("OuterPass"))
                .rule(passing("NeverRuns"))
                .build();
        RuleSetExecutionStatus status = outer.run(RuleContext.builder().standard().build());
        assertEquals(1, innerStatus.get().size());
        assertEquals(2, status.size(), "the outer stop condition counts the outer run's passes");
    }

    // Outside a rule set's own run: a status or rule set bound under another name is found by type, as before 2.4.
    // -----------------------------------------------------------------------

    @Test
    void aFlowConditionReadsAStatusBoundUnderAnotherName() {
        RuleSet<?> ruleSet = RuleSet.builder().with("RS").rule(failing("r")).build();
        List<String> log = new ArrayList<>();
        RuleFlow<Object> flow = RuleFlow.builder().name("F")
                .run(ruleSet, spec -> spec.as("status"))
                .when(RuleSetConditions.stopWhenOneFails(), body -> body.execute(action(() -> log.add("failed"))))
                .returning(function((RuleContext ruleContext) -> "done"))
                .build();

        assertEquals("done", flow.run());
        assertEquals(List.of("failed"), log);
    }

    @Test
    void aRuleConditionReadsARuleSetBoundUnderAnotherName() {
        RuleSet<?> mySet = RuleSet.builder().with("Inner").rule(passing("ok")).build();
        Rule rule = Rule.builder().name("check").given(RuleSetConditions.allMustPass()).build();
        Bindings bindings = Bindings.builder().standard();
        bindings.bind("mySet", RuleSet.class, mySet);

        assertTrue(rule.run(RuleContext.builder().with(bindings).build()).status().isPass());
    }

    @Test
    void aStatusConditionReadsAStatusBoundUnderAnotherName() {
        RuleSet<RuleSetExecutionStatus> earlier = RuleSet.builder().with("Earlier").rule(passing("E")).build();
        RuleSetExecutionStatus previous = earlier.run(RuleContext.builder().standard().build());
        Bindings bindings = Bindings.builder().standard();
        bindings.bind("previous", RuleSetExecutionStatus.class, previous);
        RuleContext context = RuleContext.builder().with(bindings).build();

        assertTrue(RuleSetConditions.stopOnPassCount(1).isTrue(context));
        assertFalse(RuleSetConditions.stopOnPassCount(2).isTrue(context));
    }
}
