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

import org.rulii.bind.Binding;
import org.rulii.bind.Bindings;
import org.rulii.bind.NamedScope;
import org.rulii.bind.ReservedBindings;
import org.rulii.bind.match.ParameterMatch;
import org.rulii.context.RuleContext;
import org.rulii.decisiontable.Decision;
import org.rulii.decisiontable.DecisionTable;
import org.rulii.decisiontable.Match;
import org.rulii.lib.apache.commons.logging.Log;
import org.rulii.lib.apache.commons.logging.LogFactory;
import org.rulii.model.InputParameter;
import org.rulii.model.ParameterDefinition;
import org.rulii.model.Runnable;
import org.rulii.model.action.Action;
import org.rulii.model.action.ChainedAction;
import org.rulii.model.condition.Condition;
import org.rulii.model.function.Function;
import org.rulii.rule.Rule;
import org.rulii.rule.RuleResult;
import org.rulii.ruleflow.RuleFlow;
import org.rulii.ruleflow.command.AsyncRunCommand;
import org.rulii.ruleflow.command.BindCommand;
import org.rulii.ruleflow.command.ContainerCommand;
import org.rulii.ruleflow.command.ForEachCommand;
import org.rulii.ruleflow.command.ReturningCommand;
import org.rulii.ruleflow.command.RuleFlowCommand;
import org.rulii.ruleflow.command.RunCommand;
import org.rulii.ruleflow.command.WhenCommand;
import org.rulii.ruleset.RuleSet;
import org.rulii.ruleset.RuleSetExecutionStatus;
import org.rulii.script.Script;
import org.rulii.trace.CallListener;
import org.rulii.trace.ContextTracer;
import org.rulii.validation.RuleViolation;
import org.rulii.validation.RuleViolations;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * One recording: the call listener that builds a {@link RuleTrace}.
 *
 * <p>It is registered as a global call listener for as long as it records, and takes an event only on a thread that
 * belongs to the recording: the thread that started a {@code run} or {@code capture}; a thread running work handed
 * off with this recording's token ({@link #onHandOff}); a thread inside a node this recording opened (so a nested
 * {@code run(bindings)} with a fresh context is followed). For {@code attach}, a {@link Marker} on the context's own
 * tracer marks the thread before each of that context's events reaches the global listeners (the tracer tells its
 * own call listeners first), so the event is taken once, on any thread.
 *
 * <p>Each thread has its own stack of frames (a {@link ThreadLocal} of this recording), so recording takes no lock;
 * only adding a child to a node shared by threads synchronizes, on that node's list.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
final class RecordingSession implements CallListener {

    private static final Log logger = LogFactory.getLog(RecordingSession.class);
    private static final AtomicLong ids = new AtomicLong();
    private static final String RULE_VIOLATIONS = "ruleViolations";

    private static final int ENTRY = 0;
    private static final int CALL = 1;
    private static final int JOIN = 2;
    /** A for-each iteration: the parent of what its body runs, transparent to call kinds and script reads. */
    private static final int GROUP = 3;

    private final TraceRecorder recorder;
    /** The masked values seen, to hide them in messages; null when the recorder masks nothing. */
    private final MaskedTexts masks;
    private final TraceInfo info;
    private final TraceNode.Clock clock;
    private final RuleContext ruleContext;
    private final Thread owner;
    private final Marker marker;
    private final List<TraceNode> roots = Collections.synchronizedList(new ArrayList<>());
    private final AtomicInteger nodes = new AtomicInteger();
    private final AtomicInteger positions = new AtomicInteger();
    private final ThreadLocal<ThreadState> threads = new ThreadLocal<>();
    private final Object finishLock = new Object();
    private volatile boolean active;
    private boolean finished;
    private volatile boolean truncated;
    private Map<String, RecordedValue> startBindings;

    RecordingSession(TraceRecorder recorder, TraceInfo.Mode mode, RuleContext ruleContext, String name) {
        super();
        this.recorder = recorder;
        this.masks = recorder.isMasking() ? new MaskedTexts(recorder) : null;
        this.ruleContext = ruleContext;
        Instant now = Instant.now();
        this.clock = new TraceNode.Clock(now, System.nanoTime());
        this.info = new TraceInfo(ids.incrementAndGet(), mode, now, Thread.currentThread().getName(), name);
        this.owner = mode == TraceInfo.Mode.ATTACH ? null : Thread.currentThread();
        this.marker = mode == TraceInfo.Mode.ATTACH ? new Marker() : null;
    }

    TraceInfo getInfo() {
        return info;
    }

    boolean isActive() {
        return active;
    }

    void start() {
        for (TraceListener listener : recorder.getListeners()) {
            try {
                listener.onTraceStart(info);
            } catch (Exception e) {
                logger.warn("Trace listener [" + listener + "] threw an exception on trace start. Ignoring.", e);
            }
        }

        if (masks != null && ruleContext != null) masks.see(ruleContext);
        // Where the run starts from: taken once, before anything runs.
        if (recorder.isValues() && ruleContext != null) startBindings = recorded(snapshot(ruleContext));
        active = true;
        // A watched run's events come through its TraceWatch, which hears them for all its runs.
        if (!isWatched()) ContextTracer.addGlobalListener((CallListener) this);
        if (marker != null) ruleContext.getContextTracer().addCallListener(marker);
    }

    private boolean isWatched() {
        return info.mode() == TraceInfo.Mode.WATCH;
    }

    /**
     * Whether the calling thread is inside this recording: a thread it follows with something open on it (a run, a
     * call, handed-off work). A watch starts no new trace on such a thread.
     */
    boolean follows() {
        if (!active) return false;
        ThreadState state = threads.get();
        return state != null && !state.frames.isEmpty();
    }

    RuleTrace finish(Object result, Exception exception, boolean keepResult) {
        RuleTrace trace = complete(result, exception, keepResult);
        deliver(trace);
        return trace;
    }

