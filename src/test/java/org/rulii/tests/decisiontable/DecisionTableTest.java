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
package org.rulii.tests.decisiontable;

import org.junit.jupiter.api.Test;
import org.rulii.bind.Bindings;
import org.rulii.context.RuleContext;
import org.rulii.decisiontable.Decision;
import org.rulii.decisiontable.DecisionTable;
import org.rulii.decisiontable.DecisionTableBuilder;
import org.rulii.decisiontable.DecisionTableException;
import org.rulii.decisiontable.HitPolicy;
import org.rulii.decisiontable.InputColumn;
import org.rulii.decisiontable.Match;
import org.rulii.decisiontable.NoMatchPolicy;
import org.rulii.model.UnrulyException;
import org.rulii.rule.Rule;
import org.rulii.ruleflow.RuleFlow;
import org.rulii.ruleset.RuleSet;
import org.rulii.ruleset.RuleSetExecutionStatus;
import org.rulii.ruleset.RuleSetListener;
import org.rulii.script.Script;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.rulii.model.action.Actions.action;
import static org.rulii.model.condition.Conditions.condition;

/**
 * Running decision tables: the hit policies, no-match handling, defaults, scripts in cells, where input values
 * come from, and a table as the rule set it is (in another rule set, in a flow, on many threads).
 *
 * @author Max Arulananthan
 * @since 2.4
 */
class DecisionTableTest {

    private static final String SHIPPING = """
            | tier         | total        | country | discount                            | reason            |
            | GOLD         | >= 1000      | -       | 0.20                                | Gold, large order |
            | GOLD         | [100..1000)  | -       | 0.10                                | Gold              |
            | SILVER       | >= 100       | not(US) | 0.05                                | Silver, abroad    |
            | GOLD, SILVER | -            | US      | = ${total > 500 ? 0.08 : 0.03}      | US promotion      |
            """;

    DecisionTableTest() {
        super();
    }

    private static DecisionTableBuilder shipping(HitPolicy hitPolicy) {
        return DecisionTable.builder().with("ShippingDiscount")
                .hitPolicy(hitPolicy)
                .language("jakarta-el")
                .input("tier", String.class)
                .input("total", BigDecimal.class)
                .input("country", String.class)
                .output("discount", BigDecimal.class)
                .output("reason", String.class)
                .rows(SHIPPING);
    }

    private static Decision decide(DecisionTable table, String tier, Object total, String country) {
        Bindings bindings = Bindings.builder().standard();
        bindings.bind("tier", String.class, tier);
        bindings.bind("total", Object.class, total);
        bindings.bind("country", String.class, country);
        return table.run(RuleContext.builder().with(bindings).build());
    }

    @Test
    void firstGivesTheFirstMatchingRow() {
        DecisionTable table = shipping(HitPolicy.FIRST).build();

        Decision decision = decide(table, "GOLD", new BigDecimal("250"), "CA");
        assertTrue(decision.matched());
        assertEquals(new BigDecimal("0.10"), decision.get("discount"));
        assertEquals("Gold", decision.get("reason", String.class));
        assertEquals("ShippingDiscount_row2", decision.getMatch().getRuleName());
        assertEquals(2, decision.getMatch().getRowNumber());

        assertEquals(new BigDecimal("0.20"), decide(table, "GOLD", new BigDecimal("1000"), "CA").get("discount"), "1000 is in >= 1000");
        assertEquals(new BigDecimal("0.20"), decide(table, "GOLD", new BigDecimal("1500"), "US").get("discount"),
                "row 1 comes before the US row");
    }

    @Test
    void firstStopsAtTheFirstMatch() {
        DecisionTable table = shipping(HitPolicy.FIRST).build();
        AtomicReference<RuleSetExecutionStatus> status = new AtomicReference<>();
        RuleContext context = RuleContext.builder().with(Bindings.builder().standard()).build();
        context.getBindings().bind("tier", "GOLD");
        context.getBindings().bind("total", new BigDecimal("1500"));
        context.getBindings().bind("country", "US");
        DecisionTable traced = DecisionTable.builder().with("Traced")
                .input("tier", String.class).output("hit", String.class)
                .row("GOLD", "first").row("GOLD", "second").row("-", "third")
                .finalizer(action((RuleSetExecutionStatus ruleSetStatus) -> status.set(ruleSetStatus)))
                .build();
        assertEquals("first", traced.run(context).get("hit"));
        assertEquals(1, status.get().size(), "the rows after the first match are not run");
    }

