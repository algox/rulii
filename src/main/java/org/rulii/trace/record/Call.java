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

import org.rulii.model.Runnable;
import org.rulii.model.action.Action;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A call of a condition, action or function, recorded when the recorder records values: its arguments, the
 * bindings a script read, its result or exception, and what an action changed. A flow's bind step (with what it
 * changed) and each iteration of a for-each step (with its index and item) are recorded as calls too. Calls made inside it (a function
 * called by a condition, say) and runs started inside it (a rule set an action runs) are its children.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
public final class Call extends TraceNode {

    private final CallKind kind;
    private final Runnable<?> runnable;
    private final List<Argument> arguments;
    private volatile String scriptLanguage;
    private volatile String scriptText;
    private volatile Map<String, RecordedValue> scriptReads = Map.of();
    private volatile RecordedValue result;
    private volatile List<Change> changes = List.of();

    Call(CallKind kind, Runnable<?> runnable, List<Argument> arguments, Clock clock) {
        super(runnable.getName(), clock);
        this.kind = kind;
        this.runnable = runnable;
        this.arguments = List.copyOf(arguments);
    }

    /** A flow step that is no condition, action or function: a bind step, a for-each iteration. */
    Call(CallKind kind, String name, List<Argument> arguments, Clock clock) {
        super(name, clock);
        this.kind = kind;
        this.runnable = null;
        this.arguments = List.copyOf(arguments);
    }

    /**
     * @return the part the call played in its rule, rule set or rule flow.
     */
    public CallKind getKind() {
        return kind;
    }

    /**
     * @return the condition, action or function that was called; null for a {@link CallKind#BIND bind step} and a
     *         {@link CallKind#ITERATION for-each iteration}.
     */
    public Runnable<?> getRunnable() {
        return runnable;
    }

    /**
     * @return whether it was an action.
     */
    public boolean isAction() {
        return runnable instanceof Action;
    }

    /**
     * @return the arguments, in parameter order, as they were when the call started.
     */
    public List<Argument> getArguments() {
        return arguments;
    }

    /**
     * @param name a parameter's name.
     * @return the argument for it, or null when the call has no such parameter.
     */
    public Argument getArgument(String name) {
        for (Argument argument : arguments) {
            if (argument.name().equals(name)) return argument;
        }
        return null;
    }

    /**
     * @return the language of the script the call ran; null when it ran no script.
     */
    public String getScriptLanguage() {
        return scriptLanguage;
    }

    /**
     * @return the text of the script the call ran; null when it ran no script.
     */
    public String getScriptText() {
        return scriptText;
    }

    /**
     * Returns the bindings the call's script read, with the value each held when first read. A script reads through
     * its context variable ({@code ctx.age}); in languages that also see bindings by bare name (Jakarta EL, MVEL)
     * those reads are recorded too.
     *
     * @return the reads by binding name, in the order first read; empty when the call ran no script.
     */
    public Map<String, RecordedValue> getScriptReads() {
        return scriptReads;
    }

    /**
     * @return what the call returned; null for an action, a call that threw, or one that did not finish.
     */
    public RecordedValue getResult() {
        return result;
    }

    /**
     * Found by comparing the context's bindings before and after the call: a binding now holding a different object
     * changed when it is not {@code equals} to the old one; the same object (changed in place) when its hash code or
     * its recorded text changed, so an in-place change that neither shows is not seen. Binding changes are missing
     * when the bindings could not be walked (see the limit on {@link RuleTrace#getStartBindings()}).
     *
     * @return what an action changed (bindings bound or changed, arguments changed); empty for a condition or
     *         function.
     */
    public List<Change> getChanges() {
        return changes;
    }

    void setScript(String language, String text, Map<String, RecordedValue> reads) {
        this.scriptLanguage = language;
        this.scriptText = text;
        this.scriptReads = Collections.unmodifiableMap(new LinkedHashMap<>(reads));
    }

    void setResult(RecordedValue result) {
        this.result = result;
    }

    void setChanges(List<Change> changes) {
        this.changes = List.copyOf(changes);
    }

    @Override
    String details(MaskedTexts masks) {
        return "";
    }

    @Override
    public String toString() {
        return "Call{" + kind + " " + getName() + "}";
    }
}
