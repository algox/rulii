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
package org.rulii.trace.record;

import org.rulii.decisiontable.Decision;
import org.rulii.decisiontable.DecisionTable;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One run of a decision table: the input values it read, the rows that matched and their outputs. Its rows are
 * recorded as rule runs (pass or fail) without their calls; the table's own machinery (the step that reads its
 * inputs, its stop condition, its result extractor) is not recorded as calls either. Calls of what the user gave
 * the table (an initializer, a finalizer, an error handler, a pre-condition) are.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
public final class DecisionTableRun extends RuleSetRun {

    private volatile Map<String, RecordedValue> inputs = Map.of();
    private volatile List<MatchedRow> matchedRows = List.of();
    private volatile boolean decided;
    private volatile boolean defaultUsed;
    private volatile Decision decision;

    DecisionTableRun(DecisionTable table, Clock clock) {
        super(table, clock);
    }

    /**
     * @return the decision table.
     */
    public DecisionTable getDecisionTable() {
        return (DecisionTable) getRuleSet();
    }

    /**
     * @return each input column's value as read and converted, by column name; empty when the recorder does not
     *         record values or no decision was made.
     */
    public Map<String, RecordedValue> getInputs() {
        return inputs;
    }

    /**
     * @return whether the table worked out a decision (false when its pre-condition did not hold, or it failed
     *         before).
     */
    public boolean isDecided() {
        return decided;
    }

    /**
     * @return the rows that matched (for a default decision, one entry for the defaults), in order.
     */
    public List<MatchedRow> getMatchedRows() {
        return matchedRows;
    }

    /**
     * @return whether the decision is the declared defaults, no row having matched.
     */
    public boolean isDefaultUsed() {
        return defaultUsed;
    }

    /**
     * @return the decision itself, kept only when the recorder keeps references; else null.
     */
    public Decision getDecision() {
        return decision;
    }

    @Override
    public String getKind() {
        return "decisionTable";
    }

    void decide(Map<String, RecordedValue> inputs, List<MatchedRow> matchedRows, boolean defaultUsed, Decision decision) {
        this.inputs = Collections.unmodifiableMap(new LinkedHashMap<>(inputs));
        this.matchedRows = List.copyOf(matchedRows);
        this.defaultUsed = defaultUsed;
        this.decision = decision;
        this.decided = true;
    }

    @Override
    String details(MaskedTexts masks) {
        StringBuilder result = new StringBuilder(super.details(masks));
        if (decided) {
            if (defaultUsed) append(result, "default used");
            else if (matchedRows.isEmpty()) append(result, "no row matched");
            else append(result, "matched " + String.join(", ", matchedRows.stream().map(MatchedRow::name).toList()));
        }
        return result.toString();
    }

    @Override
    public String toString() {
        return "DecisionTableRun{" + getName() + "}";
    }

    /**
     * A row that matched.
     *
     * @param number the row's number, counting from 1; 0 for the defaults.
     * @param id the row's id; null when it has none.
     * @param ruleName the name of the rule the row runs as.
     * @param outputs the row's outputs by column name; empty when the recorder does not record values.
     */
    public record MatchedRow(int number, String id, String ruleName, Map<String, RecordedValue> outputs) {

        /**
         * @return the row's id, else its rule name.
         */
        public String name() {
            return id != null ? id : ruleName;
        }
    }
}
