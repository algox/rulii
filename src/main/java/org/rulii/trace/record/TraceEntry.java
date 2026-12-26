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
 * A run of a rule, rule set, decision table or rule flow in a {@link RuleTrace}.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
public abstract sealed class TraceEntry extends TraceNode permits RuleRun, RuleSetRun, RuleFlowRun {

    TraceEntry(String name, Clock clock) {
        super(name, clock);
    }

    /**
     * @return the kind of run, as the trace prints it: {@code rule}, {@code ruleSet}, {@code decisionTable} or
     *         {@code ruleFlow}.
     */
    public abstract String getKind();

    /**
     * @return the rule, rule set, decision table or rule flow that ran.
     */
    abstract Object getSubject();

    static void append(StringBuilder text, String detail) {
        if (!text.isEmpty()) text.append(", ");
        text.append(detail);
    }

    void appendEnd(StringBuilder text, MaskedTexts masks) {
        if (getException() != null) append(text, "error: " + TraceText.describe(getException(), masks));
        if (!isFinished()) append(text, "did not finish");
    }
}
