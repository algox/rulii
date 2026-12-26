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

import org.rulii.bind.Binding;
import org.rulii.bind.Bindings;
import org.rulii.bind.PromiscuousBinder;
import org.rulii.bind.ReservedBindings;
import org.rulii.bind.ScopedBindings;
import org.rulii.context.RuleContext;
import org.rulii.convert.ConverterRegistry;
import org.rulii.model.ExpressionInfo;
import org.rulii.script.Script;
import org.rulii.trace.ContextTracer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What a decision table does when it runs, called by the parts of its rule set: the initializer reads the
 * inputs ({@link #start}), each row's rule tests and records itself ({@link #matches}, {@link #record}), and
 * the result extractor applies the hit policy and works out the winners' outputs ({@link #decide}).
 *
 * @author Max Arulananthan
 * @since 2.4
 */
final class TableLogic {

    private static final String RUN = ReservedBindings.DECISION_TABLE_RUN.getName();

    private final String name;
    private final HitPolicy hitPolicy;
    private final NoMatchPolicy noMatchPolicy;
    private final List<InputColumn<?>> inputs;
    private final List<OutputColumn<?>> outputs;
    private final List<Script<?>> inputScripts;
    private final List<DecisionRow> rows;
    private final List<OutputValue> defaults;
    private final boolean hasDefaults;
    private final boolean bindInputs;

    /**
     * @param bindInputs whether the inputs are bound by name in the table's scope on every run: needed only when
     *                   something can read them by name (a script, a condition or function given in Java, a hook).
     */
    TableLogic(String name, HitPolicy hitPolicy, NoMatchPolicy noMatchPolicy, List<InputColumn<?>> inputs,
               List<OutputColumn<?>> outputs, List<Script<?>> inputScripts, List<DecisionRow> rows,
               List<OutputValue> defaults, boolean hasDefaults, boolean bindInputs) {
        super();
        this.bindInputs = bindInputs;
        this.name = name;
        this.hitPolicy = hitPolicy;
        this.noMatchPolicy = noMatchPolicy;
        this.inputs = List.copyOf(inputs);
        this.outputs = List.copyOf(outputs);
        this.inputScripts = new ArrayList<>(inputScripts);
        this.rows = List.copyOf(rows);
        this.defaults = List.copyOf(defaults);
        this.hasDefaults = hasDefaults;
    }

    String name() {
        return name;
    }

    HitPolicy hitPolicy() {
        return hitPolicy;
    }

    NoMatchPolicy noMatchPolicy() {
        return noMatchPolicy;
    }

    List<InputColumn<?>> inputs() {
        return inputs;
    }

    List<OutputColumn<?>> outputs() {
        return outputs;
    }

    /** What an input column's script is; null for one that reads a binding. */
    ExpressionInfo inputExpression(int index) {
        Script<?> script = inputScripts.get(index);
        return script != null ? ExpressionInfo.script(script.getLanguageName(), script.getSourceText(), script.getScript()) : null;
    }

    List<DecisionRow> rows() {
        return rows;
    }

    /**
     * Reads every input once, converts it to its column's type, binds it in the table's scope under the
     * column's name (where script cells read it) and binds the run's state.
     */
    void start(RuleContext ruleContext) {
        ScopedBindings bindings = ruleContext.getBindings();
        ConverterRegistry registry = ruleContext.getConverterRegistry();
        Object[] values = new Object[inputs.size()];

        for (int i = 0; i < inputs.size(); i++) {
            InputColumn<?> column = inputs.get(i);
            Object raw;
            Script<?> script = inputScripts.get(i);

            if (script != null) {
                try {
                    raw = script.run(ruleContext);
                } catch (RuntimeException e) {
                    throw new DecisionTableException("Decision table [" + name + "] could not read input [" + column.getName()
                            + "]: its expr [" + script.getScript() + "] failed.", e);
                }
            } else {
                Binding<Object> binding = bindings.getBinding(column.getBinding());
                if (binding == null) {
                    throw new DecisionTableException("Decision table [" + name + "] requires the binding [" + column.getBinding()
                            + "] for input [" + column.getName() + "].");
                }
                raw = binding.getValue();
            }

            try {
                values[i] = Values.coerce(raw, column.getType(), registry);
            } catch (RuntimeException e) {
                throw new DecisionTableException("Decision table [" + name + "] input [" + column.getName() + "]: "
                        + e.getMessage() + ".", e);
            }
        }

        Bindings scope = bindings.getCurrentScope().getBindings();
        for (int i = 0; bindInputs && i < inputs.size(); i++) {
            InputColumn<?> column = inputs.get(i);
            if (scope.contains(column.getName())) {
                scope.setValue(column.getName(), values[i]);
            } else {
                scope.bind(column.getName(), Values.boxed(column.getType()), values[i]);
            }
        }

        if (!(scope instanceof PromiscuousBinder binder)) {
            throw new DecisionTableException("Decision table [" + name + "] cannot record its run: its scope does not allow it.");
        }
        binder.promiscuousBind(Binding.builder().with(RUN).type(DecisionTableRun.class).value(new DecisionTableRun(values)).build());
    }

    /** Whether every input cell of a row holds, checked left to right and stopping at the first that does not. */
    boolean matches(int rowIndex, RuleContext ruleContext) {
        DecisionTableRun run = ruleContext.getBindings().getValue(RUN);
        List<InputTest> tests = rows.get(rowIndex).tests();

        for (int i = 0; i < tests.size(); i++) {
            boolean holds;
            try {
                holds = tests.get(i).test(run.input(i), ruleContext);
            } catch (RuntimeException e) {
                throw new DecisionTableException(at(rowIndex) + " column [" + inputs.get(i).getName() + "]: "
                        + e.getMessage(), e);
            }
            if (!holds) return false;
        }
        return true;
    }

    void record(int rowIndex, RuleContext ruleContext) {
        DecisionTableRun run = ruleContext.getBindings().getValue(RUN);
        run.matched(rowIndex);
    }

    /** Applies the hit policy and works out the outputs of the rows that win. */
    Decision decide(RuleContext ruleContext) {
        // this table's own scope only: a table run inside another table's run must not find the outer run
        Binding<DecisionTableRun> binding = ruleContext.getBindings().getCurrentScope().getBindings().getBinding(RUN);
        // the pre-condition did not hold: the table did not run
        if (binding == null) return new Decision(name, hitPolicy, List.of());
        DecisionTableRun run = binding.getValue();
        Decision result = decide(run, ruleContext);

        ContextTracer tracer = ruleContext.getContextTracer();
        if (tracer.hasCallListeners()) {
            Map<String, Object> inputValues = new LinkedHashMap<>();
            for (int i = 0; i < inputs.size(); i++) inputValues.put(inputs.get(i).getName(), run.input(i));
            tracer.fireOnDecision(ruleContext, Collections.unmodifiableMap(inputValues), result);
        }

        return result;
    }

    private Decision decide(DecisionTableRun run, RuleContext ruleContext) {
        List<Integer> hits = run.matches();

        if (hitPolicy == HitPolicy.UNIQUE && hits.size() > 1) {
            List<String> names = hits.stream().map(i -> rows.get(i).getRuleName()).toList();
            throw new DecisionTableException("Decision table [" + name + "] is UNIQUE but " + hits.size()
                    + " rows matched: " + names + ". Inputs " + inputValues(run) + ".");
        }

        if (hits.isEmpty()) {
            if (hasDefaults && hitPolicy != HitPolicy.COLLECT) {
                return new Decision(name, hitPolicy, List.of(new Match(0, null, null, null, values(defaults, -1, ruleContext))));
            }
            if (noMatchPolicy == NoMatchPolicy.ERROR) {
                throw new DecisionTableException("Decision table [" + name + "]: no row matched the inputs " + inputValues(run) + ".");
            }
            return new Decision(name, hitPolicy, List.of());
        }

        List<Integer> winners = hitPolicy == HitPolicy.COLLECT ? hits : hits.subList(0, 1);
        List<Match> matches = new ArrayList<>(winners.size());
        for (int index : winners) {
            DecisionRow row = rows.get(index);
            matches.add(new Match(row.getNumber(), row.getId(), row.getRuleName(), row.getDescription(),
                    values(row.outputs(), index, ruleContext)));
        }
        return new Decision(name, hitPolicy, matches);
    }

    private Map<String, Object> values(List<OutputValue> cells, int rowIndex, RuleContext ruleContext) {
        Map<String, Object> result = new LinkedHashMap<>();
        for (int j = 0; j < outputs.size(); j++) {
            OutputColumn<?> column = outputs.get(j);
            try {
                result.put(column.getName(), Values.coerce(cells.get(j).value(ruleContext), column.getType(),
                        ruleContext.getConverterRegistry()));
            } catch (RuntimeException e) {
                throw new DecisionTableException((rowIndex < 0 ? "Decision table [" + name + "] default" : at(rowIndex))
                        + " output [" + column.getName() + "]: " + e.getMessage(), e);
            }
        }
        return result;
    }

    private Map<String, Object> inputValues(DecisionTableRun run) {
        Map<String, Object> result = new LinkedHashMap<>();
        for (int i = 0; i < inputs.size(); i++) result.put(inputs.get(i).getName(), run.input(i));
        return result;
    }

    private String at(int rowIndex) {
        DecisionRow row = rows.get(rowIndex);
        return "Decision table [" + name + "] row " + row.getNumber() + " (" + row.getRuleName() + ")"
                + (row.getLine() > 0 ? " " + GridReader.where(row.getSourceName(), row.getLine()).strip() : "");
    }
}