    @Test
    void outputScriptsRunOnlyForTheRowThatWins() {
        DecisionTable table = shipping(HitPolicy.FIRST).build();
        assertEquals(new BigDecimal("0.08"), decide(table, "SILVER", new BigDecimal("600"), "US").get("discount"));
        assertEquals(new BigDecimal("0.03"), decide(table, "SILVER", new BigDecimal("50"), "US").get("discount"));
    }

    @Test
    void inputsAreConvertedToTheColumnsTypes() {
        DecisionTable table = shipping(HitPolicy.FIRST).build();
        assertEquals(new BigDecimal("0.10"), decide(table, "GOLD", 250, "CA").get("discount"), "an Integer becomes a BigDecimal");
        assertEquals(new BigDecimal("0.10"), decide(table, "GOLD", "250.00", "CA").get("discount"), "text becomes a BigDecimal");
        assertEquals(new BigDecimal("0.20"), decide(table, "GOLD", 1000.0, "CA").get("discount"), "a Double becomes a BigDecimal");
    }

    @Test
    void anInputThatCannotBeConvertedNamesTheInput() {
        DecisionTable table = shipping(HitPolicy.FIRST).build();
        DecisionTableException e = assertThrows(DecisionTableException.class, () -> decide(table, "GOLD", "lots", "CA"));
        assertTrue(e.getMessage().contains("input [total]"), e.getMessage());
    }

    @Test
    void aMissingBindingNamesTheInput() {
        DecisionTable table = shipping(HitPolicy.FIRST).build();
        DecisionTableException e = assertThrows(DecisionTableException.class,
                () -> table.run(tier -> "GOLD", total -> BigDecimal.ONE));
        assertEquals("Decision table [ShippingDiscount] requires the binding [country] for input [country].", e.getMessage());
    }

    @Test
    void uniqueFailsWhenTwoRowsMatch() {
        // a script cell keeps the analyzer out, so the overlap is found when the table runs
        DecisionTable table = DecisionTable.builder().with("Risk").hitPolicy(HitPolicy.UNIQUE).language("jakarta-el")
                .input("score", Integer.class).output("band", String.class)
                .rows("""
                      | score            | band |
                      | < 50             | low  |
                      | = ${score >= 40} | mid  |
                      """)
                .build();

        assertEquals("low", table.run(score -> 10).get("band"));
        assertEquals("mid", table.run(score -> 60).get("band"));
        DecisionTableException e = assertThrows(DecisionTableException.class, () -> table.run(score -> 45));
        assertEquals("Decision table [Risk] is UNIQUE but 2 rows matched: [Risk_row1, Risk_row2]. Inputs {score=45}.", e.getMessage());
    }

    @Test
    void collectGivesEveryMatchingRowInOrder() {
        DecisionTable table = shipping(HitPolicy.COLLECT).build();
        Decision decision = decide(table, "GOLD", new BigDecimal("1500"), "US");

        assertEquals(2, decision.size());
        List<Match> matches = decision.getMatches();
        assertEquals("ShippingDiscount_row1", matches.get(0).getRuleName());
        assertEquals(new BigDecimal("0.20"), matches.get(0).get("discount"));
        assertEquals("ShippingDiscount_row4", matches.get(1).getRuleName());
        assertEquals(new BigDecimal("0.08"), matches.get(1).get("discount"));
        assertThrows(IllegalStateException.class, () -> decision.get("discount"), "several matches: read getMatches()");
    }

    @Test
    void noMatchGivesTheDefaults() {
        DecisionTable table = DecisionTable.builder().with("Shipping")
                .input("tier", String.class)
                .output("discount", BigDecimal.class, "0")
                .output("reason", String.class, "No discount")
                .row("GOLD", "0.10", "Gold")
                .build();

        Decision decision = table.run(tier -> "BRONZE");
        assertFalse(decision.matched());
        assertTrue(decision.isDefault());
        assertEquals(new BigDecimal("0"), decision.get("discount"));
        assertEquals("No discount", decision.get("reason"));
    }