    /**
     * Ends the recording and builds its trace, without telling the listeners ({@link #deliver} or {@link #drop}).
     */
    RuleTrace complete(Object result, Exception exception, boolean keepResult) {
        synchronized (finishLock) {
            if (finished) throw new IllegalStateException("This recording was already stopped.");
            finished = true;
        }

        active = false;
        if (!isWatched()) ContextTracer.removeGlobalListener((CallListener) this);
        if (marker != null) ruleContext.getContextTracer().removeCallListener(marker);
        threads.remove();

        if (masks != null && ruleContext != null) masks.see(ruleContext);
        Duration duration = Duration.ofNanos(System.nanoTime() - clock.startNanos());
        RecordedValue resultValue = keepResult && recorder.isValues() && exception == null
                ? record(null, result) : null;
        Bindings bindings = recorder.isReferences() && ruleContext != null ? ruleContext.getBindings() : null;
        Map<String, RecordedValue> endBindings = recorder.isValues() && ruleContext != null
                ? recorded(snapshot(ruleContext)) : null;
        List<TraceNode> top;

        synchronized (roots) {
            top = new ArrayList<>(roots);
        }

        // Without a ruleViolations binding at the end (a validating rule set binds its own, gone with its scope; a
        // capture has no context), the violations are those the recorded rules added.
        List<RuleViolation> violations = readViolations();
        List<RuleViolation> added = violations == null || masks != null ? addedByRules(top) : null;
        if (masks != null && added != null) added.forEach(masks::see);
        if (masks != null && violations != null) violations.forEach(masks::see);
        if (violations == null) violations = added;

        return new RuleTrace(info, duration, top, keepResult ? result : null, resultValue, exception,
                violations, bindings, startBindings, endBindings, recorder.isValues(), truncated, masks);
    }

    /** Gives the completed trace to the listeners. */
    void deliver(RuleTrace trace) {
        for (TraceListener listener : recorder.getListeners()) {
            try {
                listener.onTraceEnd(trace);
            } catch (Exception e) {
                logger.warn("Trace listener [" + listener + "] threw an exception on trace end. Ignoring.", e);
            }
        }
    }

    /** Tells the listeners the completed trace was not kept. */
    void drop() {
        for (TraceListener listener : recorder.getListeners()) {
            try {
                listener.onTraceDropped(info);
            } catch (Exception e) {
                logger.warn("Trace listener [" + listener + "] threw an exception on trace drop. Ignoring.", e);
            }
        }
    }

    /**
     * The violations the recorded rules added, in the order the rules started, each once (a rule's own include those
     * of the runs started inside it); null when they added none.
     */
    private static List<RuleViolation> addedByRules(List<TraceNode> roots) {
        List<RuleRun> runs = new ArrayList<>();
        for (TraceNode root : roots) ruleRuns(root, runs);
        runs.sort(Comparator.comparingInt(RuleRun::getPosition));
        Set<RuleViolation> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        List<RuleViolation> result = new ArrayList<>();
        for (RuleRun run : runs) {
            for (RuleViolation violation : run.getViolations()) if (seen.add(violation)) result.add(violation);
        }
        return result.isEmpty() ? null : result;
    }

    private static void ruleRuns(TraceNode node, List<RuleRun> result) {
        if (node instanceof RuleRun run) result.add(run);
        for (TraceNode child : node.getChildren()) ruleRuns(child, result);
    }

    private List<RuleViolation> readViolations() {
        if (ruleContext == null) return null;

        try {
            Bindings bindings = ruleContext.getBindings();
            if (!bindings.contains(RULE_VIOLATIONS, RuleViolations.class)) return null;
            RuleViolations violations = bindings.getValue(RULE_VIOLATIONS, RuleViolations.class);
            return violations == null ? null : List.copyOf(violations.getViolations());
        } catch (RuntimeException e) {
            logger.warn("Could not read the violations of a recorded run. Ignoring.", e);
            return null;
        }
    }

    // Admission and frames

    /**
     * Returns the thread's state when this event belongs to the recording, else null. Always takes the mark the
     * {@link Marker} may have left for this event.
     */
    private ThreadState admit() {
        ThreadState state = threads.get();
        boolean marked = false;

        if (state != null && state.marked) {
            state.marked = false;
            marked = true;
        }

        if (!active) return null;
        if (marked) return state;
        if (state != null && !state.frames.isEmpty()) return state;

        if (owner != null && Thread.currentThread() == owner) {
            if (state == null) {
                state = new ThreadState();
                threads.set(state);
            }
            return state;
        }

        return null;
    }

    private boolean reserve(int depth) {
        if (depth > recorder.getMaxDepth() || nodes.incrementAndGet() > recorder.getMaxNodes()) {
            truncated = true;
            return false;
        }
        return true;
    }

    private void add(TraceNode node, TraceNode parent, int depth) {
        node.attachTo(parent, depth);
        if (parent == null) roots.add(node);
    }

    private <T extends TraceEntry> T openEntry(ThreadState state, Object subject, T entry) {
        Frame top = state.frames.peek();
        TraceNode parent = top == null ? null : top.attachTo;
        int depth = top == null ? 0 : top.depth + 1;
        boolean keep = (top == null || !top.dropAll) && reserve(depth);
        boolean rowOfTable = entry instanceof RuleRun && parent instanceof DecisionTableRun;

        if (keep) {
            add(entry, parent, depth);
            state.frames.push(new Frame(ENTRY, subject, entry, entry, depth, false, rowOfTable));
            return entry;
        }

        state.frames.push(new Frame(ENTRY, subject, null, parent, depth - 1, true, true));
        return null;
    }

    private static Frame find(ThreadState state, int type, Object subject) {
        for (Frame frame : state.frames) {
            if (frame.type == type && frame.subject == subject) return frame;
        }
        return null;
    }

    /**
     * The frame a call's kind is decided against: the top one, or the first below the iterations on top.
     */
    private static Frame kindScope(ThreadState state) {
        for (Frame frame : state.frames) {
            if (frame.type != GROUP) return frame;
        }
        return null;
    }

    private static TraceNode entryOf(ThreadState state, Object subject) {
        Frame frame = find(state, ENTRY, subject);
        return frame == null ? null : frame.node;
    }

