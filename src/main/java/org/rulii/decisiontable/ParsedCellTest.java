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

/**
 * A {@link CellTest} over a decision table's own input test.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
final class ParsedCellTest implements CellTest {

    private final String text;
    private final Class<?> type;
    private final ConverterRegistry registry;
    private final InputTest inputTest;

    ParsedCellTest(String text, Class<?> type, ConverterRegistry registry, InputTest inputTest) {
        super();
        this.text = text;
        this.type = type;
        this.registry = registry;
        this.inputTest = inputTest;
    }

    @Override
    public boolean test(Object value, RuleContext ruleContext) {
        // nothing to convert for a test that does not look at the value
        if (inputTest instanceof InputTest.Any) return true;
        if (inputTest instanceof InputTest.ScriptTest) return inputTest.test(value, ruleContext);
        return inputTest.test(Values.coerce(value, type, registry), ruleContext);
    }

    @Override
    public boolean isScript() {
        return !inputTest.literal();
    }

    @Override
    public String getText() {
        return text;
    }

    @Override
    public Class<?> getType() {
        return type;
    }

    @Override
    public String toString() {
        return text == null ? "" : text;
    }
}
