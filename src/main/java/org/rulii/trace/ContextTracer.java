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
package org.rulii.trace;

import org.rulii.bind.NamedScope;
import org.rulii.bind.match.ParameterMatch;
import org.rulii.context.RuleContext;
import org.rulii.decisiontable.Decision;
import org.rulii.lib.apache.commons.logging.Log;
import org.rulii.lib.apache.commons.logging.LogFactory;
import org.rulii.lib.spring.util.Assert;
import org.rulii.model.InputParameter;
import org.rulii.model.Runnable;
import org.rulii.model.action.Action;
import org.rulii.model.condition.Condition;
import org.rulii.model.function.Function;
import org.rulii.rule.Rule;
import org.rulii.rule.RuleListener;
import org.rulii.rule.RuleResult;
import org.rulii.ruleflow.RuleFlow;
import org.rulii.ruleflow.RuleFlowListener;
import org.rulii.ruleflow.command.BindCommand;
import org.rulii.ruleflow.command.ForEachCommand;
import org.rulii.ruleflow.command.RuleFlowCommand;
import org.rulii.ruleset.RuleSet;
import org.rulii.ruleset.RuleSetExecutionStatus;
import org.rulii.ruleset.RuleSetListener;
import org.rulii.script.Script;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * The tracer every {@link org.rulii.context.RuleContext} holds: it passes each event to the tracer the context was
 * given (its <em>delegate</em>, a {@link DefaultTracer} unless another was supplied), then to the global listeners.
 *
 * <p>A context wraps the tracer it is given in one of these (see {@link #wrap(Tracer)}), so
 * {@code ruleContext.getTracer()} returns this wrapper, not the object that was passed in. Adding and removing
 * listeners through it reaches the delegate; {@link #getDelegate()} returns the delegate itself. A custom tracer
 * that decorates another should decorate {@code getDelegate()}, not {@code getTracer()}: the wrapper tells the
 * global listeners, so decorating it tells them twice.
 *
 * <h2>Global listeners</h2>
 *
 * <p>A global listener receives the events of every run in the JVM, whichever context, tracer or thread the run
 * uses. It is a hook for tools that observe all runs, such as a test kit measuring rule coverage or a metrics
 * module; application tracing belongs on a context's own tracer. Things to know:
 * <ul>
 *   <li>The delegate is told first, then the global listeners in the order they were registered.</li>
 *   <li>A global listener that throws is logged and skipped: it never changes the outcome of a run, nor stops the
 *       other listeners.</li>
 *   <li>Events reach global listeners from many threads at once, so a global listener must be thread-safe.</li>
 *   <li>A listener is registered once; registering it again does nothing. A listener registered both globally
 *       and on a context's tracer receives each event twice.</li>
 *   <li>Adding or removing a global listener while rules run is safe; a firing already under way finishes with
 *       the listeners it started with.</li>
 *   <li>With no global listeners registered, a firing costs a field read beyond the delegate's own work.</li>
 * </ul>
 *
 * <h2>Call listeners</h2>
 *
 * <p>A {@link CallListener} also hears the details of a run: each call with the arguments resolved for it, what a
 * script read, the inputs and decision of a decision table, input checks, and the hand-off of work to another
 * thread. Attach one to this tracer ({@link #addCallListener(CallListener)}) to hear the runs of the contexts that
 * share it, or register one globally ({@link #addGlobalListener(CallListener)}). The engine asks
 * {@link #hasCallListeners()} before doing that work, so with none registered nothing more happens than before.
 * Work the engine hands to another thread goes through {@link #carry(org.rulii.context.RuleContext, Supplier)}.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
public final class ContextTracer implements Tracer {

    private static final Log logger = LogFactory.getLog(ContextTracer.class);

    private final Tracer delegate;

    // Call listeners attached to this tracer (shared by the contexts that share it); null while there are none, so
    // a context that nobody records costs nothing more than before.
    private volatile CallListener[] callListeners;

    private ContextTracer(Tracer delegate) {
        super();
        this.delegate = delegate;
    }

    /**
     * Returns the given tracer wrapped in a {@code ContextTracer}, or the tracer itself when it already is one.
     *
     * @param tracer the tracer to wrap; must not be null.
     * @return a {@code ContextTracer} delegating to the given tracer; never null.
     */
    public static ContextTracer wrap(Tracer tracer) {
        Assert.notNull(tracer, "tracer cannot be null.");
        return tracer instanceof ContextTracer contextTracer ? contextTracer : new ContextTracer(tracer);
    }

    /**
     * Registers a listener for the rule, rule set and rule flow events of every run in the JVM.
     *
     * <p>As with {@link Tracer#addListener(RuliiListener)}, Java picks the overload by the argument's static type:
     * pass the listener as a {@code RuliiListener} to register it for all three kinds of event. A
     * {@link CallListener} is registered as one, as {@link #addGlobalListener(CallListener)} does, whatever its
     * declared type.
     *
     * @param listener the listener; must not be null and must be thread-safe.
     */
    public static void addGlobalListener(RuliiListener listener) {
        Assert.notNull(listener, "listener cannot be null.");
        if (listener instanceof CallListener callListener) GlobalListeners.add(callListener);
        GlobalListeners.add((RuleListener) listener);
        GlobalListeners.add((RuleSetListener) listener);
        GlobalListeners.add((RuleFlowListener) listener);
    }

    /**
     * Removes a listener registered with {@link #addGlobalListener(RuliiListener)} from all three kinds of event,
     * and a {@link CallListener} from the call events too, whatever its declared type (left there, it would keep
     * every call in the JVM on the traced path).
     *
     * @param listener the listener; must not be null.
     * @return true if it was registered for any of them.
     */
    public static boolean removeGlobalListener(RuliiListener listener) {
        Assert.notNull(listener, "listener cannot be null.");
        boolean calls = listener instanceof CallListener callListener && GlobalListeners.remove(callListener);
        boolean rules = GlobalListeners.remove((RuleListener) listener);
        boolean ruleSets = GlobalListeners.remove((RuleSetListener) listener);
        boolean ruleFlows = GlobalListeners.remove((RuleFlowListener) listener);
        return rules || ruleSets || ruleFlows || calls;
    }

    /**
     * Registers a listener for the rule events of every run in the JVM.
     *
     * @param listener the listener; must not be null and must be thread-safe.
     */
    public static void addGlobalListener(RuleListener listener) {
        Assert.notNull(listener, "listener cannot be null.");
        GlobalListeners.add(listener);
    }

    /**
     * Removes a global rule listener.
     *
     * @param listener the listener; must not be null.
     * @return true if it was registered.
     */
    public static boolean removeGlobalListener(RuleListener listener) {
        Assert.notNull(listener, "listener cannot be null.");
        return GlobalListeners.remove(listener);
    }

    /**
     * Registers a listener for the rule set events of every run in the JVM.
     *
     * @param listener the listener; must not be null and must be thread-safe.
     */
    public static void addGlobalListener(RuleSetListener listener) {
        Assert.notNull(listener, "listener cannot be null.");
        GlobalListeners.add(listener);
    }

    /**
     * Removes a global rule set listener.
     *
     * @param listener the listener; must not be null.
     * @return true if it was registered.
     */
    public static boolean removeGlobalListener(RuleSetListener listener) {
        Assert.notNull(listener, "listener cannot be null.");
        return GlobalListeners.remove(listener);
    }

    /**
     * Registers a listener for the rule flow events of every run in the JVM.
     *
     * @param listener the listener; must not be null and must be thread-safe.
     */
    public static void addGlobalListener(RuleFlowListener listener) {
        Assert.notNull(listener, "listener cannot be null.");
        GlobalListeners.add(listener);
    }

    /**
     * Removes a global rule flow listener.
     *
     * @param listener the listener; must not be null.
     * @return true if it was registered.
     */
    public static boolean removeGlobalListener(RuleFlowListener listener) {
        Assert.notNull(listener, "listener cannot be null.");
        return GlobalListeners.remove(listener);
    }

    /**
     * Registers a call listener for every run in the JVM: it receives the {@link CallListener} events and, as a
     * {@link RuliiListener}, the rule, rule set and rule flow events, as {@link #addGlobalListener(RuliiListener)}
     * does. While one is registered, every call in the JVM hands over its arguments and every script records what
     * it reads.
     *
     * @param listener the listener; must not be null and must be thread-safe.
     */
    public static void addGlobalListener(CallListener listener) {
        addGlobalListener((RuliiListener) listener);    // which registers a call listener as one
    }

    /**
     * Removes a listener registered with {@link #addGlobalListener(CallListener)}.
     *
     * @param listener the listener; must not be null.
     * @return true if it was registered for any event.
     */
    public static boolean removeGlobalListener(CallListener listener) {
        return removeGlobalListener((RuliiListener) listener);    // which removes a call listener as one
    }

    /**
     * Registers a call listener on this tracer: it receives the {@link CallListener} events and the rule, rule set
     * and rule flow events of every run through a context holding this tracer (the context it was taken from and
     * those sharing it: forks, {@code asImmutable()}, {@code withLocalBindings()}, contexts built
     * {@code with(...)} it). Told after the delegate, before the global listeners. Registering it again does
     * nothing.
     *
     * @param listener the listener; must not be null and must be thread-safe when the runs use other threads.
     */
    public synchronized void addCallListener(CallListener listener) {
        Assert.notNull(listener, "listener cannot be null.");
        CallListener[] current = callListeners;

        if (current == null) {
            callListeners = new CallListener[] {listener};
            return;
        }

        for (CallListener existing : current) {
            if (existing.equals(listener)) return;
        }

        CallListener[] result = Arrays.copyOf(current, current.length + 1);
        result[current.length] = listener;
        callListeners = result;
    }

    /**
     * Removes a call listener registered on this tracer.
     *
     * @param listener the listener; must not be null.
     * @return true if it was registered.
     */
    public synchronized boolean removeCallListener(CallListener listener) {
        Assert.notNull(listener, "listener cannot be null.");
        CallListener[] current = callListeners;
        if (current == null) return false;

        List<CallListener> result = new ArrayList<>(Arrays.asList(current));
        if (!result.remove(listener)) return false;
        callListeners = result.isEmpty() ? null : result.toArray(new CallListener[0]);
        return true;
    }

    /**
     * Whether any call listener can hear a run through this tracer, on it or globally. The engine checks this
     * before doing the work behind the {@link CallListener} events.
     *
     * @return true when there is at least one.
     */
    public boolean hasCallListeners() {
        return callListeners != null || GlobalListeners.callListeners.length != 0;
    }

    /**
     * Tells the call listeners a call is about to run. See {@link CallListener#onCallStart}.
     *
     * @param ruleContext the context the call runs in.
     * @param runnable the condition, action or function.
     * @param matches how each parameter was matched.
     * @param values the argument values.
     */
    public void fireOnCallStart(RuleContext ruleContext, Runnable<?> runnable, List<ParameterMatch> matches,
                                List<Object> values) {
        fireCalls(listener -> listener.onCallStart(ruleContext, runnable, matches, values));
    }

    /**
     * Tells the call listeners a call has finished. See {@link CallListener#onCallEnd}.
     *
     * @param ruleContext the context the call ran in.
     * @param runnable the condition, action or function.
     * @param result what it returned.
     * @param exception what it threw, or null.
     */
    public void fireOnCallEnd(RuleContext ruleContext, Runnable<?> runnable, Object result, Exception exception) {
        fireCalls(listener -> listener.onCallEnd(ruleContext, runnable, result, exception));
    }

    /**
     * Tells the call listeners what a script read. See {@link CallListener#onScriptReads}.
     *
     * @param ruleContext the context the script ran in.
     * @param script the script.
     * @param reads the bindings read.
     */
    public void fireOnScriptReads(RuleContext ruleContext, Script<?> script, Map<String, Object> reads) {
        fireCalls(listener -> listener.onScriptReads(ruleContext, script, reads));
    }

    /**
     * Tells the call listeners a rule set or rule flow checked its input parameters. See
     * {@link CallListener#onInputCheck}.
     *
     * @param ruleContext the context the check ran in.
     * @param owner the rule set or rule flow.
     * @param parameters its declared input parameters.
     * @param failure the exception the check throws, or null.
     */
    public void fireOnInputCheck(RuleContext ruleContext, Object owner, List<InputParameter<?>> parameters,
                                 RuntimeException failure) {
        fireCalls(listener -> listener.onInputCheck(ruleContext, owner, parameters, failure));
    }

    /**
     * Tells the call listeners the decision a decision table worked out. See {@link CallListener#onDecision}.
     *
     * @param ruleContext the context the table ran in.
     * @param inputs the input values by column name.
     * @param decision the decision.
     */
    public void fireOnDecision(RuleContext ruleContext, Map<String, Object> inputs, Decision decision) {
        fireCalls(listener -> listener.onDecision(ruleContext, inputs, decision));
    }

    /**
     * Tells the call listeners a flow's bind step is about to run. See {@link CallListener#onBindStart}.
     *
     * @param ruleContext the context the step binds into.
     * @param ruleFlow the flow.
     * @param command the bind step.
     */
    public void fireOnBindStart(RuleContext ruleContext, RuleFlow<?> ruleFlow, BindCommand command) {
        fireCalls(listener -> listener.onBindStart(ruleContext, ruleFlow, command));
    }

    /**
     * Tells the call listeners a flow's bind step has finished. See {@link CallListener#onBindEnd}.
     *
     * @param ruleContext the context the step bound into.
     * @param ruleFlow the flow.
     * @param command the bind step.
     * @param exception what it threw, or null.
     */
    public void fireOnBindEnd(RuleContext ruleContext, RuleFlow<?> ruleFlow, BindCommand command, Exception exception) {
        fireCalls(listener -> listener.onBindEnd(ruleContext, ruleFlow, command, exception));
    }

    /**
     * Tells the call listeners a for-each step starts an iteration. See {@link CallListener#onIteration}.
     *
     * @param ruleContext the context the body runs in.
     * @param ruleFlow the flow.
     * @param command the for-each step.
     * @param index the iteration's index.
     * @param item the item.
     */
    public void fireOnIteration(RuleContext ruleContext, RuleFlow<?> ruleFlow, ForEachCommand command, int index,
                                Object item) {
        fireCalls(listener -> listener.onIteration(ruleContext, ruleFlow, command, index, item));
    }

    /**
     * Tells the call listeners a for-each iteration has finished. See {@link CallListener#onIterationEnd}.
     *
     * @param ruleContext the context the body ran in.
     * @param ruleFlow the flow.
     * @param command the for-each step.
     * @param index the iteration's index.
     * @param exception what the iteration threw, or null.
     */
    public void fireOnIterationEnd(RuleContext ruleContext, RuleFlow<?> ruleFlow, ForEachCommand command, int index,
                                   Exception exception) {
        fireCalls(listener -> listener.onIterationEnd(ruleContext, ruleFlow, command, index, exception));
    }

    /**
     * Tells the call listeners a when step has decided, or a for-each step has read its list. See
     * {@link CallListener#onBranch}.
     *
     * @param ruleContext the flow's context.
     * @param ruleFlow the flow.
     * @param command the when or for-each step.
     * @param taken whether the condition held, or the list had items.
     */
    public void fireOnBranch(RuleContext ruleContext, RuleFlow<?> ruleFlow, RuleFlowCommand command, boolean taken) {
        fireCalls(listener -> listener.onBranch(ruleContext, ruleFlow, command, taken));
    }

    /**
     * Runs a rule, rule set or rule flow between {@link CallListener#onRunStart} and {@link CallListener#onRunEnd}.
     * What the run returns or throws passes through unchanged. Call sites check {@link #hasCallListeners()} first
     * and run directly when it is false, so an unlistened run allocates nothing here.
     *
     * @param ruleContext the context the run runs in.
     * @param runnable the rule, rule set or rule flow.
     * @param run the run itself.
     * @param <T> what the run returns.
     * @return what the run returned.
     */
    public <T> T traceRun(RuleContext ruleContext, Runnable<?> runnable, Supplier<T> run) {
        fireCalls(listener -> listener.onRunStart(ruleContext, runnable));
        T result = null;
        Exception failure = null;

        try {
            result = run.get();
            return result;
        } catch (RuntimeException e) {
            failure = e;
            throw e;
        } finally {
            Object ended = result;
            Exception thrown = failure;
            fireCalls(listener -> listener.onRunEnd(ruleContext, runnable, ended, thrown));
        }
    }

    /**
     * Returns the task to hand to another thread: the task itself when no call listener can hear this run, else a
     * wrapper that tells them where the work came from ({@link CallListener#onHandOff}, now, on this thread) and
     * when it starts and ends ({@link CallListener#onTaskStart}, {@link CallListener#onTaskEnd}, on the thread that
     * runs it). Call it on the handing thread, at the hand-off.
     *
     * @param ruleContext the context the work will run in.
     * @param task the work.
     * @param <T> its result type.
     * @return the task to submit; never null.
     */
    public <T> Supplier<T> carry(RuleContext ruleContext, Supplier<T> task) {
        Assert.notNull(task, "task cannot be null.");
        HandOff handOff = handOff(ruleContext);
        if (handOff == null) return task;
        return () -> {
            handOff.start();
            try {
                return task.get();
            } finally {
                handOff.end();
            }
        };
    }

    /**
     * As {@link #carry(RuleContext, Supplier)}, for a stage that takes the previous stage's result.
     *
     * @param ruleContext the context the work will run in.
     * @param task the work.
     * @param <T> the previous result's type.
     * @param <R> its result type.
     * @return the function to submit; never null.
     */
    public <T, R> java.util.function.Function<T, R> carry(RuleContext ruleContext, java.util.function.Function<T, R> task) {
        Assert.notNull(task, "task cannot be null.");
        HandOff handOff = handOff(ruleContext);
        if (handOff == null) return task;
        return value -> {
            handOff.start();
            try {
                return task.apply(value);
            } finally {
                handOff.end();
            }
        };
    }

    /**
     * As {@link #carry(RuleContext, Supplier)}, for a stage that takes the previous stage's result or failure.
     *
     * @param ruleContext the context the work will run in.
     * @param task the work.
     * @param <T> the previous result's type.
     * @param <U> the failure's type.
     * @param <R> its result type.
     * @return the function to submit; never null.
     */
    public <T, U, R> BiFunction<T, U, R> carry(RuleContext ruleContext, BiFunction<T, U, R> task) {
        Assert.notNull(task, "task cannot be null.");
        HandOff handOff = handOff(ruleContext);
        if (handOff == null) return task;
        return (value, failure) -> {
            handOff.start();
            try {
                return task.apply(value, failure);
            } finally {
                handOff.end();
            }
        };
    }

    private HandOff handOff(RuleContext ruleContext) {
        CallListener[] listeners = allCallListeners();
        if (listeners.length == 0) return null;
        Object[] tokens = new Object[listeners.length];

        for (int i = 0; i < listeners.length; i++) {
            try {
                tokens[i] = listeners[i].onHandOff(ruleContext);
            } catch (Exception e) {
                logger.warn("Call listener [" + listeners[i] + "] threw an exception handling a hand-off. Ignoring.", e);
            }
        }

        return new HandOff(listeners, tokens);
    }

    /** The listeners told about one hand-off and the token each gave. */
    private record HandOff(CallListener[] listeners, Object[] tokens) {

        void start() {
            for (int i = 0; i < listeners.length; i++) {
                try {
                    listeners[i].onTaskStart(tokens[i]);
                } catch (Exception e) {
                    logger.warn("Call listener [" + listeners[i] + "] threw an exception handling a task start. Ignoring.", e);
                }
            }
        }

        void end() {
            for (int i = 0; i < listeners.length; i++) {
                try {
                    listeners[i].onTaskEnd(tokens[i]);
                } catch (Exception e) {
                    logger.warn("Call listener [" + listeners[i] + "] threw an exception handling a task end. Ignoring.", e);
                }
            }
        }
    }

    private CallListener[] allCallListeners() {
        CallListener[] attached = callListeners;
        CallListener[] global = GlobalListeners.callListeners;
        if (attached == null) return global;
        if (global.length == 0) return attached;
        CallListener[] result = Arrays.copyOf(attached, attached.length + global.length);
        System.arraycopy(global, 0, result, attached.length, global.length);
        return result;
    }

    private void fireCalls(Consumer<CallListener> action) {
        CallListener[] attached = callListeners;
        if (attached != null) fireGlobal(attached, action);
        CallListener[] global = GlobalListeners.callListeners;
        if (global.length != 0) fireGlobal(global, action);
    }

    /**
     * Returns the tracer this one passes events to: the tracer the context was given.
     *
     * @return the delegate; never null.
     */
    public Tracer getDelegate() {
        return delegate;
    }

    /**
     * {@inheritDoc}
     *
     * <p>A {@link CallListener} is registered as one ({@link #addCallListener}), so it hears the call events too:
     * added as a plain listener it would never hear a call.
     */
    @Override
    public void addListener(RuliiListener listener) {
        if (listener instanceof CallListener callListener) addCallListener(callListener);
        else delegate.addListener(listener);
    }

    /**
     * {@inheritDoc}
     *
     * <p>A {@link CallListener} is removed as one too ({@link #removeCallListener}).
     */
    @Override
    public boolean removeListener(RuliiListener listener) {
        boolean calls = listener instanceof CallListener callListener && removeCallListener(callListener);
        return delegate.removeListener(listener) || calls;
    }

    @Override
    public void addListener(RuleListener listener) {
        delegate.addListener(listener);
    }

    @Override
    public boolean removeListener(RuleListener listener) {
        return delegate.removeListener(listener);
    }

    @Override
    public void addListener(RuleSetListener listener) {
        delegate.addListener(listener);
    }

    @Override
    public boolean removeListener(RuleSetListener listener) {
        return delegate.removeListener(listener);
    }

    @Override
    public void addListener(RuleFlowListener listener) {
        delegate.addListener(listener);
    }

    @Override
    public boolean removeListener(RuleFlowListener listener) {
        return delegate.removeListener(listener);
    }

    /**
     * Clears the delegate's listeners. Global listeners are not affected.
     */
    @Override
    public void clear() {
        delegate.clear();
    }

    @Override
    public void fireOnRuleStart(Rule rule) {
        delegate.fireOnRuleStart(rule);
        CallListener[] attached = callListeners;
        if (attached != null) fireGlobal(attached, listener -> listener.onRuleStart(rule));
        RuleListener[] global = GlobalListeners.ruleListeners;
        if (global.length != 0) fireGlobal(global, listener -> listener.onRuleStart(rule));
    }

    @Override
    public void fireOnRulePreConditionCheck(Rule rule, Condition condition, boolean result) {
        delegate.fireOnRulePreConditionCheck(rule, condition, result);
        CallListener[] attached = callListeners;
        if (attached != null) fireGlobal(attached, listener -> listener.onPreConditionCheck(rule, condition, result));
        RuleListener[] global = GlobalListeners.ruleListeners;
        if (global.length != 0) fireGlobal(global, listener -> listener.onPreConditionCheck(rule, condition, result));
    }

    @Override
    public void fireOnRuleConditionCheck(Rule rule, Condition condition, boolean result) {
        delegate.fireOnRuleConditionCheck(rule, condition, result);
        CallListener[] attached = callListeners;
        if (attached != null) fireGlobal(attached, listener -> listener.onGiven(rule, condition, result));
        RuleListener[] global = GlobalListeners.ruleListeners;
        if (global.length != 0) fireGlobal(global, listener -> listener.onGiven(rule, condition, result));
    }

    @Override
    public void fireOnRuleAction(Rule rule, Action action) {
        delegate.fireOnRuleAction(rule, action);
        CallListener[] attached = callListeners;
        if (attached != null) fireGlobal(attached, listener -> listener.onThen(rule, action));
        RuleListener[] global = GlobalListeners.ruleListeners;
        if (global.length != 0) fireGlobal(global, listener -> listener.onThen(rule, action));
    }

    @Override
    public void fireOnRuleOtherwiseAction(Rule rule, Action action) {
        delegate.fireOnRuleOtherwiseAction(rule, action);
        CallListener[] attached = callListeners;
        if (attached != null) fireGlobal(attached, listener -> listener.onOtherwise(rule, action));
        RuleListener[] global = GlobalListeners.ruleListeners;
        if (global.length != 0) fireGlobal(global, listener -> listener.onOtherwise(rule, action));
    }

    @Override
    public void fireOnRuleError(Rule rule, Exception e) {
        delegate.fireOnRuleError(rule, e);
        CallListener[] attached = callListeners;
        if (attached != null) fireGlobal(attached, listener -> listener.onRuleError(rule, e));
        RuleListener[] global = GlobalListeners.ruleListeners;
        if (global.length != 0) fireGlobal(global, listener -> listener.onRuleError(rule, e));
    }

    @Override
    public void fireOnRuleEnd(Rule rule, RuleResult result) {
        delegate.fireOnRuleEnd(rule, result);
        CallListener[] attached = callListeners;
        if (attached != null) fireGlobal(attached, listener -> listener.onRuleEnd(rule, result));
        RuleListener[] global = GlobalListeners.ruleListeners;
        if (global.length != 0) fireGlobal(global, listener -> listener.onRuleEnd(rule, result));
    }

    @Override
    public void fireOnRuleSetStart(RuleSet<?> ruleSet, NamedScope ruleSetScope) {
        delegate.fireOnRuleSetStart(ruleSet, ruleSetScope);
        CallListener[] attached = callListeners;
        if (attached != null) fireGlobal(attached, listener -> listener.onRuleSetStart(ruleSet, ruleSetScope));
        RuleSetListener[] global = GlobalListeners.ruleSetListeners;
        if (global.length != 0) fireGlobal(global, listener -> listener.onRuleSetStart(ruleSet, ruleSetScope));
    }

    @Override
    public void fireOnRuleSetPreConditionCheck(RuleSet<?> ruleSet, Condition condition, boolean result) {
        delegate.fireOnRuleSetPreConditionCheck(ruleSet, condition, result);
        CallListener[] attached = callListeners;
        if (attached != null) fireGlobal(attached, listener -> listener.onRuleSetPreConditionCheck(ruleSet, condition, result));
        RuleSetListener[] global = GlobalListeners.ruleSetListeners;
        if (global.length != 0) fireGlobal(global, listener -> listener.onRuleSetPreConditionCheck(ruleSet, condition, result));
    }

    @Override
    public void fireOnRuleSetInitializer(RuleSet<?> ruleSet, Action initializer) {
        delegate.fireOnRuleSetInitializer(ruleSet, initializer);
        CallListener[] attached = callListeners;
        if (attached != null) fireGlobal(attached, listener -> listener.onRuleSetInitializer(ruleSet, initializer));
        RuleSetListener[] global = GlobalListeners.ruleSetListeners;
        if (global.length != 0) fireGlobal(global, listener -> listener.onRuleSetInitializer(ruleSet, initializer));
    }

    @Override
    public void fireOnRuleSetRuleRun(RuleSet<?> ruleSet, Rule rule, RuleResult executionResult, RuleSetExecutionStatus status) {
        delegate.fireOnRuleSetRuleRun(ruleSet, rule, executionResult, status);
        CallListener[] attached = callListeners;
        if (attached != null) fireGlobal(attached, listener -> listener.onRuleSetRuleRun(ruleSet, rule, executionResult, status));
        RuleSetListener[] global = GlobalListeners.ruleSetListeners;
        if (global.length != 0) fireGlobal(global, listener -> listener.onRuleSetRuleRun(ruleSet, rule, executionResult, status));
    }

    @Override
    public void fireOnRuleSetStop(RuleSet<?> ruleSet, Condition stopCondition, RuleSetExecutionStatus status) {
        delegate.fireOnRuleSetStop(ruleSet, stopCondition, status);
        CallListener[] attached = callListeners;
        if (attached != null) fireGlobal(attached, listener -> listener.onRuleSetStop(ruleSet, stopCondition, status));
        RuleSetListener[] global = GlobalListeners.ruleSetListeners;
        if (global.length != 0) fireGlobal(global, listener -> listener.onRuleSetStop(ruleSet, stopCondition, status));
    }

    @Override
    public void fireOnRuleSetFinalizer(RuleSet<?> ruleSet, Action finalizer) {
        delegate.fireOnRuleSetFinalizer(ruleSet, finalizer);
        CallListener[] attached = callListeners;
        if (attached != null) fireGlobal(attached, listener -> listener.onRuleSetFinalizer(ruleSet, finalizer));
        RuleSetListener[] global = GlobalListeners.ruleSetListeners;
        if (global.length != 0) fireGlobal(global, listener -> listener.onRuleSetFinalizer(ruleSet, finalizer));
    }

    @Override
    public void fireOnRuleSetResult(RuleSet<?> ruleSet, Function<?> resultExtractor, RuleSetExecutionStatus status) {
        delegate.fireOnRuleSetResult(ruleSet, resultExtractor, status);
        CallListener[] attached = callListeners;
        if (attached != null) fireGlobal(attached, listener -> listener.onRuleSetResult(ruleSet, resultExtractor, status));
        RuleSetListener[] global = GlobalListeners.ruleSetListeners;
        if (global.length != 0) fireGlobal(global, listener -> listener.onRuleSetResult(ruleSet, resultExtractor, status));
    }

    @Override
    public void fireOnRuleSetEnd(RuleSet<?> ruleSet, NamedScope ruleSetScope, RuleSetExecutionStatus status) {
        delegate.fireOnRuleSetEnd(ruleSet, ruleSetScope, status);
        CallListener[] attached = callListeners;
        if (attached != null) fireGlobal(attached, listener -> listener.onRuleSetEnd(ruleSet, ruleSetScope, status));
        RuleSetListener[] global = GlobalListeners.ruleSetListeners;
        if (global.length != 0) fireGlobal(global, listener -> listener.onRuleSetEnd(ruleSet, ruleSetScope, status));
    }

    @Override
    public void fireOnRuleSetError(RuleSet<?> ruleSet, RuleSetExecutionStatus status, Exception e) {
        delegate.fireOnRuleSetError(ruleSet, status, e);
        CallListener[] attached = callListeners;
        if (attached != null) fireGlobal(attached, listener -> listener.onRuleSetError(ruleSet, status, e));
        RuleSetListener[] global = GlobalListeners.ruleSetListeners;
        if (global.length != 0) fireGlobal(global, listener -> listener.onRuleSetError(ruleSet, status, e));
    }

    @Override
    public void fireOnRuleFlowStart(RuleFlow<?> ruleFlow, NamedScope ruleFlowScope) {
        delegate.fireOnRuleFlowStart(ruleFlow, ruleFlowScope);
        CallListener[] attached = callListeners;
        if (attached != null) fireGlobal(attached, listener -> listener.onRuleFlowStart(ruleFlow, ruleFlowScope));
        RuleFlowListener[] global = GlobalListeners.ruleFlowListeners;
        if (global.length != 0) fireGlobal(global, listener -> listener.onRuleFlowStart(ruleFlow, ruleFlowScope));
    }

    @Override
    public void fireOnRuleFlowCommandExecuted(RuleFlow<?> ruleFlow, RuleFlowCommand command) {
        delegate.fireOnRuleFlowCommandExecuted(ruleFlow, command);
        CallListener[] attached = callListeners;
        if (attached != null) fireGlobal(attached, listener -> listener.onRuleFlowCommandExecuted(ruleFlow, command));
        RuleFlowListener[] global = GlobalListeners.ruleFlowListeners;
        if (global.length != 0) fireGlobal(global, listener -> listener.onRuleFlowCommandExecuted(ruleFlow, command));
    }

    @Override
    public void fireOnRuleFlowEarlyExit(RuleFlow<?> ruleFlow, Object result) {
        delegate.fireOnRuleFlowEarlyExit(ruleFlow, result);
        CallListener[] attached = callListeners;
        if (attached != null) fireGlobal(attached, listener -> listener.onRuleFlowEarlyExit(ruleFlow, result));
        RuleFlowListener[] global = GlobalListeners.ruleFlowListeners;
        if (global.length != 0) fireGlobal(global, listener -> listener.onRuleFlowEarlyExit(ruleFlow, result));
    }

    @Override
    public void fireOnRuleFlowExceptionHandled(RuleFlow<?> ruleFlow, Exception e, boolean stepLevel) {
        delegate.fireOnRuleFlowExceptionHandled(ruleFlow, e, stepLevel);
        CallListener[] attached = callListeners;
        if (attached != null) fireGlobal(attached, listener -> listener.onRuleFlowExceptionHandled(ruleFlow, e, stepLevel));
        RuleFlowListener[] global = GlobalListeners.ruleFlowListeners;
        if (global.length != 0) fireGlobal(global, listener -> listener.onRuleFlowExceptionHandled(ruleFlow, e, stepLevel));
    }

    @Override
    public void fireOnRuleFlowFinalizer(RuleFlow<?> ruleFlow, Action finalizer) {
        delegate.fireOnRuleFlowFinalizer(ruleFlow, finalizer);
        CallListener[] attached = callListeners;
        if (attached != null) fireGlobal(attached, listener -> listener.onRuleFlowFinalizer(ruleFlow, finalizer));
        RuleFlowListener[] global = GlobalListeners.ruleFlowListeners;
        if (global.length != 0) fireGlobal(global, listener -> listener.onRuleFlowFinalizer(ruleFlow, finalizer));
    }

    @Override
    public void fireOnRuleFlowResult(RuleFlow<?> ruleFlow, Function<?> resultExtractor) {
        delegate.fireOnRuleFlowResult(ruleFlow, resultExtractor);
        CallListener[] attached = callListeners;
        if (attached != null) fireGlobal(attached, listener -> listener.onRuleFlowResult(ruleFlow, resultExtractor));
        RuleFlowListener[] global = GlobalListeners.ruleFlowListeners;
        if (global.length != 0) fireGlobal(global, listener -> listener.onRuleFlowResult(ruleFlow, resultExtractor));
    }

    @Override
    public void fireOnRuleFlowError(RuleFlow<?> ruleFlow, Exception e) {
        delegate.fireOnRuleFlowError(ruleFlow, e);
        CallListener[] attached = callListeners;
        if (attached != null) fireGlobal(attached, listener -> listener.onRuleFlowError(ruleFlow, e));
        RuleFlowListener[] global = GlobalListeners.ruleFlowListeners;
        if (global.length != 0) fireGlobal(global, listener -> listener.onRuleFlowError(ruleFlow, e));
    }

    @Override
    public void fireOnRuleFlowEnd(RuleFlow<?> ruleFlow, NamedScope ruleFlowScope) {
        delegate.fireOnRuleFlowEnd(ruleFlow, ruleFlowScope);
        CallListener[] attached = callListeners;
        if (attached != null) fireGlobal(attached, listener -> listener.onRuleFlowEnd(ruleFlow, ruleFlowScope));
        RuleFlowListener[] global = GlobalListeners.ruleFlowListeners;
        if (global.length != 0) fireGlobal(global, listener -> listener.onRuleFlowEnd(ruleFlow, ruleFlowScope));
    }

    /**
     * Tells each listener (global, or a call listener of this tracer), logging and skipping one that throws, as
     * {@link DefaultTracer} does for its own.
     */
    private static <T> void fireGlobal(T[] listeners, Consumer<T> action) {
        for (T listener : listeners) {
            try {
                action.accept(listener);
            } catch (Exception e) {
                logger.warn("Tracer listener [" + listener + "] threw an exception handling an event. Ignoring.", e);
            }
        }
    }

    @Override
    public String toString() {
        return "ContextTracer{" +
                "delegate=" + delegate +
                '}';
    }
}
