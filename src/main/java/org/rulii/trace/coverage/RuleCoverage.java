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

import org.rulii.trace.CallListener;
import org.rulii.trace.ContextTracer;
import org.rulii.trace.RuliiListener;

import java.time.Instant;

/**
 * Counts which rules, rule sets, decision table rows and rule flow steps ran, and which ways they went, over every
 * run in the JVM while it is running: in a test suite, or in a running application to show in a UI.
 *
 * <pre>{@code
 * try (RuleCoverage coverage = RuleCoverage.builder().measure(registry).excludeTags("monitoring").start()) {
 *     ... run rules ...
 *     CoverageReport report = coverage.snapshot();
 *     List<Shortfall> missing = report.check(Minimum.rulesRan(100), Minimum.rows(90));
 * }
 * }</pre>
 *
 * <p>What is measured is named up front (a {@link org.rulii.registry.RuleRegistry} and/or targets) and worked out
 * when it starts: rule sets bring their rules, decision tables their rows, rule flows their steps and what they
 * run. A run of anything else is counted once as "not measured" (with the first few names), so memory stays
 * bounded however much runs. Runs are matched to what is measured by identity, then by a name only one measured
 * thing has (so a rule built again from the same class is still counted, and a decision table built again has its
 * rows matched by their rule names). A validation rule is matched by identity
 * only: the built-in validators share a name and a class whatever they check, so a validator built again counts as
 * "not measured". Its label names the value it checks: {@code Signup.notNullValidationRule(email)}.
 *
 * <p>It listens through {@link ContextTracer#addGlobalListener global listeners} and keeps counters only, never a
 * trace, so it runs on any thread, beside a {@link org.rulii.trace.record.TraceRecorder} recording or watch and
 * beside other coverages, without either changing what the other sees. With branches on (the default) it listens
 * to call events too, for the way a flow's when and for-each steps went; that puts every call in the JVM on the
 * engine's traced call path while it runs (as a trace watch does). Turn branches off where that cost matters.
 *
 * <p>{@link #snapshot()} may be taken while runs go on: each counter is exact, but counters read while a run is
 * between two of them may disagree by that run (runs one more than passed plus failed). The report
 * {@link #stop()} returns is complete. Stop it (or close it) when done: until then its listener stays registered.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
public final class RuleCoverage implements AutoCloseable {

    private final String name;
    private final Collector collector;
    private final Instant started;
    private volatile Instant since;
    private volatile boolean running;
    private CoverageReport last;

    RuleCoverage(String name, Plan plan) {
        super();
        this.name = name;
        this.collector = new Collector(plan);
        this.started = Instant.now();
        this.since = started;
    }

    /**
     * Starts building a coverage: name what to measure with {@code measure(...)}.
     *
     * @return the builder's entry point.
     */
    public static RuleCoverageBuilderBuilder builder() {
        return RuleCoverageBuilderBuilder.getInstance();
    }

    synchronized RuleCoverage start() {
        if (collector.plan.branches) ContextTracer.addGlobalListener((CallListener) collector);
        else ContextTracer.addGlobalListener((RuliiListener) collector);
        running = true;
        return this;
    }

    /**
     * The coverage so far. It keeps counting.
     *
     * @return the report; once stopped, the final report.
     */
    public synchronized CoverageReport snapshot() {
        return running ? report() : last;
    }

    /**
     * Sets every count back to zero, to measure from now.
     *
     * @throws IllegalStateException when it has stopped.
     */
    public synchronized void reset() {
        if (!running) throw new IllegalStateException("RuleCoverage" + (name != null ? " [" + name + "]" : "")
                + " has stopped; start a new one.");
        collector.reset();
        since = Instant.now();
    }

    /**
     * Stops counting and returns the final report. Calling it again returns the same report.
     *
     * @return the final report.
     */
    public synchronized CoverageReport stop() {
        if (!running) return last;
        if (collector.plan.branches) ContextTracer.removeGlobalListener((CallListener) collector);
        else ContextTracer.removeGlobalListener((RuliiListener) collector);
        running = false;
        last = report();
        return last;
    }

    /**
     * Stops counting, as {@link #stop()} does.
     */
    @Override
    public void close() {
        stop();
    }

    /**
     * Whether it is counting.
     *
     * @return true until stopped.
     */
    public boolean isRunning() {
        return running;
    }

    /**
     * Whether the way flow when and for-each steps went is measured.
     *
     * @return true when branches are on.
     */
    public boolean isBranches() {
        return collector.plan.branches;
    }

    /**
     * The name given to the coverage, for its report.
     *
     * @return name, or null.
     */
    public String getName() {
        return name;
    }

    private CoverageReport report() {
        Plan plan = collector.plan;
        return new CoverageReport(name, plan.description, started, since, Instant.now(), running, plan.branches,
                collector.runsSeen.sum(), collector.notMeasured.sum(), collector.notMeasuredNames(),
                plan.ruleOrder.stream().map(Plan.RuleCounter::item).toList(),
                plan.setOrder.stream().map(Plan.SetCounter::item).toList(),
                plan.tableOrder.stream().map(Plan.TableCounter::item).toList(),
                plan.flowOrder.stream().map(Plan.FlowCounter::item).toList(),
                plan.excluded, plan.warnings);
    }

    @Override
    public String toString() {
        return "RuleCoverage{" + (name != null ? name + ", " : "") + collector.plan.description
                + (collector.plan.branches ? "" : ", branches off") + (running ? ", running" : ", stopped") + "}";
    }
}
