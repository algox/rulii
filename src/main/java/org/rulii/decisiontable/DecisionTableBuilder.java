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

import org.rulii.bind.ReservedBindings;
import org.rulii.context.RuleContext;
import org.rulii.convert.ConverterRegistry;
import org.rulii.lib.spring.core.NestedExceptionUtils;
import org.rulii.lib.spring.util.Assert;
import org.rulii.model.ExpressionInfo;
import org.rulii.model.SourceDefinition;
import org.rulii.model.UnrulyException;
import org.rulii.model.action.Action;
import org.rulii.model.condition.Condition;
import org.rulii.model.function.Function;
import org.rulii.rule.Rule;
import org.rulii.ruleset.RuleSet;
import org.rulii.ruleset.RuleSetBuilder;
import org.rulii.ruleset.RuleSetConditions;
import org.rulii.ruleset.RuleSetExecutionStatus;
import org.rulii.script.Script;
import org.rulii.util.RuleUtils;
import org.rulii.validation.ValidationException;

import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;

import static org.rulii.model.action.Actions.action;
import static org.rulii.model.condition.Conditions.condition;
import static org.rulii.model.function.Functions.function;

/**
 * Builds a {@link DecisionTable}: its columns, its rows (given one at a time, as a text grid, or from a file),
 * its hit policy and what it does when no row matches, plus the hooks every rule set has (parameters, a
 * pre-condition, an initializer, a finalizer, an error handler). The stop condition and the result extractor
 * belong to the hit policy, so this builder has no way to set them.
 *
 * <p>Every check happens in {@link #build()}: a cell that does not parse or does not fit its column's type, a row
 * of the wrong width, a duplicate column or row id, a header that does not name the columns. The message names
 * the table, the row, the column and, for rows read from text, the source and line.</p>
 *
 * @author Max Arulananthan
 * @since 2.4
 */
public class DecisionTableBuilder {

    private static final Set<String> SPECIAL_COLUMNS = Set.of("id", "description");

    /** A row given in Java: its cells, inputs then outputs. */
    private record JavaRow(String id, String description, List<Object> cells) { }

    /** Rows given as text, read at build time, when the columns are known. */
    private record TextRows(String text, String source, int firstLine, boolean csv) { }

    private final String name;
    // Checks each rule set setting at once; never built: every build starts from a fresh builder (see settings).
    private final RuleSetBuilder ruleSet;
    private final List<Consumer<RuleSetBuilder>> settings = new ArrayList<>();
    private final List<InputColumn<?>> inputs = new ArrayList<>();
    private final List<OutputColumn<?>> outputs = new ArrayList<>();
    private final List<Object> rowSources = new ArrayList<>();
    private HitPolicy hitPolicy = HitPolicy.FIRST;
    private NoMatchPolicy noMatchPolicy = NoMatchPolicy.EMPTY;
    private String language;
    private ConverterRegistry converterRegistry;
    private Action initializer;
    private boolean finalizer;
    private Function<?> errorHandler;
    private UnaryOperator<String> cellResolver;

    DecisionTableBuilder(String name) {
        super();
        Assert.hasText(name, "name cannot be empty.");
        this.name = name;
        this.ruleSet = RuleSet.builder().with(name);
    }

    /** Checks a rule set setting now and keeps it, to apply to the rule set each build starts from. */
    private DecisionTableBuilder set(Consumer<RuleSetBuilder> setting) {
        setting.accept(ruleSet);
        settings.add(setting);
        return this;
    }

    /** @param description what the table decides. */
    public DecisionTableBuilder description(String description) {
        return set(b -> b.description(description));
    }

    /** @param category the table's category, by which a registry finds it. */
    public DecisionTableBuilder category(String category) {
        return set(b -> b.category(category));
    }

    /** @param tags the table's tags, by which a registry finds it. */
    public DecisionTableBuilder tags(String... tags) {
        String[] copy = tags != null ? tags.clone() : null;
        return set(b -> b.tags(copy));
    }

    /** @param tags the table's tags, by which a registry finds it. */
    public DecisionTableBuilder tags(Collection<String> tags) {
        List<String> copy = tags != null ? new ArrayList<>(tags) : null;
        return set(b -> b.tags(copy));
    }

