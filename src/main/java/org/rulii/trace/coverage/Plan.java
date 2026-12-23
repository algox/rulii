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
package org.rulii.trace.coverage;

import org.rulii.decisiontable.DecisionRow;
import org.rulii.decisiontable.DecisionTable;
import org.rulii.decisiontable.HitPolicy;
import org.rulii.decisiontable.OutputColumn;
import org.rulii.model.AbstractRunnable;
import org.rulii.model.Categorized;
import org.rulii.model.ExpressionInfo;
import org.rulii.model.Runnable;
import org.rulii.model.condition.Condition;
import org.rulii.model.function.Function;
import org.rulii.registry.RuleRegistry;
import org.rulii.rule.Rule;
import org.rulii.rule.RuleExecutionStatus;
import org.rulii.ruleflow.RuleFlow;
import org.rulii.ruleflow.command.AsyncRunCommand;
import org.rulii.ruleflow.command.ContainerCommand;
import org.rulii.ruleflow.command.ForEachCommand;
import org.rulii.ruleflow.command.ReturningCommand;
import org.rulii.ruleflow.command.RuleFlowCommand;
import org.rulii.ruleflow.command.RunCommand;
import org.rulii.ruleflow.command.WhenCommand;
import org.rulii.ruleflow.info.CommandInfo;
import org.rulii.ruleset.RuleSet;
import org.rulii.validation.ValidationRule;
import org.rulii.validation.ValueValidationRule;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.LongAdder;
import java.util.stream.Collectors;

