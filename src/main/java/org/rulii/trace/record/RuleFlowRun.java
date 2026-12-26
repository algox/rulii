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

import org.rulii.ruleflow.RuleFlow;
import org.rulii.ruleflow.command.RuleFlowCommand;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * One run of a rule flow: its input check, the commands it ran, the exceptions its handlers dealt with, an early
 * exit and its hooks. What its steps ran are its children.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
public final class RuleFlowRun extends TraceEntry {

    private final RuleFlow<?> ruleFlow;
    private final List<RuleFlowCommand> commands = Collections.synchronizedList(new ArrayList<>());
    private final List<Exception> handledExceptions = Collections.synchronizedList(new ArrayList<>());
    private volatile InputCheck inputCheck;
    private volatile boolean earlyExit;
    private volatile RecordedValue earlyExitResult;
    private volatile boolean finalizerRun;
    private volatile boolean resultExtracted;

    RuleFlowRun(RuleFlow<?> ruleFlow, Clock clock) {
        super(ruleFlow.getName(), clock);
        this.ruleFlow = ruleFlow;
    }

    /**
     * @return the rule flow.
     */
    public RuleFlow<?> getRuleFlow() {
        return ruleFlow;
    }

    /**
     * @return the check of its declared input parameters; null when it declares none.
     */
    public InputCheck getInputCheck() {
        return inputCheck;
    }

    /**
     * @return the commands the flow ran, in the order they finished.
     */
    public List<RuleFlowCommand> getCommands() {
        synchronized (commands) {
            return List.copyOf(commands);
        }
    }

    /**
     * @return the exceptions the flow's handlers dealt with, in order.
     */
    public List<Exception> getHandledExceptions() {
        synchronized (handledExceptions) {
            return List.copyOf(handledExceptions);
        }
    }

    /**
     * @return whether the flow left early through an exit.
     */
    public boolean isEarlyExit() {
        return earlyExit;
    }

    /**
     * @return the result the flow exited early with; null when it did not exit early.
     */
    public RecordedValue getEarlyExitResult() {
        return earlyExitResult;
    }

    /**
     * @return whether the finalizer ran and finished (false when there is none, or it threw).
     */
    public boolean isFinalizerRun() {
        return finalizerRun;
    }

    /**
     * @return whether the result extractor ran and finished (false when there is none).
     */
    public boolean isResultExtracted() {
        return resultExtracted;
    }

    @Override
    public String getKind() {
        return "ruleFlow";
    }

    @Override
    Object getSubject() {
        return ruleFlow;
    }

    void setInputCheck(InputCheck inputCheck) {
        this.inputCheck = inputCheck;
    }

    void addCommand(RuleFlowCommand command) {
        commands.add(command);
    }

    void addHandledException(Exception e) {
        handledExceptions.add(e);
    }

    void exitEarly(RecordedValue result) {
        this.earlyExit = true;
        this.earlyExitResult = result;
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
        if (earlyExit) append(result, "exited early");
        if (finalizerRun) append(result, "finalizer ran");
        int handled = handledExceptions.size();
        if (handled > 0) append(result, "handled " + handled + (handled == 1 ? " exception" : " exceptions"));
        appendEnd(result, masks);
        return result.toString();
    }

    @Override
    public String toString() {
        return "RuleFlowRun{" + getName() + "}";
    }
}