    /**
     * Pops the frame and everything above it (left open: their end never came).
     */
    private void close(ThreadState state, Frame frame) {
        while (!state.frames.isEmpty()) {
            if (state.frames.pop() == frame) break;
        }
        if (state.frames.isEmpty() && Thread.currentThread() != owner) threads.remove();
    }

    private void endEntry(ThreadState state, Object subject) {
        Frame frame = find(state, ENTRY, subject);
        if (frame == null) return;
        if (frame.node != null) frame.node.finish();
        close(state, frame);
    }

    private TraceEntry newRun(Object owner) {
        if (owner instanceof DecisionTable table) return new DecisionTableRun(table, clock);
        if (owner instanceof RuleSet<?> ruleSet) return new RuleSetRun(ruleSet, clock);
        if (owner instanceof RuleFlow<?> ruleFlow) return new RuleFlowRun(ruleFlow, clock);
        return null;
    }

    private void takePendingCheck(ThreadState state, Object subject, TraceEntry entry) {
        InputCheck check = state.pendingOwner == subject ? state.pendingCheck : null;
        state.pendingOwner = null;
        state.pendingCheck = null;
        if (check == null) return;
        if (entry instanceof RuleSetRun run) run.setInputCheck(check);
        else if (entry instanceof RuleFlowRun run) run.setInputCheck(check);
    }

    // Rules

    @Override
    public void onRuleStart(Rule rule) {
        ThreadState state = admit();
        if (state == null) return;
        openEntry(state, rule, new RuleRun(rule, positions.incrementAndGet(), clock));
    }

    @Override
    public void onPreConditionCheck(Rule rule, Condition condition, boolean result) {
        ThreadState state = admit();
        if (state != null && entryOf(state, rule) instanceof RuleRun run) run.setPreCondition(result);
    }

    @Override
    public void onGiven(Rule rule, Condition condition, boolean result) {
        ThreadState state = admit();
        if (state != null && entryOf(state, rule) instanceof RuleRun run) run.setCondition(result);
    }

    @Override
    public void onThen(Rule rule, Action action) {
        ThreadState state = admit();
        if (state != null && entryOf(state, rule) instanceof RuleRun run) run.markThenRun();
    }

    @Override
    public void onOtherwise(Rule rule, Action action) {
        ThreadState state = admit();
        if (state != null && entryOf(state, rule) instanceof RuleRun run) run.markOtherwiseRun();
    }

    @Override
    public void onRuleError(Rule rule, Exception e) {
        ThreadState state = admit();
        if (state != null && entryOf(state, rule) instanceof RuleRun run) run.setException(e);
    }

    @Override
    public void onRuleEnd(Rule rule, RuleResult result) {
        ThreadState state = admit();
        if (state == null) return;
        Frame frame = find(state, ENTRY, rule);

        if (frame != null && frame.node instanceof RuleRun run) {
            if (result != null) run.setStatus(result.status());

            if (frame.violations != null) {
                List<RuleViolation> all = frame.violations.getViolations();
                if (all.size() > frame.violationsFrom) run.setViolations(all.subList(frame.violationsFrom, all.size()));
            }
        }

        endEntry(state, rule);
    }

    /**
     * At a rule's first call (the first event of the run that carries its context), notes the context's
     * {@code ruleViolations} and how many it holds, so the rule's end can tell which violations the rule added.
     */
    private static void watchViolations(Frame top, RuleContext ruleContext) {
        if (top == null || top.type != ENTRY || !(top.node instanceof RuleRun) || top.violationsWatched) return;
        top.violationsWatched = true;

        try {
            Bindings bindings = ruleContext.getBindings();
            if (!bindings.contains(RULE_VIOLATIONS, RuleViolations.class)) return;
            top.violations = bindings.getValue(RULE_VIOLATIONS, RuleViolations.class);
            top.violationsFrom = top.violations == null ? 0 : top.violations.size();
        } catch (RuntimeException e) {
            logger.warn("Could not read the violations around a recorded rule. Ignoring.", e);
        }
    }

    // Rule sets

    @Override
    public void onRuleSetStart(RuleSet<?> ruleSet, NamedScope ruleSetScope) {
        ThreadState state = admit();
        if (state == null) return;
        TraceEntry run = newRun(ruleSet);
        takePendingCheck(state, ruleSet, run);
        openEntry(state, ruleSet, run);
    }

    @Override
    public void onRuleSetPreConditionCheck(RuleSet<?> ruleSet, Condition condition, boolean result) {
        ThreadState state = admit();
        if (state != null && entryOf(state, ruleSet) instanceof RuleSetRun run) run.setPreCondition(result);
    }

    @Override
    public void onRuleSetInitializer(RuleSet<?> ruleSet, Action initializer) {
        ThreadState state = admit();
        if (state != null && entryOf(state, ruleSet) instanceof RuleSetRun run) run.markInitializerRun();
    }

    @Override
    public void onRuleSetRuleRun(RuleSet<?> ruleSet, Rule rule, RuleResult executionResult, RuleSetExecutionStatus status) {
        admit();
    }

    @Override
    public void onRuleSetStop(RuleSet<?> ruleSet, Condition stopCondition, RuleSetExecutionStatus status) {
        ThreadState state = admit();
        if (state != null && entryOf(state, ruleSet) instanceof RuleSetRun run) {
            List<RuleRun> rules = run.getRuleRuns();
            run.stop(stopCondition, rules.isEmpty() ? null : rules.get(rules.size() - 1));
        }
    }

    @Override
    public void onRuleSetFinalizer(RuleSet<?> ruleSet, Action finalizer) {
        ThreadState state = admit();
        if (state != null && entryOf(state, ruleSet) instanceof RuleSetRun run) run.markFinalizerRun();
    }

    @Override
    public void onRuleSetResult(RuleSet<?> ruleSet, Function<?> resultExtractor, RuleSetExecutionStatus status) {
        ThreadState state = admit();
        if (state != null && entryOf(state, ruleSet) instanceof RuleSetRun run) run.markResultExtracted();
    }

