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

import org.rulii.bind.match.ParameterMatch;
import org.rulii.context.RuleContext;
import org.rulii.decisiontable.Decision;
import org.rulii.model.InputParameter;
import org.rulii.model.Runnable;
import org.rulii.ruleflow.RuleFlow;
import org.rulii.ruleflow.command.BindCommand;
import org.rulii.ruleflow.command.ForEachCommand;
import org.rulii.ruleflow.command.RuleFlowCommand;
import org.rulii.script.Script;

import java.util.List;
import java.util.Map;

/**
 * A listener for the details of a run that the ordinary listeners never see: every call the engine makes with the
 * arguments it resolved, the bindings a script read, the values a decision table worked with, and the hand-off of
 * work to another thread. Each event carries the {@link RuleContext} it happened in.
 *
 * <p>This is a hook for tools that record runs (the trace recorder in {@code org.rulii.trace.record}, a test kit),
 * not for application tracing. A call listener also receives every rule, rule set and rule flow event, as a
 * {@link RuliiListener}.
 *
 * <p>Register one on a context's tracer with {@link ContextTracer#addCallListener(CallListener)}: it then hears the
 * runs of that context and of every context that shares its tracer (its forks, {@code asImmutable()},
 * {@code withLocalBindings()}). Register one for every run in the JVM with
 * {@link ContextTracer#addGlobalListener(CallListener)}.
 *
 * <p>The engine does the work behind these events (handing over the arguments, recording what a script reads) only
 * while at least one call listener is registered where the run can reach it; with none, a call costs a check of two
 * fields. A listener that throws is logged and skipped: it never changes the outcome of a run.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
public interface CallListener extends RuliiListener {

    /**
     * A condition, action or function is about to run with the arguments resolved for it.
     *
     * @param ruleContext the context the call runs in.
     * @param runnable the condition, action or function.
     * @param matches how each parameter was matched to a binding; one per parameter, in order.
     * @param values the argument values, in parameter order. Read-only.
     */
    default void onCallStart(RuleContext ruleContext, Runnable<?> runnable, List<ParameterMatch> matches,
                             List<Object> values) {}

    /**
     * A call announced by {@link #onCallStart} has finished. When it ended with an {@link Error}, both the result and
     * the exception are null.
     *
     * @param ruleContext the context the call ran in.
     * @param runnable the condition, action or function.
     * @param result what it returned (null for an action, or when it threw).
     * @param exception what it threw, or null.
     */
    default void onCallEnd(RuleContext ruleContext, Runnable<?> runnable, Object result, Exception exception) {}

    /**
     * A script has finished evaluating; these are the bindings it read, by name, with the value each held when it
     * was first read. Fired before the {@link #onCallEnd} of the call that ran the script.
     *
     * @param ruleContext the context the script ran in.
     * @param script the script.
     * @param reads the bindings read, in the order first read. Read-only.
     */
    default void onScriptReads(RuleContext ruleContext, Script<?> script, Map<String, Object> reads) {}

    /**
     * A rule set or rule flow checked its declared input parameters, before its own start event. Fired whether the
     * check passed or not; when it failed, the run ends with the given exception and no further event for it.
     *
     * @param ruleContext the context the check ran in.
     * @param owner the rule set or rule flow.
     * @param parameters its declared input parameters.
     * @param failure the exception the check throws, or null when it passed.
     */
    default void onInputCheck(RuleContext ruleContext, Object owner, List<InputParameter<?>> parameters,
                              RuntimeException failure) {}

    /**
     * A decision table worked out its decision. Fired while the table's result is extracted, before
     * {@link org.rulii.ruleset.RuleSetListener#onRuleSetResult}; not fired when the table's pre-condition did not hold.
     *
     * @param ruleContext the context the table ran in.
     * @param inputs each input column's value as read and converted, by column name, in column order. Read-only.
     * @param decision the decision.
     */
    default void onDecision(RuleContext ruleContext, Map<String, Object> inputs, Decision decision) {}

    /**
     * A rule flow's bind step is about to run. Fired with {@link #onBindEnd} around it, on the thread that runs the
     * flow.
     *
     * @param ruleContext the context the step binds into.
     * @param ruleFlow the flow.
     * @param command the bind step.
     */
    default void onBindStart(RuleContext ruleContext, RuleFlow<?> ruleFlow, BindCommand command) {}

    /**
     * A bind step announced by {@link #onBindStart} has finished.
     *
     * @param ruleContext the context the step bound into.
     * @param ruleFlow the flow.
     * @param command the bind step.
     * @param exception what it threw, or null.
     */
    default void onBindEnd(RuleContext ruleContext, RuleFlow<?> ruleFlow, BindCommand command, Exception exception) {}

    /**
     * A rule flow's for-each step starts an iteration: the item and its index are bound in the iteration's scope and
     * the body is about to run.
     *
     * @param ruleContext the context the body runs in.
     * @param ruleFlow the flow.
     * @param command the for-each step.
     * @param index the iteration's index, from 0.
     * @param item the item.
     */
    default void onIteration(RuleContext ruleContext, RuleFlow<?> ruleFlow, ForEachCommand command, int index,
                             Object item) {}

    /**
     * An iteration announced by {@link #onIteration} has finished: its body ran (or threw) and its stop condition was
     * checked. The iteration's scope is about to be removed, so its bindings are still visible. Fired for every
     * announced iteration, one ended by the stop condition or by an exception included.
     *
     * @param ruleContext the context the body ran in.
     * @param ruleFlow the flow.
     * @param command the for-each step.
     * @param index the iteration's index, from 0.
     * @param exception what the iteration threw, or null; an {@code exit} from the flow is not a failure: null.
     */
    default void onIterationEnd(RuleContext ruleContext, RuleFlow<?> ruleFlow, ForEachCommand command, int index,
                                Exception exception) {}

    /**
     * A rule flow's when step has decided which way to go (its condition held or not), or its for-each step has read
     * its list (it had items or not). Fired once per evaluation, after the condition or list source ran and before
     * the branch or the first iteration; not fired when the condition or list source threw.
     *
     * @param ruleContext the flow's context.
     * @param ruleFlow the flow.
     * @param command the when or for-each step.
     * @param taken whether the condition held, or the list had items.
     * @since 2.4
     */
    default void onBranch(RuleContext ruleContext, RuleFlow<?> ruleFlow, RuleFlowCommand command, boolean taken) {}

    /**
     * A rule, rule set (a decision table included) or rule flow starts running in this context: called where the
     * run is entered, before its input check and before its own start event, for nested runs too (a rule of a rule
     * set, a run started by an action). For an async run, called on the thread that runs it, with the fork. Always
     * followed by {@link #onRunEnd} for the same run on the same thread.
     *
     * @param ruleContext the context the run runs in.
     * @param runnable the rule, rule set or rule flow.
     */
    default void onRunStart(RuleContext ruleContext, Runnable<?> runnable) {}

    /**
     * The run announced by {@link #onRunStart} has ended, after its own end event.
     *
     * @param ruleContext the context the run ran in.
     * @param runnable the rule, rule set or rule flow.
     * @param result what the run returned (a flow's early exit result included); null when it threw.
     * @param exception what the run threw, or null (also null when it ended with an {@link Error}).
     */
    default void onRunEnd(RuleContext ruleContext, Runnable<?> runnable, Object result, Exception exception) {}

    /**
     * The engine is about to hand work to another thread (an async rule set, rule flow or flow step). Called on the
     * handing thread; whatever this returns is given back to {@link #onTaskStart} and {@link #onTaskEnd} on the
     * thread that runs the work, so a listener can tell which run the work belongs to.
     *
     * <p>Work announced here is not always started: an executor may reject it, or a continuation may be skipped
     * after a failure, so a token may never reach {@link #onTaskStart} and {@link #onTaskEnd}. Keep nothing per
     * token that only those events release.
     *
     * @param ruleContext the context the work will run in (usually a fork).
     * @return a token for this hand-off; may be null.
     */
    default Object onHandOff(RuleContext ruleContext) {
        return null;
    }

    /**
     * Work announced by {@link #onHandOff} starts, on the thread that runs it.
     *
     * @param token what {@link #onHandOff} returned.
     */
    default void onTaskStart(Object token) {}

    /**
     * Work announced by {@link #onHandOff} has finished (normally or not), on the thread that ran it.
     *
     * @param token what {@link #onHandOff} returned.
     */
    default void onTaskEnd(Object token) {}
}