    @Test
    void aDefaultCanBeAScriptAndAnOutputWithoutOneIsNull() {
        DecisionTable table = DecisionTable.builder().with("Shipping").language("jakarta-el")
                .input("tier", String.class)
                .output("discount", BigDecimal.class, "= ${tier == 'SILVER' ? 0.01 : 0}")
                .output("reason", String.class)
                .row("GOLD", "0.10", "Gold")
                .build();
        Decision decision = table.run(tier -> "SILVER");
        assertTrue(decision.isDefault());
        assertEquals(new BigDecimal("0.01"), decision.get("discount"));
        assertNull(decision.get("reason"));
    }

    @Test
    void noMatchWithoutDefaultsIsEmptyOrAnError() {
        DecisionTableBuilder builder = DecisionTable.builder().with("Shipping")
                .input("tier", String.class).output("discount", BigDecimal.class).row("GOLD", "0.10");

        Decision empty = builder.build().run(tier -> "BRONZE");
        assertFalse(empty.matched());
        assertFalse(empty.isDefault());
        assertEquals(0, empty.size());
        assertNull(empty.get("discount"));

        DecisionTable strict = DecisionTable.builder().with("Strict").noMatch(NoMatchPolicy.ERROR)
                .input("tier", String.class).output("discount", BigDecimal.class).row("GOLD", "0.10").build();
        DecisionTableException e = assertThrows(DecisionTableException.class, () -> strict.run(tier -> "BRONZE"));
        assertEquals("Decision table [Strict]: no row matched the inputs {tier=BRONZE}.", e.getMessage());
    }

    @Test
    void collectIgnoresDefaults() {
        DecisionTable table = DecisionTable.builder().with("Tags").hitPolicy(HitPolicy.COLLECT)
                .input("tier", String.class).output("tag", String.class, "none")
                .row("GOLD", "vip").build();
        Decision decision = table.run(tier -> "BRONZE");
        assertEquals(0, decision.size());
        assertFalse(decision.isDefault());
    }

    @Test
    void aFailedPreConditionGivesAnEmptyDecisionWithoutDefaults() {
        DecisionTable table = DecisionTable.builder().with("Guarded")
                .preCondition(condition((Boolean enabled) -> enabled))
                .input("tier", String.class).output("discount", BigDecimal.class, "0")
                .row("GOLD", "0.10").build();
        Decision decision = table.run(enabled -> false, tier -> "GOLD");
        assertFalse(decision.matched());
        assertFalse(decision.isDefault());
        assertEquals(new BigDecimal("0.10"), table.run(enabled -> true, tier -> "GOLD").get("discount"));
    }

    @Test
    void anInputCanComeFromAnotherBindingOrAScript() {
        DecisionTable table = DecisionTable.builder().with("Inputs").language("jakarta-el")
                .input(InputColumn.of("tier", String.class).binding("customerTier"))
                .input(InputColumn.of("country", String.class).expr("${order.country}"))
                .input("doubled", Integer.class, Script.builder().build("jakarta-el", "${amount * 2}"))
                .output("ok", Boolean.class)
                .row("GOLD", "CA", "[10..20]", "true")
                .build();

        Decision decision = table.run(customerTier -> "GOLD", order -> java.util.Map.of("country", "CA"), amount -> 7);
        assertTrue(decision.matched());
        assertEquals(Boolean.TRUE, decision.get("ok"));
        assertFalse(table.run(customerTier -> "GOLD", order -> java.util.Map.of("country", "US"), amount -> 7).matched());
    }

    @Test
    void scriptCellsAndTheInitializerReadTheInputsByName() {
        List<Object> seen = new ArrayList<>();
        DecisionTable table = DecisionTable.builder().with("Named").language("jakarta-el")
                .input(InputColumn.of("tier", String.class).binding("customerTier"))
                .output("label", String.class)
                .initializer(action((String tier) -> seen.add(tier)))
                .row("= ${tier == 'GOLD'}", "= ${'Dear ' += tier}")
                .build();
        assertEquals("Dear GOLD", table.run(customerTier -> "GOLD").get("label"));
        assertEquals(List.of("GOLD"), seen, "the table's initializer reads the inputs first");
    }

