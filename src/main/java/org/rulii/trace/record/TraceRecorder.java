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

import org.rulii.bind.BindingDeclaration;
import org.rulii.bind.Bindings;
import org.rulii.context.RuleContext;
import org.rulii.lib.spring.util.Assert;
import org.rulii.model.Runnable;

import java.util.Collection;
import java.util.List;
import java.util.Set;

/**
 * Records what runs (rules, rule sets, decision tables, rule flows) as a {@link RuleTrace}: a tree of runs with what
 * happened in each and, with {@link TraceRecorderBuilder#values(boolean) values} on, every call the engine made
 * with its arguments, result and changes. For tools that trace and show one execution (a rule debugger, a test
 * kit); with no recording in progress the engine does nothing for it.
 *
 * <pre>{@code
 * TraceRecorder recorder = TraceRecorder.builder().standard().values(true).build();
 * RuleTrace trace = recorder.run(loanRules, age -> 17, amount -> 5_000);
 * System.out.println(trace);
 * }</pre>
 *
 * <p>Three ways to record:
 * <ul>
 *     <li>{@link #run}: runs a rule, rule set, decision table or rule flow and records it;</li>
 *     <li>{@link #capture}: records whatever runs on the calling thread while a piece of code runs, however it is
 *     started (a service calling {@code rule.run(bindings)}, say);</li>
 *     <li>{@link #attach}: records whatever runs with a context (and its forks, on any thread) until stopped.</li>
 * </ul>
 * Each follows the work the engine hands to other threads ({@code runAsync}, a flow's {@code asyncRun} steps) and
 * puts it where it was handed off, and runs nested inside a recorded run on the same thread, whichever context they
 * use. Work an action hands to an executor of its own is not followed. Recordings in progress at the same time do
 * not see each other's runs.
 *
 * <p>While a recording is on, every call in the JVM takes the engine's traced call path, whichever way it was started and
 * whatever it records; with none on, calls cost what they always did.
 *
 * <p>A recorder never throws into the run it records: a failure in it is logged and the run goes on.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
public final class TraceRecorder {

    private final boolean values;
    private final boolean references;
    private final Set<String> maskedNames;
    private final Set<Class<?>> maskedTypes;
    private final int maxNodes;
    private final int maxDepth;
    private final int maxValueLength;
    private final List<TraceListener> listeners;

    TraceRecorder(boolean values, boolean references, Collection<String> maskedNames, Collection<Class<?>> maskedTypes,
                  int maxNodes, int maxDepth, int maxValueLength, List<TraceListener> listeners) {
        super();
        this.values = values;
        this.references = references;
        this.maskedNames = Set.copyOf(maskedNames);
        this.maskedTypes = Set.copyOf(maskedTypes);
        this.maxNodes = maxNodes;
        this.maxDepth = maxDepth;
        this.maxValueLength = maxValueLength;
        this.listeners = List.copyOf(listeners);
    }

    /**
     * @return the entry point for building a recorder.
     */
    public static TraceRecorderBuilderBuilder builder() {
        return TraceRecorderBuilderBuilder.getInstance();
    }

    /**
     * Runs a rule, rule set, decision table or rule flow with the given bindings and records it.
     *
     * @param runnable what to run; must not be null.
     * @param params the bindings, written as lambdas whose parameter name is the binding's name ({@code age -> 17}).
     * @return the trace; never null. An exception the run throws is in the trace, not thrown.
     */
    public RuleTrace run(Runnable<?> runnable, BindingDeclaration<?>... params) {
        return run(runnable, RuleContext.builder().build(params));
    }

    /**
     * Runs a rule, rule set, decision table or rule flow over the given bindings and records it.
     *
     * @param runnable what to run; must not be null.
     * @param bindings the bindings; must not be null.
     * @return the trace; never null. An exception the run throws is in the trace, not thrown.
     */
    public RuleTrace run(Runnable<?> runnable, Bindings bindings) {
        Assert.notNull(bindings, "bindings cannot be null.");
        return run(runnable, RuleContext.builder().build(bindings));
    }

    /**
     * Runs a rule, rule set, decision table or rule flow with the given context and records it: everything that
     * runs on the calling thread during the run, and the work it hands to other threads. The trace holds the run's
     * result and the violations in the context's {@code ruleViolations} binding, if there is one.
     *
     * @param runnable what to run; must not be null.
     * @param ruleContext the context; must not be null.
     * @return the trace; never null. An exception the run throws is in the trace, not thrown.
     */
    public RuleTrace run(Runnable<?> runnable, RuleContext ruleContext) {
        Assert.notNull(runnable, "runnable cannot be null.");
        Assert.notNull(ruleContext, "ruleContext cannot be null.");
        RecordingSession session = new RecordingSession(this, TraceInfo.Mode.RUN, ruleContext, runnable.getName());
        session.start();
        Object result;

        try {
            result = runnable.run(ruleContext);
        } catch (Exception e) {
            return session.finish(null, e, true);
        } catch (Error e) {
            session.finish(null, null, true);
            throw e;
        }

        return session.finish(result, null, true);
    }

    /**
     * Records the rules, rule sets, decision tables and rule flows that run on the calling thread while the work
     * runs, however they are started, and the work they hand to other threads. Runs other threads start meanwhile
     * are not recorded, so tests running in parallel do not see each other's runs.
     *
     * @param work the code to run; must not be null.
     * @return the trace; never null. An exception the work throws is in the trace, not thrown.
     */
    public RuleTrace capture(Work work) {
        Assert.notNull(work, "work cannot be null.");
        RecordingSession session = new RecordingSession(this, TraceInfo.Mode.CAPTURE, null, null);
        session.start();

        try {
            work.run();
        } catch (Exception e) {
            return session.finish(null, e, false);
        } catch (Error e) {
            session.finish(null, null, false);
            throw e;
        }

        return session.finish(null, null, false);
    }

    /**
     * Starts recording everything run with the given context, and with the contexts that share its tracer (its
     * forks, on any thread), until {@link Recording#stop()}; and what runs nested inside those runs on the same
     * thread. Until then every call in the JVM takes the engine's traced call path, so stop (or close) it when done.
     *
     * @param ruleContext the context; must not be null.
     * @return the recording; stop it to get the trace.
     */
    public Recording attach(RuleContext ruleContext) {
        Assert.notNull(ruleContext, "ruleContext cannot be null.");
        RecordingSession session = new RecordingSession(this, TraceInfo.Mode.ATTACH, ruleContext, null);
        session.start();
        return new Recording(session);
    }

    /**
     * Starts building a watch: records the top-level runs that meet its conditions, as this recorder records, and
     * gives the traces it keeps to this recorder's listeners. See {@link TraceWatch}.
     *
     * <pre>{@code
     * TraceWatch watch = recorder.watch()
     *         .when(condition((Integer amount) -> amount > 10_000))
     *         .keepIf(condition((Exception exception) -> exception != null))
     *         .start();
     * }</pre>
     *
     * @return the watch builder.
     */
    public TraceWatchBuilder watch() {
        return new TraceWatchBuilder(this);
    }

    /**
     * @return whether calls and values are recorded.
     */
    public boolean isValues() {
        return values;
    }

    /**
     * @return whether the values themselves are kept besides their text.
     */
    public boolean isReferences() {
        return references;
    }

    /**
     * @return the names whose values are masked.
     */
    public Set<String> getMaskedNames() {
        return maskedNames;
    }

    /**
     * @return the types whose values are masked.
     */
    public Set<Class<?>> getMaskedTypes() {
        return maskedTypes;
    }

    /**
     * @return the most nodes a trace holds.
     */
    public int getMaxNodes() {
        return maxNodes;
    }

    /**
     * @return the deepest a node may be.
     */
    public int getMaxDepth() {
        return maxDepth;
    }

    /**
     * @return the longest a value's text may be.
     */
    public int getMaxValueLength() {
        return maxValueLength;
    }

    /**
     * @return the listeners told about each recording.
     */
    public List<TraceListener> getListeners() {
        return listeners;
    }

    /**
     * Records a value under a name, masking it when its name or type says so.
     */
    RecordedValue record(String name, Object value, MaskedTexts masks) {
        return RecordedValue.of(value, isMasked(name, value), maxValueLength, references, masks);
    }

    /** Whether it masks anything. */
    boolean isMasking() {
        return !maskedNames.isEmpty() || !maskedTypes.isEmpty();
    }

    boolean isMasked(String name, Object value) {
        if (name != null && maskedNames.contains(name)) return true;
        if (value == null || maskedTypes.isEmpty()) return false;
        for (Class<?> type : maskedTypes) {
            if (type.isInstance(value)) return true;
        }
        return false;
    }

    @Override
    public String toString() {
        return "TraceRecorder{values=" + values + ", references=" + references + ", maskedNames=" + maskedNames
                + ", maskedTypes=" + maskedTypes + ", maxNodes=" + maxNodes + ", maxDepth=" + maxDepth
                + ", maxValueLength=" + maxValueLength + "}";
    }

    /**
     * Code for {@link #capture(Work)}: may throw.
     */
    @FunctionalInterface
    public interface Work {

        /**
         * Runs the code.
         *
         * @throws Exception anything the code throws; it is recorded in the trace.
         */
        void run() throws Exception;
    }
}
