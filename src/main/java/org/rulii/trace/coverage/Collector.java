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

import org.rulii.bind.NamedScope;
import org.rulii.context.RuleContext;
import org.rulii.model.condition.Condition;
import org.rulii.rule.Rule;
import org.rulii.rule.RuleExecutionStatus;
import org.rulii.rule.RuleResult;
import org.rulii.ruleflow.RuleFlow;
import org.rulii.ruleflow.command.RuleFlowCommand;
import org.rulii.ruleset.RuleSet;
import org.rulii.ruleset.RuleSetExecutionStatus;
import org.rulii.trace.CallListener;
import org.rulii.trace.RuliiListener;

import java.util.ArrayDeque;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;

/**
 * The global listener behind a {@link RuleCoverage}: turns the engine's events into counts on the {@link Plan}.
 * A plain listener; the way flow steps went is heard by {@link #branchListener}, a separate call listener registered
 * only when there are such steps to measure ({@code onBranch}: the engine names the when or for-each step and the way it
 * went), so with none, or with branches off, the engine's call path stays as it is.
 *
 * <p>Holds no locks and keeps nothing per run: the plan's lookups are read-only and the counters are
 * {@link LongAdder}s. The only per-thread state is a depth, kept while a rule set or flow that is not measured
 * runs, so the rules inside it are not counted as "not measured" one by one, and the rule sets running, so a rule
 * that throws (and never reaches {@code onRuleSetRuleRun}) is counted as an error of its set's member.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
final class Collector implements RuliiListener {

    static final int MAX_NAMES = 10;

    final Plan plan;
    final LongAdder runsSeen = new LongAdder();
    final LongAdder notMeasured = new LongAdder();
    final Set<String> notMeasuredNames = ConcurrentHashMap.newKeySet();

    /** Rule set runs that reported an error and have not yet ended (each run has its own status object). */
    private final Set<RuleSetExecutionStatus> failing = ConcurrentHashMap.newKeySet();
    /** How deep this thread is inside rule sets and flows that are not measured. */
    private final ThreadLocal<int[]> outside = ThreadLocal.withInitial(() -> new int[1]);
    /** The rule sets (and tables) running on this thread, innermost first: a measured one, else {@link #NOT_MEASURED}. */
    private final ThreadLocal<ArrayDeque<Plan.SetCounter>> running = ThreadLocal.withInitial(ArrayDeque::new);
    /** Stands for a running rule set or table that has no members to count: one not measured, or a table. */
    private static final Plan.SetCounter NOT_MEASURED = new Plan.SetCounter("");

    Collector(Plan plan) {
        super();
        this.plan = plan;
    }

    void reset() {
        plan.reset();
        runsSeen.reset();
        notMeasured.reset();
        notMeasuredNames.clear();
    }

    // ------------------------------------------------------------------ rules

    @Override
    public void onRuleEnd(Rule rule, RuleResult result) {
        runsSeen.increment();
        RuleExecutionStatus status = result != null ? result.status() : RuleExecutionStatus.ERROR;
        if (status == RuleExecutionStatus.ERROR) {
            // A rule that throws never reaches onRuleSetRuleRun: count it on the member of the set running it.
            Plan.SetCounter set = running.get().peek();
            Plan.MemberCounter member = set != null ? set.member(rule) : null;
            if (member != null) member.count(status);
        }
        Plan.RuleCounter counter = plan.rule(rule);
        if (counter != null) {
            counter.count(status);
            return;
        }
        Plan.RowCounter row = plan.row(rule);
        if (row != null) {
            if (status == RuleExecutionStatus.PASS) row.matched.increment();
            return;
        }
        if (plan.isIgnored(rule, rule.getName()) || outside.get()[0] > 0) return;
        notMeasured(rule.getName());
    }

    // ------------------------------------------------------------------ rule sets and decision tables

    @Override
    public void onRuleSetStart(RuleSet<?> ruleSet, NamedScope ruleSetScope) {
        runsSeen.increment();
        Plan.SetCounter set = plan.set(ruleSet);
        running.get().push(set != null ? set : NOT_MEASURED);
        if (set != null) {
            set.runs.increment();
            return;
        }
        Plan.TableCounter table = plan.table(ruleSet);
        if (table != null) {
            table.runs.increment();
            return;
        }
        int[] depth = outside.get();
        if (depth[0] == 0 && !plan.isIgnored(ruleSet, ruleSet.getName())) notMeasured(ruleSet.getName());
        depth[0]++;
    }

    @Override
    public void onRuleSetRuleRun(RuleSet<?> ruleSet, Rule rule, RuleResult executionResult,
                                 RuleSetExecutionStatus status) {
        Plan.SetCounter set = plan.set(ruleSet);
        if (set == null) return;
        Plan.MemberCounter member = set.member(rule);
        if (member != null) member.count(executionResult != null ? executionResult.status() : RuleExecutionStatus.ERROR);
    }

    @Override
    public void onRuleSetStop(RuleSet<?> ruleSet, Condition stopCondition, RuleSetExecutionStatus status) {
        Plan.SetCounter set = plan.set(ruleSet);
        if (set != null) set.stoppedEarly.increment();
    }

    @Override
    public void onRuleSetError(RuleSet<?> ruleSet, RuleSetExecutionStatus status, Exception e) {
        if (status != null) failing.add(status);
    }

    @Override
    public void onRuleSetEnd(RuleSet<?> ruleSet, NamedScope ruleSetScope, RuleSetExecutionStatus status) {
        running.get().poll();       // null-safe: a run that started before the coverage did
        boolean failed = status != null && !failing.isEmpty() && failing.remove(status);
        Plan.SetCounter set = plan.set(ruleSet);
        if (set != null) {
            if (failed) set.errors.increment();
            else if (status != null && !status.isPreConditionCheck()) set.skipped.increment();
            return;
        }
        Plan.TableCounter table = plan.table(ruleSet);
        if (table != null) {
            // A failed run is an error, the table's own failures included (no match under ERROR, two matches under
            // UNIQUE); when every row was tried and none matched, it is a no match as well.
            if (failed) table.errors.increment();
            if (status == null) return;
            if (!status.isPreConditionCheck()) {
                if (!failed) table.skipped.increment();
            } else if (!status.isAnyPass() && (!failed || status.size() == table.rows.size())) {
                if (table.hasDefault) table.defaultUsed.increment();
                else table.noMatch.increment();
            }
            return;
        }
        leave();
    }

    // ------------------------------------------------------------------ rule flows

    @Override
    public void onRuleFlowStart(RuleFlow<?> ruleFlow, NamedScope ruleFlowScope) {
        runsSeen.increment();
        Plan.FlowCounter flow = plan.flow(ruleFlow);
        if (flow != null) {
            flow.runs.increment();
            return;
        }
        int[] depth = outside.get();
        if (depth[0] == 0 && !plan.isIgnored(ruleFlow, ruleFlow.getName())) notMeasured(ruleFlow.getName());
        depth[0]++;
    }

    @Override
    public void onRuleFlowCommandExecuted(RuleFlow<?> ruleFlow, RuleFlowCommand command) {
        Plan.FlowCounter flow = plan.flow(ruleFlow);
        if (flow == null) return;
        Plan.StepCounter step = flow.steps.get(command);
        if (step != null) step.reached.increment();
    }

    @Override
    public void onRuleFlowEarlyExit(RuleFlow<?> ruleFlow, Object result) {
        Plan.FlowCounter flow = plan.flow(ruleFlow);
        if (flow != null) flow.earlyExits.increment();
    }

    @Override
    public void onRuleFlowExceptionHandled(RuleFlow<?> ruleFlow, Exception e, boolean stepLevel) {
        Plan.FlowCounter flow = plan.flow(ruleFlow);
        if (flow == null) return;
        if (stepLevel) flow.handledInStep.increment();
        else flow.handledByFlow.increment();
    }

    @Override
    public void onRuleFlowError(RuleFlow<?> ruleFlow, Exception e) {
        Plan.FlowCounter flow = plan.flow(ruleFlow);
        if (flow != null) flow.errors.increment();
    }

    @Override
    public void onRuleFlowEnd(RuleFlow<?> ruleFlow, NamedScope ruleFlowScope) {
        if (plan.flow(ruleFlow) == null) leave();
    }

    // ------------------------------------------------------------------ flow branches (onBranch)

    /** Hears the way a flow's when and for-each steps went; registered (as a call listener) only when the plan has such steps to measure. */
    final CallListener branchListener = new CallListener() {
        @Override
        public void onBranch(RuleContext ruleContext, RuleFlow<?> ruleFlow, RuleFlowCommand command, boolean taken) {
            Plan.BranchCounter branch = plan.branchSteps.get(command);
            if (branch == null) return;
            if (taken) branch.taken.increment();
            else branch.notTaken.increment();
        }
    };

    // ------------------------------------------------------------------ helpers

    private void leave() {
        int[] depth = outside.get();
        if (depth[0] > 0) depth[0]--;      // never below 0: a run that started before the coverage did
    }

    private void notMeasured(String name) {
        notMeasured.increment();
        // One more than shown, so the report can tell "these and more" from "exactly these".
        if (name != null && notMeasuredNames.size() <= MAX_NAMES) notMeasuredNames.add(name);
    }

    List<String> notMeasuredNames() {
        return notMeasuredNames.stream().sorted().limit(MAX_NAMES + 1).toList();
    }
}