    /** @param source where the table is defined; where it is built unless set. */
    public DecisionTableBuilder source(SourceDefinition source) {
        return set(b -> b.source(source));
    }

    /** @see RuleSetBuilder#param(String, Class) */
    public <T> DecisionTableBuilder param(String name, Class<T> type) {
        return set(b -> b.param(name, type));
    }

    /** @see RuleSetBuilder#param(String, Class, boolean) */
    public <T> DecisionTableBuilder param(String name, Class<T> type, boolean required) {
        return set(b -> b.param(name, type, required));
    }

    /** @see RuleSetBuilder#param(String, Class, boolean, String) */
    public <T> DecisionTableBuilder param(String name, Class<T> type, boolean required, String description) {
        return set(b -> b.param(name, type, required, description));
    }

    /** @see RuleSetBuilder#param(String, Class, Function) */
    public <T> DecisionTableBuilder param(String name, Class<T> type, Function<T> defaultValue) {
        return set(b -> b.param(name, type, defaultValue));
    }

    /** @see RuleSetBuilder#param(String, Class, Function, String) */
    public <T> DecisionTableBuilder param(String name, Class<T> type, Function<T> defaultValue, String description) {
        return set(b -> b.param(name, type, defaultValue, description));
    }

    /** A pre-condition: when it does not hold, no row runs and the result is an empty {@link Decision}. */
    public DecisionTableBuilder preCondition(Condition preCondition) {
        return set(b -> b.preCondition(preCondition));
    }

    /** An initializer, run after the table has read its inputs, so it can read them by name. */
    public DecisionTableBuilder initializer(Action initializer) {
        Assert.notNull(initializer, "initializer cannot be null.");
        this.initializer = initializer;
        return this;
    }

    /** A finalizer, run after the rows. */
    public DecisionTableBuilder finalizer(Action finalizer) {
        set(b -> b.finalizer(finalizer));
        this.finalizer = true;
        return this;
    }

    /**
     * An error handler; without one, a {@link DecisionTableException} reaches the caller as it is, after error
     * listeners are told ({@code onRuleSetError}), as for any rule set.
     */
    public DecisionTableBuilder errorHandler(Function<?> errorHandler) {
        Assert.notNull(errorHandler, "errorHandler cannot be null.");
        this.errorHandler = errorHandler;
        return this;
    }

    /** @param hitPolicy which of the matching rows decide; {@link HitPolicy#FIRST} unless set. */
    public DecisionTableBuilder hitPolicy(HitPolicy hitPolicy) {
        Assert.notNull(hitPolicy, "hitPolicy cannot be null.");
        this.hitPolicy = hitPolicy;
        return this;
    }

    /** @param noMatchPolicy what a run gives when no row matches and there are no defaults; {@link NoMatchPolicy#EMPTY} unless set. */
    public DecisionTableBuilder noMatch(NoMatchPolicy noMatchPolicy) {
        Assert.notNull(noMatchPolicy, "noMatchPolicy cannot be null.");
        this.noMatchPolicy = noMatchPolicy;
        return this;
    }

    /** @param language the language of {@code = script} cells and input {@code expr}s that name none; the default language unless set. */
    public DecisionTableBuilder language(String language) {
        this.language = language;
        return this;
    }

    /** @param converterRegistry reads the literals in cells; the standard converters unless set. */
    public DecisionTableBuilder converterRegistry(ConverterRegistry converterRegistry) {
        this.converterRegistry = converterRegistry;
        return this;
    }

    /**
     * Rewrites the text of every literal cell before it is read: the cells of rows given as text or as Strings,
     * and output defaults given as Strings. Script cells ({@code = ...}) are left alone, because scripts have a
     * resolver of their own ({@link org.rulii.script.ScriptProcessorManager#setScriptTextResolver}). rulii-spring
     * uses this to resolve {@code ${key:default}} placeholders in literal cells. A failure names the cell.
     *
     * <p>The resolved text is read as a cell, as if written there: a value of {@code UK, FR} is a list, {@code -}
     * is any value and one starting with {@code =} is a script. Escape a placeholder that must stay literal as
     * {@code \${...}}.
     *
     * @param cellResolver the rewrite; null (the default) reads the cells as written.
     */
    public DecisionTableBuilder cellResolver(UnaryOperator<String> cellResolver) {
        this.cellResolver = cellResolver;
        return this;
    }