    @Test
    void cellsCanBeGivenInJava() {
        DecisionTable table = DecisionTable.builder().with("Java")
                .input("total", BigDecimal.class)
                .input("tier", String.class)
                .output("discount", BigDecimal.class)
                .output("label", String.class)
                .row(condition((BigDecimal total) -> total.signum() > 0), null, new BigDecimal("0.05"),
                        org.rulii.model.function.Functions.function((String tier) -> "for " + tier))
                .build();
        Decision decision = table.run(total -> BigDecimal.TEN, tier -> "GOLD");
        assertEquals(new BigDecimal("0.05"), decision.get("discount"));
        assertEquals("for GOLD", decision.get("label"));
    }

    @Test
    void rowsAreRulesNamedAndDescribed() {
        DecisionTable table = DecisionTable.builder().with("Shipping")
                .input("tier", String.class).input("total", Integer.class).output("discount", BigDecimal.class)
                .rowWithId("goldLarge", "Large gold orders", "GOLD", ">= 1000", "0.20")
                .row("SILVER", "-", "0.05")
                .build();

        assertEquals(2, table.size());
        Rule first = table.getRule(0);
        assertEquals("Shipping_goldLarge", first.getName());
        assertEquals("Large gold orders", first.getDescription());
        assertEquals("Shipping_row2", table.getRule(1).getName());
        assertEquals("tier: SILVER -> discount: 0.05", table.getRule(1).getDescription());
        assertEquals(List.of("GOLD", ">= 1000"), table.getRows().get(0).getInputCells());
        assertEquals("goldLarge", table.getRows().get(0).getId());
        assertSame(first, table.getRule("Shipping_goldLarge"));
        assertEquals(Decision.class, table.getDefinition().getResolvedResultType().getType());
    }

    @Test
    void aTableIsARuleSetThatRunsInsideAnother() {
        DecisionTable table = shipping(HitPolicy.FIRST).build();
        AtomicReference<Decision> inner = new AtomicReference<>();
        RuleSet<RuleSetExecutionStatus> outer = RuleSet.builder().with("Outer")
                .rule(Rule.builder().name("Before").given(condition(() -> true)).build())
                .rule(Rule.builder().name("RunsTable").given(condition(() -> true))
                        .then(action((RuleContext ruleContext) -> inner.set(table.run(ruleContext))))
                        .build())
                .build();

        RuleSetExecutionStatus status = outer.run(tier -> "GOLD", total -> new BigDecimal("250"), country -> "CA");
        assertEquals(2, status.size());
        assertEquals(new BigDecimal("0.10"), inner.get().get("discount"));
    }

    @Test
    void aTableRunsInsideATableAndEachReadsItsOwnRun() {
        DecisionTable band = DecisionTable.builder().with("Band")
                .preCondition(condition((Boolean banding) -> banding))
                .input("total", Integer.class).output("band", String.class)
                .row("< 100", "small").row(">= 100", "large").build();
        AtomicReference<Decision> inner = new AtomicReference<>();
        // the outer table's initializer runs with the outer run's state bound
        DecisionTable outer = DecisionTable.builder().with("Outer")
                .input("tier", String.class).output("tierBand", String.class)
                .initializer(action((RuleContext ruleContext) -> inner.set(band.run(ruleContext))))
                .row("GOLD", "gold")
                .build();

        assertEquals("gold", outer.run(tier -> "GOLD", total -> 500, banding -> true).get("tierBand"));
        assertEquals("large", inner.get().get("band"));
        assertEquals("gold", outer.run(tier -> "GOLD", total -> 500, banding -> false).get("tierBand"));
        assertFalse(inner.get().matched(), "the inner table's pre-condition fails; it must not read the outer table's run");
        assertEquals(0, inner.get().size());
    }

    @Test
    void aTableRunsInAFlow() {
        DecisionTable table = shipping(HitPolicy.FIRST).build();
        RuleFlow<?> flow = RuleFlow.builder().name("Pricing")
                .run(table, run -> run.as("shipping"))
                .apply(org.rulii.model.function.Functions.function((Decision shipping) -> shipping.get("reason")), run -> run.as("reason"))
                .returning(org.rulii.model.function.Functions.function((String reason) -> reason))
                .build();
        assertEquals("Gold", flow.run(tier -> "GOLD", total -> new BigDecimal("250"), country -> "CA"));
    }

