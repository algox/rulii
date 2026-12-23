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

import java.util.List;

/**
 * An output column of a decision table: a name, a type and, optionally, a default (DMN's default output
 * entry) and the values it may hold. A cell of the column is a literal of its type or a {@code = script};
 * an empty cell is null.
 *
 * <p>Immutable: each method that sets something returns a new column.</p>
 *
 * @param <T> the column's type.
 * @author Max Arulananthan
 * @since 2.4
 */
public final class OutputColumn<T> {

    private static final Object NO_DEFAULT = new Object();

    private final String name;
    private final Class<T> type;
    private final Object defaultValue;
    private final String language;
    private final List<String> allowedValues;

    private OutputColumn(String name, Class<T> type, Object defaultValue, String language, List<String> allowedValues) {
        super();
        Assert.hasText(name, "name cannot be empty.");
        Assert.notNull(type, "type cannot be null.");
        this.name = name;
        this.type = type;
        this.defaultValue = defaultValue;
        this.language = language;
        this.allowedValues = allowedValues != null ? List.copyOf(allowedValues) : List.of();
    }

    /**
     * A column with no default.
     *
     * @param name the column's name.
     * @param type the column's type.
     * @param <T>  the column's type.
     * @return the column.
     */
    public static <T> OutputColumn<T> of(String name, Class<T> type) {
        return new OutputColumn<>(name, type, NO_DEFAULT, null, null);
    }

    /**
     * @param defaultValue the value when no row matches: a cell as text ({@code "0"}, {@code "= script"}), a
     *                     {@link org.rulii.script.Script}, a {@link org.rulii.model.function.Function}, or a
     *                     value of the column's type; null is a default of null. A script's return type is set to
     *                     {@code Object}, as {@code Function.builder().build(script)} does.
     * @return a copy with that default.
     */
    public OutputColumn<T> defaultValue(Object defaultValue) {
        return new OutputColumn<>(name, type, defaultValue, language, allowedValues);
    }

    /**
     * @param language the language of this column's {@code = script} cells.
     * @return a copy with that language.
     */
    public OutputColumn<T> language(String language) {
        return new OutputColumn<>(name, type, defaultValue, language, allowedValues);
    }

    /**
     * @param values the only values a literal cell of the column may hold, as text.
     * @return a copy checking them when the table is built.
     */
    public OutputColumn<T> allowedValues(String... values) {
        return new OutputColumn<>(name, type, defaultValue, language, List.of(values));
    }

    /** @return the column's name. */
    public String getName() {
        return name;
    }

    /** @return the column's type. */
    public Class<T> getType() {
        return type;
    }

    /** @return whether the column has a value for when no row matches (it may be null). */
    public boolean hasDefault() {
        return defaultValue != NO_DEFAULT;
    }

    /** @return the default as given; null when there is none or it is null (see {@link #hasDefault()}). */
    public Object getDefaultValue() {
        return hasDefault() ? defaultValue : null;
    }

    /** @return the language of the column's script cells; null for the table's. */
    public String getLanguage() {
        return language;
    }

    /** @return the only values a literal cell of the column may hold, as text; empty when any may. */
    public List<String> getAllowedValues() {
        return allowedValues;
    }

    @Override
    public String toString() {
        return "OutputColumn{" + name + ": " + type.getSimpleName() + (hasDefault() ? ", default=" + defaultValue : "") + "}";
    }
}
