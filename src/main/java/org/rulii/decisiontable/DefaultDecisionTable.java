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

import org.rulii.model.ExpressionInfo;
import org.rulii.ruleset.RuleSet;
import org.rulii.ruleset.RulingFamily;

import java.util.List;

/**
 * The decision table {@link DecisionTableBuilder} builds: a {@link RulingFamily} made of the table's rows, with
 * the table's columns, rows and policies to read.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
final class DefaultDecisionTable extends RulingFamily<Decision> implements DecisionTable {

    private final TableLogic logic;
    private final List<CellSource> defaultSources;

    /** @param defaultSources per output column, null for one without a default. */
    DefaultDecisionTable(RuleSet<Decision> ruleSet, TableLogic logic, List<CellSource> defaultSources) {
        super(ruleSet.getDefinition(), ruleSet.getInputParameters(), ruleSet.getPreCondition(), ruleSet.getStopCondition(),
                ruleSet.getInitializer(), ruleSet.getFinalizer(), ruleSet.getResultExtractor(), ruleSet.getErrorHandler(),
                ruleSet.getRules());
        this.logic = logic;
        this.defaultSources = defaultSources;
    }

    @Override
    public HitPolicy getHitPolicy() {
        return logic.hitPolicy();
    }

    @Override
    public NoMatchPolicy getNoMatchPolicy() {
        return logic.noMatchPolicy();
    }

    @Override
    public List<InputColumn<?>> getInputs() {
        return logic.inputs();
    }

    @Override
    public List<OutputColumn<?>> getOutputs() {
        return logic.outputs();
    }

    @Override
    public ExpressionInfo getInputExpression(String input) {
        for (int i = 0; i < getInputs().size(); i++) {
            if (getInputs().get(i).getName().equals(input)) return logic.inputExpression(i);
        }
        return null;
    }

    @Override
    public CellSource getDefaultSource(String output) {
        for (int j = 0; j < getOutputs().size(); j++) {
            if (getOutputs().get(j).getName().equals(output)) return defaultSources.get(j);
        }
        return null;
    }

    @Override
    public List<DecisionRow> getRows() {
        return logic.rows();
    }

    @Override
    public String toString() {
        return "DecisionTable{" + getName() + ", " + getHitPolicy() + ", inputs=" + getInputs().stream().map(InputColumn::getName).toList()
                + ", outputs=" + getOutputs().stream().map(OutputColumn::getName).toList() + ", rows=" + getRows().size() + "}";
    }
}
