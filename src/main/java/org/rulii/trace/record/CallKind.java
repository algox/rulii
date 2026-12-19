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

/**
 * The part a recorded call played in the rule, rule set or rule flow it ran in, found by matching the condition,
 * action or function to that owner's parts.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
public enum CallKind {

    /** A rule's or rule set's pre-condition. */
    PRE_CONDITION,
    /** A rule's condition. */
    CONDITION,
    /** One of a rule's then actions. */
    ACTION,
    /** A rule's otherwise action. */
    OTHERWISE,
    /** A rule set's initializer. */
    INITIALIZER,
    /** A rule set's stop condition, or a flow's for-each stop condition. */
    STOP_CONDITION,
    /** A rule set's or rule flow's finalizer. */
    FINALIZER,
    /** A rule set's or rule flow's result extractor, or a flow's returning step. */
    RESULT,
    /** A rule set's error handler. */
    ERROR_HANDLER,
    /** A flow's when condition. */
    WHEN,
    /** The source of a flow's for-each list. */
    FOR_EACH,
    /** A condition, action or function a flow runs as a step. */
    STEP,
    /** A flow's bind step: no runnable; what it bound is in its changes. */
    BIND,
    /** The start of one iteration of a flow's for-each step: no runnable; its arguments are the index and item. */
    ITERATION,
    /** Any other call: one made inside another call, or one run on its own. */
    OTHER;

    /**
     * @return the kind as the trace prints it: {@code preCondition}, {@code condition}, ...
     */
    String label() {
        String lower = name().toLowerCase();
        StringBuilder result = new StringBuilder();
        boolean upper = false;

        for (char c : lower.toCharArray()) {
            if (c == '_') {
                upper = true;
            } else {
                result.append(upper ? Character.toUpperCase(c) : c);
                upper = false;
            }
        }

        return result.toString();
    }
}
