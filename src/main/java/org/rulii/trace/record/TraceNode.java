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

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A node of a {@link RuleTrace}: a run of a rule, rule set, decision table or rule flow ({@link TraceEntry}), or a
 * call of a condition, action or function ({@link Call}). Nodes hold what ran inside them, in the order it started.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
public abstract sealed class TraceNode permits TraceEntry, Call {

    private final String name;
    private final String threadName;
    private final Instant startTime;
    private final long startOffsetNanos;
    private final long startNanos;
    private final List<TraceNode> children = Collections.synchronizedList(new ArrayList<>());
    private TraceNode parent;
    private int depth;
    // Elapsed time, never negative (nanoTime itself may be): -1 means not finished.
    private volatile long durationNanos = -1;
    private volatile Exception exception;

    TraceNode(String name, Clock clock) {
        super();
        this.name = name;
        this.threadName = Thread.currentThread().getName();
        this.startNanos = System.nanoTime();
        this.startOffsetNanos = startNanos - clock.startNanos();
        this.startTime = clock.startTime().plusNanos(startOffsetNanos);
    }

    /**
     * @return the name of the rule, rule set, rule flow, condition, action or function.
     */
    public String getName() {
        return name;
    }

    /**
     * @return the name of the thread it ran on.
     */
    public String getThreadName() {
        return threadName;
    }

    /**
     * @return when it started.
     */
    public Instant getStartTime() {
        return startTime;
    }

    /**
     * @return how long after the trace started it started.
     */
    public Duration getStartOffset() {
        return Duration.ofNanos(startOffsetNanos);
    }

    /**
     * @return how long it ran; null when it did not finish.
     */
    public Duration getDuration() {
        long elapsed = durationNanos;
        return elapsed >= 0 ? Duration.ofNanos(elapsed) : null;
    }

    /**
     * @return whether it finished: its end event arrived before the trace was taken.
     */
    public boolean isFinished() {
        return durationNanos >= 0;
    }

    /**
     * @return the exception it ended with, or null.
     */
    public Exception getException() {
        return exception;
    }

    /**
     * @return the node it ran inside, or null at the top of the trace.
     */
    public TraceNode getParent() {
        return parent;
    }

    /**
     * @return how deep it is in the trace: 0 at the top.
     */
    public int getDepth() {
        return depth;
    }

    /**
     * @return what ran inside it (runs and calls), in the order it started.
     */
    public List<TraceNode> getChildren() {
        synchronized (children) {
            return List.copyOf(children);
        }
    }

    /**
     * @return the runs of rules, rule sets, decision tables and rule flows directly inside it, in order.
     */
    public List<TraceEntry> getEntries() {
        return getChildren().stream().filter(TraceEntry.class::isInstance).map(TraceEntry.class::cast).toList();
    }

    /**
     * @return the calls directly inside it, in order.
     */
    public List<Call> getCalls() {
        return getChildren().stream().filter(Call.class::isInstance).map(Call.class::cast).toList();
    }

    void attachTo(TraceNode parent, int depth) {
        this.parent = parent;
        this.depth = depth;
        if (parent != null) parent.children.add(this);
    }

    void setException(Exception exception) {
        this.exception = exception;
    }

    void finish() {
        if (durationNanos < 0) durationNanos = System.nanoTime() - startNanos;
    }

    /**
     * @param masks the masked values to hide in messages; null for none.
     * @return what the trace prints after the name; empty when there is nothing to say.
     */
    abstract String details(MaskedTexts masks);

    /** When the trace started, for the start time and offset of each node. */
    record Clock(Instant startTime, long startNanos) {}
}
