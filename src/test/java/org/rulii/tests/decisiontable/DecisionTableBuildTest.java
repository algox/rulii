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
import org.rulii.decisiontable.DecisionTable;
import org.rulii.decisiontable.DecisionTableBuilder;
import org.rulii.decisiontable.DecisionTableException;
import org.rulii.decisiontable.HitPolicy;
import org.rulii.decisiontable.InputColumn;
import org.rulii.decisiontable.OutputColumn;

import java.math.BigDecimal;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * What a decision table is refused with when it is built, each message naming the table, the row and the
 * column; and the analysis of literal rows: overlaps under UNIQUE fail the build, a row that can never win
 * under FIRST does not.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
class DecisionTableBuildTest {

    enum Tier { BRONZE, SILVER, GOLD }

    DecisionTableBuildTest() {
        super();
    }

    private static DecisionTableBuilder table() {
        return DecisionTable.builder().with("T").input("tier", String.class).input("total", Integer.class)
                .output("discount", BigDecimal.class);
    }

    private static String refused(Supplier<DecisionTableBuilder> builder) {
        return assertThrows(DecisionTableException.class, () -> builder.get().build()).getMessage();
    }

    @Test
    void aCellThatDoesNotParseNamesTheRowAndColumn() {
        assertEquals("Decision table [T] row 1 column [total] cell [>= lots]: [lots] is not a Integer",
                refused(() -> table().row("GOLD", ">= lots", "0.1")));
        assertEquals("Decision table [T] row 2 column [discount] cell [cheap]: [cheap] is not a BigDecimal",
                refused(() -> table().row("GOLD", "-", "0.1").row("GOLD", "-", "cheap")));
    }

    @Test
    void aGridCellNamesTheSourceAndLine() {
        String message = refused(() -> table().rows("""
                | tier | total | discount |
                | GOLD | > 5   | 0.1      |
                | GOLD | [9..1]| 0.2      |
                """, "pricing.md", 4));
        assertEquals("Decision table [T] row 2 [pricing.md:6] column [total] cell [[9..1]]: the range [[9..1]] starts above its end", message);
    }

    @Test
    void cellSyntaxMistakes() {
        assertTrue(refused(() -> table().row("GOLD", "!= 5", "0")).endsWith("[!= 5] is not a test; write not(5)"));
        assertTrue(refused(() -> table().row("GOLD", "[1,5]", "0")).contains("is not a range; write [low..high]"));
        assertTrue(refused(() -> table().row("GOLD", "1,,2", "0")).endsWith("a list has an empty item"));
        assertTrue(refused(() -> table().row("\"GOLD", "-", "0")).endsWith("a quote is not closed"));
        assertTrue(refused(() -> table().row("not()", "-", "0")).endsWith("not() needs something to negate, such as not(US)"));
        assertTrue(refused(() -> table().row("GOLD, = x", "-", "0")).endsWith("a script cell (= ...) cannot be part of a list or not()"));
        assertTrue(refused(() -> table().row("=", "-", "0")).endsWith("the script after = is empty"));
    }

    @Test
    void comparisonsNeedAnOrderedType() {
        String message = refused(() -> DecisionTable.builder().with("T").input("o", Object.class).output("x", String.class)
                .row("> 5", "a"));
        assertTrue(message.endsWith("< or > needs a column whose type can be ordered; Object cannot")
                || message.endsWith(">= needs a column whose type can be ordered; Object cannot")
                || message.endsWith("> needs a column whose type can be ordered; Object cannot"), message);
    }

    @Test
    void rowsOfTheWrongWidth() {
        assertEquals("Decision table [T] row 1 has 2 cells; the table has 2 inputs and 1 outputs.",
                refused(() -> table().row("GOLD", "0.1")));
        assertEquals("Decision table [T] [line 2] the row has 2 cells and the header 3.", refused(() -> table().rows("""
                | tier | total | discount |
                | GOLD | 0.1   |
                """)));
    }

