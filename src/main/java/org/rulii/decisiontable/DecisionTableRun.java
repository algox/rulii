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

import java.util.ArrayList;
import java.util.List;

/**
 * The state of one run of a decision table, bound in the table's scope under
 * {@link org.rulii.bind.ReservedBindings#DECISION_TABLE_RUN}: the input values, converted, in column order,
 * and the rows that matched, in row order. A run has its own; it is never shared between runs.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
final class DecisionTableRun {

    private final Object[] inputs;
    private final List<Integer> matches = new ArrayList<>(2);

    DecisionTableRun(Object[] inputs) {
        super();
        this.inputs = inputs;
    }

    Object input(int index) {
        return inputs[index];
    }

    void matched(int rowIndex) {
        matches.add(rowIndex);
    }

    List<Integer> matches() {
        return matches;
    }

    @Override
    public String toString() {
        return "DecisionTableRun{matches=" + matches + "}";
    }
}
