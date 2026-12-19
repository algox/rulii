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

import org.rulii.rule.RuleListener;
import org.rulii.ruleflow.RuleFlowListener;
import org.rulii.ruleset.RuleSetListener;

import java.util.Arrays;
import java.util.function.IntFunction;

/**
 * The listeners registered through {@link ContextTracer#addGlobalListener(RuliiListener)} and its overloads.
 *
 * <p>Each kind is held in an array that is replaced, never changed, when a listener is added or removed
 * (copy-on-write), and published through a volatile field. A firing reads the field once and works on that
 * array, so registration during a run is safe and costs the run nothing. With nothing registered the arrays
 * are empty and a firing does no more than read the field and its length.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
final class GlobalListeners {

    static final RuleListener[] NO_RULE_LISTENERS = new RuleListener[0];
    static final RuleSetListener[] NO_RULE_SET_LISTENERS = new RuleSetListener[0];
    static final RuleFlowListener[] NO_RULE_FLOW_LISTENERS = new RuleFlowListener[0];
    static final CallListener[] NO_CALL_LISTENERS = new CallListener[0];

    static volatile RuleListener[] ruleListeners = NO_RULE_LISTENERS;
    static volatile RuleSetListener[] ruleSetListeners = NO_RULE_SET_LISTENERS;
    static volatile RuleFlowListener[] ruleFlowListeners = NO_RULE_FLOW_LISTENERS;
    static volatile CallListener[] callListeners = NO_CALL_LISTENERS;

    private GlobalListeners() {
        super();
    }

    static synchronized void add(RuleListener listener) {
        ruleListeners = added(ruleListeners, listener);
    }

    static synchronized boolean remove(RuleListener listener) {
        RuleListener[] current = ruleListeners;
        ruleListeners = removed(current, listener, RuleListener[]::new);
        return ruleListeners != current;
    }

    static synchronized void add(RuleSetListener listener) {
        ruleSetListeners = added(ruleSetListeners, listener);
    }

    static synchronized boolean remove(RuleSetListener listener) {
        RuleSetListener[] current = ruleSetListeners;
        ruleSetListeners = removed(current, listener, RuleSetListener[]::new);
        return ruleSetListeners != current;
    }

    static synchronized void add(CallListener listener) {
        callListeners = added(callListeners, listener);
    }

    static synchronized boolean remove(CallListener listener) {
        CallListener[] current = callListeners;
        callListeners = removed(current, listener, CallListener[]::new);
        return callListeners != current;
    }

    static synchronized void add(RuleFlowListener listener) {
        ruleFlowListeners = added(ruleFlowListeners, listener);
    }

    static synchronized boolean remove(RuleFlowListener listener) {
        RuleFlowListener[] current = ruleFlowListeners;
        ruleFlowListeners = removed(current, listener, RuleFlowListener[]::new);
        return ruleFlowListeners != current;
    }

    /**
     * Returns the array with the listener added at the end, or the same array when the listener is already in it
     * (a listener is registered once, as in {@link DefaultTracer}'s sets).
     */
    private static <T> T[] added(T[] current, T listener) {
        if (indexOf(current, listener) >= 0) return current;
        T[] result = Arrays.copyOf(current, current.length + 1);
        result[current.length] = listener;
        return result;
    }

    /**
     * Returns the array without the listener, or the same array when the listener is not in it.
     */
    private static <T> T[] removed(T[] current, T listener, IntFunction<T[]> factory) {
        int index = indexOf(current, listener);
        if (index < 0) return current;
        T[] result = factory.apply(current.length - 1);
        System.arraycopy(current, 0, result, 0, index);
        System.arraycopy(current, index + 1, result, index, current.length - index - 1);
        return result;
    }

    private static <T> int indexOf(T[] listeners, T listener) {
        for (int i = 0; i < listeners.length; i++) {
            if (listeners[i].equals(listener)) return i;
        }
        return -1;
    }
}