    /** An input column reading the binding of its own name. */
    public <T> DecisionTableBuilder input(String name, Class<T> type) {
        return input(InputColumn.of(name, type));
    }

    /** An input column whose value is a script's result (DMN's input expression). */
    public <T> DecisionTableBuilder input(String name, Class<T> type, Script<?> expr) {
        return input(InputColumn.of(name, type).expr(expr));
    }

    /** An input column built with {@link InputColumn#of}: for another binding, a language or allowed values. */
    public DecisionTableBuilder input(InputColumn<?> column) {
        Assert.notNull(column, "column cannot be null.");
        inputs.add(column);
        return this;
    }

    /** An output column with no default. */
    public <T> DecisionTableBuilder output(String name, Class<T> type) {
        return output(OutputColumn.of(name, type));
    }

    /**
     * @param defaultValue the value when no row matches: a cell as text, a {@link Script}, a {@link Function} or a value.
     */
    public <T> DecisionTableBuilder output(String name, Class<T> type, Object defaultValue) {
        return output(OutputColumn.of(name, type).defaultValue(defaultValue));
    }

    /** An output column built with {@link OutputColumn#of}: for a default, a language or allowed values. */
    public DecisionTableBuilder output(OutputColumn<?> column) {
        Assert.notNull(column, "column cannot be null.");
        outputs.add(column);
        return this;
    }

    /**
     * A row: one cell per input column, then one per output column. A cell is text in the cell syntax
     * ({@code "GOLD"}, {@code ">= 1000"}, {@code "[100..1000)"}, {@code "= script"}), a {@link Script}, a
     * {@link Condition} (input) or {@link Function} (output), null (any value; for an output, null), or a value
     * of the column's type. A {@link Script}'s return type is set, as {@code Condition.builder().build(script)} and
     * {@code Function.builder().build(script)} do: {@code Boolean} in an input cell, {@code Object} in an output cell
     * (a script that already ran keeps the type it was compiled with).
     */
    public DecisionTableBuilder row(Object... cells) {
        return rowWithId(null, null, cells);
    }

    /** A row with an id (its rule is named {@code <table>_<id>}; the id is a name: letters, digits, _ and $, not starting with a digit) and a description. */
    public DecisionTableBuilder rowWithId(String id, String description, Object... cells) {
        Assert.notNull(cells, "cells cannot be null.");
        rowSources.add(new JavaRow(id, description, Arrays.asList(cells)));
        return this;
    }

    /**
     * Rows as a pipe grid: a header naming the columns (and optionally {@code id} and {@code description}),
     * then one line per row. A Markdown separator row ({@code |---|---|}, at least three dashes per cell) is skipped.
     */
    public DecisionTableBuilder rows(String grid) {
        return rows(grid, null, 1);
    }

    /**
     * @param grid      the rows as a pipe grid.
     * @param source    the name errors give for the text, such as the file it comes from; may be null.
     * @param firstLine the line the text starts on in that source.
     */
    public DecisionTableBuilder rows(String grid, String source, int firstLine) {
        Assert.notNull(grid, "grid cannot be null.");
        rowSources.add(new TextRows(grid, source, firstLine, false));
        return this;
    }

    /**
     * @param reader the rows, read whole.
     * @param source the name errors give for them; a name ending in {@code .csv} is read as CSV, any other as a pipe grid.
     */
    public DecisionTableBuilder rows(Reader reader, String source) {
        Assert.notNull(reader, "reader cannot be null.");
        StringBuilder text = new StringBuilder();
        char[] buffer = new char[8192];
        try (reader) {
            for (int n; (n = reader.read(buffer)) > 0; ) text.append(buffer, 0, n);
        } catch (IOException e) {
            throw new DecisionTableException("Decision table [" + name + "]: cannot read the rows"
                    + (source != null ? " [" + source + "]" : "") + ".", e);
        }
        rowSources.add(new TextRows(text.toString(), source, 1, isCsv(source)));
        return this;
    }