    @Override
    public void onRuleSetError(RuleSet<?> ruleSet, RuleSetExecutionStatus status, Exception e) {
        ThreadState state = admit();
        if (state != null && entryOf(state, ruleSet) instanceof RuleSetRun run) run.setException(e);
    }

    @Override
    public void onRuleSetEnd(RuleSet<?> ruleSet, NamedScope ruleSetScope, RuleSetExecutionStatus status) {
        ThreadState state = admit();
        if (state == null) return;
        if (entryOf(state, ruleSet) instanceof RuleSetRun run) run.setStatus(status);
        endEntry(state, ruleSet);
    }

    // Rule flows

    @Override
    public void onRuleFlowStart(RuleFlow<?> ruleFlow, NamedScope ruleFlowScope) {
        ThreadState state = admit();
        if (state == null) return;
        TraceEntry run = newRun(ruleFlow);
        takePendingCheck(state, ruleFlow, run);
        openEntry(state, ruleFlow, run);
    }

    @Override
    public void onRuleFlowCommandExecuted(RuleFlow<?> ruleFlow, RuleFlowCommand command) {
        ThreadState state = admit();
        if (state != null && openFlow(state, ruleFlow) instanceof RuleFlowRun run) run.addCommand(command);
    }

    @Override
    public void onRuleFlowEarlyExit(RuleFlow<?> ruleFlow, Object result) {
        ThreadState state = admit();
        if (state != null && openFlow(state, ruleFlow) instanceof RuleFlowRun run) {
            run.exitEarly(recorder.isValues() ? record(null, result) : null);
        }
    }

    @Override
    public void onRuleFlowExceptionHandled(RuleFlow<?> ruleFlow, Exception e, boolean stepLevel) {
        ThreadState state = admit();
        if (state != null && openFlow(state, ruleFlow) instanceof RuleFlowRun run) run.addHandledException(e);
    }

    @Override
    public void onRuleFlowFinalizer(RuleFlow<?> ruleFlow, Action finalizer) {
        ThreadState state = admit();
        if (state != null && entryOf(state, ruleFlow) instanceof RuleFlowRun run) run.markFinalizerRun();
    }

    @Override
    public void onRuleFlowResult(RuleFlow<?> ruleFlow, Function<?> resultExtractor) {
        ThreadState state = admit();
        if (state != null && entryOf(state, ruleFlow) instanceof RuleFlowRun run) run.markResultExtracted();
    }

    @Override
    public void onRuleFlowError(RuleFlow<?> ruleFlow, Exception e) {
        ThreadState state = admit();
        if (state != null && entryOf(state, ruleFlow) instanceof RuleFlowRun run) run.setException(e);
    }

    @Override
    public void onRuleFlowEnd(RuleFlow<?> ruleFlow, NamedScope ruleFlowScope) {
        ThreadState state = admit();
        if (state == null) return;
        endEntry(state, ruleFlow);
    }

    /**
     * The flow's open run: on this thread's stack, else above the work this thread runs for it (an async step's
     * commands and handlers run on the step's thread).
     */
    private static TraceNode openFlow(ThreadState state, RuleFlow<?> ruleFlow) {
        TraceNode result = entryOf(state, ruleFlow);
        if (result != null) return result;

        for (Frame frame : state.frames) {
            for (TraceNode node = frame.attachTo; node != null; node = node.getParent()) {
                if (node instanceof RuleFlowRun run && run.getRuleFlow() == ruleFlow) return run;
            }
        }

        return null;
    }

    // Calls

    @Override
    public void onRunStart(RuleContext ruleContext, Runnable<?> runnable) {
        if (admit() != null && masks != null) masks.see(ruleContext);
    }

    @Override
    public void onCallStart(RuleContext ruleContext, Runnable<?> runnable, List<ParameterMatch> matches,
                            List<Object> values) {
        ThreadState state = admit();
        if (state == null) return;
        Frame top = state.frames.peek();
        watchViolations(top, ruleContext);
        if (masks != null) {
            masks.see(ruleContext);
            masks.see(matches, values);
        }
        if (!recorder.isValues()) return;

        TraceNode parent = top == null ? null : top.attachTo;
        int depth = top == null ? 0 : top.depth + 1;
        boolean dropAll = top != null && top.dropAll;
        boolean drop = dropAll || top != null && top.dropCalls;
        // An iteration is the parent, but what the call is comes from the run around it.
        Frame scope = kindScope(state);
        TraceNode owner = scope == null ? null : scope.attachTo;
        CallKind kind = scope != null && scope.type != CALL && owner instanceof TraceEntry entry
                ? kindOf(entry, runnable) : CallKind.OTHER;

        // A decision table's start step (reading its inputs), stop condition and result extractor are its own
        // machinery; an initializer the user gave the table is recorded.
        if (owner instanceof DecisionTableRun table && scope.type != CALL
                && (kind == CallKind.STOP_CONDITION || kind == CallKind.RESULT
                    || kind == CallKind.INITIALIZER && isTableStart(table, runnable))) {
            drop = true;
        }

        if (!drop && reserve(depth)) {
            Call call = new Call(kind, runnable, arguments(matches, values), clock);
            add(call, parent, depth);
            Frame frame = new Frame(CALL, runnable, call, call, depth, false, false);

            if (runnable instanceof Action) {
                frame.ruleContext = ruleContext;
                frame.before = snapshot(ruleContext);
                frame.matches = matches;
                frame.values = values;
                frame.unboundBefore = unboundArguments(matches, values);
            }

            state.frames.push(frame);
            return;
        }

        // Not recorded: neither are the calls inside it; runs inside it go where it would have gone.
        boolean limited = !drop;
        state.frames.push(new Frame(CALL, runnable, null, parent, depth - 1, dropAll || limited, true));
    }

