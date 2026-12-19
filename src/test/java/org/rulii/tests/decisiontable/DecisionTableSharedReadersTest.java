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
import org.rulii.convert.ConverterRegistry;
import org.rulii.decisiontable.CellTest;
import org.rulii.decisiontable.CellValue;
import org.rulii.decisiontable.DecisionTable;
import org.rulii.decisiontable.TableText;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The public readers decision tables share with other tools ({@link TableText}, {@link CellTest},
 * {@link CellValue}): they read text exactly as a decision table does, errors included.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
class DecisionTableSharedReadersTest {

    enum Tier { BRONZE, SILVER, GOLD }

    private static final ConverterRegistry REGISTRY = RuleContext.builder().build().getConverterRegistry();

    DecisionTableSharedReadersTest() {
        super();
    }

    // ---- TableText

    @Test
    void pipeGridWithTitleSeparatorEscapesAndLines() {
        TableText table = TableText.pipes("""
                # Pricing
                Some notes.

                | scenario | tier | note       |
                |----------|:----:|------------|
                | bulk     | GOLD | a \\| b    |
                | single   | BRONZE |
                """, "pricing.md", 1);
        assertEquals("pricing.md", table.getSource());
        assertEquals(new TableText.Row(4, List.of("scenario", "tier", "note")), table.getHeader());
        assertEquals(2, table.getRows().size(), "the separator row is skipped");
        assertEquals(new TableText.Row(6, List.of("bulk", "GOLD", "a | b")), table.getRows().get(0));
        assertEquals(List.of("single", "BRONZE"), table.getRows().get(1).cells(), "the caller checks the cell count");
        assertEquals(7, table.getRows().get(1).line());
    }

    @Test
    void csvWithQuotesSemicolonsAndBom() {
        TableText table = TableText.csv("\uFEFFscenario;tier;note\n\"bulk; gold\";GOLD;\"say \"\"hi\"\"\"\n\nsmall;BRONZE;\n", "p.csv", 1);
        assertEquals(List.of("scenario", "tier", "note"), table.getHeader().cells());
        assertEquals(List.of("bulk; gold", "GOLD", "say \"hi\""), table.getRows().get(0).cells());
        assertEquals(new TableText.Row(4, List.of("small", "BRONZE", "")), table.getRows().get(1), "the blank line is skipped");
    }

    @Test
    void firstLineOffsetsEveryLine() {
        TableText table = TableText.pipes("| a |\n| 1 |", null, 10);
        assertEquals(10, table.getHeader().line());
        assertEquals(11, table.getRows().get(0).line());
        assertNull(table.getSource());
    }

    @Test
    void errorsNameTheSourceAndLine() {
        IllegalArgumentException cut = assertThrows(IllegalArgumentException.class,
                () -> TableText.pipes("| a |\n| 1 |\n\n| 2 |", "cut.md", 1));
        assertEquals("[cut.md:4] the table is interrupted before this line; a table is one run of lines starting with |", cut.getMessage());
        assertEquals("[line 1] no table found: no line starts with |",
                assertThrows(IllegalArgumentException.class, () -> TableText.pipes("no table")).getMessage());
        assertEquals("[q.csv:2] a quoted field is not closed",
                assertThrows(IllegalArgumentException.class, () -> TableText.csv("a,b\n\"open,1", "q.csv", 1)).getMessage());
        assertEquals("[line 1] the file is empty", assertThrows(IllegalArgumentException.class, () -> TableText.csv("")).getMessage());
    }

    @Test
    void whereFormatsAPlaceAsTheReadersDo() {
        assertEquals("[p.md:3] ", TableText.pipes("| a |", "p.md", 1).where(3));
        assertEquals("[line 3] ", TableText.pipes("| a |").where(3));
    }

    @Test
    void rowsAreUnmodifiable() {
        TableText table = TableText.pipes("| a |\n| 1 |");
        assertThrows(UnsupportedOperationException.class, () -> table.getRows().clear());
        assertThrows(UnsupportedOperationException.class, () -> table.getHeader().cells().clear());
    }

    @Test
    void sameRowsAsADecisionTableReadsFromTheSameText() {
        String grid = """
                | tier   | total  | discount |
                |--------|--------|----------|
                | GOLD   | -      | 0.10     |
                | SILVER | >= 500 | 0.05     |
                """;
        DecisionTable table = DecisionTable.builder().with("T")
                .input("tier", String.class).input("total", BigDecimal.class).output("discount", BigDecimal.class)
                .rows(grid).build();
        TableText text = TableText.pipes(grid);
        assertEquals(table.getRules().size(), text.getRows().size());
    }