    @Test
    void headersMustNameTheColumns() {
        assertTrue(refused(() -> table().rows("| tier | discount |\n| GOLD | 0.1 |"))
                .endsWith("the header does not name the column [total]; it names [tier, discount]."));
        assertTrue(refused(() -> table().rows("| tier | totl | total | discount |\n| GOLD | 1 | 2 | 0.1 |"))
                .contains("the header names [totl], which is not a column"));
        assertTrue(refused(() -> table().rows("| tier | tier | total | discount |\n| GOLD | GOLD | 1 | 0.1 |"))
                .contains("the header names [tier] twice"));
    }

    @Test
    void columnsAndRows() {
        assertEquals("Decision table [T] has no rows.", refused(DecisionTableBuildTest::table));
        assertEquals("Decision table [T] has no input columns.",
                refused(() -> DecisionTable.builder().with("T").output("x", String.class).row("a")));
        assertEquals("Decision table [T] has no output columns.",
                refused(() -> DecisionTable.builder().with("T").input("x", String.class).row("a")));
        assertEquals("Decision table [T] has two columns named [tier].",
                refused(() -> table().output("tier", String.class).row("a", "-", "0", "b")));
        assertTrue(refused(() -> DecisionTable.builder().with("T").input("id", String.class).output("x", String.class).row("a", "b"))
                .contains("[id] cannot name a column"));
    }

    @Test
    void rowIds() {
        assertTrue(refused(() -> table().rowWithId("a", null, "GOLD", "-", "0").rowWithId("a", null, "SILVER", "-", "0"))
                .endsWith("the id [a] is used by another row."));
        assertTrue(refused(() -> table().rowWithId("gold large", null, "GOLD", "-", "0"))
                .contains("the id [gold large] is not a name"));
    }

    @Test
    void allowedValues() {
        assertTrue(refused(() -> DecisionTable.builder().with("T")
                .input(InputColumn.of("tier", String.class).allowedValues("GOLD", "SILVER"))
                .output("x", String.class).row("GOLD, BRONZE", "a"))
                .endsWith("[BRONZE] is not one of the column's values [GOLD, SILVER]"));
        assertTrue(refused(() -> DecisionTable.builder().with("T")
                .input("tier", String.class)
                .output(OutputColumn.of("band", String.class).allowedValues("low", "high"))
                .row("GOLD", "medium"))
                .endsWith("[medium] is not one of the column's values [low, high]"));
    }

    @Test
    void aDefaultOfTheWrongType() {
        assertEquals("Decision table [T] output [n] default: [none] is not a Integer",
                refused(() -> DecisionTable.builder().with("T").input("k", String.class).output("n", Integer.class, "none").row("a", "1")));
    }

    @Test
    void anExprThatDoesNotCompile() {
        assertTrue(refused(() -> DecisionTable.builder().with("T")
                .input(InputColumn.of("k", String.class).expr("${order.").language("jakarta-el"))
                .output("x", String.class).row("a", "b"))
                .startsWith("Decision table [T] input [k]: its expr [${order.] does not compile"));
    }

    @Test
    void uniqueRowsThatOverlapFailTheBuild() {
        String message = refused(() -> DecisionTable.builder().with("U").hitPolicy(HitPolicy.UNIQUE)
                .input("tier", String.class).input("total", Integer.class).output("d", String.class)
                .row("GOLD", "< 100", "a")
                .row("SILVER", "-", "b")
                .row("GOLD, SILVER", "[50..200]", "c"));
        assertEquals("Decision table [U] is UNIQUE but rows 1 (U_row1) and 3 (U_row3) can match the same inputs.", message);
    }