    @Override
    public void onCallEnd(RuleContext ruleContext, Runnable<?> runnable, Object result, Exception exception) {
        ThreadState state = admit();
        if (state == null) return;
        // What the call itself bound, before its exception or its changes are recorded.
        if (masks != null && (exception != null || runnable instanceof Action)) masks.see(ruleContext);
        if (!recorder.isValues()) return;
        Frame frame = find(state, CALL, runnable);
        if (frame == null) return;

        if (frame.node instanceof Call call) {
            if (exception != null) call.setException(exception);
            else if (!(runnable instanceof Action)) call.setResult(record(null, result));
            if (frame.before != null) call.setChanges(changes(frame));
            call.finish();
        }

        close(state, frame);
    }

    @Override
    public void onBindStart(RuleContext ruleContext, RuleFlow<?> ruleFlow, BindCommand command) {
        ThreadState state = admit();
        if (state == null || !recorder.isValues()) return;

        Frame top = state.frames.peek();
        TraceNode parent = top == null ? null : top.attachTo;
        int depth = top == null ? 0 : top.depth + 1;
        boolean dropAll = top != null && top.dropAll;
        boolean drop = dropAll || top != null && top.dropCalls;

        if (!drop && reserve(depth)) {
            Call call = new Call(CallKind.BIND, "bind", List.of(), clock);
            add(call, parent, depth);
            Frame frame = new Frame(CALL, command, call, call, depth, false, false);
            frame.ruleContext = ruleContext;
            frame.before = snapshot(ruleContext);
            state.frames.push(frame);
            return;
        }

        state.frames.push(new Frame(CALL, command, null, parent, depth - 1, dropAll || !drop, true));
    }

    @Override
    public void onBindEnd(RuleContext ruleContext, RuleFlow<?> ruleFlow, BindCommand command, Exception exception) {
        ThreadState state = admit();
        if (state == null) return;
        if (masks != null) masks.see(ruleContext);
        if (!recorder.isValues()) return;
        Frame frame = find(state, CALL, command);
        if (frame == null) return;

        if (frame.node instanceof Call call) {
            if (exception != null) call.setException(exception);
            call.setChanges(changes(frame));
            call.finish();
        }

        close(state, frame);
    }

    @Override
    public void onIteration(RuleContext ruleContext, RuleFlow<?> ruleFlow, ForEachCommand command, int index,
                            Object item) {
        ThreadState state = admit();
        if (state == null || !recorder.isValues()) return;

        Frame top = state.frames.peek();
        TraceNode parent = top == null ? null : top.attachTo;
        int depth = top == null ? 0 : top.depth + 1;
        boolean dropAll = top != null && top.dropAll;
        boolean drop = dropAll || top != null && top.dropCalls;

        if (!drop && reserve(depth)) {
            String itemName = command.getElementBindingName();
            List<Argument> arguments = List.of(
                    new Argument("index", int.class.getName(), ForEachCommand.INDEX_BINDING_NAME,
                            record("index", index)),
                    new Argument(itemName, Object.class.getName(), itemName, record(itemName, item)));
            Call call = new Call(CallKind.ITERATION, "iteration", arguments, clock);
            add(call, parent, depth);
            state.frames.push(new Frame(GROUP, command, call, call, depth, false, false));
            return;
        }

        // Not recorded: what the body runs goes where the iteration would have gone (or is dropped with it).
        state.frames.push(new Frame(GROUP, command, null, parent, depth - 1, dropAll || !drop, drop));
    }

    @Override
    public void onIterationEnd(RuleContext ruleContext, RuleFlow<?> ruleFlow, ForEachCommand command, int index,
                               Exception exception) {
        ThreadState state = admit();
        if (state == null || !recorder.isValues()) return;
        Frame frame = find(state, GROUP, command);
        if (frame == null) return;

        if (frame.node instanceof Call call) {
            if (exception != null) call.setException(exception);
            call.finish();
        }

        close(state, frame);
    }

    @Override
    public void onScriptReads(RuleContext ruleContext, Script<?> script, Map<String, Object> reads) {
        ThreadState state = admit();
        if (state == null || !recorder.isValues()) return;

        for (Frame frame : state.frames) {
            if (frame.type != CALL) continue;

            if (frame.node instanceof Call call) {
                Map<String, RecordedValue> recorded = new LinkedHashMap<>();
                reads.forEach((name, value) -> recorded.put(name, record(name, value)));
                call.setScript(script.getLanguageName(), script.getScript(), recorded);
            }

            return;
        }
    }

    @Override
    public void onInputCheck(RuleContext ruleContext, Object owner, List<InputParameter<?>> parameters,
                             RuntimeException failure) {
        ThreadState state = admit();
        if (state == null) return;

        List<Argument> inputs = new ArrayList<>();
        if (recorder.isValues()) {
            Bindings bindings = ruleContext.getBindings();
            for (InputParameter<?> parameter : parameters) {
                String name = parameter.name();
                boolean bound = bindings.contains(name);
                Object value = bound ? bindings.getValue(name) : null;
                inputs.add(new Argument(name, parameter.type().getName(), bound ? name : null,
                        record(name, value)));
            }
        }

        InputCheck check = new InputCheck(failure, inputs);

        if (failure == null) {
            state.pendingOwner = owner;
            state.pendingCheck = check;
            return;
        }

        // The run ends here: no start event follows, so record it now.
        TraceEntry run = newRun(owner);
        if (run == null) return;
        if (run instanceof RuleSetRun ruleSetRun) ruleSetRun.setInputCheck(check);
        else ((RuleFlowRun) run).setInputCheck(check);
        run.setException(failure);
        TraceEntry kept = openEntry(state, owner, run);
        if (kept != null) kept.finish();
        close(state, state.frames.peek());
    }

