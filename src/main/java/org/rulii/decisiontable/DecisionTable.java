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

import java.util.List;

/**
 * A decision table, with DMN's semantics: input columns, output columns and rows; each row's input cells
 * test the inputs, and its hit policy decides which matching rows give the result.
 *
 * <p>A decision table is a {@link RuleSet}: each row runs as a {@link org.rulii.rule.Rule}, and the hit policy
 * supplies the rule set's stop condition and result extractor. It runs wherever a rule set runs (on its own,
 * in a flow, from Spring, through the registry, asynchronously), and its trace shows each row passing or
 * failing.</p>
 *
 * <p>Inputs are read when the table starts (in its initializer, after {@code onRuleSetStart}), not checked
 * beforehand as a rule set's input parameters are: a missing binding fails the run with a
 * {@link DecisionTableException} naming the input. Declare {@code param(...)} as well to have it checked first.</p>
 *
 * <pre>{@code
 * DecisionTable table = DecisionTable.builder().with("ShippingDiscount")
 *         .hitPolicy(HitPolicy.FIRST)
 *         .input("tier", String.class)
 *         .input("total", BigDecimal.class)
 *         .output("discount", BigDecimal.class, "0")
 *         .rows("""
 *               | tier         | total       | discount |
 *               | GOLD         | >= 1000     | 0.20     |
 *               | GOLD         | [100..1000) | 0.10     |
 *               | SILVER       | >= 100      | 0.05     |
 *               """)
 *         .build();
 *
 * Decision decision = table.run(tier -> "GOLD", total -> new BigDecimal("250"));
 * decision.get("discount");   // 0.10
 * }</pre>
 *
 * @author Max Arulananthan
 * @since 2.4
 */
public interface DecisionTable extends RuleSet<Decision> {

    /**
     * Entry point for building a decision table.
     *
     * @return the builder's entry point.
     */
    static DecisionTableBuilderBuilder builder() {
        return DecisionTableBuilderBuilder.getInstance();
    }

    /** @return which of the matching rows decide the result. */
    HitPolicy getHitPolicy();

    /** @return what a run gives when no row matches and there are no defaults. */
    NoMatchPolicy getNoMatchPolicy();

    /** @return the input columns, in order. */
    List<InputColumn<?>> getInputs();

    /** @return the output columns, in order. */
    List<OutputColumn<?>> getOutputs();

    /**
     * What an input column given by a script runs, with the script's text as written and its language.
     *
     * @param input the name of an input column.
     * @return the expression; null when the column reads a binding, or there is no such column.
     */
    ExpressionInfo getInputExpression(String input);

    /**
     * An output column's default as written, and what it runs when it is not a literal.
     *
     * @param output the name of an output column.
     * @return the default; null when the column has none, or there is no such column.
     */
    CellSource getDefaultSource(String output);

    /** @return the rows, in order. */
    List<DecisionRow> getRows();
}