    @Test
    void uniqueRowsThatCannotOverlapBuild() {
        assertDoesNotThrow(() -> DecisionTable.builder().with("U").hitPolicy(HitPolicy.UNIQUE)
                .input("total", Integer.class).output("d", String.class)
                .row("< 100", "a")
                .row("[100..200)", "b")
                .row(">= 200", "c")
                .row("null", "d")
                .build());
        // integers are discrete: (4..5) holds nothing, so it cannot overlap 4 or 5
        assertDoesNotThrow(() -> DecisionTable.builder().with("U").hitPolicy(HitPolicy.UNIQUE)
                .input("n", Integer.class).output("d", String.class)
                .row("4", "a").row("(4..5)", "b").row("5", "c").build());
        // an enum's values are all known: not(GOLD) and not(SILVER) still overlap on BRONZE...
        assertThrows(DecisionTableException.class, () -> DecisionTable.builder().with("U").hitPolicy(HitPolicy.UNIQUE)
                .input("tier", Tier.class).output("d", String.class)
                .row("not(GOLD)", "a").row("not(SILVER)", "b").build());
        // ...but not(GOLD, BRONZE) and not(SILVER, BRONZE) do not, null aside
        assertDoesNotThrow(() -> DecisionTable.builder().with("U").hitPolicy(HitPolicy.UNIQUE)
                .input("tier", Tier.class).output("d", String.class)
                .row("not(GOLD, BRONZE, null)", "a").row("not(SILVER, BRONZE)", "b").build());
        // strings have no order of use here but are comparable: lists and negations
        assertDoesNotThrow(() -> DecisionTable.builder().with("U").hitPolicy(HitPolicy.UNIQUE)
                .input("c", String.class).output("d", String.class)
                .row("US, CA", "a").row("not(US, CA, null)", "b").row("null", "c").build());
    }

    @Test
    void scriptRowsAreLeftOutOfTheAnalysis() {
        assertDoesNotThrow(() -> DecisionTable.builder().with("U").hitPolicy(HitPolicy.UNIQUE).language("jakarta-el")
                .input("n", Integer.class).output("d", String.class)
                .row("< 10", "a").row("= ${n < 20}", "b").build());
    }

    @Test
    void anUnreachableFirstRowOnlyWarns() {
        DecisionTable table = assertDoesNotThrow(() -> DecisionTable.builder().with("F")
                .input("total", Integer.class).output("d", String.class)
                .row(">= 100", "a")
                .row("[200..300]", "never")
                .build());
        assertEquals("a", table.run(total -> 250).get("d"));
    }

    @Test
    void collectIsNotAnalysed() {
        assertDoesNotThrow(() -> DecisionTable.builder().with("C").hitPolicy(HitPolicy.COLLECT)
                .input("n", Integer.class).output("d", String.class).row("-", "a").row("-", "b").build());
    }

    @Test
    void aBuilderBuildsAgainAsItStands() {
        DecisionTableBuilder builder = DecisionTable.builder().with("Again").hitPolicy(HitPolicy.COLLECT)
                .description("built twice").tags("a")
                .input("n", Integer.class).output("d", String.class).row("> 0", "pos").row("> 5", "big");
        DecisionTable first = builder.build();
        DecisionTable second = builder.build();
        assertEquals(2, second.getRules().size(), "the rows once");
        assertEquals(2, second.run(n -> 10).size(), "each row matches once");
        assertEquals(2, first.run(n -> 10).size());
        assertEquals("built twice", second.getDescription());

        DecisionTableBuilder unique = DecisionTable.builder().with("AgainUnique").hitPolicy(HitPolicy.UNIQUE)
                .input("n", Integer.class).output("d", String.class).row("> 0", "pos").row("<= 0", "neg");
        unique.build();
        assertEquals("pos", unique.build().run(n -> 3).get("d"), "a second UNIQUE build still has one match");

        DecisionTableBuilder changed = DecisionTable.builder().with("AgainChanged")
                .input("n", Integer.class).output("d", String.class).row("> 0", "pos").row("> 5", "big");
        assertEquals(1, changed.build().run(n -> 10).size(), "FIRST stops at the first match");
        assertEquals(2, changed.hitPolicy(HitPolicy.COLLECT).build().run(n -> 10).size(),
                "the second build has the hit policy as it stands, not FIRST's stop condition");
    }

    @Test
    void aRuleSetSettingIsCheckedWhenItIsGiven() {
        assertThrows(IllegalArgumentException.class, () -> DecisionTable.builder().with("Checked").preCondition(null));
    }

