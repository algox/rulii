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

import org.rulii.lib.spring.util.Assert;
import org.rulii.script.Script;

import java.util.List;

/**
 * An input column of a decision table: a name, a type, and where its value comes from. By default the
 * value is the binding of the column's name; {@link #binding(String)} reads another binding and
 * {@link #expr(String)} a script (DMN's input expression). The value is read once per run, converted to
 * the column's type, and bound in the table's scope under the column's name, where script cells read it.
 *
 * <p>Immutable: each method that sets something returns a new column.</p>
 *
 * @param <T> the column's type.
 * @author Max Arulananthan
 * @since 2.4
 */
public final class InputColumn<T> {

    private final String name;
    private final Class<T> type;
    private final String binding;
    private final String expr;
    private final Script<?> exprScript;
    private final String language;
    private final List<String> allowedValues;

    private InputColumn(String name, Class<T> type, String binding, String expr, Script<?> exprScript, String language,
                        List<String> allowedValues) {
        super();
        Assert.hasText(name, "name cannot be empty.");
        Assert.notNull(type, "type cannot be null.");
        this.name = name;
        this.type = type;
        this.binding = binding;
        this.expr = expr;
        this.exprScript = exprScript;
        this.language = language;
        this.allowedValues = allowedValues != null ? List.copyOf(allowedValues) : List.of();
    }

    /**
     * A column reading the binding of its own name.
     *
     * @param name the column's name: a binding name while the table runs (letters, digits, _ and $, not starting with
     *             a digit), not a reserved one; checked when the table is built.
     * @param type the column's type.
     * @param <T>  the column's type.
     * @return the column.
     */
    public static <T> InputColumn<T> of(String name, Class<T> type) {
        return new InputColumn<>(name, type, null, null, null, null, null);
    }

    /**
     * @param binding the binding the value is read from, in place of the column's name.
     * @return a copy reading that binding.
     */
    public InputColumn<T> binding(String binding) {
        Assert.hasText(binding, "binding cannot be empty.");
        return new InputColumn<>(name, type, binding, null, null, language, allowedValues);
    }

    /**
     * @param expr a script whose result is the value, in the column's language, else the table's.
     * @return a copy reading the script.
     */
    public InputColumn<T> expr(String expr) {
        Assert.hasText(expr, "expr cannot be empty.");
        return new InputColumn<>(name, type, null, expr, null, language, allowedValues);
    }

    /**
     * @param script a script whose result is the value; its return type is set to {@code Object}, as
     *               {@code Function.builder().build(script)} does (a script that already ran keeps its type).
     * @return a copy reading the script.
     */
    public InputColumn<T> expr(Script<?> script) {
        Assert.notNull(script, "script cannot be null.");
        return new InputColumn<>(name, type, null, null, script, language, allowedValues);
    }

    /**
     * @param language the language of this column's {@code expr} and of its {@code = script} cells.
     * @return a copy with that language.
     */
    public InputColumn<T> language(String language) {
        return new InputColumn<>(name, type, binding, expr, exprScript, language, allowedValues);
    }

    /**
     * @param values the only values a literal cell of the column may hold, as text (DMN's input values).
     * @return a copy checking them when the table is built.
     */
    public InputColumn<T> allowedValues(String... values) {
        return new InputColumn<>(name, type, binding, expr, exprScript, language, List.of(values));
    }

    /** @return the column's name. */
    public String getName() {
        return name;
    }

    /** @return the column's type. */
    public Class<T> getType() {
        return type;
    }

    /** @return the binding the value is read from, the column's name unless another was given; null when the value is a script's. */
    public String getBinding() {
        if (expr != null || exprScript != null) return null;
        return binding != null ? binding : name;
    }

    /** @return the text of the script the value comes from, a built {@link Script}'s included; null when it comes from a binding. */
    public String getExpr() {
        return expr != null ? expr : exprScript != null ? exprScript.getScript() : null;
    }

    Script<?> getExprScript() {
        return exprScript;
    }

    /** @return the language of the column's scripts; null for the table's. */
    public String getLanguage() {
        return language;
    }

    /** @return the only values a literal cell of the column may hold, as text; empty when any may. */
    public List<String> getAllowedValues() {
        return allowedValues;
    }

    @Override
    public String toString() {
        return "InputColumn{" + name + ": " + type.getSimpleName()
                + (getExpr() != null ? ", expr=" + getExpr() : ", binding=" + getBinding()) + "}";
    }
}
