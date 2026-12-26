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

import java.util.List;

/**
 * One row of a decision table: its number, id, description, where it was read from, and the text
 * of its cells (a cell given in Java as a script, condition, function or value shows as its text). Each row
 * runs as a {@link org.rulii.rule.Rule} named {@link #getRuleName()}.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
public final class DecisionRow {

    private final int number;
    private final String id;
    private final String description;
    private final String ruleName;
    private final String sourceName;
    private final int line;
    private final List<String> inputCells;
    private final List<String> outputCells;
    private final List<CellSource> inputSources;
    private final List<CellSource> outputSources;
    private final List<InputTest> tests;
    private final List<OutputValue> outputs;

    DecisionRow(int number, String id, String description, String ruleName, String sourceName, int line,
                List<String> inputCells, List<String> outputCells, List<CellSource> inputSources,
                List<CellSource> outputSources, List<InputTest> tests, List<OutputValue> outputs) {
        super();
        this.number = number;
        this.id = id;
        this.description = description;
        this.ruleName = ruleName;
        this.sourceName = sourceName;
        this.line = line;
        this.inputCells = List.copyOf(inputCells);
        this.outputCells = List.copyOf(outputCells);
        this.inputSources = List.copyOf(inputSources);
        this.outputSources = List.copyOf(outputSources);
        this.tests = List.copyOf(tests);
        this.outputs = List.copyOf(outputs);
    }

    /** @return the row's number, counting from 1, in the order the rows were given. */
    public int getNumber() {
        return number;
    }

    /** @return the row's id; null when it has none. */
    public String getId() {
        return id;
    }

    /** @return the row's description; null when it has none. */
    public String getDescription() {
        return description;
    }

    /** @return the name of the row's rule: {@code <table>_<id>}, or {@code <table>_row<n>} without an id (rule names cannot hold a dot). */
    public String getRuleName() {
        return ruleName;
    }

    /** @return the file or text the row was read from; null for a row given in Java. */
    public String getSourceName() {
        return sourceName;
    }

    /** @return the line the row is on in its source; 0 for a row given in Java. */
    public int getLine() {
        return line;
    }

    /** @return the text of the input cells, a literal cell's placeholders replaced by their values, in input column order. */
    public List<String> getInputCells() {
        return inputCells;
    }

    /** @return the text of the output cells, a literal cell's placeholders replaced by their values, in output column order. */
    public List<String> getOutputCells() {
        return outputCells;
    }

    /** @return the input cells as written, with what a cell that is not a literal runs, in input column order. */
    public List<CellSource> getInputSources() {
        return inputSources;
    }

    /** @return the output cells as written, with what a cell that is not a literal runs, in output column order. */
    public List<CellSource> getOutputSources() {
        return outputSources;
    }

    List<InputTest> tests() {
        return tests;
    }

    List<OutputValue> outputs() {
        return outputs;
    }

    @Override
    public String toString() {
        return ruleName + " " + inputCells + " -> " + outputCells;
    }
}
