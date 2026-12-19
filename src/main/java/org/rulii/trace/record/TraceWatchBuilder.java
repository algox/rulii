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

import org.rulii.context.RuleContext;
import org.rulii.lib.spring.util.Assert;
import org.rulii.model.condition.Condition;

/**
 * Builds and starts a {@link TraceWatch}; from {@link TraceRecorder#watch()}. The recorder decides how each chosen
 * run is recorded (values, masking, limits) and who hears the traces ({@link TraceListener}).
 *
 * @author Max Arulananthan
 * @since 2.4
 */
public final class TraceWatchBuilder {

    /** How many traces may be recorded at once unless said otherwise. */
    public static final int DEFAULT_MAX_IN_FLIGHT = 16;

    private final TraceRecorder recorder;
    private Condition when;
    private Condition keepIf;
    private int sample = 1;
    private int maxInFlight = DEFAULT_MAX_IN_FLIGHT;

    TraceWatchBuilder(TraceRecorder recorder) {
        super();
        this.recorder = recorder;
    }

    /**
     * Records only the runs this condition chooses. It is checked when a top-level run starts, against the run's
     * bindings as they stand then, plus {@value TraceWatch#RUN_NAME} (the name of the rule, rule set or flow) and
     * {@value TraceWatch#RUN_TARGET} (the rule, rule set or flow itself). It sees them read-only.
     *
     * @param condition the start condition; null records every run (the default).
     * @return this builder.
     */
    public TraceWatchBuilder when(Condition condition) {
        this.when = condition;
        return this;
    }

    /**
     * Keeps only the traces this condition chooses; the others are dropped ({@link TraceListener#onTraceDropped}).
     * It is checked when a recorded run ends, on its thread, against {@value TraceWatch#TRACE} (the
     * {@link RuleTrace}), {@value TraceWatch#EXCEPTION}, {@value TraceWatch#RESULT}, {@value TraceWatch#VIOLATIONS}
     * (a {@code List<RuleViolation>}, empty when there are none), {@value TraceWatch#DURATION} (a
     * {@code Duration}) and {@value TraceWatch#RUN_NAME}.
     *
     * @param condition the keep condition; null keeps every trace (the default).
     * @return this builder.
     */
    public TraceWatchBuilder keepIf(Condition condition) {
        this.keepIf = condition;
        return this;
    }

    /**
     * Looks at one top-level run in every {@code n}: the first, then the {@code n + 1}th and so on, counted over
     * the whole watch. Sampling comes before the start condition, so a run passed over costs only the count.
     *
     * @param n 1 (every run, the default) or more.
     * @return this builder.
     */
    public TraceWatchBuilder sample(int n) {
        Assert.isTrue(n >= 1, "sample must be 1 or more.");
        this.sample = n;
        return this;
    }

    /**
     * The most traces recorded at once; a run that would start one more is not recorded (and is counted).
     *
     * @param n 1 or more; {@value #DEFAULT_MAX_IN_FLIGHT} by default.
     * @return this builder.
     */
    public TraceWatchBuilder maxInFlight(int n) {
        Assert.isTrue(n >= 1, "maxInFlight must be 1 or more.");
        this.maxInFlight = n;
        return this;
    }

    /**
     * Starts watching every top-level run in the JVM.
     *
     * @return the running watch; stop it with {@link TraceWatch#stop()}.
     */
    public TraceWatch start() {
        TraceWatch watch = new TraceWatch(recorder, when, keepIf, sample, maxInFlight, null);
        watch.start();
        return watch;
    }

    /**
     * Starts watching the top-level runs made with the given context and the contexts that share its tracer (its
     * forks, on any thread).
     *
     * @param ruleContext the context; must not be null.
     * @return the running watch; stop it with {@link TraceWatch#stop()}.
     */
    public TraceWatch start(RuleContext ruleContext) {
        Assert.notNull(ruleContext, "ruleContext cannot be null.");
        TraceWatch watch = new TraceWatch(recorder, when, keepIf, sample, maxInFlight, ruleContext);
        watch.start();
        return watch;
    }

    @Override
    public String toString() {
        return "TraceWatchBuilder{when=" + when + ", keepIf=" + keepIf + ", sample=" + sample
                + ", maxInFlight=" + maxInFlight + "}";
    }
}