    @Override
    public void onDecision(RuleContext ruleContext, Map<String, Object> inputs, Decision decision) {
        ThreadState state = admit();
        if (state == null) return;

        for (Frame frame : state.frames) {
            if (frame.type == ENTRY && frame.node instanceof DecisionTableRun run) {
                boolean values = recorder.isValues();
                Map<String, RecordedValue> recordedInputs = new LinkedHashMap<>();
                if (values) inputs.forEach((name, value) -> recordedInputs.put(name, record(name, value)));
                List<DecisionTableRun.MatchedRow> rows = new ArrayList<>();

                for (Match match : decision.getMatches()) {
                    Map<String, RecordedValue> outputs = new LinkedHashMap<>();
                    if (values) match.getOutputs().forEach((name, value) -> outputs.put(name, record(name, value)));
                    rows.add(new DecisionTableRun.MatchedRow(match.getRowNumber(), match.getRowId(), match.getRuleName(),
                            Collections.unmodifiableMap(outputs)));
                }

                run.decide(recordedInputs, rows, decision.isDefault(), recorder.isReferences() ? decision : null);
                return;
            }
        }
    }

    // Hand-offs

    @Override
    public Object onHandOff(RuleContext ruleContext) {
        ThreadState state = admit();
        if (state == null) return null;
        Frame top = state.frames.peek();
        if (top == null) return new Join(this, null, -1, false);
        return new Join(this, top.attachTo, top.depth, top.dropAll);
    }

    @Override
    public void onTaskStart(Object token) {
        ThreadState state = threads.get();
        if (state != null) state.marked = false;
        if (!(token instanceof Join join) || join.session() != this || !active) return;

        if (state == null) {
            state = new ThreadState();
            threads.set(state);
        }

        state.frames.push(new Frame(JOIN, join, null, join.attachTo(), join.depth(), join.dropAll(), false));
    }

    @Override
    public void onTaskEnd(Object token) {
        ThreadState state = threads.get();
        if (state != null) state.marked = false;
        if (state == null || !(token instanceof Join join) || join.session() != this) return;
        Frame frame = find(state, JOIN, join);
        if (frame != null) close(state, frame);
    }

    /**
     * The recording a hand-off token belongs to.
     *
     * @param token a token from {@link #onHandOff}, or any other.
     * @return its recording; null when it is not a recording's token.
     */
    static RecordingSession ofToken(Object token) {
        return token instanceof Join join ? join.session() : null;
    }

    // Values

    private RecordedValue record(String name, Object value) {
        if (masks != null) masks.see(name, value);
        return recorder.record(name, value, masks);
    }

    private List<Argument> arguments(List<ParameterMatch> matches, List<Object> values) {
        List<Argument> result = new ArrayList<>(matches.size());

        for (int i = 0; i < matches.size(); i++) {
            ParameterMatch match = matches.get(i);
            ParameterDefinition definition = match.getDefinition();
            Binding<Object> binding = match.getBinding();
            String bindingName = binding != null ? binding.getName() : null;
            Object value = i < values.size() ? values.get(i) : null;
            String maskName = bindingName != null && recorder.getMaskedNames().contains(bindingName)
                    ? bindingName : definition.getName();
            result.add(new Argument(definition.getName(), definition.getType().getTypeName(), bindingName,
                    record(maskName, value)));
        }

        return result;
    }

    /**
     * Each argument that did not come from a binding (so the binding snapshot cannot see it change): its value and
     * recorded text.
     */
    private Map<String, Seen> unboundArguments(List<ParameterMatch> matches, List<Object> values) {
        Map<String, Seen> result = new LinkedHashMap<>();

        for (int i = 0; i < matches.size() && i < values.size(); i++) {
            ParameterMatch match = matches.get(i);
            Object value = values.get(i);
            if (match.getBinding() != null || value == null || isLeftOut(value)) continue;
            String name = match.getDefinition().getName();
            result.put(name, seen(name, value));
        }

        return result;
    }

    /**
     * What a snapshot keeps of a value: the object, its recorded text and its hash code (null when
     * {@code hashCode()} throws).
     */
    private Seen seen(String name, Object value) {
        Integer hash;
        try {
            hash = value == null ? 0 : value.hashCode();
        } catch (RuntimeException e) {
            hash = null;    // no hash: the text decides
        }
        return new Seen(value, record(name, value), hash);
    }

    /**
     * Values a snapshot leaves out: bindings and contexts (they hold everything else), and rule violations (the
     * trace records them per rule and per run).
     */
    private static boolean isLeftOut(Object value) {
        return value instanceof Bindings || value instanceof RuleContext || value instanceof RuleViolations;
    }

    /**
     * Every binding visible in the context (the innermost of a shadowed name), by name: the value and its recorded
     * text. Leaves out the reserved bindings and the values {@link #isLeftOut} names.
     */
    private Map<String, Seen> snapshot(RuleContext ruleContext) {
        Map<String, Seen> result = new TreeMap<>();

        try {
            Map<String, Binding<?>> visible = new TreeMap<>();
            for (Binding<?> binding : ruleContext.getBindings()) {
                visible.put(binding.getName(), binding);        // root to current: the innermost wins
            }

            for (Binding<?> binding : visible.values()) {
                String name = binding.getName();
                if (ReservedBindings.isReserved(name)) continue;
                Object value = binding.getValue();
                if (isLeftOut(value)) continue;                 // an inner one hides the outer value too
                result.put(name, seen(name, value));
            }
        } catch (RuntimeException e) {
            logger.warn("Could not read the bindings around a recorded action. Ignoring.", e);
        }

        return result;
    }

    private static Map<String, RecordedValue> recorded(Map<String, Seen> snapshot) {
        Map<String, RecordedValue> result = new LinkedHashMap<>();
        snapshot.forEach((name, seen) -> result.put(name, seen.recorded()));
        return result;
    }

    private List<Change> changes(Frame frame) {
        List<Change> result = new ArrayList<>();
        Map<String, Seen> after = snapshot(frame.ruleContext);

        for (Map.Entry<String, Seen> entry : frame.before.entrySet()) {
            Seen now = after.get(entry.getKey());
            if (now == null) result.add(new Change(entry.getKey(), entry.getValue().recorded(), null, false));
            else if (changed(entry.getValue(), now)) result.add(new Change(entry.getKey(), entry.getValue().recorded(), now.recorded(), false));
        }

        for (Map.Entry<String, Seen> entry : after.entrySet()) {
            if (!frame.before.containsKey(entry.getKey())) result.add(new Change(entry.getKey(), null, entry.getValue().recorded(), false));
        }

        if (frame.matches == null) return result;
        Map<String, Seen> argumentsAfter = unboundArguments(frame.matches, frame.values);
        for (Map.Entry<String, Seen> entry : frame.unboundBefore.entrySet()) {
            Seen now = argumentsAfter.get(entry.getKey());
            if (now != null && changed(entry.getValue(), now)) result.add(new Change(entry.getKey(), entry.getValue().recorded(), now.recorded(), true));
        }

        return result;
    }

