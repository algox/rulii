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
package org.rulii.tests.trace.coverage;

import org.junit.jupiter.api.Test;
import org.rulii.annotation.Given;
import org.rulii.bind.Bindings;
import org.rulii.context.RuleContext;
import org.rulii.decisiontable.DecisionTable;
import org.rulii.decisiontable.DecisionTableException;
import org.rulii.decisiontable.InputColumn;
import org.rulii.decisiontable.NoMatchPolicy;
import org.rulii.decisiontable.OutputColumn;
import org.rulii.model.UnrulyException;
import org.rulii.model.condition.Condition;
import org.rulii.model.condition.Conditions;
import org.rulii.registry.RuleRegistry;
import org.rulii.rule.Rule;
import org.rulii.ruleflow.RuleFlow;
import org.rulii.ruleset.RuleSet;
import org.rulii.trace.coverage.BranchItem;
import org.rulii.trace.coverage.CoverageReport;
import org.rulii.trace.coverage.ExcludedItem;
import org.rulii.trace.coverage.FlowItem;
import org.rulii.trace.coverage.Measure;
import org.rulii.trace.coverage.MemberItem;
import org.rulii.trace.coverage.Minimum;
import org.rulii.trace.coverage.Reach;
import org.rulii.trace.coverage.RuleCoverage;
import org.rulii.trace.coverage.RuleItem;
import org.rulii.trace.coverage.RuleSetItem;
import org.rulii.trace.coverage.Shortfall;
import org.rulii.trace.coverage.StepItem;
import org.rulii.trace.coverage.TableItem;
import org.rulii.trace.record.RuleTrace;
import org.rulii.trace.record.TraceListener;
import org.rulii.trace.record.TraceRecorder;
import org.rulii.trace.record.TraceWatch;
import org.rulii.validation.rules.Validators;

import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.rulii.model.action.Actions.action;
import static org.rulii.model.condition.Conditions.condition;
import static org.rulii.model.function.Functions.function;
import static org.rulii.validation.rules.Validators.binding;

