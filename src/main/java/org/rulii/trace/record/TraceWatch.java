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
import org.rulii.bind.NamedScope;
import org.rulii.bind.ScopedBindings;
import org.rulii.bind.match.ParameterMatch;
import org.rulii.context.RuleContext;
import org.rulii.decisiontable.Decision;
import org.rulii.lib.apache.commons.logging.Log;
import org.rulii.lib.apache.commons.logging.LogFactory;
import org.rulii.model.InputParameter;
import org.rulii.model.Runnable;
import org.rulii.model.action.Action;
import org.rulii.model.condition.Condition;
import org.rulii.model.function.Function;
import org.rulii.rule.Rule;
import org.rulii.rule.RuleResult;
import org.rulii.ruleflow.RuleFlow;
import org.rulii.ruleflow.command.BindCommand;
import org.rulii.ruleflow.command.ForEachCommand;
import org.rulii.ruleflow.command.RuleFlowCommand;
import org.rulii.ruleset.RuleSet;
import org.rulii.ruleset.RuleSetExecutionStatus;
import org.rulii.script.Script;
import org.rulii.trace.CallListener;
import org.rulii.trace.ContextTracer;
import org.rulii.util.TypeReference;
import org.rulii.validation.RuleViolation;

import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Records the top-level runs that meet its conditions, and gives the traces it keeps to the recorder's
 * {@link TraceListener}s; from {@link TraceRecorder#watch()}.
 *
 * <p>A top-level run is the outermost rule, rule set (a decision table included) or rule flow on its thread: what
 * runs inside it (its rules, a run an action starts, work it hands to other threads) is decided with it, so it is in
 * its trace when the run is recorded and is passed over when it is not; a rule of a rule set the watch did not
 * choose is never a top-level run. A condition, action or function called on its own is not a run. For each top-level run the
 * watch takes, in order: the sampling, the start condition ({@link TraceWatchBuilder#when}), the limit on traces in
 * flight; a run that passes all three is recorded as {@link TraceRecorder#run} would record it. When it ends, on its
 * thread and before it returns to its caller, the keep condition ({@link TraceWatchBuilder#keepIf}) decides whether
 * the listeners get the trace ({@link TraceListener#onTraceEnd}) or are told it was dropped
 * ({@link TraceListener#onTraceDropped}).
 *
 * <p>Work a recorded run hands to another thread and does not wait for ({@code asyncRun} without {@code await}) is
 * recorded until the run ends: the trace is delivered then, what is still running shows as not finished
 * ({@link TraceNode#isFinished()}), and what it does afterwards is not recorded. It stays part of that run, so it is
 * never watched as runs of its own.
 *
 * <p>A watch never changes a run: a condition that throws is counted, logged (at WARN the first time, then at
 * DEBUG) and taken as false; nothing the watch does is thrown into the run. What the conditions run is not recorded.
 * While a watch is on, every run in the JVM tells it when it starts and ends (that is what makes it a watch); runs
 * it does not choose cost that and the sampling or the start condition.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
public final class TraceWatch implements AutoCloseable {

    /** Binding for the conditions: the name of the rule, rule set or flow that runs. */
    public static final String RUN_NAME     = "runName";
    /** Binding for the start condition: the rule, rule set or flow itself. */
    public static final String RUN_TARGET   = "runTarget";
    /** Binding for the keep condition: the {@link RuleTrace}. */
    public static final String TRACE        = "trace";
    /** Binding for the keep condition: what the run threw, or null. */
    public static final String EXCEPTION    = "exception";
    /** Binding for the keep condition: what the run returned, or null. */
    public static final String RESULT       = "result";
    /** Binding for the keep condition: the run's violations ({@code List<RuleViolation>}), empty when none. */
    public static final String VIOLATIONS   = "violations";
    /** Binding for the keep condition: how long the run took ({@code Duration}). */
    public static final String DURATION     = "duration";

    private static final Log logger = LogFactory.getLog(TraceWatch.class);
    private static final RecordingSession[] NONE = new RecordingSession[0];
    /** The hand-off token of work handed off inside a top-level run that is not recorded. */
    private static final Object SKIP = new Object();
    private static final TypeReference<List<RuleViolation>> VIOLATIONS_TYPE = new TypeReference<>() {};

    private final TraceRecorder recorder;
    private final Condition when;
    private final Condition keepIf;
    private final int sample;
    private final int maxInFlight;
    private final RuleContext ruleContext;
    private final Watcher watcher = new Watcher();
    private final Marker marker;
    private final ThreadLocal<Owner> owners = new ThreadLocal<>();
    private final ThreadLocal<Boolean> marks = new ThreadLocal<>();
    private final ThreadLocal<Boolean> checking = new ThreadLocal<>();
    private final Object lock = new Object();
    private final AtomicLong sampleCount = new AtomicLong();
    private final AtomicInteger inFlight = new AtomicInteger();
    private final AtomicBoolean warned = new AtomicBoolean();
    private final LongAdder seen = new LongAdder();
    private final LongAdder sampledOut = new LongAdder();
    private final LongAdder rejected = new LongAdder();
    private final LongAdder overLimit = new LongAdder();
    private final LongAdder recorded = new LongAdder();
    private final LongAdder kept = new LongAdder();
    private final LongAdder dropped = new LongAdder();
    private final LongAdder conditionFailures = new LongAdder();
    private volatile RecordingSession[] active = NONE;
    private volatile boolean stopped;

    TraceWatch(TraceRecorder recorder, Condition when, Condition keepIf, int sample, int maxInFlight,
               RuleContext ruleContext) {
        super();
        this.recorder = recorder;
        this.when = when;
        this.keepIf = keepIf;
        this.sample = sample;
        this.maxInFlight = maxInFlight;
        this.ruleContext = ruleContext;
        this.marker = ruleContext == null ? null : new Marker();
    }

    void start() {
        ContextTracer.addGlobalListener(watcher);
        if (marker != null) ruleContext.getContextTracer().addCallListener(marker);
    }

    /**
     * Stops watching. Runs being recorded are ended now, their unfinished work marked as such, and their traces go
     * through the keep condition like any other. Calling it again does nothing.
     */
    public void stop() {
        RecordingSession[] left;

        synchronized (lock) {
            if (stopped) return;
            stopped = true;
            left = active;
            active = NONE;
        }

        ContextTracer.removeGlobalListener(watcher);
        if (marker != null) ruleContext.getContextTracer().removeCallListener(marker);
        for (RecordingSession session : left) end(session, null, null);
    }

    /**
     * Stops watching, as {@link #stop()} does.
     */
    @Override
    public void close() {
        stop();
    }

    /**
     * @return whether {@link #stop()} was called.
     */
    public boolean isStopped() {
        return stopped;
    }

    /**
     * @return the counts so far.
     */
    public WatchStats getStats() {
        return new WatchStats(seen.sum(), sampledOut.sum(), rejected.sum(), overLimit.sum(), recorded.sum(),
                kept.sum(), dropped.sum(), conditionFailures.sum());
    }

    // Runs

    private void runStarted(RuleContext runContext, Runnable<?> runnable) {
        boolean marked = Boolean.TRUE.equals(marks.get());
        if (marked) marks.remove();
        if (checking.get() != null) return;

        Owner owner = owners.get();

        if (owner != null) {
            // A run nested in a top-level run on this thread, recorded or not.
            if (owner.session == null || owner.session.isActive()) {
                owner.depth++;
                return;
            }
            owners.remove();    // left over from a recording the stop ended
        }

        for (RecordingSession session : active) {
            if (session.follows()) return;     // work handed off by a recorded run
        }

        // A top-level run: what runs inside it is decided with it, recorded or not.
        RecordingSession session = stopped || (marker != null && !marked) ? null : begin(runContext, runnable);
        owners.set(new Owner(session));
    }

    /** Decides on a top-level run; returns its recording, or null when it is not recorded. */
    private RecordingSession begin(RuleContext runContext, Runnable<?> runnable) {
        seen.increment();

        if (sample > 1 && sampleCount.getAndIncrement() % sample != 0) {
            sampledOut.increment();
            return null;
        }

        if (when != null && !check(when, () -> startContext(runContext, runnable))) {
            rejected.increment();
            return null;
        }

        if (inFlight.incrementAndGet() > maxInFlight) {
            inFlight.decrementAndGet();
            overLimit.increment();
            return null;
        }

        RecordingSession session = new RecordingSession(recorder, TraceInfo.Mode.WATCH, runContext, runnable.getName());

        try {
            session.start();
        } catch (RuntimeException | Error e) {
            inFlight.decrementAndGet();
            throw e;
        }

        recorded.increment();
        boolean added;

        synchronized (lock) {
            added = !stopped;
            if (added) {
                RecordingSession[] sessions = Arrays.copyOf(active, active.length + 1);
                sessions[active.length] = session;
                active = sessions;
            }
        }

        if (!added) {
            end(session, null, null);    // stopped meanwhile
            return null;
        }

        return session;
    }

    private void runEnded(Object result, Exception exception) {
        if (checking.get() != null) return;
        Owner owner = owners.get();
        if (owner == null || --owner.depth > 0) return;

        owners.remove();
        if (owner.session != null && claim(owner.session)) end(owner.session, result, exception);
    }

    /** Work handed off inside a top-level run that is not recorded: not recorded either. */
    private Object skipToken() {
        Owner owner = owners.get();
        return owner != null && owner.session == null ? SKIP : null;
    }

    /**
     * A task handed off inside a top-level run starts on this thread: whatever runs in it belongs to that run (recorded
     * or not, ended or not), so it is never a top-level run of its own.
     */
    private void coveredTaskStarted() {
        Owner owner = owners.get();
        if (owner == null) owners.set(new Owner(null));
        else owner.depth++;
    }

    private void coveredTaskEnded() {
        Owner owner = owners.get();
        if (owner != null && --owner.depth <= 0) owners.remove();
    }

    /** Takes the session out of the active ones; false when the stop already took it. */
    private boolean claim(RecordingSession session) {
        synchronized (lock) {
            RecordingSession[] sessions = active;

            for (int i = 0; i < sessions.length; i++) {
                if (sessions[i] != session) continue;
                RecordingSession[] rest = new RecordingSession[sessions.length - 1];
                System.arraycopy(sessions, 0, rest, 0, i);
                System.arraycopy(sessions, i + 1, rest, i, sessions.length - i - 1);
                active = rest;
                return true;
            }

            return false;
        }
    }

    private void end(RecordingSession session, Object result, Exception exception) {
        RuleTrace trace;

        try {
            trace = session.complete(result, exception, true);
        } catch (RuntimeException e) {
            logger.warn("Could not complete a watched trace. Ignoring.", e);
            return;
        } finally {
            inFlight.decrementAndGet();
        }

        if (keepIf == null || check(keepIf, () -> keepContext(trace, result, exception))) {
            kept.increment();
            session.deliver(trace);
        } else {
            dropped.increment();
            session.drop();
        }
    }

    // Conditions

    private boolean check(Condition condition, Supplier<RuleContext> context) {
        checking.set(Boolean.TRUE);

        try {
            return condition.isTrue(context.get());
        } catch (RuntimeException e) {
            conditionFailures.increment();
            if (warned.compareAndSet(false, true)) {
                logger.warn("A trace watch condition threw an exception; taken as false. Later failures are logged at DEBUG.", e);
            } else if (logger.isDebugEnabled()) {
                logger.debug("A trace watch condition threw an exception; taken as false.", e);
            }
            return false;
        } finally {
            checking.remove();
        }
    }

    /** The run's bindings as they stand (a live, read-only view for the condition) plus what is run. */
    private static RuleContext startContext(RuleContext runContext, Runnable<?> runnable) {
        RuleContext result = RuleContext.builder().build(runContext.getBindings());
        ScopedBindings bindings = result.getBindings();
        bindings.addScope();
        bindings.bind(RUN_NAME, String.class, runnable.getName());
        bindings.bind(RUN_TARGET, runnable.getClass(), runnable);
        return result;
    }

    private static RuleContext keepContext(RuleTrace trace, Object result, Exception exception) {
        List<RuleViolation> violations = trace.getViolations();
        Bindings bindings = Bindings.builder().standard();
        bindings.bind(TRACE, RuleTrace.class, trace);
        bindings.bind(EXCEPTION, exception == null ? Exception.class : exception.getClass(), exception);
        bindings.bind(RESULT, result == null ? Object.class : result.getClass(), result);
        bindings.bind(VIOLATIONS, VIOLATIONS_TYPE, violations == null ? List.of() : violations);
        bindings.bind(DURATION, Duration.class, trace.getDuration());
        bindings.bind(RUN_NAME, String.class, trace.getInfo().name());
        return RuleContext.builder().build(bindings);
    }

    private void forward(Consumer<RecordingSession> event) {
        for (RecordingSession session : active) {
            try {
                event.accept(session);
            } catch (RuntimeException e) {
                logger.warn("A watched recording failed on an event. Ignoring.", e);
            }
        }
    }

    @Override
    public String toString() {
        return "TraceWatch{" + (ruleContext == null ? "global" : "context") + ", sample=" + sample
                + ", maxInFlight=" + maxInFlight + ", stopped=" + stopped + "}";
    }

    /**
     * The top-level run a thread is in: its recording (null when it is not recorded) and how many runs (and
     * handed-off tasks) deep the thread is in it.
     */
    private static final class Owner {
        final RecordingSession session;
        int depth = 1;

        Owner(RecordingSession session) {
            super();
            this.session = session;
        }
    }

    /**
     * Marks a run started with the watched context; the watcher, told after it, takes the mark. Used by
     * {@link TraceWatchBuilder#start(RuleContext)} only.
     */
    private final class Marker implements CallListener {

        Marker() {
            super();
        }

        @Override
        public void onRunStart(RuleContext ruleContext, Runnable<?> runnable) {
            if (!stopped) marks.set(Boolean.TRUE);
        }

        @Override
        public String toString() {
            return "TraceWatch.Marker";
        }
    }

    /**
     * The watch's global listener: decides at each run's start and end, and passes every other event to the
     * recordings in flight, each of which takes only the events of its own threads. With nothing in flight an event
     * costs one read.
     */
    private final class Watcher implements CallListener {

        Watcher() {
            super();
        }

        @Override
        public void onRunStart(RuleContext ruleContext, Runnable<?> runnable) {
            try {
                runStarted(ruleContext, runnable);
            } catch (RuntimeException e) {
                logger.warn("A trace watch failed at a run's start. Ignoring.", e);
            }
            if (active.length != 0) forward(s -> s.onRunStart(ruleContext, runnable));
        }

        @Override
        public void onRunEnd(RuleContext ruleContext, Runnable<?> runnable, Object result, Exception exception) {
            try {
                runEnded(result, exception);
            } catch (RuntimeException e) {
                logger.warn("A trace watch failed at a run's end. Ignoring.", e);
            }
        }

        // Rules

        @Override public void onRuleStart(Rule rule) { if (active.length != 0) forward(s -> s.onRuleStart(rule)); }
        @Override public void onPreConditionCheck(Rule rule, Condition condition, boolean result) { if (active.length != 0) forward(s -> s.onPreConditionCheck(rule, condition, result)); }
        @Override public void onGiven(Rule rule, Condition condition, boolean result) { if (active.length != 0) forward(s -> s.onGiven(rule, condition, result)); }
        @Override public void onThen(Rule rule, Action action) { if (active.length != 0) forward(s -> s.onThen(rule, action)); }
        @Override public void onOtherwise(Rule rule, Action action) { if (active.length != 0) forward(s -> s.onOtherwise(rule, action)); }
        @Override public void onRuleError(Rule rule, Exception e) { if (active.length != 0) forward(s -> s.onRuleError(rule, e)); }
        @Override public void onRuleEnd(Rule rule, RuleResult result) { if (active.length != 0) forward(s -> s.onRuleEnd(rule, result)); }

        // Rule sets

        @Override public void onRuleSetStart(RuleSet<?> ruleSet, NamedScope ruleSetScope) { if (active.length != 0) forward(s -> s.onRuleSetStart(ruleSet, ruleSetScope)); }
        @Override public void onRuleSetPreConditionCheck(RuleSet<?> ruleSet, Condition condition, boolean result) { if (active.length != 0) forward(s -> s.onRuleSetPreConditionCheck(ruleSet, condition, result)); }
        @Override public void onRuleSetInitializer(RuleSet<?> ruleSet, Action initializer) { if (active.length != 0) forward(s -> s.onRuleSetInitializer(ruleSet, initializer)); }
        @Override public void onRuleSetRuleRun(RuleSet<?> ruleSet, Rule rule, RuleResult executionResult, RuleSetExecutionStatus status) { if (active.length != 0) forward(s -> s.onRuleSetRuleRun(ruleSet, rule, executionResult, status)); }
        @Override public void onRuleSetStop(RuleSet<?> ruleSet, Condition stopCondition, RuleSetExecutionStatus status) { if (active.length != 0) forward(s -> s.onRuleSetStop(ruleSet, stopCondition, status)); }
        @Override public void onRuleSetFinalizer(RuleSet<?> ruleSet, Action finalizer) { if (active.length != 0) forward(s -> s.onRuleSetFinalizer(ruleSet, finalizer)); }
        @Override public void onRuleSetResult(RuleSet<?> ruleSet, Function<?> resultExtractor, RuleSetExecutionStatus status) { if (active.length != 0) forward(s -> s.onRuleSetResult(ruleSet, resultExtractor, status)); }
        @Override public void onRuleSetError(RuleSet<?> ruleSet, RuleSetExecutionStatus status, Exception e) { if (active.length != 0) forward(s -> s.onRuleSetError(ruleSet, status, e)); }
        @Override public void onRuleSetEnd(RuleSet<?> ruleSet, NamedScope ruleSetScope, RuleSetExecutionStatus status) { if (active.length != 0) forward(s -> s.onRuleSetEnd(ruleSet, ruleSetScope, status)); }

        // Rule flows

        @Override public void onRuleFlowStart(RuleFlow<?> ruleFlow, NamedScope ruleFlowScope) { if (active.length != 0) forward(s -> s.onRuleFlowStart(ruleFlow, ruleFlowScope)); }
        @Override public void onRuleFlowCommandExecuted(RuleFlow<?> ruleFlow, RuleFlowCommand command) { if (active.length != 0) forward(s -> s.onRuleFlowCommandExecuted(ruleFlow, command)); }
        @Override public void onRuleFlowEarlyExit(RuleFlow<?> ruleFlow, Object result) { if (active.length != 0) forward(s -> s.onRuleFlowEarlyExit(ruleFlow, result)); }
        @Override public void onRuleFlowExceptionHandled(RuleFlow<?> ruleFlow, Exception e, boolean stepLevel) { if (active.length != 0) forward(s -> s.onRuleFlowExceptionHandled(ruleFlow, e, stepLevel)); }
        @Override public void onRuleFlowFinalizer(RuleFlow<?> ruleFlow, Action finalizer) { if (active.length != 0) forward(s -> s.onRuleFlowFinalizer(ruleFlow, finalizer)); }
        @Override public void onRuleFlowResult(RuleFlow<?> ruleFlow, Function<?> resultExtractor) { if (active.length != 0) forward(s -> s.onRuleFlowResult(ruleFlow, resultExtractor)); }
        @Override public void onRuleFlowError(RuleFlow<?> ruleFlow, Exception e) { if (active.length != 0) forward(s -> s.onRuleFlowError(ruleFlow, e)); }
        @Override public void onRuleFlowEnd(RuleFlow<?> ruleFlow, NamedScope ruleFlowScope) { if (active.length != 0) forward(s -> s.onRuleFlowEnd(ruleFlow, ruleFlowScope)); }

        // Calls

        @Override public void onCallStart(RuleContext ruleContext, Runnable<?> runnable, List<ParameterMatch> matches, List<Object> values) { if (active.length != 0) forward(s -> s.onCallStart(ruleContext, runnable, matches, values)); }
        @Override public void onCallEnd(RuleContext ruleContext, Runnable<?> runnable, Object result, Exception exception) { if (active.length != 0) forward(s -> s.onCallEnd(ruleContext, runnable, result, exception)); }
        @Override public void onBindStart(RuleContext ruleContext, RuleFlow<?> ruleFlow, BindCommand command) { if (active.length != 0) forward(s -> s.onBindStart(ruleContext, ruleFlow, command)); }
        @Override public void onBindEnd(RuleContext ruleContext, RuleFlow<?> ruleFlow, BindCommand command, Exception exception) { if (active.length != 0) forward(s -> s.onBindEnd(ruleContext, ruleFlow, command, exception)); }
        @Override public void onIteration(RuleContext ruleContext, RuleFlow<?> ruleFlow, ForEachCommand command, int index, Object item) { if (active.length != 0) forward(s -> s.onIteration(ruleContext, ruleFlow, command, index, item)); }
        @Override public void onIterationEnd(RuleContext ruleContext, RuleFlow<?> ruleFlow, ForEachCommand command, int index, Exception exception) { if (active.length != 0) forward(s -> s.onIterationEnd(ruleContext, ruleFlow, command, index, exception)); }
        @Override public void onScriptReads(RuleContext ruleContext, Script<?> script, java.util.Map<String, Object> reads) { if (active.length != 0) forward(s -> s.onScriptReads(ruleContext, script, reads)); }
        @Override public void onInputCheck(RuleContext ruleContext, Object owner, List<InputParameter<?>> parameters, RuntimeException failure) { if (active.length != 0) forward(s -> s.onInputCheck(ruleContext, owner, parameters, failure)); }
        @Override public void onDecision(RuleContext ruleContext, java.util.Map<String, Object> inputs, Decision decision) { if (active.length != 0) forward(s -> s.onDecision(ruleContext, inputs, decision)); }

        // Hand-offs: only the recording that follows the handing thread gives a token, so the first one is it;
        // inside a top-level run that is not recorded, the token says so.

        @Override
        public Object onHandOff(RuleContext ruleContext) {
            for (RecordingSession session : active) {
                try {
                    Object token = session.onHandOff(ruleContext);
                    if (token != null) return token;
                } catch (RuntimeException e) {
                    logger.warn("A watched recording failed on a hand-off. Ignoring.", e);
                }
            }
            return skipToken();
        }

        @Override
        public void onTaskStart(Object token) {
            if (token == SKIP) {
                coveredTaskStarted();
                return;
            }
            RecordingSession session = RecordingSession.ofToken(token);
            if (session == null) return;
            // Work handed off by a recorded run belongs to that run, also once it has ended: never a run of its own.
            coveredTaskStarted();
            try {
                session.onTaskStart(token);
            } catch (RuntimeException e) {
                logger.warn("A watched recording failed on a task start. Ignoring.", e);
            }
        }

        @Override
        public void onTaskEnd(Object token) {
            if (token == SKIP) {
                coveredTaskEnded();
                return;
            }
            RecordingSession session = RecordingSession.ofToken(token);
            if (session == null) return;
            try {
                // Also after the session ended: closes what the task left on this thread.
                session.onTaskEnd(token);
            } catch (RuntimeException e) {
                logger.warn("A watched recording failed on a task end. Ignoring.", e);
            }
            coveredTaskEnded();
        }

        @Override
        public String toString() {
            return "TraceWatch.Watcher";
        }
    }
}
