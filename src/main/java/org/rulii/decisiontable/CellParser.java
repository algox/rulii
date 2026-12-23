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

import org.rulii.convert.ConverterRegistry;
import org.rulii.model.condition.Condition;
import org.rulii.model.function.Function;
import org.rulii.script.Script;

import java.util.ArrayList;
import java.util.List;

/**
 * Reads the cells of a decision table, with the column's type in hand.
 *
 * <p>An input cell is DMN's unary tests: {@code -} or empty (any value), a literal (equality),
 * {@code < <= > >=} and a literal, a range ({@code [1..5]}, {@code (1..5)}, {@code [1..5)}, {@code (1..5]}), a
 * comma list of those (any one), {@code not(...)} round any of them, {@code null}, or {@code = script}. A literal
 * is parsed into the column's type when the table is built; a literal holding a comma or text that would read
 * as an operator is written in double quotes, with {@code \"} for a quote inside. In a pipe grid a pipe is written
 * {@code \|}, inside quotes too. An output cell is a literal,
 * {@code = script} or empty (null).</p>
 *
 * @author Max Arulananthan
 * @since 2.4
 */
final class CellParser {

    private final ConverterRegistry registry;
    private final String defaultLanguage;

    CellParser(ConverterRegistry registry, String defaultLanguage) {
        super();
        this.registry = registry;
        this.defaultLanguage = defaultLanguage;
    }

    /**
     * @param cell   the cell: text, a {@link Script}, a {@link Condition}, null (any value) or a value of the column's type.
     * @param column the column.
     * @return the test.
     * @throws IllegalArgumentException naming what is wrong with the cell.
     */
    InputTest input(Object cell, InputColumn<?> column) {
        if (cell == null) return new InputTest.Any();
        if (cell instanceof Script<?> script) {
            script.setReturnType(Boolean.class);    // a test, as a condition's script
            return new InputTest.ScriptTest(script);
        }
        if (cell instanceof Condition condition) return new InputTest.ConditionTest(condition);
        if (!(cell instanceof String text)) return new InputTest.Equals(Values.coerce(cell, column.getType(), registry));

        String s = text.strip();
        if (s.isEmpty() || s.equals("-")) return new InputTest.Any();
        if (s.startsWith("=")) return new InputTest.ScriptTest(script(s.substring(1), column.getLanguage(), Boolean.class));
        if (s.startsWith("not(") && s.endsWith(")")) {
            String inner = s.substring(4, s.length() - 1).strip();
            if (inner.isEmpty()) throw new IllegalArgumentException("not() needs something to negate, such as not(US)");
            return new InputTest.Not(list(inner, column));
        }
        return list(s, column);
    }

    private InputTest list(String text, InputColumn<?> column) {
        List<String> items = split(text);
        if (items.size() == 1) return item(items.get(0), column);
        List<InputTest> tests = new ArrayList<>(items.size());
        for (String item : items) tests.add(item(item, column));
        return new InputTest.AnyOf(List.copyOf(tests));
    }

    private InputTest item(String raw, InputColumn<?> column) {
        String s = raw.strip();
        Class<?> type = column.getType();
        if (s.isEmpty()) throw new IllegalArgumentException("a list has an empty item");
        if (s.equals("null")) return new InputTest.IsNull();
        if (s.startsWith("!=") || s.startsWith("<>")) {
            throw new IllegalArgumentException("[" + s + "] is not a test; write not(" + s.substring(2).strip() + ")");
        }
        if (s.startsWith("=")) throw new IllegalArgumentException("a script cell (= ...) cannot be part of a list or not()");
        if (s.startsWith("not(")) throw new IllegalArgumentException("not(...) is allowed only round the whole cell");

        for (InputTest.Operator operator : new InputTest.Operator[] {InputTest.Operator.LE, InputTest.Operator.GE,
                InputTest.Operator.LT, InputTest.Operator.GT}) {
            if (s.startsWith(operator.symbol)) {
                requireComparable(type, operator.symbol);
                return new InputTest.Compare(operator, literal(s.substring(operator.symbol.length()), column));
            }
        }

        if ((s.startsWith("[") || s.startsWith("(")) && (s.endsWith("]") || s.endsWith(")"))) return range(s, column);
        return new InputTest.Equals(literal(s, column));
    }

