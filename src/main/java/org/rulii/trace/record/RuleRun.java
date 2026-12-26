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

import org.rulii.rule.Rule;
import org.rulii.rule.RuleExecutionStatus;
import org.rulii.validation.RuleViolation;

import java.util.List;

/**
 * One run of a rule: how it ended, what its pre-condition and condition gave, and which of its actions ran.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
public final class RuleRun extends TraceEntry {

    private final Rule rule;
    private final int position;
    private volatile RuleExecutionStatus status;
    private volatile Boolean preCondition;
    private volatile Boolean condition;
    private volatile boolean thenRun;
    private volatile boolean otherwiseRun;
    private volatile List<RuleViolation> violations = List.of();

    RuleRun(Rule rule, int position, Clock clock) {
        super(rule.getName(), clock);
        this.rule = rule;
        this.position = position;
    }

    /**
     * @return the rule.
     */
    public Rule getRule() {
        return rule;
    }

    /**
     * @return where the run started among all rule runs of the trace, counting from 1.
     */
    public int getPosition() {
        return position;
    }

    /**
     * @return how the run ended; null when it did not finish.
     */
    public RuleExecutionStatus getStatus() {
        return status;
    }

    /**
     * @return the pre-condition's result; null when the rule has none or it was not checked.
     */
    public Boolean getPreCondition() {
        return preCondition;
    }

    /**
     * @return the condition's result; null when it was not checked (a skipped or failed run).
     */
    public Boolean getCondition() {
        return condition;
    }

    /**
     * @return whether the rule's then actions ran.
     */
    public boolean isThenRun() {
        return thenRun;
    }

    /**
     * @return whether the rule's otherwise action ran.
     */
    public boolean isOtherwiseRun() {
        return otherwiseRun;
    }

    /**
     * Returns the violations this run added to the context's {@code ruleViolations} binding (seen at the rule's
     * first call and at its end), in the order added. Violations a run started inside the rule added (a rule set
     * an action ran) are counted as this rule's too.
     *
     * @return the violations; empty when it added none or there is no such binding.
     */
    public List<RuleViolation> getViolations() {
        return violations;
    }

    @Override
    public String getKind() {
        return "rule";
    }

    void setViolations(List<RuleViolation> violations) {
        this.violations = List.copyOf(violations);
    }

    @Override
    Object getSubject() {
        return rule;
    }

    void setStatus(RuleExecutionStatus status) {
        this.status = status;
    }

    void setPreCondition(boolean preCondition) {
        this.preCondition = preCondition;
    }

    void setCondition(boolean condition) {
        this.condition = condition;
    }

    void markThenRun() {
        this.thenRun = true;
    }

    void markOtherwiseRun() {
        this.otherwiseRun = true;
    }

    @Override
    String details(MaskedTexts masks) {
        StringBuilder result = new StringBuilder();
        if (Boolean.FALSE.equals(preCondition)) append(result, "pre-condition false");
        if (thenRun) append(result, "then ran");
        if (otherwiseRun) append(result, "otherwise ran");
        int added = violations.size();
        if (added > 0) append(result, added + (added == 1 ? " violation: " : " violations: ")
                + String.join(", ", violations.stream().map(RuleViolation::getErrorCode).toList()));
        appendEnd(result, masks);
        return result.toString();
    }

    @Override
    public String toString() {
        return "RuleRun{" + getName() + " " + status + "}";
    }
}
