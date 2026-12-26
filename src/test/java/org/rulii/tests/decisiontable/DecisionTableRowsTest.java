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
import org.rulii.decisiontable.CellSource;
import org.rulii.decisiontable.Decision;
import org.rulii.decisiontable.DecisionRow;
import org.rulii.decisiontable.DecisionTable;
import org.rulii.decisiontable.DecisionTableBuilder;
import org.rulii.decisiontable.DecisionTableException;
import org.rulii.decisiontable.InputColumn;
import org.rulii.model.ExpressionInfo;
import org.rulii.model.SourceDefinition;
import org.rulii.model.condition.Condition;
import org.rulii.script.Script;
import org.rulii.script.ScriptProcessorManager;

import java.io.StringReader;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Rows given as a pipe grid or CSV, inline and from files: headers in any order, ids and descriptions,
 * Markdown separators, escaped pipes, quoted CSV fields, Excel's semicolons and byte order mark, and the source
 * and line each row records.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
class DecisionTableRowsTest {

    DecisionTableRowsTest() {
        super();
    }

    private static DecisionTableBuilder shipping() {
        return DecisionTable.builder().with("Shipping")
                .input("tier", String.class)
                .input("total", BigDecimal.class)
                .output("discount", BigDecimal.class)
                .output("reason", String.class);
    }

    private static Decision run(DecisionTable table, String tier, String total) {
        return table.run(tier1 -> tier, total1 -> new BigDecimal(total));
    }

    @Test
    void aMarkdownFileFromTheClasspath() {
        DecisionTable table = shipping().rowsFrom("classpath:decisiontable/shipping.md").build();

        assertEquals(3, table.getRows().size());
        DecisionRow first = table.getRows().get(0);
        assertEquals("goldLarge", first.getId());
        assertEquals("Shipping_goldLarge", first.getRuleName());
        assertEquals("classpath:decisiontable/shipping.md", first.getSourceName());
        assertEquals(7, first.getLine(), "the header is on line 5 and the separator on 6");
        SourceDefinition source = table.getRule(0).getDefinition().getSource();
        assertEquals("classpath:decisiontable/shipping.md", source.getFileName());
        assertEquals(7, source.getLineNumber());

        Decision decision = table.run(tier -> "GOLD", total -> new BigDecimal("250"));
        assertEquals(new BigDecimal("0.10"), decision.get("discount"));
        assertEquals("Shipping_gold", decision.getMatch().getRuleName());
    }

    @Test
    void aCsvFileWithQuotesAndADescriptionColumn() {
        DecisionTable table = shipping().rowsFrom("classpath:decisiontable/shipping.csv").build();

        assertEquals(3, table.getRows().size());
        assertEquals("big gold orders", table.getRows().get(0).getDescription());
        assertEquals("big gold orders", table.getRule(0).getDescription());
        assertNull(table.getRows().get(1).getDescription(), "an empty description is none");
        assertEquals("Gold, large order", table.run(tier -> "GOLD", total -> new BigDecimal("2000")).get("reason"));
        Decision small = table.run(tier -> "SILVER", total -> new BigDecimal("50"));
        assertEquals("Small \"starter\" order", small.get("reason"));
        assertEquals(4, table.getRows().get(2).getLine(), "CSV rows keep their lines too");
    }

    @Test
    void anExcelCsvWithSemicolonsAndAByteOrderMark() {
        DecisionTable table = shipping().rowsFrom("classpath:decisiontable/shipping-semicolon.csv").build();
        assertEquals(2, table.getRows().size());
        assertEquals("Silver", table.run(tier -> "SILVER", total -> BigDecimal.ONE).get("reason"));
        assertEquals(new BigDecimal("0.20"), table.run(tier -> "GOLD", total -> new BigDecimal("1000")).get("discount"));
    }

    @Test
    void aFileFromAPathAndAReader() throws Exception {
        Path file = Files.createTempFile("rulii-table", ".md");
        try {
            Files.writeString(file, "| total | tier | reason | discount |\n| - | GOLD | g | 0.1 |\n");
            DecisionTable fromPath = shipping().rowsFrom(file).build();
            assertEquals("g", fromPath.run(tier -> "GOLD", total -> BigDecimal.ONE).get("reason"), "header columns in any order");
            DecisionTable fromString = shipping().rowsFrom(file.toString()).build();
            assertEquals(1, fromString.getRows().size());
        } finally {
            Files.deleteIfExists(file);
        }

        DecisionTable fromReader = shipping().rows(new StringReader("tier,total,discount,reason\nGOLD,-,0.1,r\n"), "rows.csv").build();
        assertEquals("r", fromReader.run(tier -> "GOLD", total -> BigDecimal.ONE).get("reason"));
    }