    @Test
    void oneTableServesManyThreads() throws Exception {
        DecisionTable table = shipping(HitPolicy.FIRST).build();
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Future<Boolean>> results = new ArrayList<>();
            for (int t = 0; t < 8; t++) {
                int offset = t;
                results.add(pool.submit(() -> {
                    for (int i = 0; i < 500; i++) {
                        int total = (i * 7 + offset) % 2000;
                        BigDecimal expected = total >= 1000 ? new BigDecimal("0.20") : total >= 100 ? new BigDecimal("0.10") : null;
                        Decision decision = decide(table, "GOLD", total, "CA");
                        if (expected == null ? decision.matched() : !expected.equals(decision.get("discount"))) return false;
                    }
                    return true;
                }));
            }
            for (Future<Boolean> result : results) assertTrue(result.get(60, TimeUnit.SECONDS));
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void runAsyncGivesTheSameDecision() throws Exception {
        DecisionTable table = shipping(HitPolicy.FIRST).build();
        RuleContext context = RuleContext.builder().standard().build();
        context.getBindings().bind("tier", "GOLD");
        context.getBindings().bind("total", new BigDecimal("250"));
        context.getBindings().bind("country", "CA");
        assertEquals(new BigDecimal("0.10"), table.runAsync(context).get(30, TimeUnit.SECONDS).get("discount"));
    }

    @Test
    void anErrorHandlerSeesTheTablesFailures() {
        DecisionTable table = DecisionTable.builder().with("Handled").noMatch(NoMatchPolicy.ERROR)
                .input("tier", String.class).output("discount", BigDecimal.class).row("GOLD", "0.10")
                .errorHandler(org.rulii.model.function.Functions.function((Exception ex) -> null))
                .build();
        assertNull(table.run(tier -> "BRONZE"));
    }

    @Test
    void aFailingScriptCellNamesTheRowAndColumn() {
        DecisionTable table = DecisionTable.builder().with("Broken").language("jakarta-el")
                .input("tier", String.class).output("ok", Boolean.class)
                .rows("""
                      | tier                  | ok   |
                      | = ${tier.noSuchThing} | true |
                      """, "inline", 10)
                .build();
        UnrulyException e = assertThrows(UnrulyException.class, () -> table.run(tier -> "GOLD"));
        DecisionTableException cause = assertInstanceOf(DecisionTableException.class, e);
        assertTrue(cause.getMessage().startsWith("Decision table [Broken] row 1 (Broken_row1) [inline:11] column [tier]: "), cause.getMessage());
    }

    @Test
    void runAsAPlainRuleSetSkipsNothing() {
        DecisionTable table = shipping(HitPolicy.FIRST).build();
        assertEquals(4, table.getRules().size());
        assertEquals(HitPolicy.FIRST, table.getHitPolicy());
        assertEquals(NoMatchPolicy.EMPTY, table.getNoMatchPolicy());
        assertEquals(3, table.getInputs().size());
        assertEquals(2, table.getOutputs().size());
        assertEquals("ShippingDiscount", decide(table, "GOLD", "5", "CA").getTableName());
    }

    @Test
    void aFailingTableTellsErrorListenersAndThrowsItsOwnException() {
        DecisionTable strict = DecisionTable.builder().with("StrictHeard").noMatch(NoMatchPolicy.ERROR)
                .input("tier", String.class).output("discount", BigDecimal.class).row("GOLD", "0.10").build();
        DecisionTable needs = DecisionTable.builder().with("NeedsBinding")
                .input(InputColumn.of("tier", String.class).binding("customerTier"))
                .output("discount", BigDecimal.class).row("GOLD", "0.10").build();
        List<String> heard = new ArrayList<>();
        RuleSetListener listener = new RuleSetListener() {
            @Override
            public void onRuleSetError(RuleSet<?> ruleSet, RuleSetExecutionStatus status, Exception e) {
                heard.add(ruleSet.getName());
            }
        };

        RuleContext noMatch = RuleContext.builder().build(tier -> "BRONZE");
        noMatch.getTracer().addListener(listener);
        DecisionTableException e = assertThrows(DecisionTableException.class, () -> strict.run(noMatch));
        assertEquals("Decision table [StrictHeard]: no row matched the inputs {tier=BRONZE}.", e.getMessage());

        RuleContext missing = RuleContext.builder().build();
        missing.getTracer().addListener(listener);
        assertThrows(DecisionTableException.class, () -> needs.run(missing));

        assertEquals(List.of("StrictHeard", "NeedsBinding"), heard);
    }
}