    private InputTest range(String s, InputColumn<?> column) {
        requireComparable(column.getType(), "a range");
        String body = s.substring(1, s.length() - 1);
        int dots = indexOutsideQuotes(body, "..");
        if (dots < 0) throw new IllegalArgumentException("[" + s + "] is not a range; write [low..high]");
        Object low = literal(body.substring(0, dots), column);
        Object high = literal(body.substring(dots + 2), column);
        if (Values.compare(low, high) > 0) {
            throw new IllegalArgumentException("the range [" + s + "] starts above its end");
        }
        return new InputTest.Range(low, s.charAt(0) == '[', high, s.charAt(s.length() - 1) == ']');
    }

    /**
     * @param cell   the cell: text, a {@link Script}, a {@link Function}, null or a value of the column's type.
     * @param column the column.
     * @return the value.
     * @throws IllegalArgumentException naming what is wrong with the cell.
     */
    OutputValue output(Object cell, OutputColumn<?> column) {
        if (cell == null) return new OutputValue.Literal(null);
        if (cell instanceof Script<?> script) {
            script.setReturnType(Object.class);     // a value, as a function's script
            return new OutputValue.ScriptValue(script);
        }
        if (cell instanceof Function<?> function) return new OutputValue.FunctionValue(function);
        if (!(cell instanceof String text)) return new OutputValue.Literal(Values.coerce(cell, column.getType(), registry));

        String s = text.strip();
        if (s.isEmpty()) return new OutputValue.Literal(null);
        if (s.startsWith("=")) return new OutputValue.ScriptValue(script(s.substring(1), column.getLanguage(), Object.class)); // a value, converted to the column type afterwards
        Object value = Values.fromText(unquote(s), column.getType(), registry);
        checkAllowed(value, column.getAllowedValues(), column.getType());
        return new OutputValue.Literal(value);
    }

    /** A literal of the column's type, from bare or quoted text, checked against the column's allowed values. */
    private Object literal(String raw, InputColumn<?> column) {
        String s = raw.strip();
        if (s.isEmpty()) throw new IllegalArgumentException("a value is missing");
        Object value = Values.fromText(unquote(s), column.getType(), registry);
        checkAllowed(value, column.getAllowedValues(), column.getType());
        return value;
    }

    private void checkAllowed(Object value, List<String> allowed, Class<?> type) {
        if (allowed.isEmpty() || value == null) return;
        for (String text : allowed) {
            if (Values.equal(value, Values.fromText(text, type, registry))) return;
        }
        throw new IllegalArgumentException("[" + value + "] is not one of the column's values " + allowed);
    }

    private Script<?> script(String text, String columnLanguage, Class<?> returnType) {
        String body = text.strip();
        if (body.isEmpty()) throw new IllegalArgumentException("the script after = is empty");
        String language = columnLanguage != null ? columnLanguage : defaultLanguage;
        var builder = language != null ? Script.builder().with(language, body) : Script.builder().with(body);
        if (returnType != null) builder.returnType(returnType);
        return builder.build();
    }

    private static void requireComparable(Class<?> type, String what) {
        if (!Values.comparable(type)) {
            throw new IllegalArgumentException(what + " needs a column whose type can be ordered; "
                    + type.getSimpleName() + " cannot");
        }
    }

    /** The text inside double quotes, with {@code \"} and {@code \\} read; bare text as it is. */
    static String unquote(String s) {
        if (s.length() < 2 || s.charAt(0) != '"' || s.charAt(s.length() - 1) != '"') return s;
        StringBuilder result = new StringBuilder(s.length());
        for (int i = 1; i < s.length() - 1; i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length() - 1) {
                result.append(s.charAt(++i));
            } else {
                result.append(c);
            }
        }
        return result.toString();
    }

    /** Splits on the commas that are outside quotes and brackets. */
    static List<String> split(String text) {
        List<String> result = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean quoted = false;
        int depth = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (quoted) {
                current.append(c);
                if (c == '\\' && i + 1 < text.length()) current.append(text.charAt(++i));
                else if (c == '"') quoted = false;
                continue;
            }
            switch (c) {
                case '"' -> quoted = true;
                case '[', '(' -> depth++;
                case ']', ')' -> depth--;
                default -> { }
            }
            if (c == ',' && depth == 0) {
                result.add(current.toString());
                current.setLength(0);
            } else {
                current.append(c);
            }
        }
        if (quoted) throw new IllegalArgumentException("a quote is not closed");
        result.add(current.toString());
        return result;
    }

    private static int indexOutsideQuotes(String text, String target) {
        boolean quoted = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\\' && quoted) {
                i++;
            } else if (c == '"') {
                quoted = !quoted;
            } else if (!quoted && text.startsWith(target, i)) {
                return i;
            }
        }
        return -1;
    }
}