    @Test
    void escapedPipesAndTrailingPipes() {
        DecisionTable table = shipping().rows("""
                | tier | total | discount | reason
                | GOLD | -     | 0.1      | gold \\| vip
                | SILVER | -   | 0.05     |   |
                """).build();
        assertEquals("gold | vip", table.run(tier -> "GOLD", total -> BigDecimal.ONE).get("reason"),
                "the header has no closing pipe; the first row's last cell holds an escaped one");
        assertNull(table.run(tier -> "SILVER", total -> BigDecimal.ONE).get("reason"), "an empty last cell, then the closing pipe");
    }

    @Test
    void rowsInJavaAndAsTextKeepTheirOrder() {
        DecisionTable table = shipping()
                .row("GOLD", "-", "0.3", "java first")
                .rows("| tier | total | discount | reason |\n| GOLD | - | 0.2 | grid second |")
                .build();
        assertEquals(List.of("Shipping_row1", "Shipping_row2"), table.getRows().stream().map(DecisionRow::getRuleName).toList());
        assertEquals("java first", table.run(tier -> "GOLD", total -> BigDecimal.ONE).get("reason"));
    }

    @Test
    void aTableCutInTwoIsAnError() {
        DecisionTableException e = assertThrows(DecisionTableException.class, () -> shipping().rows("""
                | tier | total | discount | reason |
                | GOLD | -     | 0.1      | a      |

                | SILVER | -   | 0.05     | b      |
                """, "cut.md", 1).build());
        assertEquals("Decision table [Shipping] [cut.md:4] the table is interrupted before this line;"
                + " a table is one run of lines starting with |", e.getMessage());
    }

    @Test
    void textWithoutATableIsAnError() {
        DecisionTableException e = assertThrows(DecisionTableException.class, () -> shipping().rows("no table here").build());
        assertTrue(e.getMessage().endsWith("no table found: no line starts with |"), e.getMessage());
    }

    @Test
    void aMissingFileIsAnError() {
        DecisionTableException e = assertThrows(DecisionTableException.class,
                () -> shipping().rowsFrom("classpath:decisiontable/nope.md"));
        assertEquals("Decision table [Shipping]: no rows file at [classpath:decisiontable/nope.md].", e.getMessage());
    }

    @Test
    void anUnclosedCsvQuoteIsAnError() {
        DecisionTableException e = assertThrows(DecisionTableException.class,
                () -> shipping().rows(new StringReader("tier,total,discount,reason\nGOLD,-,0.1,\"open\n"), "bad.csv").build());
        assertTrue(e.getMessage().contains("[bad.csv:2] a quoted field is not closed"), e.getMessage());
    }

