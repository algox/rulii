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

import org.rulii.bind.Bindings;
import org.rulii.validation.RuleViolation;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What a {@link TraceRecorder} recorded: a tree of the rules, rule sets, decision tables and rule flows that ran
 * ({@link TraceEntry}) and, when values were recorded, the calls they made ({@link Call}), plus the run's result,
 * exception and violations.
 *
 * <p>A finished trace holds no context. It keeps the definitions that ran (rules, rule sets, flows, conditions,
 * actions, functions), values as text ({@link RecordedValue}), the run's result object and exception always (they are
 * what the run gave back: {@code run} returns the trace, not the result), and the run's bindings and other value
 * objects (a decision table's {@code Decision}) only when the recorder keeps references. {@link #toString()} prints
 * the tree; {@link #toJson()} writes it as JSON.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
public final class RuleTrace {

    /** The value of the {@code format} field {@link #toJson()} writes. */
    public static final String JSON_FORMAT = "rulii-trace/1";

    private final TraceInfo info;
    private final Duration duration;
    private final List<TraceNode> roots;
    private final Object result;
    private final RecordedValue resultValue;
    private final Exception exception;
    private final List<RuleViolation> violations;
    private final Bindings bindings;
    private final Map<String, RecordedValue> startBindings;
    private final Map<String, RecordedValue> endBindings;
    private final boolean valuesRecorded;
    private final boolean truncated;
    private final MaskedTexts masks;

    RuleTrace(TraceInfo info, Duration duration, List<TraceNode> roots, Object result, RecordedValue resultValue,
              Exception exception, List<RuleViolation> violations, Bindings bindings,
              Map<String, RecordedValue> startBindings, Map<String, RecordedValue> endBindings,
              boolean valuesRecorded, boolean truncated, MaskedTexts masks) {
        super();
        this.info = info;
        this.duration = duration;
        this.roots = List.copyOf(roots);
        this.result = result;
        this.resultValue = resultValue;
        this.exception = exception;
        this.violations = violations == null ? null : List.copyOf(violations);
        this.bindings = bindings;
        this.startBindings = readOnly(startBindings);
        this.endBindings = readOnly(endBindings);
        this.valuesRecorded = valuesRecorded;
        this.truncated = truncated;
        this.masks = masks;
    }

    private static Map<String, RecordedValue> readOnly(Map<String, RecordedValue> values) {
        return values == null ? null : Collections.unmodifiableMap(new LinkedHashMap<>(values));
    }

    /**
     * @return the recording's id, start time, mode and thread.
     */
    public TraceInfo getInfo() {
        return info;
    }

    /**
     * @return how long the recording lasted.
     */
    public Duration getDuration() {
        return duration;
    }

    /**
     * @return the nodes at the top of the tree, in the order they started: usually runs, or a call when a condition,
     *         action or function was run on its own.
     */
    public List<TraceNode> getRoots() {
        return roots;
    }

    /**
     * @return the runs at the top of the tree, in the order they started.
     */
    public List<TraceEntry> getEntries() {
        return roots.stream().filter(TraceEntry.class::isInstance).map(TraceEntry.class::cast).toList();
    }

    /**
     * @return every rule run in the trace, at any depth, in the order they started.
     */
    public List<RuleRun> getRuleRuns() {
        List<RuleRun> result = all(RuleRun.class);
        // Work on other threads can start rules out of tree order: keep the order they started in.
        result.sort(Comparator.comparingInt(RuleRun::getPosition));
        return List.copyOf(result);
    }

    /**
     * @param ruleName a rule's name.
     * @return the runs of that rule, in the order they started; empty when it never ran.
     */
    public List<RuleRun> getRuleRuns(String ruleName) {
        return getRuleRuns().stream().filter(run -> run.getName().equals(ruleName)).toList();
    }

    /**
     * @return every rule set run (decision tables included), at any depth, in tree order.
     */
    public List<RuleSetRun> getRuleSetRuns() {
        return List.copyOf(all(RuleSetRun.class));
    }

    /**
     * @param ruleSetName a rule set's name.
     * @return the runs of that rule set, in tree order.
     */
    public List<RuleSetRun> getRuleSetRuns(String ruleSetName) {
        return getRuleSetRuns().stream().filter(run -> run.getName().equals(ruleSetName)).toList();
    }

    /**
     * @return every decision table run, at any depth, in tree order.
     */
    public List<DecisionTableRun> getDecisionTableRuns() {
        return List.copyOf(all(DecisionTableRun.class));
    }

    /**
     * @return every rule flow run, at any depth, in tree order.
     */
    public List<RuleFlowRun> getRuleFlowRuns() {
        return List.copyOf(all(RuleFlowRun.class));
    }

    /**
     * @param ruleFlowName a rule flow's name.
     * @return the runs of that rule flow, in tree order.
     */
    public List<RuleFlowRun> getRuleFlowRuns(String ruleFlowName) {
        return getRuleFlowRuns().stream().filter(run -> run.getName().equals(ruleFlowName)).toList();
    }

    /**
     * @return every call, at any depth, in tree order; empty when values were not recorded.
     */
    public List<Call> getCalls() {
        return List.copyOf(all(Call.class));
    }

    /**
     * Returns what the run returned: a {@code RuleResult} for a rule, the rule set's or flow's result, a
     * {@code Decision} for a decision table. Null for a capture or an attached recording, and when the run threw.
     * Kept whether or not the recorder keeps references, and never masked: masking applies to the recorded text
     * ({@link #getResultValue()}, the printed trace, the JSON).
     *
     * @param <T> the type the caller expects.
     * @return the result, or null.
     */
    @SuppressWarnings("unchecked")
    public <T> T getResult() {
        return (T) result;
    }

    /**
     * @return the result as recorded (masked and cut like any value); null when values were not recorded or there
     *         was no run.
     */
    public RecordedValue getResultValue() {
        return resultValue;
    }

    /**
     * @return the exception the run (or the captured code) ended with, or null.
     */
    public Exception getException() {
        return exception;
    }

    /**
     * @return the violations in the context's {@code ruleViolations} binding when the recording ended, copied;
     *         without one (a validating rule set binds its own, gone with its scope; a capture has no context), the
     *         violations the recorded rules added, each once, in the order the rules started; null when there are none.
     */
    public List<RuleViolation> getViolations() {
        return violations;
    }

    /**
     * @return the bindings of the run's context, kept only when the recorder keeps references; else null.
     */
    public Bindings getBindings() {
        return bindings;
    }

    /**
     * Returns the bindings the run started from: every binding visible in the context when the recording started
     * (for {@link TraceRecorder#attach attach}: when it was attached), in name order (the innermost of a shadowed
     * name), masked and cut like any value. The reserved bindings and values that are bindings, contexts or rule
     * violations themselves are left out.
     *
     * <p><b>Limit:</b> walking a context's bindings hashes every binding's value, so a value whose
     * {@code hashCode()} throws stops the walk. The recorder then logs a warning and records no bindings for that
     * moment: this map is empty, and the action changes ({@link Call#getChanges()}) taken in that context are missing.
     * The run itself is not affected.
     *
     * @return the bindings by name; null when values were not recorded or there was no context (a capture).
     */
    public Map<String, RecordedValue> getStartBindings() {
        return startBindings;
    }

    /**
     * Returns the bindings visible in the context when the recording ended, as {@link #getStartBindings()} does:
     * what the run left for its caller (bindings made in scopes the run pushed and popped are gone).
     *
     * @return the bindings by name; null when values were not recorded or there was no context (a capture).
     */
    public Map<String, RecordedValue> getEndBindings() {
        return endBindings;
    }

    /**
     * @return whether calls and values were recorded.
     */
    public boolean isValuesRecorded() {
        return valuesRecorded;
    }

    /**
     * @return whether something was left out because a limit was reached (number of nodes or depth).
     */
    public boolean isTruncated() {
        return truncated;
    }

    /**
     * @return the trace as JSON (format {@value #JSON_FORMAT}).
     */
    public String toJson() {
        return TraceJson.write(this, masks);
    }

    /**
     * Prints the tree: one line per run and call, indented by depth, then the run's exception and violations.
     *
     * @return the trace as text.
     */
    @Override
    public String toString() {
        return TraceText.print(this, masks);
    }

    private <T extends TraceNode> List<T> all(Class<T> type) {
        List<T> result = new ArrayList<>();
        for (TraceNode node : roots) collect(node, type, result);
        return result;
    }

    private static <T extends TraceNode> void collect(TraceNode node, Class<T> type, List<T> result) {
        if (type.isInstance(node)) result.add(type.cast(node));
        for (TraceNode child : node.getChildren()) collect(child, type, result);
    }
}