/**
 * What a {@link RuleCoverage} measures, worked out once when it starts: every measured rule, rule set, decision
 * table and rule flow with its counters, and lookups from the objects the engine's events carry to those counters
 * (by identity, then by a name only one measured thing has; a validation rule by identity only). Never changed after
 * it is built, so any thread may read it; only the counters change.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
final class Plan {

    private static final int MAX_LABEL = 40;

    final IdentityHashMap<Rule, RuleCounter> rules = new IdentityHashMap<>();
    final Map<String, RuleCounter> rulesByName = new HashMap<>();
    final List<RuleCounter> ruleOrder = new ArrayList<>();

    final IdentityHashMap<RuleSet<?>, SetCounter> sets = new IdentityHashMap<>();
    final Map<String, SetCounter> setsByName = new HashMap<>();
    final List<SetCounter> setOrder = new ArrayList<>();

    final IdentityHashMap<RuleSet<?>, TableCounter> tables = new IdentityHashMap<>();
    final Map<String, TableCounter> tablesByName = new HashMap<>();
    final List<TableCounter> tableOrder = new ArrayList<>();
    final IdentityHashMap<Rule, RowCounter> rows = new IdentityHashMap<>();
    final Map<String, RowCounter> rowsByName = new HashMap<>();

    final IdentityHashMap<RuleFlow<?>, FlowCounter> flows = new IdentityHashMap<>();
    final Map<String, FlowCounter> flowsByName = new HashMap<>();
    final List<FlowCounter> flowOrder = new ArrayList<>();

    /** The when and for-each steps of the measured flows, by the step itself (the engine names it in onBranch). */
    final IdentityHashMap<RuleFlowCommand, BranchCounter> branchSteps = new IdentityHashMap<>();

    final IdentityHashMap<Object, Boolean> ignored = new IdentityHashMap<>();
    final Set<String> ignoredNames = new LinkedHashSet<>();
    final List<ExcludedItem> excluded = new ArrayList<>();
    final List<String> warnings = new ArrayList<>();
    final String description;
    final boolean branches;

    private final Set<String> excludeNames;
    private final Set<String> excludeCategories;
    private final Set<String> excludeTags;
    private final List<RuleRegistry> registries;
    private final IdentityHashMap<Object, Boolean> seen = new IdentityHashMap<>();

    Plan(List<RuleRegistry> registries, List<Runnable<?>> targets, Set<String> excludeNames,
         Set<String> excludeCategories, Set<String> excludeTags, boolean branches) {
        super();
        this.registries = registries;
        this.excludeNames = excludeNames;
        this.excludeCategories = excludeCategories;
        this.excludeTags = excludeTags;
        this.branches = branches;

        for (RuleRegistry registry : registries) {
            for (Rule rule : registry.getRules()) addRule(rule, null);
            for (RuleSet<?> ruleSet : registry.getRuleSets()) add(ruleSet);
            for (RuleFlow<?> ruleFlow : registry.getRuleFlows()) add(ruleFlow);
        }
        for (Runnable<?> target : targets) add(target);

        labelRules();
        uniqueNames(ruleOrder, c -> c.name, rulesByName);
        rulesByName.values().removeIf(c -> c.identityOnly);
        uniqueNames(setOrder, c -> c.name, setsByName);
        uniqueNames(tableOrder, c -> c.name, tablesByName);
        // The rows of a table found by name, by their rule names (<table>_<id>): a rebuilt table's rows are new rules.
        List<RowCounter> namedRows = new ArrayList<>();
        for (TableCounter table : tablesByName.values()) namedRows.addAll(table.rows);
        uniqueNames(namedRows, r -> r.row.getRuleName(), rowsByName);
        uniqueNames(flowOrder, c -> c.name, flowsByName);

        int items = ruleOrder.size() + setOrder.size() + tableOrder.size() + flowOrder.size();
        String measured = registries.isEmpty() ? targets.size() + (targets.size() == 1 ? " target" : " targets")
                : (registries.size() == 1 ? "RuleRegistry" : registries.size() + " RuleRegistries")
                + (targets.isEmpty() ? "" : " + " + targets.size() + (targets.size() == 1 ? " target" : " targets"));
        this.description = measured + " (" + items + (items == 1 ? " item" : " items") + ")";
    }

    // ------------------------------------------------------------------ lookups (any thread)

    RuleCounter rule(Rule rule) {
        RuleCounter result = rules.get(rule);
        return result != null || identityOnly(rule) ? result : rulesByName.get(rule.getName());
    }

    SetCounter set(RuleSet<?> ruleSet) {
        SetCounter result = sets.get(ruleSet);
        return result != null || tables.containsKey(ruleSet) ? result : setsByName.get(ruleSet.getName());
    }

    RowCounter row(Rule rule) {
        RowCounter result = rows.get(rule);
        return result != null ? result : rowsByName.get(rule.getName());
    }

    TableCounter table(RuleSet<?> ruleSet) {
        TableCounter result = tables.get(ruleSet);
        return result != null || sets.containsKey(ruleSet) ? result : tablesByName.get(ruleSet.getName());
    }

    FlowCounter flow(RuleFlow<?> ruleFlow) {
        FlowCounter result = flows.get(ruleFlow);
        return result != null ? result : flowsByName.get(ruleFlow.getName());
    }

    /** Whether runs of this (an excluded thing, or one of its parts) are left out silently. */
    boolean isIgnored(Object runnable, String name) {
        // Asked only for runs outside the measure. A rebuilt copy of a thing excluded by category or tag carries them.
        return ignored.containsKey(runnable) || ignoredNames.contains(name)
                || (!(excludeCategories.isEmpty() && excludeTags.isEmpty()) && categoryOrTag(runnable) != null);
    }

    void reset() {
        ruleOrder.forEach(RuleCounter::reset);
        setOrder.forEach(SetCounter::reset);
        tableOrder.forEach(TableCounter::reset);
        flowOrder.forEach(FlowCounter::reset);
    }

    // ------------------------------------------------------------------ building

    private void add(Runnable<?> target) {
        if (target instanceof DecisionTable table) addTable(table);
        else if (target instanceof RuleSet<?> ruleSet) addSet(ruleSet);
        else if (target instanceof RuleFlow<?> ruleFlow) addFlow(ruleFlow);
        else if (target instanceof Rule rule) addRule(rule, null);
        else throw new IllegalArgumentException("Cannot measure [" + target + "]: it is not a rule, rule set, "
                    + "decision table or rule flow.");
    }

    private RuleCounter addRule(Rule rule, String setName) {
        RuleCounter result = rules.get(rule);
        if (result == null) {
            if (exclude(rule, rule.getName(), ExcludedItem.Kind.RULE)) return null;
            result = identityOnly(rule) ? null : sameRule(rule);
            if (result == null) {
                result = new RuleCounter(rule);
                ruleOrder.add(result);
            }
            rules.put(rule, result);
        }
        if (setName != null && !result.sets.contains(setName)) result.sets.add(setName);
        return result;
    }

    /** A rule already measured that this one is another instance of: the same name, built from the same class. */
    private RuleCounter sameRule(Rule rule) {
        for (RuleCounter counter : ruleOrder) {
            if (!counter.name.equals(rule.getName())) continue;
            Class<?> ruleClass = rule.getDefinition().getRuleClass();
            if (!rule.getDefinition().isInline() && !counter.inline && ruleClass != null
                    && ruleClass.equals(counter.ruleClass)) return counter;
        }
        return null;
    }

    /**
     * A validation rule is the configuration it was built with (the value, its limits, its message): neither its name
     * nor its class tells two apart, so it is matched by identity only.
     */
    private static boolean identityOnly(Rule rule) {
        Object target = rule.getTarget();
        return target instanceof ValidationRule;
    }

    /** The binding a validation rule checks, for its label; null for any other rule. */
    private static String valueName(Rule rule) {
        Object target = rule.getTarget();
        return target instanceof ValueValidationRule value ? value.getValueName() : null;
    }

    private void addSet(RuleSet<?> ruleSet) {
        if (seen.put(ruleSet, Boolean.TRUE) != null) return;
        if (exclude(ruleSet, ruleSet.getName(), ExcludedItem.Kind.RULE_SET)) {
            if (ruleSet.getRules() != null) for (Rule rule : ruleSet.getRules()) ignored.put(rule, Boolean.TRUE);
            return;
        }
        SetCounter counter = new SetCounter(ruleSet.getName());
        if (ruleSet.getRules() != null) {
            for (Rule rule : ruleSet.getRules()) {
                if (counter.members.containsKey(rule)) continue;
                if (addRule(rule, ruleSet.getName()) == null) continue;
                MemberCounter member = new MemberCounter(rule.getName(),
                        ruleSet.getName() + "." + rule.getName() + valueLabel(valueName(rule)), identityOnly(rule));
                counter.members.put(rule, member);
                counter.memberOrder.add(member);
            }
        }
        uniqueNames(counter.memberOrder, m -> m.ruleName, counter.membersByName);
        counter.membersByName.values().removeIf(m -> m.identityOnly);
        sets.put(ruleSet, counter);
        setOrder.add(counter);
    }

    private void addTable(DecisionTable table) {
        if (seen.put(table, Boolean.TRUE) != null) return;
        List<Rule> rowRules = table.getRules() != null ? table.getRules() : List.of();
        if (exclude(table, table.getName(), ExcludedItem.Kind.DECISION_TABLE)) {
            for (Rule rule : rowRules) ignored.put(rule, Boolean.TRUE);
            return;
        }
        boolean hasDefault = table.getHitPolicy() != HitPolicy.COLLECT
                && table.getOutputs().stream().anyMatch(OutputColumn::hasDefault);
        TableCounter counter = new TableCounter(table.getName(), hasDefault);
        List<DecisionRow> tableRows = table.getRows();
        for (int i = 0; i < tableRows.size(); i++) {
            DecisionRow row = tableRows.get(i);
            RowCounter rowCounter = new RowCounter(row);
            counter.rows.add(rowCounter);
            if (i < rowRules.size()) rows.put(rowRules.get(i), rowCounter);
        }
        tables.put(table, counter);
        tableOrder.add(counter);
    }

    private void addFlow(RuleFlow<?> ruleFlow) {
        if (seen.put(ruleFlow, Boolean.TRUE) != null) return;
        if (exclude(ruleFlow, ruleFlow.getName(), ExcludedItem.Kind.RULE_FLOW)) return;
        FlowCounter counter = new FlowCounter(ruleFlow.getName());
        flows.put(ruleFlow, counter);
        flowOrder.add(counter);

        List<RuleFlowCommand> commands = ruleFlow.getCommands() != null ? ruleFlow.getCommands() : List.of();
        for (int i = 0; i < commands.size(); i++) {
            RuleFlowCommand command = commands.get(i);
            if (!(command instanceof ReturningCommand)) {
                StepCounter step = new StepCounter(String.valueOf(i + 1), label(command));
                counter.steps.put(command, step);
                counter.stepOrder.add(step);
            }
        }
        walk(counter, commands, "");
        if (ruleFlow.getGlobalHandler() != null) walk(counter, ruleFlow.getGlobalHandler().getBody(), "onException.");
    }

    /** The flow's when and for-each steps at any depth, and what its steps run. */
    private void walk(FlowCounter flow, List<RuleFlowCommand> commands, String prefix) {
        if (commands == null) return;
        for (int i = 0; i < commands.size(); i++) {
            RuleFlowCommand command = commands.get(i);
            String path = prefix + (i + 1);

            if (command instanceof WhenCommand when) {
                flow.branches.add(branch(path, label(command), BranchItem.Kind.WHEN, when));
            } else if (command instanceof ForEachCommand forEach) {
                flow.branches.add(branch(path, label(command), BranchItem.Kind.FOR_EACH, forEach));
            } else if (command instanceof RunCommand run) {
                runTarget(flow, path, run.getRunnable(), run.getNameInRegistry(), run.getClassInRegistry());
                if (run.getExceptionHandler() != null) walk(flow, run.getExceptionHandler().getBody(), path + ".onException.");
            } else if (command instanceof AsyncRunCommand run) {
                runTarget(flow, path, run.getRunnable(), run.getNameInRegistry(), run.getClassInRegistry());
                walk(flow, run.getContinuation(), path + ".thenRun.");
                if (run.getExceptionHandler() != null) walk(flow, run.getExceptionHandler().getBody(), path + ".onException.");
            }

            if (command instanceof WhenCommand when) {
                walk(flow, when.getBody(), path + ".then.");
                walk(flow, when.getOtherwiseBody(), path + ".else.");
            } else if (command instanceof ContainerCommand container) {
                walk(flow, container.getBody(), path + ".body.");
            }
        }
    }

    /** A when or for-each step: counted by the step itself, whatever its condition or list source is or shares. */
    private BranchCounter branch(String path, String label, BranchItem.Kind kind, RuleFlowCommand step) {
        if (!branches) return new BranchCounter(path, label, kind, false, "branches off");
        BranchCounter result = new BranchCounter(path, label, kind, true, null);
        branchSteps.put(step, result);
        return result;
    }

    private void runTarget(FlowCounter flow, String path, Runnable<?> runnable, String nameInRegistry,
                           Class<?> classInRegistry) {
        if (runnable != null) {
            if (runnable instanceof Rule || runnable instanceof RuleSet<?> || runnable instanceof RuleFlow<?>) add(runnable);
            return;
        }
        if (nameInRegistry == null && classInRegistry == null) return;
        for (RuleRegistry registry : registries) {
            // As the step finds it when it runs: by name, else the rule of the class.
            Runnable<?> found = nameInRegistry != null ? registry.get(nameInRegistry) : registry.getRule(classInRegistry);
            if (found instanceof Rule || found instanceof RuleSet<?> || found instanceof RuleFlow<?>) {
                add(found);
                return;
            }
        }
        String target = nameInRegistry != null ? "[" + nameInRegistry + "] by name"
                : "[" + classInRegistry.getName() + "] by class";
        warnings.add("RuleFlow [" + flow.name + "] step [" + path + "] runs " + target + "; "
                + "measure its RuleRegistry to include it.");
    }

    private boolean exclude(Object runnable, String name, ExcludedItem.Kind kind) {
        boolean byName = excludeNames.contains(name);
        String reason = byName ? "name" : categoryOrTag(runnable);
        if (reason == null) return false;
        if (ignored.put(runnable, Boolean.TRUE) == null) excluded.add(new ExcludedItem(name, kind, reason));
        // Excluded by name: anything of that name is left out. By category or tag: only what carries it (see isIgnored),
        // so an unrelated thing of the same name is still counted.
        if (byName) ignoredNames.add(name);
        return true;
    }

    /** Why the runnable is excluded by its category or one of its tags; null when it is not. */
    private String categoryOrTag(Object runnable) {
        if (!(runnable instanceof Runnable<?> target)) return null;
        Categorized categorized = RuleRegistry.categorized(target);
        if (categorized == null) return null;
        String category = categorized.getCategory();
        if (category != null) {
            for (String wanted : excludeCategories) {
                if (category.equals(wanted) || category.startsWith(wanted + "/")) return "category " + wanted;
            }
        }
        for (String tag : categorized.getTags()) {
            if (excludeTags.contains(tag)) return "tag " + tag;
        }
        return null;
    }

    /**
     * {@code Set.rule} for a rule of exactly one measured set; else its name. A validation rule adds the value it
     * checks: {@code Set.notNullValidationRule(email)}. Two rules sharing a name are warned of, unless all of them
     * are validation rules (the built-in validators all share a name per kind).
     */
    private void labelRules() {
        Map<String, List<RuleCounter>> byName = ruleOrder.stream()
                .collect(Collectors.groupingBy(c -> c.name, LinkedHashMap::new, Collectors.toList()));
        for (List<RuleCounter> same : byName.values()) {
            for (RuleCounter counter : same) {
                counter.label = (counter.sets.size() == 1 ? counter.sets.get(0) + "." + counter.name : counter.name)
                        + valueLabel(counter.valueName);
            }
            if (same.size() < 2) continue;
            Set<String> labels = new LinkedHashSet<>();
            for (RuleCounter counter : same) {
                String label = counter.label;
                for (int n = 2; !labels.add(label); n++) label = counter.label + "#" + n;
                counter.label = label;
            }
            if (same.stream().allMatch(c -> c.identityOnly)) continue;
            warnings.add("Different rules are named [" + same.get(0).name + "]; they are reported apart as "
                    + same.stream().map(c -> c.label).collect(Collectors.joining(", ")) + ".");
        }
    }

    private static String valueLabel(String valueName) {
        return valueName == null ? "" : "(" + valueName + ")";
    }

    private static <T> void uniqueNames(List<T> counters, java.util.function.Function<T, String> name,
                                        Map<String, T> byName) {
        Map<String, Integer> counts = new HashMap<>();
        for (T counter : counters) counts.merge(name.apply(counter), 1, Integer::sum);
        for (T counter : counters) if (counts.get(name.apply(counter)) == 1) byName.put(name.apply(counter), counter);
    }

    // ------------------------------------------------------------------ labels

    static String label(RuleFlowCommand command) {
        CommandInfo info;
        try {
            info = command.getInfo();
        } catch (RuntimeException e) {
            return command.getClass().getSimpleName();
        }
        if (command instanceof WhenCommand when) return "when(" + expression(when.getCondition()) + ")";
        if (command instanceof ForEachCommand forEach) return "forEach(" + expression(forEach.getListSource()) + ")";
        if (info instanceof CommandInfo.Run run) return "run " + target(run.target());
        if (info instanceof CommandInfo.AsyncRun run) return "asyncRun " + target(run.target());
        if (info instanceof CommandInfo.Apply apply) return "apply" + (apply.as() != null ? " " + apply.as() : "");
        if (info instanceof CommandInfo.Execute) return "execute";
        if (info instanceof CommandInfo.Await await) return "await " + String.join(", ", await.names());
        if (info instanceof CommandInfo.Bind bind) return "bind " + (bind.label() != null ? bind.label()
                : bind.names().stream().map(CommandInfo.BoundName::name).collect(Collectors.joining(", ")));
        if (info instanceof CommandInfo.Scope scope) return "scope " + scope.name();
        if (info instanceof CommandInfo.Exit) return "exit";
        if (info instanceof CommandInfo.Custom custom) {
            String className = custom.className();
            return className.substring(className.lastIndexOf('.') + 1);
        }
        return command.getClass().getSimpleName();
    }

    private static String target(CommandInfo.Target target) {
        if (target instanceof CommandInfo.Target.Instance instance) return instance.runnable().getName();
        if (target instanceof CommandInfo.Target.ByName byName) return byName.name();
        if (target instanceof CommandInfo.Target.ByClass byClass) return byClass.type().getSimpleName();
        return "?";
    }

    /** A condition or function in a few words: its script, its name when it was given one, or its parameters. */
    static String expression(Object runnable) {
        String result = null;
        if (runnable instanceof Condition condition) {
            ExpressionInfo info = condition.getExpression();
            if (info != null && info.kind() == ExpressionInfo.Kind.SCRIPT) result = info.sourceText();
        } else if (runnable instanceof Function<?> function) {
            ExpressionInfo info = function.getExpression();
            if (info != null && info.kind() == ExpressionInfo.Kind.SCRIPT) result = info.sourceText();
        }
        if (result == null && runnable instanceof AbstractRunnable abstractRunnable) {
            String name = abstractRunnable.getName();
            String method = abstractRunnable.getDefinition().getMethod() != null
                    ? abstractRunnable.getDefinition().getMethod().getName() : null;
            // A lambda takes its interface method's name (apply, test ...): that says nothing, its parameters do.
            if (name != null && !name.equals(method) && !name.equals("condition") && !name.equals("function")) result = name;
            else result = abstractRunnable.getDefinition().getParameterDefinitions().stream()
                    .map(p -> p.getName()).collect(Collectors.joining(", "));
        }
        if (result == null && runnable instanceof Condition condition) result = condition.getDescription();
        if (result == null) result = "?";
        result = result.strip().replaceAll("\\s+", " ");
        return result.length() > MAX_LABEL ? result.substring(0, MAX_LABEL - 3) + "..." : result;
    }

    // ------------------------------------------------------------------ counters

    static final class RuleCounter {
        final String name;
        final boolean inline;
        final Class<?> ruleClass;
        final boolean identityOnly;
        final String valueName;
        final boolean hasThen;
        final boolean hasOtherwise;
        final List<String> sets = new ArrayList<>();
        String label;
        final LongAdder runs = new LongAdder();
        final LongAdder passed = new LongAdder();
        final LongAdder failed = new LongAdder();
        final LongAdder skipped = new LongAdder();
        final LongAdder errors = new LongAdder();

        RuleCounter(Rule rule) {
            super();
            this.name = rule.getName();
            this.inline = rule.getDefinition().isInline();
            this.ruleClass = rule.getDefinition().getRuleClass();
            this.identityOnly = identityOnly(rule);
            this.valueName = valueName(rule);
            this.hasThen = rule.getActions() != null && !rule.getActions().isEmpty();
            this.hasOtherwise = rule.getOtherwiseAction() != null;
            this.label = name;
        }

        void count(RuleExecutionStatus status) {
            runs.increment();
            Plan.count(status, passed, failed, skipped, errors);
        }

        void reset() {
            runs.reset();
            passed.reset();
            failed.reset();
            skipped.reset();
            errors.reset();
        }

        RuleItem item() {
            return new RuleItem(name, label, sets, runs.sum(), passed.sum(), failed.sum(), skipped.sum(), errors.sum(),
                    hasThen, hasOtherwise);
        }
    }

    static final class MemberCounter {
        final String ruleName;
        final String label;
        final boolean identityOnly;
        final LongAdder runs = new LongAdder();
        final LongAdder passed = new LongAdder();
        final LongAdder failed = new LongAdder();
        final LongAdder skipped = new LongAdder();
        final LongAdder errors = new LongAdder();

        MemberCounter(String ruleName, String label, boolean identityOnly) {
            super();
            this.ruleName = ruleName;
            this.label = label;
            this.identityOnly = identityOnly;
        }

        void count(RuleExecutionStatus status) {
            runs.increment();
            Plan.count(status, passed, failed, skipped, errors);
        }

        void reset() {
            runs.reset();
            passed.reset();
            failed.reset();
            skipped.reset();
            errors.reset();
        }

        MemberItem item() {
            return new MemberItem(ruleName, label, runs.sum(), passed.sum(), failed.sum(), skipped.sum(), errors.sum());
        }
    }

    static final class SetCounter {
        final String name;
        final IdentityHashMap<Rule, MemberCounter> members = new IdentityHashMap<>();
        final Map<String, MemberCounter> membersByName = new HashMap<>();
        final List<MemberCounter> memberOrder = new ArrayList<>();
        final LongAdder runs = new LongAdder();
        final LongAdder stoppedEarly = new LongAdder();
        final LongAdder skipped = new LongAdder();
        final LongAdder errors = new LongAdder();

        SetCounter(String name) {
            super();
            this.name = name;
        }

        MemberCounter member(Rule rule) {
            MemberCounter result = members.get(rule);
            return result != null || identityOnly(rule) ? result : membersByName.get(rule.getName());
        }

        void reset() {
            runs.reset();
            stoppedEarly.reset();
            skipped.reset();
            errors.reset();
            memberOrder.forEach(MemberCounter::reset);
        }

        RuleSetItem item() {
            return new RuleSetItem(name, runs.sum(), stoppedEarly.sum(), skipped.sum(), errors.sum(),
                    memberOrder.stream().map(MemberCounter::item).toList());
        }
    }

    static final class RowCounter {
        final DecisionRow row;
        final LongAdder matched = new LongAdder();

        RowCounter(DecisionRow row) {
            super();
            this.row = row;
        }

        RowItem item() {
            return new RowItem(row.getNumber(), row.getId(), row.getRuleName(),
                    row.getId() != null ? row.getId() : "row" + row.getNumber(), matched.sum());
        }
    }

    static final class TableCounter {
        final String name;
        final boolean hasDefault;
        final List<RowCounter> rows = new ArrayList<>();
        final LongAdder runs = new LongAdder();
        final LongAdder skipped = new LongAdder();
        final LongAdder errors = new LongAdder();
        final LongAdder noMatch = new LongAdder();
        final LongAdder defaultUsed = new LongAdder();

        TableCounter(String name, boolean hasDefault) {
            super();
            this.name = name;
            this.hasDefault = hasDefault;
        }

        void reset() {
            runs.reset();
            skipped.reset();
            errors.reset();
            noMatch.reset();
            defaultUsed.reset();
            rows.forEach(r -> r.matched.reset());
        }

        TableItem item() {
            return new TableItem(name, runs.sum(), skipped.sum(), errors.sum(), noMatch.sum(), defaultUsed.sum(),
                    hasDefault, rows.stream().map(RowCounter::item).toList());
        }
    }

    static final class StepCounter {
        final String path;
        final String label;
        final LongAdder reached = new LongAdder();

        StepCounter(String path, String label) {
            super();
            this.path = path;
            this.label = label;
        }

        StepItem item() {
            return new StepItem(path, label, reached.sum());
        }
    }

    static final class BranchCounter {
        final String path;
        final String label;
        final BranchItem.Kind kind;
        final boolean measured;
        final String note;
        final LongAdder taken = new LongAdder();
        final LongAdder notTaken = new LongAdder();

        BranchCounter(String path, String label, BranchItem.Kind kind, boolean measured, String note) {
            super();
            this.path = path;
            this.label = label;
            this.kind = kind;
            this.measured = measured;
            this.note = note;
        }

        void reset() {
            taken.reset();
            notTaken.reset();
        }

        BranchItem item() {
            return measured
                    ? new BranchItem(path, label, kind, true, null, taken.sum(), notTaken.sum())
                    : new BranchItem(path, label, kind, false, note, 0, 0);
        }
    }

    static final class FlowCounter {
        final String name;
        final IdentityHashMap<RuleFlowCommand, StepCounter> steps = new IdentityHashMap<>();
        final List<StepCounter> stepOrder = new ArrayList<>();
        final List<BranchCounter> branches = new ArrayList<>();
        final LongAdder runs = new LongAdder();
        final LongAdder errors = new LongAdder();
        final LongAdder earlyExits = new LongAdder();
        final LongAdder handledInStep = new LongAdder();
        final LongAdder handledByFlow = new LongAdder();

        FlowCounter(String name) {
            super();
            this.name = name;
        }

        void reset() {
            runs.reset();
            errors.reset();
            earlyExits.reset();
            handledInStep.reset();
            handledByFlow.reset();
            stepOrder.forEach(s -> s.reached.reset());
            branches.forEach(BranchCounter::reset);
        }

        FlowItem item() {
            return new FlowItem(name, runs.sum(), errors.sum(), earlyExits.sum(), handledInStep.sum(),
                    handledByFlow.sum(), stepOrder.stream().map(StepCounter::item).toList(),
                    branches.stream().map(BranchCounter::item).toList());
        }
    }

    private static void count(RuleExecutionStatus status, LongAdder passed, LongAdder failed, LongAdder skipped,
                              LongAdder errors) {
        if (status == RuleExecutionStatus.PASS) passed.increment();
        else if (status == RuleExecutionStatus.FAIL) failed.increment();
        else if (status == RuleExecutionStatus.SKIPPED) skipped.increment();
        else errors.increment();
    }
}