    /** Stands in for a property lookup: ${name} or ${name:default}, from a fixed map. */
    private static String placeholders(String text) {
        Map<String, String> properties = Map.of("gold.discount", "0.25", "gold.tier", "GOLD");
        Matcher m = Pattern.compile("\\$\\{([^}:]+)(?::([^}]*))?}").matcher(text);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            String value = properties.get(m.group(1));
            if (value == null) value = m.group(2);
            if (value == null) throw new IllegalArgumentException("Could not resolve placeholder '" + m.group(1) + "'");
            m.appendReplacement(out, Matcher.quoteReplacement(value));
        }
        return m.appendTail(out).toString();
    }

    @Test
    void theCellResolverRewritesLiteralCellsAndDefaults() {
        DecisionTable table = DecisionTable.builder().with("Shipping")
                .input("tier", String.class)
                .input("total", BigDecimal.class)
                .output("discount", BigDecimal.class, "${none.discount:0.01}")
                .output("reason", String.class)
                .cellResolver(DecisionTableRowsTest::placeholders)
                .rows("""
                        | tier          | total    | discount            | reason |
                        | ${gold.tier}  | >= ${big:100} | ${gold.discount}    | gold   |
                        """)
                .build();

        Decision gold = table.run(tier -> "GOLD", total -> new BigDecimal("150"));
        assertEquals(new BigDecimal("0.25"), gold.get("discount"));
        assertEquals(List.of("GOLD", ">= 100"), table.getRows().get(0).getInputCells(), "the row keeps the resolved text");
        assertEquals("tier: GOLD, total: >= 100 -> discount: 0.25, reason: gold", table.getRule(0).getDescription());

        Decision none = table.run(tier -> "SILVER", total -> new BigDecimal("150"));
        assertEquals(new BigDecimal("0.01"), none.get("discount"), "the default went through the resolver");
    }

    @Test
    void sourcesHoldTheCellsAsWritten() {
        UnaryOperator<String> resolver = DecisionTableRowsTest::placeholders;
        ScriptProcessorManager.getInstance().setScriptTextResolver(resolver);
        DecisionTable table;

        try {
            table = DecisionTable.builder().with("Shipping")
                    .language("java")
                    .input("tier", String.class)
                    .input(InputColumn.of("total", BigDecimal.class).expr("ctx.price * ${rate:2}"))
                    .output("discount", BigDecimal.class, "${none.discount:0.01}")
                    .output("reason", String.class)
                    .cellResolver(resolver)
                    .row("${gold.tier}", ">= ${big:100}", "= ${gold.discount}", null)
                    .row(null, Condition.builder().with((BigDecimal total) -> total.signum() > 0).build(),
                            Script.builder().build("java", "${gold.discount}"), "any")
                    .build();
        } finally {
            ScriptProcessorManager.getInstance().clearScriptTextResolver(resolver);
        }

        DecisionRow first = table.getRows().get(0);
        assertEquals(List.of("GOLD", ">= 100"), first.getInputCells());
        assertEquals(new CellSource("${gold.tier}", "GOLD", null), first.getInputSources().get(0));
        assertEquals(new CellSource(">= ${big:100}", ">= 100", null), first.getInputSources().get(1));
        assertEquals(new CellSource("", "", null), first.getOutputSources().get(1));

        CellSource script = first.getOutputSources().get(0);
        assertEquals("= ${gold.discount}", script.written());
        assertEquals("= 0.25", script.resolved());
        assertEquals(ExpressionInfo.script("java", "${gold.discount}", "0.25"), script.expression());

        assertEquals("= ${gold.discount}", first.getOutputCells().get(0), "the text of a script cell stays as it was");
        assertEquals("tier: GOLD, total: >= 100 -> discount: = ${gold.discount}, reason: ", table.getRule(0).getDescription());

        DecisionRow second = table.getRows().get(1);
        assertEquals(new CellSource("", "", null), second.getInputSources().get(0));
        assertEquals(ExpressionInfo.Kind.COMPILED, second.getInputSources().get(1).expression().kind());
        assertEquals("= ${gold.discount}", second.getOutputSources().get(0).written());

        assertNull(table.getInputExpression("tier"));
        assertEquals(ExpressionInfo.script("java", "ctx.price * ${rate:2}", "ctx.price * 2"), table.getInputExpression("total"));
        assertEquals(new CellSource("${none.discount:0.01}", "0.01", null), table.getDefaultSource("discount"));
        assertNull(table.getDefaultSource("reason"));
    }

    @Test
    void theCellResolverLeavesScriptCellsAlone() {
        List<String> seen = new ArrayList<>();
        DecisionTable table = shipping()
                .language("jakarta-el")
                .cellResolver(text -> { seen.add(text.strip()); return text; })
                .row("GOLD", "-", "= ${0.5}", "gold")
                .build();

        assertEquals(List.of("GOLD", "-", "gold"), seen, "the script cell [= ${0.5}] is not passed to the resolver");
        assertEquals(new BigDecimal("0.5"), new BigDecimal(table.run(tier -> "GOLD", total -> BigDecimal.ONE).get("discount").toString()));
    }

    @Test
    void aCellTheResolverCannotResolveNamesTheCell() {
        DecisionTableException e = assertThrows(DecisionTableException.class, () -> shipping()
                .cellResolver(DecisionTableRowsTest::placeholders)
                .rows("| tier | total | discount | reason |\n| GOLD | - | ${missing} | x |\n", "rates.md", 1)
                .build());
        assertEquals("Decision table [Shipping] row 1 [rates.md:2] column [discount] cell [${missing}]: "
                + "Could not resolve placeholder 'missing'", e.getMessage());
    }

    @Test
    void withoutACellResolverPlaceholdersAreReadAsWritten() {
        DecisionTableException e = assertThrows(DecisionTableException.class, () -> shipping()
                .row("GOLD", "-", "${gold.discount}", "x").build());
        assertTrue(e.getMessage().contains("column [discount] cell [${gold.discount}]"), e.getMessage());
    }


    @Test
    void aRowsReaderThatFailsGivesADecisionTableException() {
        java.io.Reader broken = new java.io.Reader() {
            @Override
            public int read(char[] buffer, int offset, int length) throws java.io.IOException {
                throw new java.io.IOException("disk gone");
            }

            @Override
            public void close() {
            }
        };
        DecisionTableBuilder builder = DecisionTable.builder().with("T");
        DecisionTableException e = assertThrows(DecisionTableException.class, () -> builder.rows(broken, "broken.csv"));
        assertEquals("Decision table [T]: cannot read the rows [broken.csv].", e.getMessage());
        assertEquals("disk gone", e.getCause().getMessage());
    }

    @Test
    void aRowOfLoneDashesIsARowNotTheSeparator() {
        DecisionTable table = DecisionTable.builder().with("Dashes").hitPolicy(org.rulii.decisiontable.HitPolicy.COLLECT)
                .input("tier", String.class).output("tag", String.class)
                .rows("""
                        | tier | tag |
                        | -    | -   |
                        | GOLD | vip |
                        """)
                .build();
        assertEquals(2, table.getRows().size(), "the first data row is all '-': a row matching anything");

        for (String separator : List.of("|---|:---:|", "| --- | --- |", "|:---|---:|")) {
            DecisionTable withSeparator = DecisionTable.builder().with("Sep").input("tier", String.class)
                    .output("tag", String.class)
                    .rows("| tier | tag |\n" + separator + "\n| GOLD | vip |\n").build();
            assertEquals(1, withSeparator.getRows().size(), separator + " is a separator");
        }
    }
}