    /**
     * @param location a file path, or {@code classpath:} and a resource path; a name ending in {@code .csv} is
     *                 read as CSV, any other as a pipe grid. Read as UTF-8, once.
     */
    public DecisionTableBuilder rowsFrom(String location) {
        Assert.hasText(location, "location cannot be empty.");
        if (location.startsWith("classpath:")) {
            String resource = location.substring("classpath:".length()).replaceFirst("^/", "");
            InputStream in = classLoader().getResourceAsStream(resource);
            if (in == null) throw new DecisionTableException("Decision table [" + name + "]: no rows file at [" + location + "].");
            try (in) {
                rowSources.add(new TextRows(new String(in.readAllBytes(), StandardCharsets.UTF_8), location, 1, isCsv(location)));
            } catch (IOException e) {
                throw new DecisionTableException("Decision table [" + name + "]: cannot read the rows file [" + location + "].", e);
            }
            return this;
        }
        return rowsFrom(Path.of(location));
    }

    /** @param path the rows file, read as {@link #rowsFrom(String)} reads one. */
    public DecisionTableBuilder rowsFrom(Path path) {
        Assert.notNull(path, "path cannot be null.");
        try {
            rowSources.add(new TextRows(Files.readString(path, StandardCharsets.UTF_8), path.toString(), 1, isCsv(path.toString())));
        } catch (IOException e) {
            throw new DecisionTableException("Decision table [" + name + "]: cannot read the rows file [" + path + "].", e);
        }
        return this;
    }

    /**
     * Checks the table and builds it.
     *
     * @return the table.
     * @throws DecisionTableException naming what is wrong.
     */
    public DecisionTable build() {
        checkColumns();
        ConverterRegistry registry = converterRegistry != null ? converterRegistry : ConverterRegistry.builder().build();
        CellParser parser = new CellParser(registry, language);

        List<Script<?>> inputScripts = new ArrayList<>(inputs.size());
        for (InputColumn<?> column : inputs) inputScripts.add(inputScript(column));

        List<DecisionRow> rows = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        for (Object source : rowSources) {
            if (source instanceof JavaRow row) {
                rows.add(row(parser, rows.size() + 1, row.id(), row.description(), row.cells(), null, 0, ids));
            } else {
                readRows(parser, (TextRows) source, rows, ids);
            }
        }
        if (rows.isEmpty()) throw new DecisionTableException("Decision table [" + name + "] has no rows.");
        // A row runs as the rule <table>_<id>, or <table>_row<n> without an id: an id must not take another row's name.
        Map<String, DecisionRow> byRuleName = new HashMap<>();
        for (DecisionRow row : rows) {
            DecisionRow other = byRuleName.putIfAbsent(row.getRuleName(), row);
            if (other != null) {
                throw new DecisionTableException("Decision table [" + name + "]: rows " + other.getNumber() + " and "
                        + row.getNumber() + " both run as the rule [" + row.getRuleName() + "]: give the row without an id"
                        + " one, or pick an id other than row<n>.");
            }
        }

        List<OutputValue> defaults = new ArrayList<>(outputs.size());
        List<CellSource> defaultSources = new ArrayList<>(outputs.size());
        boolean hasDefaults = false;
        for (OutputColumn<?> column : outputs) {
            hasDefaults |= column.hasDefault();
            try {
                Object value = resolve(column.getDefaultValue());
                OutputValue parsed = parser.output(value, column);
                defaults.add(parsed);
                defaultSources.add(column.hasDefault() ? source(column.getDefaultValue(), value, parsed.expression()) : null);
            } catch (RuntimeException e) {
                throw new DecisionTableException("Decision table [" + name + "] output [" + column.getName() + "] default: "
                        + e.getMessage(), e);
            }
        }

        TableAnalyzer.check(name, hitPolicy, inputs, rows);

        // the inputs are bound by name only when something can read them by name
        boolean scripted = rows.stream().anyMatch(r -> r.tests().stream().anyMatch(t -> !t.literal())
                || r.outputs().stream().anyMatch(o -> !(o instanceof OutputValue.Literal)))
                || defaults.stream().anyMatch(o -> !(o instanceof OutputValue.Literal));
        boolean bindInputs = scripted || initializer != null || finalizer || errorHandler != null;

        TableLogic logic = new TableLogic(name, hitPolicy, noMatchPolicy, inputs, outputs, inputScripts, rows, defaults,
                hasDefaults, bindInputs);
        List<Rule> rules = new ArrayList<>(rows.size());
        for (int i = 0; i < rows.size(); i++) rules.add(rule(logic, rows.get(i), i));

        // A fresh builder each time, so a builder builds as many tables as asked, each as the builder stands.
        RuleSetBuilder target = RuleSet.builder().with(name);
        settings.forEach(setting -> setting.accept(target));
        Action start = action((RuleContext ruleContext) -> logic.start(ruleContext));
        target.initializer(initializer != null ? start.andThen(initializer) : start);
        if (hitPolicy == HitPolicy.FIRST) target.stopCondition(RuleSetConditions.stopWhenOnePasses());
        target.resultExtractor(Decision.class, function((RuleContext ruleContext) -> logic.decide(ruleContext)));
        target.errorHandler(errorHandler != null ? errorHandler : defaultErrorHandler());
        target.rules(rules);

        RuleSet<Decision> built = target.build();
        return new DefaultDecisionTable(built, logic, defaultSources);
    }

