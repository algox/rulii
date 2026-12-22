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
import org.rulii.decisiontable.InputColumn;
import org.rulii.script.Script;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Every form of input cell (DMN's unary tests) against the column types a table supports: what each matches,
 * null included, and literals parsed into the column's type.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
class DecisionTableCellTest {

    enum Tier { BRONZE, SILVER, GOLD }

    DecisionTableCellTest() {
        super();
    }

    /** Whether a one-input table with the given cell matches the value. */
    private static <T> boolean matches(Class<T> type, String cell, Object value) {
        DecisionTable table = DecisionTable.builder().with("Cell")
                .input("v", type).output("hit", Boolean.class)
                .row(cell, "true")
                .build();
        Bindings bindings = Bindings.builder().standard();
        bindings.bind("v", Object.class, value);
        return table.run(RuleContext.builder().with(bindings).build()).matched();
    }

    @Test
    void anyMatchesEverythingIncludingNull() {
        for (String cell : new String[] {"-", "", "   "}) {
            assertTrue(matches(Integer.class, cell, 5), "[" + cell + "]");
            assertTrue(matches(Integer.class, cell, null), "[" + cell + "] and null");
        }
    }

    @Test
    void aLiteralIsEquality() {
        assertTrue(matches(String.class, "GOLD", "GOLD"));
        assertFalse(matches(String.class, "GOLD", "gold"), "case-sensitive");
        assertFalse(matches(String.class, "GOLD", null));
        assertTrue(matches(Integer.class, "42", 42));
        assertTrue(matches(BigDecimal.class, "1.0", new BigDecimal("1.00")), "numbers compare by value, as in DMN");
        assertTrue(matches(Integer.class, "-5", -5), "a negative number, not 'any'");
        assertTrue(matches(Boolean.class, "true", true));
        assertFalse(matches(Boolean.class, "true", false));
    }

    @Test
    void comparisons() {
        assertTrue(matches(Integer.class, "< 18", 17));
        assertFalse(matches(Integer.class, "< 18", 18));
        assertTrue(matches(Integer.class, "<= 18", 18));
        assertTrue(matches(Integer.class, "> 18", 19));
        assertFalse(matches(Integer.class, "> 18", 18));
        assertTrue(matches(Integer.class, ">=18", 18), "no space needed");
        assertFalse(matches(Integer.class, ">= 18", null), "a comparison never holds for null");
    }

    @Test
    void ranges() {
        assertTrue(matches(Integer.class, "[18..65]", 18));
        assertTrue(matches(Integer.class, "[18..65]", 65));
        assertFalse(matches(Integer.class, "[18..65)", 65));
        assertFalse(matches(Integer.class, "(18..65]", 18));
        assertTrue(matches(Integer.class, "(18..65)", 19));
        assertTrue(matches(BigDecimal.class, "[1.5..2.5]", new BigDecimal("2.5")));
        assertTrue(matches(Integer.class, "[-10..-1]", -5));
        assertFalse(matches(Integer.class, "[1..5]", null));
    }

    @Test
    void listsMatchAnyItem() {
        assertTrue(matches(String.class, "GOLD, SILVER", "SILVER"));
        assertFalse(matches(String.class, "GOLD, SILVER", "BRONZE"));
        assertTrue(matches(Integer.class, "< 10, > 90", 95));
        assertFalse(matches(Integer.class, "< 10, > 90", 50));
        assertTrue(matches(Integer.class, "[1..5], 9", 9));
        assertTrue(matches(String.class, "GOLD, null", null));
    }

    @Test
    void notNegatesAndMatchesNull() {
        assertTrue(matches(String.class, "not(US)", "CA"));
        assertFalse(matches(String.class, "not(US)", "US"));
        assertTrue(matches(String.class, "not(US)", null), "not(x) holds whenever x does not, null included");
        assertFalse(matches(String.class, "not(US, CA)", "CA"));
        assertTrue(matches(Integer.class, "not([1..5])", 6));
        assertFalse(matches(String.class, "not(null)", null));
        assertTrue(matches(String.class, "not(null)", "x"));
    }

    @Test
    void nullMatchesOnlyNull() {
        assertTrue(matches(String.class, "null", null));
        assertFalse(matches(String.class, "null", "null"));
        assertTrue(matches(String.class, "\"null\"", "null"), "quoted, it is the text null");
    }

    @Test
    void quotesHoldCommasAndOperators() {
        assertTrue(matches(String.class, "\"Smith, John\"", "Smith, John"));
        assertTrue(matches(String.class, "\"Smith, John\", Doe", "Doe"));
        assertTrue(matches(String.class, "\">= 5\"", ">= 5"));
        assertTrue(matches(String.class, "\"-\"", "-"), "quoted, a dash is text");
        assertTrue(matches(String.class, "\"say \\\"hi\\\"\"", "say \"hi\""));
    }

    @Test
    void enumsByName() {
        assertTrue(matches(Tier.class, "GOLD", Tier.GOLD));
        assertTrue(matches(Tier.class, "GOLD", "GOLD"), "text is converted to the enum");
        assertTrue(matches(Tier.class, ">= SILVER", Tier.GOLD), "enums are ordered by declaration");
        assertFalse(matches(Tier.class, ">= SILVER", Tier.BRONZE));
    }

    @Test
    void datesTimesAndDurations() {
        assertTrue(matches(LocalDate.class, "[2026-01-01..2026-12-31]", LocalDate.of(2026, 6, 1)));
        assertFalse(matches(LocalDate.class, "< 2026-01-01", LocalDate.of(2026, 1, 1)));
        assertTrue(matches(LocalDate.class, "2026-01-31", "2026-01-31"));
        assertTrue(matches(LocalDateTime.class, ">= 2026-01-01T08:00", LocalDateTime.of(2026, 1, 1, 9, 0)));
        assertTrue(matches(LocalTime.class, "[09:00..17:00)", LocalTime.of(12, 30)));
        assertFalse(matches(LocalTime.class, "[09:00..17:00)", LocalTime.of(17, 0)));
        assertTrue(matches(Duration.class, "> PT15M", Duration.ofMinutes(20)));
    }

    @Test
    void scriptCells() {
        DecisionTable table = DecisionTable.builder().with("Script").language("jakarta-el")
                .input("total", Integer.class).input("limit", Integer.class).output("over", Boolean.class)
                .row("= ${total > limit}", "-", "true")
                .build();
        assertTrue(table.run(total -> 10, limit -> 5).matched());
        assertFalse(table.run(total -> 1, limit -> 5).matched());
    }

    @Test
    void outputLiteralsAreParsedIntoTheColumnsType() {
        DecisionTable table = DecisionTable.builder().with("Out")
                .input("k", String.class)
                .output("amount", BigDecimal.class)
                .output("when", LocalDate.class)
                .output("tier", Tier.class)
                .output("label", String.class)
                .output("nothing", Integer.class)
                .row("-", "12.50", "2026-03-01", "GOLD", "\"Gold, VIP\"", "")
                .build();
        var decision = table.run(k -> "x");
        assertEquals(new BigDecimal("12.50"), decision.get("amount"));
        assertEquals(LocalDate.of(2026, 3, 1), decision.get("when"));
        assertEquals(Tier.GOLD, decision.get("tier"));
        assertEquals("Gold, VIP", decision.get("label"));
        Object nothing = decision.get("nothing");
        org.junit.jupiter.api.Assertions.assertNull(nothing, "an empty output cell is null");
    }

    @Test
    void javaOutputScriptsReturnAValue() {
        // Janino compiles a script with no return type as an action; an output cell must give a value
        DecisionTable table = DecisionTable.builder().with("JavaOutputs")
                .language("java")
                .input("total", BigDecimal.class)
                .output("discount", BigDecimal.class, "= ctx.total.compareTo(java.math.BigDecimal.ZERO) > 0 ? 0.01 : 0.0")
                .output("label", String.class)
                .row(">= 100", "= 0.5", "= \"big \" + ctx.total")
                .build();

        Decision big = table.run(total -> new BigDecimal("150"));
        assertEquals(0, new BigDecimal("0.5").compareTo((BigDecimal) big.get("discount")), "a double converted to the column type");
        assertEquals("big 150", big.get("label"));

        Decision small = table.run(total -> new BigDecimal("50"));
        assertEquals(0, new BigDecimal("0.01").compareTo((BigDecimal) small.get("discount")), "the default script ran in Java too");
    }

    @Test
    void javaInputExprsGiveAValue() {
        // An input's expr is a value, as a function's script: Janino returns its last expression
        DecisionTable table = DecisionTable.builder().with("JavaExprs")
                .language("java")
                .input(InputColumn.of("doubled", Integer.class).expr("ctx.amount * 2"))
                .input(InputColumn.of("tripled", Integer.class).expr("return ctx.amount * 3;"))
                .output("band", String.class)
                .row(">= 10", ">= 15", "big")
                .row("-", "-", "small")
                .build();

        assertEquals("big", table.run(amount -> 5).get("band"));
        assertEquals("small", table.run(amount -> 4).get("band"));
    }

    @Test
    void javaScriptsGivenToATableReturnAValue() {
        // Scripts built by hand carry no return type: the table sets it, as Condition and Function builders do
        Script<?> expr = Script.builder().build("java", "ctx.amount * 2");
        Script<?> test = Script.builder().build("java", "ctx.amount > 1");
        Script<?> value = Script.builder().build("java", "\"over \" + ctx.amount");
        DecisionTable table = DecisionTable.builder().with("JavaGiven")
                .language("java")
                .input(InputColumn.of("doubled", Integer.class).expr(expr))
                .input("amount", Integer.class)
                .output("label", String.class)
                .row(">= 4", test, value)
                .build();

        assertEquals("over 3", table.run(amount -> 3).get("label"));
        assertFalse(table.run(amount -> 1).matched());
    }

}
