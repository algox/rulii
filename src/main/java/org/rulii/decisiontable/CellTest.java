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
package org.rulii.decisiontable;

import org.rulii.context.RuleContext;
import org.rulii.convert.ConverterRegistry;
import org.rulii.lib.spring.util.Assert;

/**
 * One cell that tests a value, read exactly as a decision table reads an input cell. For tools that take cells in
 * the same form, such as the expectations of test scenarios.
 * <p>The cell is DMN's unary tests: {@code -} or empty (any value), a literal (equality), {@code < <= > >=} and a
 * literal, a range ({@code [1..5]}, {@code (1..5)}, {@code [1..5)}, {@code (1..5]}), a comma list of those (any
 * one), {@code not(...)} round any of them, {@code null}, or {@code = script} (the script's Boolean result
 * decides). A literal holding a comma or text that would read as an operator is written in double quotes, with
 * {@code \"} for a quote inside (in a pipe grid a pipe is written {@code \|}, inside quotes too). Literals are read into the type when the cell is parsed; equality and order
 * are a table's: {@code compareTo} for comparable values of one class (so {@code 0.10} equals {@code 0.1}), else
 * {@code equals}.</p>
 *
 * @author Max Arulananthan
 * @since 2.4
 */
public interface CellTest {

    /**
     * Tests a value. The value is first converted to the cell's type, as a decision table converts its inputs;
     * a script cell runs over the given context and ignores the value (it reads what it needs by name), and an
     * any-value cell ({@code -} or empty) passes every value without converting it.
     *
     * @param value       the value to test; may be null.
     * @param ruleContext the context script cells run in; may be null when the cell holds no script.
     * @return whether the value passes the test.
     * @throws IllegalArgumentException when the value cannot be converted to the cell's type.
     * @throws RuntimeException         when a script cell fails or does not return true or false (as in a decision
     *                                  table: the script's own exception, or an {@link IllegalStateException}).
     */
    boolean test(Object value, RuleContext ruleContext);

    /** @return whether the cell is a script ({@code = ...}; a script is always the whole cell). */
    boolean isScript();

    /** @return the cell as written. */
    String getText();

    /** @return the type the cell's literals were read into. */
    Class<?> getType();

    /**
     * Reads a cell.
     *
     * @param cell     the cell's text; null or empty is any value.
     * @param type     the type literals are read into; must not be null.
     * @param language the language of a {@code = script} cell; null for the default script language.
     * @param registry the converters that read literals and convert tested values; must not be null.
     * @return the test.
     * @throws IllegalArgumentException naming what is wrong with the cell.
     */
    static CellTest parse(String cell, Class<?> type, String language, ConverterRegistry registry) {
        Assert.notNull(type, "type cannot be null.");
        Assert.notNull(registry, "registry cannot be null.");
        InputTest test = new CellParser(registry, language).input(cell, InputColumn.of("cell", type));
        return new ParsedCellTest(cell, type, registry, test);
    }
}