    private void checkColumns() {
        if (inputs.isEmpty()) throw new DecisionTableException("Decision table [" + name + "] has no input columns.");
        if (outputs.isEmpty()) throw new DecisionTableException("Decision table [" + name + "] has no output columns.");
        Set<String> names = new HashSet<>();
        List<String> all = new ArrayList<>();
        inputs.forEach(c -> all.add(c.getName()));
        outputs.forEach(c -> all.add(c.getName()));
        for (String column : all) {
            if (SPECIAL_COLUMNS.contains(column)) {
                throw new DecisionTableException("Decision table [" + name + "]: [" + column + "] cannot name a column; "
                        + "it is the header of a row's " + column + ".");
            }
            if (!names.add(column)) throw new DecisionTableException("Decision table [" + name + "] has two columns named [" + column + "].");
        }
        // Checked whatever the table holds: its inputs are bound by name when it has a script or a hook, and a table
        // must not start failing when one is added.
        for (InputColumn<?> column : inputs) {
            if (!RuleUtils.isValidName(column.getName())) {
                throw new DecisionTableException("Decision table [" + name + "] input [" + column.getName() + "]: an input "
                        + "column is a binding while the table runs, so its name must be a name: letters, digits, _ and $, "
                        + "not starting with a digit.");
            }
            if (ReservedBindings.isReserved(column.getName())) {
                throw new DecisionTableException("Decision table [" + name + "] input [" + column.getName() + "]: ["
                        + column.getName() + "] is a reserved binding name.");
            }
        }
    }

    private Script<?> inputScript(InputColumn<?> column) {
        if (column.getExprScript() != null) {
            // A value, as a function's script (converted to the column type afterwards).
            column.getExprScript().setReturnType(Object.class);
            return column.getExprScript();
        }
        if (column.getExpr() == null) return null;
        String lang = column.getLanguage() != null ? column.getLanguage() : language;
        try {
            var builder = lang != null ? Script.builder().with(lang, column.getExpr()) : Script.builder().with(column.getExpr());
            return builder.returnType(Object.class).build();
        } catch (RuntimeException e) {
            throw new DecisionTableException("Decision table [" + name + "] input [" + column.getName() + "]: its expr ["
                    + column.getExpr() + "] does not compile: " + e.getMessage(), e);
        }
    }