    // ---- CellTest

    /** Whether a one-input decision table with the given cell matches the value. */
    private static boolean tableMatches(Class<?> type, String cell, Object value) {
        DecisionTable table = DecisionTable.builder().with("Cell")
                .input("v", type).output("hit", Boolean.class)
                .row(cell, "true")
                .build();
        Bindings bindings = Bindings.builder().standard();
        bindings.bind("v", Object.class, value);
        return table.run(RuleContext.builder().with(bindings).build()).matched();
    }

    private static boolean cell(Class<?> type, String cell, Object value) {
        return CellTest.parse(cell, type, null, REGISTRY).test(value, null);
    }

    @Test
    void everyCellFormAnswersAsTheDecisionTableDoes() {
        Object[][] cases = {
                {Integer.class, "-", 5}, {Integer.class, "", null}, {Integer.class, "5", 5}, {Integer.class, "5", 6},
                {Integer.class, "5", null}, {Integer.class, "< 5", 4}, {Integer.class, "<= 5", 5}, {Integer.class, "> 5", 5},
                {Integer.class, ">= 5", 5}, {Integer.class, "[1..5]", 5}, {Integer.class, "[1..5)", 5},
                {Integer.class, "(1..5]", 1}, {Integer.class, "1, 3, [7..9]", 8}, {Integer.class, "1, 3", 2},
                {Integer.class, "not(1, 2)", 3}, {Integer.class, "not(1, 2)", 2}, {Integer.class, "null", null},
                {Integer.class, "null", 0}, {Integer.class, "not(null)", 1},
                {BigDecimal.class, "0.10", new BigDecimal("0.1")}, {BigDecimal.class, "[0.01..0.03]", new BigDecimal("0.02")},
                {String.class, "GOLD, SILVER", "SILVER"}, {String.class, "\"a, b\"", "a, b"}, {String.class, "\"a, b\"", "a"},
                {Tier.class, "GOLD", Tier.GOLD}, {Tier.class, "not(BRONZE)", Tier.SILVER},
                {LocalDate.class, ">= 2026-01-01", LocalDate.of(2026, 6, 1)}, {LocalDate.class, "< 2026-01-01", LocalDate.of(2026, 6, 1)},
        };
        for (Object[] c : cases) {
            Class<?> type = (Class<?>) c[0];
            String text = (String) c[1];
            assertEquals(tableMatches(type, text, c[2]), cell(type, text, c[2]), type.getSimpleName() + " [" + text + "] with " + c[2]);
        }
    }