    /**
     * Whether a value changed: a different object changed when it is not {@code equals} to the old one; the same
     * object (changed in place: a list added to, a setter called) when its hash code or its text changed. The hash
     * code catches a field the text does not show (cut, masked, or not printed by {@code toString()}); the text
     * catches a class with no hash code of its own (the identity hash never changes). Hash code and text also decide
     * when {@code equals} throws.
     */
    private static boolean changed(Seen before, Seen after) {
        if (before.value() != after.value()) {
            try {
                return !Objects.equals(before.value(), after.value());
            } catch (RuntimeException e) {
                // fall back below
            }
        }
        if (before.hash() != null && after.hash() != null && !before.hash().equals(after.hash())) return true;
        RecordedValue a = before.recorded();
        RecordedValue b = after.recorded();
        return !(Objects.equals(a.getTypeName(), b.getTypeName()) && a.getText().equals(b.getText()));
    }

    // Call kinds

    private static CallKind kindOf(TraceEntry entry, Runnable<?> runnable) {
        if (entry instanceof RuleRun run) {
            Rule rule = run.getRule();
            if (runnable == rule.getPreCondition()) return CallKind.PRE_CONDITION;
            if (runnable == rule.getCondition()) return CallKind.CONDITION;
            if (rule.getActions() != null) {
                for (Action action : rule.getActions()) {
                    if (action == runnable) return CallKind.ACTION;
                }
            }
            if (runnable == rule.getOtherwiseAction()) return CallKind.OTHERWISE;
        } else if (entry instanceof RuleSetRun run) {
            RuleSet<?> ruleSet = run.getRuleSet();
            if (runnable == ruleSet.getPreCondition()) return CallKind.PRE_CONDITION;
            if (isPartOf(ruleSet.getInitializer(), runnable)) return CallKind.INITIALIZER;
            if (runnable == ruleSet.getStopCondition()) return CallKind.STOP_CONDITION;
            if (runnable == ruleSet.getFinalizer()) return CallKind.FINALIZER;
            if (runnable == ruleSet.getResultExtractor()) return CallKind.RESULT;
            if (runnable == ruleSet.getErrorHandler()) return CallKind.ERROR_HANDLER;
        } else if (entry instanceof RuleFlowRun run) {
            RuleFlow<?> ruleFlow = run.getRuleFlow();
            if (runnable == ruleFlow.getFinalizer()) return CallKind.FINALIZER;
            if (runnable == ruleFlow.getResultExtractor()) return CallKind.RESULT;
            CallKind kind = commandKind(ruleFlow.getCommands(), runnable);
            if (kind != null) return kind;
        }

        return CallKind.OTHER;
    }

    /**
     * Whether the runnable is the action, or one of the actions it chains ({@code a.andThen(b)} runs a and b as
     * calls of their own; the chain itself is no call).
     */
    private static boolean isPartOf(Action action, Runnable<?> runnable) {
        if (action == runnable) return true;
        if (action instanceof ChainedAction chain) {
            return isPartOf(chain.getMainAction(), runnable) || isPartOf(chain.getChainedAction(), runnable);
        }
        return false;
    }

    /**
     * The decision table's own start step (reading its inputs): its initializer, or the first action of the chain
     * when the user gave one too.
     */
    private static boolean isTableStart(DecisionTableRun run, Runnable<?> runnable) {
        Action initializer = run.getRuleSet().getInitializer();
        while (initializer instanceof ChainedAction chain) initializer = chain.isAfter() ? chain.getMainAction() : chain.getChainedAction();
        return initializer == runnable;
    }

    private static CallKind commandKind(List<RuleFlowCommand> commands, Runnable<?> runnable) {
        if (commands == null) return null;

        for (RuleFlowCommand command : commands) {
            CallKind kind = null;

            if (command instanceof WhenCommand when) {
                if (when.getCondition() == runnable) return CallKind.WHEN;
                kind = commandKind(when.getOtherwiseBody(), runnable);
            } else if (command instanceof ForEachCommand forEach) {
                if (forEach.getListSource() == runnable) return CallKind.FOR_EACH;
                if (forEach.getStopCondition() == runnable) return CallKind.STOP_CONDITION;
            } else if (command instanceof ReturningCommand returning) {
                if (returning.getResultExtractor() == runnable) return CallKind.RESULT;
            } else if (command instanceof RunCommand run) {
                if (run.getRunnable() == runnable) return CallKind.STEP;
            } else if (command instanceof AsyncRunCommand run) {
                if (run.getRunnable() == runnable) return CallKind.STEP;
                kind = commandKind(run.getContinuation(), runnable);
            }

            if (kind == null && command instanceof ContainerCommand container) kind = commandKind(container.getBody(), runnable);
            if (kind != null) return kind;
        }

        return null;
    }

    @Override
    public String toString() {
        return "RecordingSession{" + info + "}";
    }

    /** What one thread has open in this recording. */
    private static final class ThreadState {

        final ArrayDeque<Frame> frames = new ArrayDeque<>();
        boolean marked;
        Object pendingOwner;
        InputCheck pendingCheck;
    }

    /**
     * A run, call or joined task open on a thread. {@code attachTo} is where what starts inside it goes (null: the
     * top of the trace), at {@code depth + 1}. {@code dropAll}: nothing inside it is recorded (a limit was reached);
     * {@code dropCalls}: calls inside it are not recorded.
     */
    private static final class Frame {