    private void readRows(CellParser parser, TextRows text, List<DecisionRow> rows, Set<String> ids) {
        GridReader.Grid grid;
        try {
            grid = GridReader.read(text.text(), text.source(), text.firstLine(), text.csv());
        } catch (IllegalArgumentException e) {
            throw new DecisionTableException("Decision table [" + name + "] " + e.getMessage(), e);
        }

        // where each column's cell is in a line: inputs, then outputs, then id and description
        List<String> header = grid.header().cells();
        String where = GridReader.where(text.source(), grid.header().line());
        Map<String, Integer> positions = new HashMap<>();
        for (int i = 0; i < header.size(); i++) {
            String column = header.get(i);
            if (positions.put(column, i) != null) {
                throw new DecisionTableException("Decision table [" + name + "] " + where + "the header names [" + column + "] twice.");
            }
        }
        Set<String> expected = new LinkedHashSet<>();
        inputs.forEach(c -> expected.add(c.getName()));
        outputs.forEach(c -> expected.add(c.getName()));
        for (String column : header) {
            if (!expected.contains(column) && !SPECIAL_COLUMNS.contains(column)) {
                throw new DecisionTableException("Decision table [" + name + "] " + where + "the header names [" + column
                        + "], which is not a column; the columns are " + expected + ", plus id and description.");
            }
        }
        for (String column : expected) {
            if (!positions.containsKey(column)) {
                throw new DecisionTableException("Decision table [" + name + "] " + where + "the header does not name the column ["
                        + column + "]; it names " + header + ".");
            }
        }

        for (GridReader.Row line : grid.rows()) {
            if (line.cells().size() != header.size()) {
                throw new DecisionTableException("Decision table [" + name + "] " + GridReader.where(text.source(), line.line())
                        + "the row has " + line.cells().size() + " cells and the header " + header.size() + ".");
            }
            List<Object> cells = new ArrayList<>(expected.size());
            for (String column : expected) cells.add(line.cells().get(positions.get(column)));
            String id = positions.containsKey("id") ? blankToNull(line.cells().get(positions.get("id"))) : null;
            String description = positions.containsKey("description") ? blankToNull(line.cells().get(positions.get("description"))) : null;
            rows.add(row(parser, rows.size() + 1, id, description, cells, text.source(), line.line(), ids));
        }
    }

    private DecisionRow row(CellParser parser, int number, String id, String description, List<Object> cells,
                            String source, int line, Set<String> ids) {
        String at = "Decision table [" + name + "] row " + number + (id != null ? " (" + id + ")" : "")
                + (source != null || line > 0 ? " " + GridReader.where(source, line).strip() : "");
        int width = inputs.size() + outputs.size();
        if (cells.size() != width) {
            throw new DecisionTableException(at + " has " + cells.size() + " cells; the table has " + inputs.size()
                    + " inputs and " + outputs.size() + " outputs.");
        }
        if (id != null && !RuleUtils.isValidName(id)) {
            throw new DecisionTableException(at + ": the id [" + id + "] is not a name; use letters, digits, _ and $,"
                    + " not starting with a digit (it names the row's rule, " + name + "_<id>).");
        }
        if (id != null && !ids.add(id)) throw new DecisionTableException(at + ": the id [" + id + "] is used by another row.");

        List<InputTest> tests = new ArrayList<>(inputs.size());
        List<String> inputText = new ArrayList<>(inputs.size());
        List<CellSource> inputSources = new ArrayList<>(inputs.size());
        for (int i = 0; i < inputs.size(); i++) {
            Object cell = cells.get(i);
            try {
                cell = resolve(cell);
                tests.add(parser.input(cell, inputs.get(i)));
            } catch (UnrulyException | IllegalArgumentException e) {
                throw new DecisionTableException(at + " column [" + inputs.get(i).getName() + "] cell [" + text(cell) + "]: "
                        + e.getMessage(), e);
            }
            inputText.add(text(cell));
            inputSources.add(source(cells.get(i), cell, tests.get(i).expression()));
        }

        List<OutputValue> values = new ArrayList<>(outputs.size());
        List<String> outputText = new ArrayList<>(outputs.size());
        List<CellSource> outputSources = new ArrayList<>(outputs.size());
        for (int j = 0; j < outputs.size(); j++) {
            Object cell = cells.get(inputs.size() + j);
            try {
                cell = resolve(cell);
                values.add(parser.output(cell, outputs.get(j)));
            } catch (UnrulyException | IllegalArgumentException e) {
                throw new DecisionTableException(at + " column [" + outputs.get(j).getName() + "] cell [" + text(cell) + "]: "
                        + e.getMessage(), e);
            }
            outputText.add(text(cell));
            outputSources.add(source(cells.get(inputs.size() + j), cell, values.get(j).expression()));
        }

        String ruleName = name + "_" + (id != null ? id : "row" + number);
        return new DecisionRow(number, id, description, ruleName, source, line, inputText, outputText,
                inputSources, outputSources, tests, values);
    }