    @Test
    void theValueIsConvertedToTheCellsTypeFirst() {
        assertTrue(cell(BigDecimal.class, "0.5", 0.5d), "a double read as a BigDecimal");
        assertTrue(cell(Integer.class, "> 4", "5"), "text read as an Integer");
        assertTrue(cell(Long.class, "7", 7), "an int widened to a Long");
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> cell(Integer.class, "5", "five"));
        assertEquals("[five] is not a Integer", e.getMessage());
    }

    @Test
    void anyValuePassesWithoutConverting() {
        assertTrue(cell(Integer.class, "-", "not a number"));
        assertTrue(cell(Integer.class, null, new Object()));
    }

    @Test
    void scriptCellsRunOverTheContext() {
        CellTest test = CellTest.parse("= ${total > limit}", Integer.class, "jakarta-el", REGISTRY);
        assertTrue(test.isScript());
        assertTrue(test.test("ignored", RuleContext.builder().with(total -> 10, limit -> 5).build()), "the value is not converted for a script");
        assertFalse(test.test(null, RuleContext.builder().with(total -> 1, limit -> 5).build()));
        assertEquals("a script cell (= ...) cannot be part of a list or not()",
                message(() -> CellTest.parse("not(= ${total > limit})", Integer.class, "jakarta-el", REGISTRY)), "as in a decision table");
        assertFalse(CellTest.parse(">= 5", Integer.class, null, REGISTRY).isScript());
    }

    @Test
    void aScriptThatIsNotABooleanFails() {
        CellTest test = CellTest.parse("= ${total}", Integer.class, "jakarta-el", REGISTRY);
        assertThrows(RuntimeException.class, () -> test.test(1, RuleContext.builder().with(total -> 10).build()));
    }

    @Test
    void cellMistakesAreTheDecisionTablesMessages() {
        assertTrue(message(() -> CellTest.parse("!= 5", Integer.class, null, REGISTRY)).endsWith("[!= 5] is not a test; write not(5)"));
        assertTrue(message(() -> CellTest.parse("[1,5]", Integer.class, null, REGISTRY)).contains("is not a range; write [low..high]"));
        assertTrue(message(() -> CellTest.parse("1,,2", Integer.class, null, REGISTRY)).endsWith("a list has an empty item"));
        assertEquals("[ten] is not a Integer", message(() -> CellTest.parse("ten", Integer.class, null, REGISTRY)));
        assertEquals("the script after = is empty", message(() -> CellTest.parse("=  ", Integer.class, null, REGISTRY)));
    }

    @Test
    void cellTestKeepsWhatItWasGiven() {
        CellTest test = CellTest.parse(">= 5", Integer.class, null, REGISTRY);
        assertEquals(">= 5", test.getText());
        assertEquals(Integer.class, test.getType());
        assertEquals(">= 5", test.toString());
        assertThrows(IllegalArgumentException.class, () -> CellTest.parse("1", null, null, REGISTRY));
        assertThrows(IllegalArgumentException.class, () -> CellTest.parse("1", Integer.class, null, null));
    }

    // ---- CellValue

    @Test
    void literalsAreReadIntoTheType() {
        assertEquals(new BigDecimal("12.50"), CellValue.parse("12.50", BigDecimal.class, null, REGISTRY).value(null));
        assertEquals(LocalDate.of(2026, 3, 1), CellValue.parse("2026-03-01", LocalDate.class, null, REGISTRY).value(null));
        assertEquals(Tier.GOLD, CellValue.parse("GOLD", Tier.class, null, REGISTRY).value(null));
        assertEquals("Gold, VIP", CellValue.parse("\"Gold, VIP\"", String.class, null, REGISTRY).value(null));
        assertEquals("=x@y", CellValue.parse("\"=x@y\"", String.class, null, REGISTRY).value(null), "a quoted = is text");
        assertEquals(30, CellValue.parse(" 30 ", Integer.class, null, REGISTRY).value(null));
    }

    @Test
    void emptyIsNullAndTheTextNullIsNotSpecial() {
        assertNull(CellValue.parse("", Integer.class, null, REGISTRY).value(null));
        assertNull(CellValue.parse(null, Integer.class, null, REGISTRY).value(null));
        assertEquals("null", CellValue.parse("null", String.class, null, REGISTRY).value(null), "as in a decision table output");
    }

    @Test
    void scriptsRunEachTimeAndAreConverted() {
        CellValue value = CellValue.parse("= \"big \" + ctx.total", String.class, "java", REGISTRY);
        assertTrue(value.isScript());
        assertEquals("big 150", value.value(RuleContext.builder().with(total -> new BigDecimal("150")).build()));
        assertEquals("big 7", value.value(RuleContext.builder().with(total -> new BigDecimal("7")).build()), "run again, not kept");

        CellValue converted = CellValue.parse("= 0.5", BigDecimal.class, "java", REGISTRY);
        assertEquals(0, new BigDecimal("0.5").compareTo((BigDecimal) converted.value(RuleContext.builder().build())),
                "a double converted to the cell's type");
        assertFalse(CellValue.parse("1", Integer.class, null, REGISTRY).isScript());
    }

    @Test
    void valueMistakesAreTheDecisionTablesMessages() {
        assertEquals("[ten] is not a Integer", message(() -> CellValue.parse("ten", Integer.class, null, REGISTRY)));
        assertEquals("[PLATINUM] is not a Tier", message(() -> CellValue.parse("PLATINUM", Tier.class, null, REGISTRY)));
        CellValue value = CellValue.parse("= \"x\"", Integer.class, "java", REGISTRY);
        assertThrows(IllegalArgumentException.class, () -> value.value(RuleContext.builder().build()), "a script result that is no Integer");
    }

    @Test
    void cellValueKeepsWhatItWasGiven() {
        CellValue value = CellValue.parse("12", Integer.class, null, REGISTRY);
        assertEquals("12", value.getText());
        assertEquals(Integer.class, value.getType());
        assertEquals("12", value.toString());
        assertEquals("", CellValue.parse(null, Integer.class, null, REGISTRY).toString());
    }

    private static String message(Runnable work) {
        return assertThrows(IllegalArgumentException.class, work::run).getMessage();
    }
}