/**
 * Tests for {@link RuleCoverage}: what each measure counts, what is left out, and that it runs beside the trace
 * recorder and other coverages without changing what they see.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
public class RuleCoverageTest {

    public RuleCoverageTest() {
        super();
    }

    @org.rulii.annotation.Rule("covClassRule")
    public static class ClassRule {

        public ClassRule() {
            super();
        }

        @Given
        public boolean when(Integer covTotal) {
            return covTotal > 10;
        }
    }

    private static Rule adult(String name) {
        return Rule.builder().name(name)
                .given(condition((Integer age) -> age >= 18))
                .then(action(() -> {}))
                .otherwise(action(() -> {}))
                .build();
    }

    private static Rule passing(String name) {
        return Rule.builder().name(name).given(condition(() -> true)).build();
    }

    private static RuleItem rule(CoverageReport report, String label) {
        return report.getRules().stream().filter(r -> r.label().equals(label)).findFirst()
                .orElseThrow(() -> new AssertionError("no rule [" + label + "] in " + report.getRules()));
    }

    private static FlowItem flow(CoverageReport report, String name) {
        return report.getFlows().stream().filter(f -> f.name().equals(name)).findFirst().orElseThrow();
    }

    private static BranchItem branch(FlowItem flow, String path) {
        return flow.branches().stream().filter(b -> b.path().equals(path)).findFirst()
                .orElseThrow(() -> new AssertionError("no branch [" + path + "] in " + flow.branches()));
    }

    // ------------------------------------------------------------------ rules

    @Test
    void aRuleCountsItsRunsAndOutcomes() {
        Rule rule = adult("covAdult");
        try (RuleCoverage coverage = RuleCoverage.builder().measure(rule).start()) {
            rule.run(age -> 21);
            rule.run(age -> 30);
            rule.run(age -> 12);

            RuleItem item = rule(coverage.snapshot(), "covAdult");
            assertEquals(3, item.runs());
            assertEquals(2, item.passed());
            assertEquals(1, item.failed());
            assertEquals(Reach.COVERED, item.reach());
            assertTrue(item.hasThen());
            assertTrue(item.hasOtherwise());
        }
    }

    @Test
    void aRuleThatNeverFailedOrNeverRanIsMissing() {
        Rule ran = adult("covOnlyPassed");
        Rule idle = adult("covIdle");
        try (RuleCoverage coverage = RuleCoverage.builder().measure(ran, idle).start()) {
            ran.run(age -> 40);

            CoverageReport report = coverage.snapshot();
            assertEquals(Reach.NEVER_FAILED, rule(report, "covOnlyPassed").reach());
            assertEquals(Reach.NEVER_RAN, rule(report, "covIdle").reach());
            assertEquals(1, report.getMetric(Measure.RULES_RAN).covered());
            assertEquals(2, report.getMetric(Measure.RULES_RAN).total());
            assertEquals(0, report.getMetric(Measure.BOTH_OUTCOMES).covered());
            assertEquals(List.of("covIdle"), report.getMissing(Measure.RULES_RAN));
            assertEquals(List.of("covOnlyPassed never failed", "covIdle never ran"), report.getMissing(Measure.BOTH_OUTCOMES));
            assertTrue(report.toString().contains("Never ran:"), report.toString());
        }
    }

    @Test
    void skippedAndFailingRulesAreCounted() {
        Rule skipping = Rule.builder().name("covSkipping").preCondition(condition(() -> false))
                .given(condition(() -> true)).build();
        Rule failing = Rule.builder().name("covThrowing")
                .given(condition(() -> { throw new IllegalStateException("boom"); })).build();
        try (RuleCoverage coverage = RuleCoverage.builder().measure(skipping, failing).start()) {
            skipping.run(RuleContext.builder().build());
            assertThrows(UnrulyException.class, () -> failing.run(RuleContext.builder().build()));

            CoverageReport report = coverage.snapshot();
            assertEquals(1, rule(report, "covSkipping").skipped());
            assertEquals(Reach.NO_OUTCOME, rule(report, "covSkipping").reach());
            assertEquals(1, rule(report, "covThrowing").errors());
        }
    }

    @Test
    void aRuleBuiltTwiceFromTheSameClassIsOneItem() {
        Rule registered = Rule.builder().with(ClassRule.class).build();
        Rule inSet = Rule.builder().with(ClassRule.class).build();
        RuleSet<?> set = RuleSet.builder().with("covClassSet").rule(inSet).build();
        try (RuleCoverage coverage = RuleCoverage.builder().measure(registered, set).start()) {
            registered.run(covTotal -> 20);
            set.run(covTotal -> 5);

            CoverageReport report = coverage.snapshot();
            assertEquals(1, report.getRules().size(), report.getRules().toString());
            assertEquals(2, report.getRules().get(0).runs());
            assertEquals(Reach.COVERED, report.getRules().get(0).reach());
            assertTrue(report.getWarnings().isEmpty(), report.getWarnings().toString());
        }
    }

    @Test
    void differentRulesSharingANameAreKeptApartAndWarned() {
        RuleSet<?> left = RuleSet.builder().with("covLeft").rule(adult("covTwin")).build();
        RuleSet<?> right = RuleSet.builder().with("covRight").rule(passing("covTwin")).build();
        try (RuleCoverage coverage = RuleCoverage.builder().measure(left, right).start()) {
            left.run(age -> 30);

            CoverageReport report = coverage.snapshot();
            assertEquals(1, rule(report, "covLeft.covTwin").runs());
            assertEquals(0, rule(report, "covRight.covTwin").runs());
            assertEquals(1, report.getWarnings().size());
            assertTrue(report.getWarnings().get(0).contains("covLeft.covTwin, covRight.covTwin"), report.getWarnings().toString());
        }
    }

    @Test
    void validatorsOfOneKindAreKeptApartByTheirValue() {
        Rule email = Validators.notNull(binding("covEmail")).build();
        Rule name = Validators.notNull(binding("covName")).build();
        Rule unrelated = Validators.notNull(binding("covOther")).build();
        RuleSet<?> set = RuleSet.builder().with("covSignup").rule(email).rule(name).build();
        try (RuleCoverage coverage = RuleCoverage.builder().measure(set).start()) {
            email.run(covEmail -> "a@b.c");
            unrelated.run(covOther -> "x");

            CoverageReport report = coverage.snapshot();
            assertEquals(2, report.getRules().size(), report.getRules().toString());
            assertEquals(1, rule(report, "covSignup.notNullValidationRule(covEmail)").runs());
            assertEquals(0, rule(report, "covSignup.notNullValidationRule(covName)").runs());
            assertEquals(1, report.getMetric(Measure.RULES_RAN).covered());
            assertEquals(2, report.getMetric(Measure.RULES_RAN).total());
            assertEquals(List.of("covSignup.notNullValidationRule(covName)"), report.getMissing(Measure.RULES_RAN));
            assertEquals(List.of("covSignup.notNullValidationRule(covEmail)", "covSignup.notNullValidationRule(covName)"),
                    report.getRuleSets().get(0).members().stream().map(MemberItem::label).toList());
            assertEquals(1, report.getNotMeasured());
            assertTrue(report.getWarnings().isEmpty(), report.getWarnings().toString());
        }
    }

    @Test
    void aValidatorIsNeverCountedByItsName() {
        Rule measured = Validators.notNull(binding("covEmail")).build();
        Rule unrelated = Validators.notNull(binding("covOther")).build();
        RuleSet<?> set = RuleSet.builder().with("covOnlyEmail").rule(measured).build();
        RuleSet<?> rebuilt = RuleSet.builder().with("covOnlyEmail").rule(unrelated).build();
        try (RuleCoverage coverage = RuleCoverage.builder().measure(set).start()) {
            unrelated.run(covOther -> "x");
            rebuilt.run(covOther -> "x");

            CoverageReport report = coverage.snapshot();
            assertEquals(0, rule(report, "covOnlyEmail.notNullValidationRule(covEmail)").runs());
            assertEquals(1, report.getRuleSets().get(0).runs());
            assertEquals(0, report.getRuleSets().get(0).members().get(0).runs());
            assertEquals(List.of("notNullValidationRule"), report.getNotMeasuredNames());
        }
    }

    // ------------------------------------------------------------------ rule sets

    @Test
    void aRuleSetCountsItsRunsMembersAndEarlyStops() {
        RuleSet<?> set = RuleSet.builder().with("covChecks")
                .rule(adult("covFirst"))
                .rule(passing("covSecond"))
                .stopCondition(condition((Integer age) -> age < 18))
                .build();
        try (RuleCoverage coverage = RuleCoverage.builder().measure(set).start()) {
            set.run(age -> 30);
            set.run(age -> 10);

            CoverageReport report = coverage.snapshot();
            RuleSetItem item = report.getRuleSets().get(0);
            assertEquals(2, item.runs());
            assertEquals(1, item.stoppedEarly());
            assertEquals(List.of("covChecks.covFirst", "covChecks.covSecond"),
                    item.members().stream().map(MemberItem::label).toList());
            assertEquals(2, item.members().get(0).runs());
            assertEquals(1, item.members().get(1).runs());
            assertEquals(Reach.COVERED, rule(report, "covChecks.covFirst").reach());
            assertEquals(List.of("covChecks"), rule(report, "covChecks.covFirst").sets());
        }
    }


    @Test
    void aMemberThatThrowsCountsAnErrorOnItsSet() {
        Rule thrower = Rule.builder().name("covThrower").given(condition((Integer age) -> {
            if (age < 0) throw new IllegalStateException("negative");
            return true;
        })).build();
        RuleSet<?> first = RuleSet.builder().with("covFirstSet").rule(passing("covLead")).rule(thrower).build();
        RuleSet<?> second = RuleSet.builder().with("covSecondSet").rule(thrower).build();
        try (RuleCoverage coverage = RuleCoverage.builder().measure(first, second).start()) {
            assertThrows(UnrulyException.class, () -> first.run(age -> -1));
            second.run(age -> 5);

            CoverageReport report = coverage.snapshot();
            MemberItem inFirst = report.getRuleSets().get(0).members().get(1);
            assertEquals(1, inFirst.errors(), "the member that threw");
            assertEquals(1, inFirst.runs());
            MemberItem inSecond = report.getRuleSets().get(1).members().get(0);
            assertEquals(0, inSecond.errors(), "the same rule in the other set did not fail there");
            assertEquals(1, inSecond.passed());
            assertEquals(1, rule(report, "covThrower").errors(), "the rule's own count: once, not twice");
        }
    }
    @Test
    void aRuleInTwoSetsCountsItsTotalAndEachSetApart() {
        Rule shared = adult("covShared");
        RuleSet<?> one = RuleSet.builder().with("covOne").rule(shared).build();
        RuleSet<?> two = RuleSet.builder().with("covTwo").rule(shared).build();
        try (RuleCoverage coverage = RuleCoverage.builder().measure(one, two).start()) {
            one.run(age -> 30);
            one.run(age -> 31);
            two.run(age -> 5);

            CoverageReport report = coverage.snapshot();
            RuleItem total = rule(report, "covShared");
            assertEquals(3, total.runs());
            assertEquals(List.of("covOne", "covTwo"), total.sets());
            assertEquals(2, report.getRuleSets().get(0).members().get(0).runs());
            assertEquals(1, report.getRuleSets().get(1).members().get(0).failed());
            assertTrue(report.toString().contains("covOne.covShared"), report.toString());
        }
    }

    @Test
    void aSkippedOrFailingRuleSetIsCounted() {
        RuleSet<?> skipped = RuleSet.builder().with("covSkippedSet").preCondition(condition(() -> false))
                .rule(passing("covInSkipped")).build();
        RuleSet<?> failing = RuleSet.builder().with("covFailingSet")
                .rule(Rule.builder().name("covBoom").given(condition(() -> { throw new IllegalStateException("x"); })).build())
                .build();
        try (RuleCoverage coverage = RuleCoverage.builder().measure(skipped, failing).start()) {
            skipped.run(RuleContext.builder().build());
            assertThrows(UnrulyException.class, () -> failing.run(RuleContext.builder().build()));

            CoverageReport report = coverage.snapshot();
            assertEquals(1, report.getRuleSets().get(0).skipped());
            assertEquals(0, report.getRuleSets().get(0).errors());
            assertEquals(1, report.getRuleSets().get(1).errors());
            assertEquals(0, report.getRuleSets().get(1).skipped());
        }
    }

    // ------------------------------------------------------------------ decision tables

    @Test
    void aDecisionTableCountsRowsAndNoMatch() {
        DecisionTable table = DecisionTable.builder().with("covDiscounts")
                .input("tier", String.class).input("total", Integer.class)
                .output("discount", Integer.class)
                .rowWithId("gold", null, "GOLD", ">= 100", "20")
                .row("SILVER", "-", "5")
                .row("BRONZE", "-", "1")
                .build();
        try (RuleCoverage coverage = RuleCoverage.builder().measure(table).start()) {
            table.run(tier -> "GOLD", total -> 150);
            table.run(tier -> "GOLD", total -> 160);
            table.run(tier -> "SILVER", total -> 10);
            table.run(tier -> "NONE", total -> 10);

            CoverageReport report = coverage.snapshot();
            TableItem item = report.getTables().get(0);
            assertEquals(4, item.runs());
            assertEquals(1, item.noMatch());
            assertFalse(item.hasDefault());
            assertEquals(List.of(2L, 1L, 0L), item.rows().stream().map(r -> r.matched()).toList());
            assertEquals(List.of("gold", "row2", "row3"), item.rows().stream().map(r -> r.label()).toList());
            assertTrue(report.getRules().isEmpty(), "rows are not rules");
            assertTrue(report.getRuleSets().isEmpty(), "a table is not listed as a rule set");
            assertEquals(2, report.getMetric(Measure.ROWS).covered());
            assertEquals(List.of("covDiscounts.row3"), report.getMissing(Measure.ROWS));
            assertEquals(0, report.getNotMeasured(), "its rows are measured");
        }
    }

    @Test
    void aTableThatCannotReadItsInputsIsAnErrorOnly() {
        DecisionTable table = DecisionTable.builder().with("covNeedsTier")
                .input(InputColumn.of("tier", String.class).binding("customerTier"))
                .output("discount", Integer.class).row("GOLD", "20").build();
        try (RuleCoverage coverage = RuleCoverage.builder().measure(table).start()) {
            table.run(customerTier -> "GOLD");
            assertThrows(DecisionTableException.class, () -> table.run(RuleContext.builder().build()));

            TableItem item = coverage.snapshot().getTables().get(0);
            assertEquals(2, item.runs());
            assertEquals(1, item.errors(), "the failed run is an error");
            assertEquals(0, item.noMatch(), "no row was tried, so it is not a no match");
            assertEquals(0, item.skipped());
        }
    }


    private static DecisionTable discounts() {
        return DecisionTable.builder().with("covRebuilt")
                .input("tier", String.class).output("discount", Integer.class)
                .rowWithId("gold", null, "GOLD", "20")
                .row("SILVER", "5")
                .build();
    }

    @Test
    void aRebuiltDecisionTableHasItsRowsMatchedByName() {
        DecisionTable measured = discounts();
        DecisionTable rebuilt = discounts();
        try (RuleCoverage coverage = RuleCoverage.builder().measure(measured).start()) {
            rebuilt.run(tier -> "GOLD");
            rebuilt.run(tier -> "SILVER");
            rebuilt.run(tier -> "GOLD");

            CoverageReport report = coverage.snapshot();
            TableItem item = report.getTables().get(0);
            assertEquals(3, item.runs(), "the table by its name");
            assertEquals(List.of(2L, 1L), item.rows().stream().map(r -> r.matched()).toList(), "its rows by their rule names");
            assertEquals(0, report.getNotMeasured(), report.getNotMeasuredNames().toString());
        }
    }

    @Test
    void twoMeasuredTablesOfOneNameKeepTheirRowsByIdentity() {
        DecisionTable first = discounts();
        DecisionTable second = discounts();
        DecisionTable rebuilt = discounts();
        try (RuleCoverage coverage = RuleCoverage.builder().measure(first, second).start()) {
            second.run(tier -> "GOLD");
            rebuilt.run(tier -> "GOLD");

            List<TableItem> tables = coverage.snapshot().getTables();
            assertEquals(List.of(0L, 0L), tables.get(0).rows().stream().map(r -> r.matched()).toList());
            assertEquals(List.of(1L, 0L), tables.get(1).rows().stream().map(r -> r.matched()).toList(),
                    "the rebuilt one counts for neither: the name is not unique");
        }
    }
    @Test
    void aDecisionTableWithDefaultsCountsTheDefault() {
        DecisionTable table = DecisionTable.builder().with("covRates")
                .input("tier", String.class)
                .output(OutputColumn.of("rate", Integer.class).defaultValue("1"))
                .row("GOLD", "3")
                .build();
        try (RuleCoverage coverage = RuleCoverage.builder().measure(table).start()) {
            table.run(tier -> "GOLD");
            table.run(tier -> "OTHER");
            table.run(tier -> "OTHER");

            TableItem item = coverage.snapshot().getTables().get(0);
            assertTrue(item.hasDefault());
            assertEquals(2, item.defaultUsed());
            assertEquals(0, item.noMatch());
        }
    }

    @Test
    void aNoMatchUnderTheErrorPolicyIsAnErrorAndANoMatch() {
        DecisionTable table = DecisionTable.builder().with("covStrict").noMatch(NoMatchPolicy.ERROR)
                .input("x", Integer.class).output("y", Integer.class)
                .row("> 1", "1")
                .build();
        try (RuleCoverage coverage = RuleCoverage.builder().measure(table).start()) {
            assertThrows(RuntimeException.class, () -> table.run(x -> 0));
            table.run(x -> 2);

            TableItem item = coverage.snapshot().getTables().get(0);
            assertEquals(2, item.runs());
            assertEquals(1, item.noMatch(), "every row was tried and none matched");
            assertEquals(1, item.errors(), "the run failed: an error, the table's own failures included");
            assertEquals(1, item.rows().get(0).matched());
        }
    }

    // ------------------------------------------------------------------ rule flows

    private static RuleFlow<?> renewal() {
        return RuleFlow.builder().name("covRenewal")
                .bind("covCount", 0)
                .when(condition((Boolean expired) -> expired),
                        then -> then.forEach(function((List<Integer> plans) -> plans), "plan",
                                body -> body.execute(action(() -> {}))),
                        otherwise -> otherwise.execute(action(() -> {})))
                .when(condition((Boolean quit) -> quit), then -> then.exit())
                .execute(action(() -> {}))
                .build();
    }

    @Test
    void aFlowCountsStepsBranchesAndEarlyExits() {
        RuleFlow<?> flow = renewal();
        try (RuleCoverage coverage = RuleCoverage.builder().measure(flow).start()) {
            flow.run(expired -> true, plans -> List.of(1, 2), quit -> false);
            flow.run(expired -> true, plans -> List.of(), quit -> false);
            flow.run(expired -> false, plans -> List.of(), quit -> true);

            CoverageReport report = coverage.snapshot();
            FlowItem item = flow(report, "covRenewal");
            assertEquals(3, item.runs());
            assertEquals(1, item.earlyExits());
            assertEquals(List.of("1", "2", "3", "4"), item.steps().stream().map(StepItem::path).toList());
            assertEquals(List.of(3L, 3L, 2L, 2L), item.steps().stream().map(StepItem::reached).toList());
            assertEquals("bind covCount", item.steps().get(0).label());
            assertEquals("when(expired)", item.steps().get(1).label());

            BranchItem expired = branch(item, "2");
            assertEquals(BranchItem.Kind.WHEN, expired.kind());
            assertEquals(2, expired.taken());
            assertEquals(1, expired.notTaken());
            BranchItem plans = branch(item, "2.then.1");
            assertEquals(BranchItem.Kind.FOR_EACH, plans.kind());
            assertEquals(1, plans.taken());
            assertEquals(1, plans.notTaken());
            assertEquals("forEach(plans)", plans.label());
            BranchItem quit = branch(item, "3");
            assertEquals(1, quit.taken());
            assertEquals(2, quit.notTaken());

            assertEquals(6, report.getMetric(Measure.FLOW_BRANCHES).covered());
            assertEquals(6, report.getMetric(Measure.FLOW_BRANCHES).total());
            assertEquals(4, report.getMetric(Measure.FLOW_STEPS).covered());
        }
    }

    @Test
    void aFlowTopLevelExitIsNotAStep() {
        RuleFlow<?> flow = RuleFlow.builder().name("covExiting").execute(action(() -> {})).exit().build();
        try (RuleCoverage coverage = RuleCoverage.builder().measure(flow).start()) {
            flow.run(RuleContext.builder().build());

            FlowItem item = flow(coverage.snapshot(), "covExiting");
            assertEquals(1, item.steps().size());
            assertEquals(1, item.earlyExits());
        }
    }

    @Test
    void branchesOffMeasuresStepsOnlyAndLeavesTheCallPathAlone() {
        RuleFlow<?> flow = renewal();
        try (RuleCoverage coverage = RuleCoverage.builder().measure(flow).branches(false).start()) {
            assertFalse(RuleContext.builder().build().getContextTracer().hasCallListeners());
            flow.run(expired -> true, plans -> List.of(1), quit -> false);

            CoverageReport report = coverage.snapshot();
            FlowItem item = flow(report, "covRenewal");
            assertEquals(1, item.runs());
            assertTrue(item.branches().stream().noneMatch(BranchItem::measured));
            assertEquals("branches off", item.branches().get(0).note());
            assertEquals(0, report.getMetric(Measure.FLOW_BRANCHES).total());
            assertFalse(report.isBranches());
            assertTrue(report.toString().contains("Branches: off"), report.toString());
        }
    }

    @Test
    void withNoBranchToMeasureTheCallPathIsLeftAlone() {
        Rule rule = adult("covNoBranch");
        RuleFlow<?> flow = RuleFlow.builder().name("covNoBranchFlow").run(rule).build();

        try (RuleCoverage coverage = RuleCoverage.builder().measure(rule, flow).start()) {
            assertFalse(RuleContext.builder().build().getContextTracer().hasCallListeners());
            flow.run(age -> 21);

            CoverageReport report = coverage.snapshot();
            assertEquals(1, flow(report, "covNoBranchFlow").runs());
            assertTrue(report.isBranches());
        }
        assertFalse(RuleContext.builder().build().getContextTracer().hasCallListeners());
    }

    @Test
    void branchesOnListensToCallsOnlyWhileRunning() {
        RuleCoverage coverage = RuleCoverage.builder().measure(renewal()).start();
        assertTrue(RuleContext.builder().build().getContextTracer().hasCallListeners());
        coverage.close();
        assertFalse(RuleContext.builder().build().getContextTracer().hasCallListeners());
    }

    @Test
    void aCombinedWhenConditionIsMeasured() {
        Condition left = condition((Boolean a) -> a);
        Condition right = condition((Boolean b) -> b);
        RuleFlow<?> flow = RuleFlow.builder().name("covCombined")
                .when(left.and(right), then -> then.execute(action(() -> {})))
                .when(left.not(), then -> then.execute(action(() -> {})))
                .build();
        try (RuleCoverage coverage = RuleCoverage.builder().measure(flow).start()) {
            flow.run(a -> true, b -> true);
            flow.run(a -> true, b -> false);

            CoverageReport report = coverage.snapshot();
            BranchItem and = branch(flow(report, "covCombined"), "1");
            assertTrue(and.measured());
            assertEquals(1, and.taken());
            assertEquals(1, and.notTaken());
            BranchItem not = branch(flow(report, "covCombined"), "2");
            assertEquals(0, not.taken(), "not(a) with a true, both runs");
            assertEquals(2, not.notTaken());
            assertTrue(report.getWarnings().isEmpty(), report.getWarnings().toString());
        }
    }

    @Test
    void aConditionSharedByTwoStepsIsMeasuredForEach() {
        Condition shared = condition((Boolean a) -> a);
        RuleFlow<?> flow = RuleFlow.builder().name("covSharedCondition")
                .when(shared, then -> then.execute(action(() -> {})))
                .when(shared, then -> then.execute(action(() -> {})))
                .build();
        Rule alsoUsesIt = Rule.builder().name("covSharesIt").given(shared).build();
        try (RuleCoverage coverage = RuleCoverage.builder().measure(flow).start()) {
            flow.run(a -> true);
            alsoUsesIt.run(a -> true);
            alsoUsesIt.run(a -> false);

            FlowItem item = flow(coverage.snapshot(), "covSharedCondition");
            assertEquals(List.of(1L, 1L), item.branches().stream().map(BranchItem::taken).toList(),
                    "each step its own run; the rule's calls are not the steps'");
            assertEquals(List.of(0L, 0L), item.branches().stream().map(BranchItem::notTaken).toList());
        }
    }

    @Test
    void aWhenOnTheTrueSingletonCountsOnlyItsOwnRuns() {
        RuleFlow<?> flow = RuleFlow.builder().name("covAlways")
                .when(Conditions.TRUE(), then -> then.execute(action(() -> {})))
                .build();
        Rule plain = Rule.builder().name("covPlain").build();     // its condition is the same Conditions.TRUE()
        try (RuleCoverage coverage = RuleCoverage.builder().measure(flow).start()) {
            plain.run(RuleContext.builder().build());
            plain.run(RuleContext.builder().build());

            BranchItem item = branch(flow(coverage.snapshot(), "covAlways"), "1");
            assertTrue(item.measured());
            assertEquals(0, item.taken(), "the flow never ran");

            flow.run(RuleContext.builder().build());
            assertEquals(1, branch(flow(coverage.snapshot(), "covAlways"), "1").taken());
        }
    }

    @Test
    void handlersAreCountedPerFlow() {
        RuleFlow<?> flow = RuleFlow.builder().name("covHandled")
                .execute(action(() -> { throw new IllegalStateException("step"); }),
                        spec -> spec.onException(UnrulyException.class, h -> h.execute(action(() -> {}))))
                .execute(action(() -> { throw new IllegalStateException("flow"); }))
                .onException(UnrulyException.class, h -> h.execute(action(() -> {})))
                .build();
        try (RuleCoverage coverage = RuleCoverage.builder().measure(flow).start()) {
            flow.run(RuleContext.builder().build());

            FlowItem item = flow(coverage.snapshot(), "covHandled");
            assertEquals(1, item.handledInStep(), item.toString());
            assertEquals(1, item.handledByFlow(), item.toString());
            assertEquals(1, item.steps().get(0).reached(), "a step whose own handler handled it completed");
            assertEquals(0, item.steps().get(1).reached(), "the flow's handler handled it: the step did not complete");
        }
    }

    // ------------------------------------------------------------------ registry, exclusions, not measured


    @Test
    void stepsInContinuationsAndHandlersAreMeasured() {
        Rule boom = Rule.builder().name("covBoom").given(condition(() -> { throw new IllegalStateException("boom"); })).build();
        Rule fallback = Rule.builder().name("covFallback").given(condition(() -> true)).build();
        Rule later = Rule.builder().name("covLater").given(condition(() -> true)).build();
        RuleFlow<?> flow = RuleFlow.builder().name("covHandled")
                .asyncRun(later, spec -> spec.as("f").thenRun("r",
                        then -> then.when(condition((Boolean go) -> go), b -> b.execute(action(() -> {})))))
                .awaitAll("f")
                .run(boom, spec -> spec.onException(Exception.class, h -> h.run(fallback)))
                .build();
        try (RuleCoverage coverage = RuleCoverage.builder().measure(flow).start()) {
            flow.run(go -> true);

            CoverageReport report = coverage.snapshot();
            FlowItem item = flow(report, "covHandled");
            BranchItem inContinuation = branch(item, "1.thenRun.1");
            assertEquals(1, inContinuation.taken(), item.branches().toString());
            assertEquals(1, rule(report, "covFallback").runs(), "a rule run only from a step's handler is measured");
            assertEquals(0, report.getNotMeasured(), report.getNotMeasuredNames().toString());
        }
    }

    @Test
    void theGlobalHandlersStepsAreMeasured() {
        Rule boom = Rule.builder().name("covBoom2").given(condition(() -> { throw new IllegalStateException("boom"); })).build();
        RuleFlow<?> flow = RuleFlow.builder().name("covGlobal")
                .run(boom)
                .onException(Exception.class, h -> h.when(condition((Boolean go) -> go), b -> b.execute(action(() -> {}))))
                .build();
        try (RuleCoverage coverage = RuleCoverage.builder().measure(flow).start()) {
            flow.run(go -> false);

            BranchItem inHandler = branch(flow(coverage.snapshot(), "covGlobal"), "onException.1");
            assertEquals(1, inHandler.notTaken());
        }
    }

    @Test
    void aStepRunningARuleByClassIsWarnedOfWithoutItsRegistry() {
        RuleFlow<?> flow = RuleFlow.builder().name("covByClass").run(ClassRule.class).build();
        try (RuleCoverage coverage = RuleCoverage.builder().measure(flow).start()) {
            List<String> warnings = coverage.snapshot().getWarnings();
            assertEquals(1, warnings.size(), warnings.toString());
            assertTrue(warnings.get(0).contains("runs [" + ClassRule.class.getName() + "] by class; measure its RuleRegistry"),
                    warnings.get(0));
        }
    }

    @Test
    void theJsonPercentIsRoundedDownAsTheTextIs() {
        List<Rule> rules = new java.util.ArrayList<>();
        for (int i = 0; i < 2000; i++) rules.add(passing("covMany" + i));
        try (RuleCoverage coverage = RuleCoverage.builder().measure(rules.toArray(new Rule[0])).start()) {
            for (int i = 0; i < 1999; i++) rules.get(i).run(RuleContext.builder().build());

            CoverageReport report = coverage.snapshot();
            String json = report.toJson();
            assertTrue(json.contains("\"covered\":1999,\"total\":2000,\"percent\":99.9"), json.substring(0, 400));
            assertTrue(report.toString().contains("99%"), "the text floors too");
        }
    }

    @Test
    void exactlyTenNamesAreNotFollowedByDots() {
        Rule measured = passing("covMeasuredOne");
        try (RuleCoverage coverage = RuleCoverage.builder().measure(measured).start()) {
            for (int i = 0; i < 10; i++) passing("covOutside" + i).run(RuleContext.builder().build());
            assertFalse(coverage.snapshot().toString().contains(", ..."), coverage.snapshot().toString());

            passing("covOutside10").run(RuleContext.builder().build());
            CoverageReport report = coverage.snapshot();
            assertTrue(report.toString().contains(", ..."), report.toString());
            assertEquals(10, report.getNotMeasuredNames().size(), "still ten names at most");
        }
    }

    @Test
    void excludingByTagLeavesOutOnlyWhatCarriesTheTag() {
        Rule audit = Rule.builder().name("covTagged").tags("monitoring").given(condition(() -> true)).build();
        RuleRegistry registry = RuleRegistry.builder().register(audit).build();
        try (RuleCoverage coverage = RuleCoverage.builder().measure(registry).excludeTags("monitoring").start()) {
            Rule.builder().name("covTagged").tags("monitoring").given(condition(() -> true)).build()
                    .run(RuleContext.builder().build());     // a rebuilt copy: still excluded
            assertEquals(0, coverage.snapshot().getNotMeasured());

            Rule.builder().name("covTagged").given(condition(() -> true)).build()
                    .run(RuleContext.builder().build());     // same name, no tag: not the excluded rule
            assertEquals(1, coverage.snapshot().getNotMeasured(), "an unrelated rule of the same name is counted");
        }
    }

    @Test
    void eachExcludedItemSaysWhatItIs() {
        Rule rule = adult("covExRule");
        RuleSet<?> set = RuleSet.builder().with("covExSet").rule(adult("covExMember")).build();
        DecisionTable table = DecisionTable.builder().with("covExTable")
                .input("age", Integer.class).output("rate", Integer.class).row(">= 18", 1).build();
        RuleFlow<?> flow = RuleFlow.builder().name("covExFlow").run(rule).build();

        try (RuleCoverage coverage = RuleCoverage.builder().measure(rule, set, table, flow)
                .excludeNames("covExRule", "covExSet", "covExTable", "covExFlow").start()) {
            CoverageReport report = coverage.snapshot();
            assertEquals(List.of(
                    new ExcludedItem("covExRule", ExcludedItem.Kind.RULE, "name"),
                    new ExcludedItem("covExSet", ExcludedItem.Kind.RULE_SET, "name"),
                    new ExcludedItem("covExTable", ExcludedItem.Kind.DECISION_TABLE, "name"),
                    new ExcludedItem("covExFlow", ExcludedItem.Kind.RULE_FLOW, "name")), report.getExcluded());

            String json = report.toJson();
            for (String kind : List.of("rule", "ruleSet", "decisionTable", "ruleFlow")) {
                assertTrue(json.contains("\"kind\":\"" + kind + "\""), kind + " in " + json);
            }
        }
    }

    @Test
    void aRegistryIsMeasuredWithExclusionsAndRunsByName() {
        Rule audit = Rule.builder().name("covAudit").tags("monitoring").given(condition(() -> true)).build();
        RuleSet<?> set = RuleSet.builder().with("covRegSet").rule(adult("covRegAdult")).build();
        RuleFlow<?> flow = RuleFlow.builder().name("covRegFlow").run("covRegSet").build();
        RuleRegistry registry = RuleRegistry.builder().register(audit).register(set).register(flow).build();

        try (RuleCoverage coverage = RuleCoverage.builder().measure(registry).excludeTags("monitoring").start()) {
            Bindings bindings = Bindings.builder().standard();
            bindings.bind(age -> 20);
            flow.run(RuleContext.builder().with(bindings).registry(registry).build());
            audit.run(RuleContext.builder().build());

            CoverageReport report = coverage.snapshot();
            assertEquals(1, report.getExcluded().size());
            assertEquals("covAudit", report.getExcluded().get(0).name());
            assertEquals("tag monitoring", report.getExcluded().get(0).reason());
            assertEquals(List.of("covRegSet.covRegAdult"), report.getRules().stream().map(RuleItem::label).toList());
            assertEquals(1, rule(report, "covRegSet.covRegAdult").runs());
            assertEquals(1, report.getRuleSets().get(0).runs());
            assertEquals("run covRegSet", flow(report, "covRegFlow").steps().get(0).label());
            assertEquals(0, report.getNotMeasured(), "an excluded run is not 'not measured'");
            assertTrue(report.getMeasured().startsWith("RuleRegistry"), report.getMeasured());
        }
    }

    @Test
    void runsOutsideTheMeasureAreCountedOncePerSetOrFlow() {
        Rule measured = passing("covMeasured");
        RuleSet<?> other = RuleSet.builder().with("covOther").rule(passing("covO1")).rule(passing("covO2")).build();
        Rule loose = passing("covLoose");
        try (RuleCoverage coverage = RuleCoverage.builder().measure(measured).start()) {
            other.run(RuleContext.builder().build());
            loose.run(RuleContext.builder().build());
            measured.run(RuleContext.builder().build());

            CoverageReport report = coverage.snapshot();
            assertEquals(2, report.getNotMeasured());
            assertEquals(List.of("covLoose", "covOther"), report.getNotMeasuredNames());
            assertEquals(4 + 1, report.getRunsSeen(), "three rules, one set, one measured rule");
        }
    }

    @Test
    void aFlowRunByNameWithoutItsRegistryIsWarned() {
        RuleFlow<?> flow = RuleFlow.builder().name("covByName").run("covSomewhere").build();
        try (RuleCoverage coverage = RuleCoverage.builder().measure(flow).start()) {
            List<String> warnings = coverage.snapshot().getWarnings();
            assertEquals(1, warnings.size());
            assertTrue(warnings.get(0).contains("covSomewhere"), warnings.toString());
        }
    }

    // ------------------------------------------------------------------ lifecycle

    @Test
    void snapshotResetAndStop() {
        Rule rule = adult("covLife");
        RuleCoverage coverage = RuleCoverage.builder().measure(rule).name("life").start();
        rule.run(age -> 20);
        CoverageReport first = coverage.snapshot();
        assertTrue(first.isRunning());
        assertEquals(1, rule(first, "covLife").runs());
        assertEquals("life", first.getName());

        coverage.reset();
        assertEquals(0, rule(coverage.snapshot(), "covLife").runs());
        assertEquals(1, rule(first, "covLife").runs(), "a report never changes");

        rule.run(age -> 10);
        CoverageReport last = coverage.stop();
        assertFalse(last.isRunning());
        assertFalse(coverage.isRunning());
        rule.run(age -> 10);
        assertEquals(1, rule(coverage.snapshot(), "covLife").runs(), "stopped: no more counting");
        assertSame(last, coverage.stop());
        assertSame(last, coverage.snapshot());
        assertThrows(IllegalStateException.class, coverage::reset);
    }

    @Test
    void aCoverageNeedsSomethingToMeasure() {
        assertThrows(IllegalStateException.class, () -> RuleCoverage.builder().measure(new org.rulii.model.Runnable<?>[0]).start());
        assertThrows(IllegalArgumentException.class, () -> RuleCoverage.builder().measure(condition(() -> true)).start());
    }

    @Test
    void twoCoveragesCountApart() {
        Rule rule = adult("covTwice");
        try (RuleCoverage first = RuleCoverage.builder().measure(rule).start()) {
            rule.run(age -> 20);
            try (RuleCoverage second = RuleCoverage.builder().measure(rule).start()) {
                rule.run(age -> 20);
                first.stop();
                rule.run(age -> 20);
                assertEquals(2, rule(second.snapshot(), "covTwice").runs());
            }
            assertEquals(2, rule(first.snapshot(), "covTwice").runs());
        }
    }

    @Test
    void asyncRunsOnOtherThreadsAreCounted() throws Exception {
        RuleSet<?> set = RuleSet.builder().with("covAsyncSet").rule(adult("covAsyncRule")).build();
        RuleFlow<?> flow = RuleFlow.builder().name("covAsyncFlow")
                .asyncRun(adult("covAsyncStep"), spec -> spec.as("f1"))
                .awaitAll("f1")
                .build();
        try (RuleCoverage coverage = RuleCoverage.builder().measure(set, flow).start()) {
            set.runAsync(RuleContext.builder().build(age -> 30)).get(10, TimeUnit.SECONDS);
            flow.run(age -> 12);

            CoverageReport report = coverage.snapshot();
            assertEquals(1, rule(report, "covAsyncSet.covAsyncRule").passed());
            assertEquals(1, rule(report, "covAsyncStep").failed());
            assertEquals(2, flow(report, "covAsyncFlow").steps().stream().mapToLong(StepItem::reached).sum());
        }
    }

    // ------------------------------------------------------------------ report

    @Test
    void checkGivesShortfallsWithWhatIsMissing() {
        Rule ran = adult("covCheckRan");
        Rule idle = adult("covCheckIdle");
        try (RuleCoverage coverage = RuleCoverage.builder().measure(ran, idle).start()) {
            ran.run(age -> 30);
            CoverageReport report = coverage.snapshot();

            List<Shortfall> shortfalls = report.check(Minimum.rulesRan(100), Minimum.rulesRan(50), Minimum.rows(100));
            assertEquals(1, shortfalls.size(), "50% is met; no rows means rows are met");
            assertEquals(Measure.RULES_RAN, shortfalls.get(0).measure());
            assertEquals(List.of("covCheckIdle"), shortfalls.get(0).missing());
            assertEquals("rules ran 50% (minimum 100%)  missing: covCheckIdle", shortfalls.get(0).toString());
            assertThrows(IllegalArgumentException.class, () -> Minimum.rows(101));
        }
    }

    @Test
    void theReportReadsAsTextAndJson() {
        RuleSet<?> set = RuleSet.builder().with("covReport").rule(adult("covR1")).build();
        RuleFlow<?> flow = renewal();
        try (RuleCoverage coverage = RuleCoverage.builder().measure(set, flow).start()) {
            set.run(age -> 30);
            flow.run(expired -> true, plans -> List.of(1), quit -> false);
            CoverageReport report = coverage.snapshot();

            String text = report.toString();
            assertTrue(text.startsWith("rulii rule coverage"), text);
            assertTrue(text.contains("Summary"), text);
            assertTrue(text.contains("covReport.covR1"), text);
            assertTrue(text.contains("2.then.1 forEach(plans)"), text);
            assertTrue(text.contains("Missing"), text);

            String json = report.toJson();
            assertTrue(json.startsWith("{\"format\":\"rulii-coverage/1\""), json);
            assertTrue(json.contains("\"rulesRan\":{\"covered\":1,\"total\":1"), json);
            assertTrue(json.contains("\"kind\":\"forEach\""), json);
            assertEquals(json.chars().filter(c -> c == '{').count(), json.chars().filter(c -> c == '}').count());
        }
    }

    // ------------------------------------------------------------------ beside the trace recorder (C14)

    private static final TraceRecorder RECORDER = TraceRecorder.builder().standard().values(true).build();

    /** A trace as JSON, without what differs from run to run (times, durations, thread names). */
    private static String stable(RuleTrace trace) {
        return trace.toJson()
                .replaceAll("\"(durationNanos|startOffsetNanos)\":\\d+", "")
                .replaceAll("\"(startTime|thread)\":\"[^\"]*\"", "")
                .replaceFirst("\"id\":\\d+", "");
    }

    @Test
    void aTraceIsTheSameWithCoverageRunning() {
        RuleFlow<?> flow = renewal();
        String without = stable(RECORDER.run(flow, expired -> true, plans -> List.of(1, 2), quit -> false));
        String with;
        try (RuleCoverage coverage = RuleCoverage.builder().measure(flow).start()) {
            with = stable(RECORDER.run(flow, expired -> true, plans -> List.of(1, 2), quit -> false));
            assertEquals(1, flow(coverage.snapshot(), "covRenewal").runs());
        }
        assertEquals(without, with);
    }

    @Test
    void coverageCountsTheSameWithARecordingOrWatchRunning() {
        RuleFlow<?> flow = renewal();
        CoverageReport alone;
        try (RuleCoverage coverage = RuleCoverage.builder().measure(flow).start()) {
            flow.run(expired -> true, plans -> List.of(1, 2), quit -> false);
            flow.run(expired -> false, plans -> List.of(), quit -> true);
            alone = coverage.stop();
        }

        CoverageReport recorded;
        AtomicReference<RuleTrace> kept = new AtomicReference<>();
        try (RuleCoverage coverage = RuleCoverage.builder().measure(flow).start()) {
            RuleTrace trace = RECORDER.run(flow, expired -> true, plans -> List.of(1, 2), quit -> false);
            assertNotNull(trace);
            TraceRecorder watching = TraceRecorder.builder().standard().listener(new TraceListener() {
                @Override
                public void onTraceEnd(RuleTrace trace) {
                    kept.set(trace);
                }
            }).build();
            TraceWatch watch = watching.watch().start();
            try {
                flow.run(expired -> false, plans -> List.of(), quit -> true);
            } finally {
                watch.stop();
            }
            recorded = coverage.stop();
        }
        assertNotNull(kept.get(), "the watch kept its trace");
        assertEquals(flow(alone, "covRenewal"), flow(recorded, "covRenewal"));
    }
}