    private Rule rule(TableLogic logic, DecisionRow row, int index) {
        var builder = Rule.builder().name(row.getRuleName())
                .description(row.getDescription() != null ? row.getDescription() : describe(row))
                .given(condition((RuleContext ruleContext) -> logic.matches(index, ruleContext)))
                .then(action((RuleContext ruleContext) -> logic.record(index, ruleContext)));
        if (row.getSourceName() != null) builder.source(SourceDefinition.forFile(row.getSourceName(), row.getLine()));
        return builder.build();
    }

    /** The row as text, for its rule's description: {@code tier: GOLD, total: >= 1000 -> discount: 0.20}. */
    private String describe(DecisionRow row) {
        List<String> tests = new ArrayList<>();
        for (int i = 0; i < inputs.size(); i++) {
            String cell = row.getInputCells().get(i);
            if (!cell.isBlank() && !cell.strip().equals("-")) tests.add(inputs.get(i).getName() + ": " + cell);
        }
        List<String> results = new ArrayList<>();
        for (int j = 0; j < outputs.size(); j++) results.add(outputs.get(j).getName() + ": " + row.getOutputCells().get(j));
        return (tests.isEmpty() ? "any" : String.join(", ", tests)) + " -> " + String.join(", ", results);
    }

    /**
     * The rule set's own error handler (a ValidationException passes through as it is; anything else is reported
     * with onRuleSetError), except that the table's own failures (a second match under UNIQUE, no match under ERROR,
     * an input or cell it cannot read) reach the caller as they are rather than wrapped.
     */
    private static Function<?> defaultErrorHandler() {
        return function((RuleContext ruleContext, RuleSet<?> ruleSet, RuleSetExecutionStatus ruleSetStatus, Exception ex) -> {
            if (NestedExceptionUtils.getRootCause(ex) instanceof ValidationException validationException) throw validationException;
            ruleContext.getTracer().fireOnRuleSetError(ruleSet, ruleSetStatus, ex);
            for (Throwable cause : NestedExceptionUtils.getCauseChain(ex)) {
                if (cause instanceof DecisionTableException tableException) throw tableException;
            }
            throw new UnrulyException("Error trying to run RuleSet [" + ruleSet.getName() + "]", ex);
        });
    }

    /** A literal cell's text through the cell resolver; anything else as it is. */
    private Object resolve(Object cell) {
        if (cellResolver == null || !(cell instanceof String text) || text.strip().startsWith("=")) return cell;
        String resolved = cellResolver.apply(text);
        if (resolved == null) throw new IllegalArgumentException("the cell resolver returned null");
        return resolved;
    }

    /** @param given the cell as given, before the cell resolver; {@code cell} is what the resolver made of it. */
    private static CellSource source(Object given, Object cell, ExpressionInfo expression) {
        boolean script = expression != null && expression.kind() == ExpressionInfo.Kind.SCRIPT;
        return new CellSource(given instanceof Script<?> s ? "= " + s.getSourceText() : text(given),
                script ? "= " + expression.resolvedText() : text(cell), expression);
    }

    private static String text(Object cell) {
        if (cell == null) return "";
        if (cell instanceof Script<?> script) return "= " + script.getScript();
        if (cell instanceof Condition) return "<condition>";
        if (cell instanceof Function<?>) return "<function>";
        return cell.toString();
    }

    private static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text;
    }

    private static boolean isCsv(String source) {
        return source != null && source.toLowerCase(Locale.ROOT).endsWith(".csv");
    }

    private static ClassLoader classLoader() {
        ClassLoader loader = Thread.currentThread().getContextClassLoader();
        return loader != null ? loader : DecisionTableBuilder.class.getClassLoader();
    }

    /** @return the table's name. */
    public String getName() {
        return name;
    }

    @Override
    public String toString() {
        return "DecisionTableBuilder{" + name + "}";
    }
}