        final int type;
        final Object subject;
        final TraceNode node;
        final TraceNode attachTo;
        final int depth;
        final boolean dropAll;
        final boolean dropCalls;
        RuleContext ruleContext;
        Map<String, Seen> before;
        List<ParameterMatch> matches;
        List<Object> values;
        Map<String, Seen> unboundBefore;
        boolean violationsWatched;
        RuleViolations violations;
        int violationsFrom;

        Frame(int type, Object subject, TraceNode node, TraceNode attachTo, int depth, boolean dropAll, boolean dropCalls) {
            super();
            this.type = type;
            this.subject = subject;
            this.node = node;
            this.attachTo = attachTo;
            this.depth = depth;
            this.dropAll = dropAll;
            this.dropCalls = dropCalls;
        }
    }

    /**
     * A value as a snapshot saw it: the object itself (kept only while the call runs), its recorded text and its
     * hash code (null when {@code hashCode()} threw).
     */
    private record Seen(Object value, RecordedValue recorded, Integer hash) {}

    /** The token of a hand-off: where the work's runs go. */
    private record Join(RecordingSession session, TraceNode attachTo, int depth, boolean dropAll) {

        @Override
        public boolean equals(Object o) {
            return this == o;
        }

        @Override
        public int hashCode() {
            return System.identityHashCode(this);
        }
    }

    /**
     * Registered on an attached context's tracer: marks the thread so that the event, which reaches the recording
     * next through the global listeners, is taken. Overrides every event the recording takes, and only those.
     */
    private final class Marker implements CallListener {

        private void mark() {
            if (!active) return;
            ThreadState state = threads.get();

            if (state == null) {
                state = new ThreadState();
                threads.set(state);
            }

            state.marked = true;
        }

        @Override public void onRuleStart(Rule rule) { mark(); }
        @Override public void onPreConditionCheck(Rule rule, Condition condition, boolean result) { mark(); }
        @Override public void onGiven(Rule rule, Condition condition, boolean result) { mark(); }
        @Override public void onThen(Rule rule, Action action) { mark(); }
        @Override public void onOtherwise(Rule rule, Action action) { mark(); }
        @Override public void onRuleError(Rule rule, Exception e) { mark(); }
        @Override public void onRuleEnd(Rule rule, RuleResult result) { mark(); }
        @Override public void onRuleSetStart(RuleSet<?> ruleSet, NamedScope ruleSetScope) { mark(); }
        @Override public void onRuleSetPreConditionCheck(RuleSet<?> ruleSet, Condition condition, boolean result) { mark(); }
        @Override public void onRuleSetInitializer(RuleSet<?> ruleSet, Action initializer) { mark(); }
        @Override public void onRuleSetRuleRun(RuleSet<?> ruleSet, Rule rule, RuleResult executionResult, RuleSetExecutionStatus status) { mark(); }
        @Override public void onRuleSetStop(RuleSet<?> ruleSet, Condition stopCondition, RuleSetExecutionStatus status) { mark(); }
        @Override public void onRuleSetFinalizer(RuleSet<?> ruleSet, Action finalizer) { mark(); }
        @Override public void onRuleSetResult(RuleSet<?> ruleSet, Function<?> resultExtractor, RuleSetExecutionStatus status) { mark(); }
        @Override public void onRuleSetError(RuleSet<?> ruleSet, RuleSetExecutionStatus status, Exception e) { mark(); }
        @Override public void onRuleSetEnd(RuleSet<?> ruleSet, NamedScope ruleSetScope, RuleSetExecutionStatus status) { mark(); }
        @Override public void onRuleFlowStart(RuleFlow<?> ruleFlow, NamedScope ruleFlowScope) { mark(); }
        @Override public void onRuleFlowCommandExecuted(RuleFlow<?> ruleFlow, RuleFlowCommand command) { mark(); }
        @Override public void onRuleFlowEarlyExit(RuleFlow<?> ruleFlow, Object result) { mark(); }
        @Override public void onRuleFlowExceptionHandled(RuleFlow<?> ruleFlow, Exception e, boolean stepLevel) { mark(); }
        @Override public void onRuleFlowFinalizer(RuleFlow<?> ruleFlow, Action finalizer) { mark(); }
        @Override public void onRuleFlowResult(RuleFlow<?> ruleFlow, Function<?> resultExtractor) { mark(); }
        @Override public void onRuleFlowError(RuleFlow<?> ruleFlow, Exception e) { mark(); }
        @Override public void onRuleFlowEnd(RuleFlow<?> ruleFlow, NamedScope ruleFlowScope) { mark(); }
        @Override public void onRunStart(RuleContext ruleContext, Runnable<?> runnable) { mark(); }
        @Override public void onCallStart(RuleContext ruleContext, Runnable<?> runnable, List<ParameterMatch> matches, List<Object> values) { mark(); }
        @Override public void onCallEnd(RuleContext ruleContext, Runnable<?> runnable, Object result, Exception exception) { mark(); }
        @Override public void onScriptReads(RuleContext ruleContext, Script<?> script, Map<String, Object> reads) { mark(); }
        @Override public void onBindStart(RuleContext ruleContext, RuleFlow<?> ruleFlow, BindCommand command) { mark(); }
        @Override public void onBindEnd(RuleContext ruleContext, RuleFlow<?> ruleFlow, BindCommand command, Exception exception) { mark(); }
        @Override public void onIteration(RuleContext ruleContext, RuleFlow<?> ruleFlow, ForEachCommand command, int index, Object item) { mark(); }
        @Override public void onIterationEnd(RuleContext ruleContext, RuleFlow<?> ruleFlow, ForEachCommand command, int index, Exception exception) { mark(); }
        @Override public void onInputCheck(RuleContext ruleContext, Object owner, List<InputParameter<?>> parameters, RuntimeException failure) { mark(); }
        @Override public void onDecision(RuleContext ruleContext, Map<String, Object> inputs, Decision decision) { mark(); }
        @Override public Object onHandOff(RuleContext ruleContext) { mark(); return null; }
        @Override public void onTaskStart(Object token) { mark(); }
        @Override public void onTaskEnd(Object token) { mark(); }

        @Override
        public String toString() {
            return "RecordingSession.Marker{" + info.id() + "}";
        }
    }
}
