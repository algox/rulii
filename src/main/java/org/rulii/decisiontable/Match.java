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

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * One row that decided a run of a decision table, with its outputs: or the table's defaults, when no row
 * matched ({@link #isDefault()}).
 *
 * @author Max Arulananthan
 * @since 2.4
 */
public final class Match {

    private final int rowNumber;
    private final String rowId;
    private final String ruleName;
    private final String description;
    private final Map<String, Object> outputs;

    Match(int rowNumber, String rowId, String ruleName, String description, Map<String, Object> outputs) {
        super();
        this.rowNumber = rowNumber;
        this.rowId = rowId;
        this.ruleName = ruleName;
        this.description = description;
        this.outputs = Collections.unmodifiableMap(new LinkedHashMap<>(outputs));
    }

    /** @return the row's number, counting from 1; 0 for the defaults. */
    public int getRowNumber() {
        return rowNumber;
    }

    /** @return the row's id; null when the row has none, and for the defaults. */
    public String getRowId() {
        return rowId;
    }

    /** @return the name of the row's rule, {@code <table>_<id>} or {@code <table>_row<n>}; null for the defaults. */
    public String getRuleName() {
        return ruleName;
    }

    /** @return the row's description; null when it has none. */
    public String getDescription() {
        return description;
    }

    /** @return whether these are the table's defaults rather than a row's outputs. */
    public boolean isDefault() {
        return rowNumber == 0;
    }

    /** @return the outputs by column name, in column order; a value may be null. */
    public Map<String, Object> getOutputs() {
        return outputs;
    }

    /**
     * @param output an output column's name.
     * @param <T>    the value's type.
     * @return the value.
     * @throws IllegalArgumentException when the table has no such output.
     */
    @SuppressWarnings("unchecked")
    public <T> T get(String output) {
        if (!outputs.containsKey(output)) {
            throw new IllegalArgumentException("No output [" + output + "]; the outputs are " + outputs.keySet());
        }
        return (T) outputs.get(output);
    }

    /**
     * As {@link #get(String)}, with the value's type stated.
     *
     * @param output an output column's name.
     * @param type   the value's type.
     * @param <T>    the value's type.
     * @return the value.
     * @throws IllegalArgumentException when the table has no such output.
     * @throws ClassCastException       when the value is of another type.
     */
    public <T> T get(String output, Class<T> type) {
        return type.cast(get(output));
    }

    @Override
    public String toString() {
        return (isDefault() ? "default" : ruleName) + " " + outputs;
    }
}
