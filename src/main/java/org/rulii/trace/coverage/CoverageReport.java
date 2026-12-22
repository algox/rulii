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

import org.rulii.lib.spring.util.Assert;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * What a {@link RuleCoverage} counted, at one moment: never changes once made. Read it as data (the items and
 * {@link #getMetrics() metrics}, {@link #check(Minimum...) shortfalls}), as text ({@link #toString()}) or as JSON
 * ({@link #toJson()}, format {@value #FORMAT}).
 *
 * @author Max Arulananthan
 * @since 2.4
 */
public final class CoverageReport {

    /** The format name written in the JSON report. */
    public static final String FORMAT = "rulii-coverage/1";

    private final String name;
    private final String measured;
    private final Instant started;
    private final Instant since;
    private final Instant taken;
    private final boolean running;
    private final boolean branches;
    private final long runsSeen;
    private final long notMeasured;
    private final List<String> notMeasuredNames;
    private final List<RuleItem> rules;
    private final List<RuleSetItem> ruleSets;
    private final List<TableItem> tables;
    private final List<FlowItem> flows;
    private final List<ExcludedItem> excluded;
    private final List<String> warnings;
    private final Map<Measure, Metric> metrics;

    CoverageReport(String name, String measured, Instant started, Instant since, Instant taken, boolean running,
                   boolean branches, long runsSeen, long notMeasured, List<String> notMeasuredNames,
                   List<RuleItem> rules, List<RuleSetItem> ruleSets, List<TableItem> tables, List<FlowItem> flows,
                   List<ExcludedItem> excluded, List<String> warnings) {
        super();
        this.name = name;
        this.measured = measured;
        this.started = started;
        this.since = since;
        this.taken = taken;
        this.running = running;
        this.branches = branches;
        this.runsSeen = runsSeen;
        this.notMeasured = notMeasured;
        this.notMeasuredNames = List.copyOf(notMeasuredNames);
        this.rules = List.copyOf(rules);
        this.ruleSets = List.copyOf(ruleSets);
        this.tables = List.copyOf(tables);
        this.flows = List.copyOf(flows);
        this.excluded = List.copyOf(excluded);
        this.warnings = List.copyOf(warnings);
        this.metrics = Collections.unmodifiableMap(metrics());
    }

    private Map<Measure, Metric> metrics() {
        Map<Measure, Metric> result = new EnumMap<>(Measure.class);
        result.put(Measure.RULES_RAN, new Metric(Measure.RULES_RAN,
                (int) rules.stream().filter(RuleItem::ran).count(), rules.size()));
        result.put(Measure.BOTH_OUTCOMES, new Metric(Measure.BOTH_OUTCOMES,
                (int) rules.stream().filter(RuleItem::bothOutcomes).count(), rules.size()));
        List<RowItem> rows = tables.stream().flatMap(t -> t.rows().stream()).toList();
        result.put(Measure.ROWS, new Metric(Measure.ROWS, (int) rows.stream().filter(RowItem::covered).count(),
                rows.size()));
        List<StepItem> steps = flows.stream().flatMap(f -> f.steps().stream()).toList();
        result.put(Measure.FLOW_STEPS, new Metric(Measure.FLOW_STEPS,
                (int) steps.stream().filter(StepItem::covered).count(), steps.size()));
        List<BranchItem> measuredBranches = flows.stream().flatMap(f -> f.branches().stream())
                .filter(BranchItem::measured).toList();
        result.put(Measure.FLOW_BRANCHES, new Metric(Measure.FLOW_BRANCHES,
                measuredBranches.stream().mapToInt(BranchItem::waysCovered).sum(), measuredBranches.size() * 2));
        return result;
    }

    /**
     * Checks the report against minimums; a measure with nothing to measure always meets its minimum.
     *
     * @param minimums the least coverage wanted.
     * @return the minimums not met, in the order given; empty when all are met.
     */
    public List<Shortfall> check(Minimum... minimums) {
        Assert.notNull(minimums, "minimums cannot be null.");
        List<Shortfall> result = new ArrayList<>();
        for (Minimum minimum : minimums) {
            Assert.notNull(minimum, "minimums cannot hold a null.");
            Metric metric = metrics.get(minimum.measure());
            if (metric.percent() < minimum.percent()) result.add(new Shortfall(metric, minimum.percent(),
                    getMissing(minimum.measure())));
        }
        return Collections.unmodifiableList(result);
    }

    /**
     * What a measure did not cover, named as the text report names it: {@code Signup.vip} for a rule that never
     * ran, {@code Signup.adult never failed}, {@code Rate.row4}, {@code Renewal 2 run Shipping},
     * {@code Renewal 3 when(expired) never false}.
     *
     * @param measure the measure.
     * @return what is missing; empty when nothing is.
     */
    public List<String> getMissing(Measure measure) {
        Assert.notNull(measure, "measure cannot be null.");
        List<String> result = new ArrayList<>();
        switch (measure) {
            case RULES_RAN -> rules.stream().filter(r -> !r.ran()).forEach(r -> result.add(r.label()));
            case BOTH_OUTCOMES -> rules.stream().filter(r -> !r.bothOutcomes())
                    .forEach(r -> result.add(r.label() + " " + r.reach().getLabel()));
            case ROWS -> tables.forEach(t -> t.rows().stream().filter(r -> !r.covered())
                    .forEach(r -> result.add(t.name() + "." + r.label())));
            case FLOW_STEPS -> flows.forEach(f -> f.steps().stream().filter(s -> !s.covered())
                    .forEach(s -> result.add(f.name() + " " + s.path() + " " + s.label())));
            case FLOW_BRANCHES -> flows.forEach(f -> f.branches().stream().filter(b -> b.measured() && !b.covered())
                    .forEach(b -> result.add(f.name() + " " + b.path() + " " + b.label() + " " + CoverageText.never(b))));
        }
        return Collections.unmodifiableList(result);
    }

    /**
     * Every measure's covered and total.
     *
     * @return metrics by measure, in {@link Measure} order.
     */
    public Map<Measure, Metric> getMetrics() {
        return metrics;
    }

    /**
     * One measure's covered and total.
     *
     * @param measure the measure.
     * @return its metric.
     */
    public Metric getMetric(Measure measure) {
        Assert.notNull(measure, "measure cannot be null.");
        return metrics.get(measure);
    }

    /** @return the name given to the coverage, or null. */
    public String getName() {
        return name;
    }

    /** @return what was named to measure, for example {@code RuleRegistry (6 items)}. */
    public String getMeasured() {
        return measured;
    }

    /** @return when the coverage started. */
    public Instant getStarted() {
        return started;
    }

    /** @return when counting began: the start, or the last {@link RuleCoverage#reset()}. */
    public Instant getSince() {
        return since;
    }

    /** @return when this report was taken. */
    public Instant getTaken() {
        return taken;
    }

    /** @return true for a snapshot of a running coverage; false for the final report. */
    public boolean isRunning() {
        return running;
    }

    /** @return whether flow branches were measured. */
    public boolean isBranches() {
        return branches;
    }

    /** @return how many rule, rule set (decision tables included) and rule flow runs were seen, measured or not. */
    public long getRunsSeen() {
        return runsSeen;
    }

    /**
     * Runs of rules, rule sets and rule flows outside the measure (and not excluded). The rules run inside such a
     * rule set or flow are not counted again. The count is approximate when work is handed to other threads: rules a
     * not-measured rule set or flow runs on another thread may be counted one by one.
     *
     * @return how many.
     */
    public long getNotMeasured() {
        return notMeasured;
    }

    /** @return the names of some of what ran outside the measure (at most ten), sorted. */
    public List<String> getNotMeasuredNames() {
        return notMeasuredNames.size() > Collector.MAX_NAMES ? notMeasuredNames.subList(0, Collector.MAX_NAMES)
                : notMeasuredNames;
    }

    /** Whether more ran outside the measure than {@link #getNotMeasuredNames()} names. */
    boolean hasMoreNotMeasuredNames() {
        return notMeasuredNames.size() > Collector.MAX_NAMES;
    }

    /** @return the measured rules (decision table rows are in {@link #getTables()}), in order. */
    public List<RuleItem> getRules() {
        return rules;
    }

    /** @return the measured rule sets, decision tables left out. */
    public List<RuleSetItem> getRuleSets() {
        return ruleSets;
    }

    /** @return the measured decision tables. */
    public List<TableItem> getTables() {
        return tables;
    }

    /** @return the measured rule flows. */
    public List<FlowItem> getFlows() {
        return flows;
    }

    /** @return what the exclusions left out. */
    public List<ExcludedItem> getExcluded() {
        return excluded;
    }

    /** @return what could not be measured as asked, and rules that share a name. */
    public List<String> getWarnings() {
        return warnings;
    }

    /**
     * The report as JSON, format {@value #FORMAT}.
     *
     * @return JSON text.
     */
    public String toJson() {
        return CoverageJson.write(this);
    }

    /**
     * The report as text: the summary, every measured item, what is missing and the warnings.
     *
     * @return text.
     */
    @Override
    public String toString() {
        return CoverageText.print(this);
    }
}
