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

import org.rulii.model.condition.Condition;
import org.rulii.ruleset.RuleSet;
import org.rulii.ruleset.RuleSetExecutionStatus;

import java.util.List;

/**
 * One run of a rule set: its input check, pre-condition, hooks, where it stopped and how it ended. The runs of its
 * rules are its children.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
public sealed class RuleSetRun extends TraceEntry permits DecisionTableRun {

    private final RuleSet<?> ruleSet;
    private volatile InputCheck inputCheck;
    private volatile Boolean preCondition;
    private volatile Condition stopCondition;
    private volatile RuleRun stoppedAfter;
    private volatile RuleSetExecutionStatus status;
    private volatile boolean initializerRun;
    private volatile boolean finalizerRun;
    private volatile boolean resultExtracted;

    RuleSetRun(RuleSet<?> ruleSet, Clock clock) {
        super(ruleSet.getName(), clock);
        this.ruleSet = ruleSet;
    }

    /**
     * @return the rule set.
     */
    public RuleSet<?> getRuleSet() {
        return ruleSet;
    }

    /**
     * @return the check of its declared input parameters; null when it declares none.
     */
    public InputCheck getInputCheck() {
        return inputCheck;
    }

    /**
     * @return the pre-condition's result; null when the rule set has none or it was not checked.
     */
    public Boolean getPreCondition() {
        return preCondition;
    }

    /**
     * @return whether the stop condition stopped the rule set.
     */
    public boolean isStopped() {
        return stopCondition != null;
    }

    /**
     * @return the stop condition that stopped the rule set, or null.
     */
    public Condition getStopCondition() {
        return stopCondition;
    }

    /**
     * @return the run of the rule after which the rule set stopped, or null when it did not stop.
     */
    public RuleRun getStoppedAfter() {
        return stoppedAfter;
    }

    /**
     * @return the rule set's execution status at its end; null when it did not finish.
     */
    public RuleSetExecutionStatus getStatus() {
        return status;
    }

    /**
     * @return whether the initializer ran and finished (false when there is none, or it threw).
     */
    public boolean isInitializerRun() {
        return initializerRun;
    }

    /**
     * @return whether the finalizer ran and finished (false when there is none, or it threw).
     */
    public boolean isFinalizerRun() {
        return finalizerRun;
    }

    /**
     * @return whether the result extractor ran and finished.
     */
    public boolean isResultExtracted() {
        return resultExtracted;
    }

    /**
     * @return the runs of the rule set's own rules, in order (not those of rule sets run inside it).
     */
    public List<RuleRun> getRuleRuns() {
        return getEntries().stream().filter(RuleRun.class::isInstance).map(RuleRun.class::cast).toList();
    }

    @Override
    public String getKind() {
        return "ruleSet";
    }

    @Override
    Object getSubject() {
        return ruleSet;
    }

    void setInputCheck(InputCheck inputCheck) {
        this.inputCheck = inputCheck;
    }

    void setPreCondition(boolean preCondition) {
        this.preCondition = preCondition;
    }

    void stop(Condition stopCondition, RuleRun stoppedAfter) {
        this.stopCondition = stopCondition;
        this.stoppedAfter = stoppedAfter;
    }

    void setStatus(RuleSetExecutionStatus status) {
        this.status = status;
    }

    void markInitializerRun() {
        this.initializerRun = true;
    }

    void markFinalizerRun() {
        this.finalizerRun = true;
    }

    void markResultExtracted() {
        this.resultExtracted = true;
    }

    @Override
    String details(MaskedTexts masks) {
        StringBuilder result = new StringBuilder();
        if (inputCheck != null && !inputCheck.passed()) append(result, "input check failed");
        if (Boolean.FALSE.equals(preCondition)) append(result, "pre-condition false");
        if (initializerRun) append(result, "initializer ran");
        if (stoppedAfter != null) append(result, "stopped after " + stoppedAfter.getName());
        if (finalizerRun) append(result, "finalizer ran");
        appendEnd(result, masks);
        return result.toString();
    }

    @Override
    public String toString() {
        return "RuleSetRun{" + getName() + "}";
    }
}
