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
 * A {@link CellValue} over a decision table's own output value.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
final class ParsedCellValue implements CellValue {

    private final String text;
    private final Class<?> type;
    private final ConverterRegistry registry;
    private final OutputValue outputValue;

    ParsedCellValue(String text, Class<?> type, ConverterRegistry registry, OutputValue outputValue) {
        super();
        this.text = text;
        this.type = type;
        this.registry = registry;
        this.outputValue = outputValue;
    }

    @Override
    public Object value(RuleContext ruleContext) {
        return Values.coerce(outputValue.value(ruleContext), type, registry);
    }

    @Override
    public boolean isScript() {
        return outputValue instanceof OutputValue.ScriptValue;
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