    @Test
    void anInputColumnIsNamedAsABinding() {
        DecisionTableException spaced = assertThrows(DecisionTableException.class, () -> DecisionTable.builder()
                .with("Named").input("order total", Integer.class).output("band", String.class)
                .row("> 10", "big").build());
        assertEquals("Decision table [Named] input [order total]: an input column is a binding while the table runs, so "
                + "its name must be a name: letters, digits, _ and $, not starting with a digit.", spaced.getMessage());

        assertThrows(DecisionTableException.class, () -> DecisionTable.builder().with("Named")
                .input("2ndTier", Integer.class).output("band", String.class).row("-", "any").build());

        DecisionTableException reserved = assertThrows(DecisionTableException.class, () -> DecisionTable.builder()
                .with("Named").input("ruleContext", Integer.class).output("band", String.class).row("-", "any").build());
        assertEquals("Decision table [Named] input [ruleContext]: [ruleContext] is a reserved binding name.",
                reserved.getMessage());

        DecisionTable outputs = DecisionTable.builder().with("Named").language("java").input("total", Integer.class)
                .output("order band", String.class).row("> 10", "= \"big\"").build();
        assertEquals("big", outputs.run(total -> 20).get("order band"), "an output is never bound: any name");
    }

    @Test
    void aValueAndItsExclusiveBoundAreKeptApart() {
        // not(> 5, 5) is "< 5": the merge used to drop the 5, so the rows seemed to overlap on 5
        DecisionTable decimals = DecisionTable.builder().with("U").hitPolicy(HitPolicy.UNIQUE)
                .input("x", BigDecimal.class).output("y", String.class)
                .row("not(> 5, 5)", "below").row("5", "five").build();
        assertEquals("five", decimals.run(x -> new BigDecimal("5")).get("y"));
        assertEquals("below", decimals.run(x -> new BigDecimal("4.5")).get("y"));

        assertDoesNotThrow(() -> DecisionTable.builder().with("U").hitPolicy(HitPolicy.UNIQUE)
                .input("s", String.class).output("y", String.class)
                .row("not(> \"m\", \"m\")", "before").row("\"m\"", "m").build());
        assertThrows(DecisionTableException.class, () -> DecisionTable.builder().with("U").hitPolicy(HitPolicy.UNIQUE)
                .input("x", BigDecimal.class).output("y", String.class)
                .row("not(> 5)", "upTo").row("5", "five").build(), "a real overlap is still found");
    }

    @Test
    void anExclusiveBoundAtATypesLimitMatchesNothing() {
        assertDoesNotThrow(() -> DecisionTable.builder().with("U").hitPolicy(HitPolicy.UNIQUE)
                .input("n", Integer.class).output("y", String.class)
                .row("> 2147483647", "never").row(">= 0", "any").build());
        assertDoesNotThrow(() -> DecisionTable.builder().with("U").hitPolicy(HitPolicy.UNIQUE)
                .input("n", Long.class).output("y", String.class)
                .row("< -9223372036854775808", "never").row("<= 0", "any").build());
        assertDoesNotThrow(() -> DecisionTable.builder().with("U").hitPolicy(HitPolicy.UNIQUE)
                .input("d", java.time.LocalDate.class).output("y", String.class)
                .row("> +999999999-12-31", "never").row("-", "any").build());
    }

    @Test
    void anIdCannotTakeAnotherRowsRuleName() {
        DecisionTableException e = assertThrows(DecisionTableException.class, () -> DecisionTable.builder().with("T")
                .input("n", Integer.class).output("d", String.class)
                .rowWithId("row2", null, "> 0", "pos")
                .row("<= 0", "neg")
                .build());
        assertEquals("Decision table [T]: rows 1 and 2 both run as the rule [T_row2]: give the row without an id one,"
                + " or pick an id other than row<n>.", e.getMessage());

        assertDoesNotThrow(() -> DecisionTable.builder().with("T").input("n", Integer.class).output("d", String.class)
                .rowWithId("row7", null, "> 0", "pos").row("<= 0", "neg").build(), "row7 takes no row's name here");
    }
}
