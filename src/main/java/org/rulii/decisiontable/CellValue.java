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
 * One cell that gives a value, read exactly as a decision table reads an output cell. For tools that take cells
 * in the same form, such as the inputs of test scenarios.
 * <p>The cell is a literal, read into the type when the cell is parsed (written in double quotes when it holds a
 * comma or a pipe or starts with {@code =}, with {@code \"} for a quote inside), {@code = script} (run each time
 * the value is asked for, its result converted to the type), or empty (null). As in a decision table, the text
 * {@code null} is not special: read as a {@code String} it is the text "null".</p>
 *
 * @author Max Arulananthan
 * @since 2.4
 */
public interface CellValue {

    /**
     * Returns the cell's value.
     *
     * @param ruleContext the context a script cell runs in; may be null when the cell holds no script.
     * @return the literal, or the script's result converted to the cell's type; null for an empty cell.
     * @throws IllegalArgumentException when a script's result cannot be converted to the cell's type.
     */
    Object value(RuleContext ruleContext);

    /** @return whether the cell holds a script. */
    boolean isScript();

    /** @return the cell as written. */
    String getText();

    /** @return the type of the cell's value. */
    Class<?> getType();

    /**
     * Reads a cell.
     *
     * @param cell     the cell's text; null or empty is null.
     * @param type     the type the value is read or converted into; must not be null.
     * @param language the language of a {@code = script} cell; null for the default script language.
     * @param registry the converters that read literals and convert script results; must not be null.
     * @return the value.
     * @throws IllegalArgumentException naming what is wrong with the cell.
     */
    static CellValue parse(String cell, Class<?> type, String language, ConverterRegistry registry) {
        Assert.notNull(type, "type cannot be null.");
        Assert.notNull(registry, "registry cannot be null.");
        OutputValue value = new CellParser(registry, language).output(cell, OutputColumn.of("cell", type));
        return new ParsedCellValue(cell, type, registry, value);
    }
}
