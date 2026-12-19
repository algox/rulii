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
 * Hears the recordings of a {@link TraceRecorder}: when each starts and the trace it produced. A hook for tools that
 * keep or show traces. A listener that throws is logged and skipped; it never changes the run or the trace.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
public interface TraceListener {

    /**
     * A recording starts, before anything is recorded. Called on the thread that starts it.
     *
     * @param info the recording; its id pairs it with the trace given to {@link #onTraceEnd}.
     */
    default void onTraceStart(TraceInfo info) {}

    /**
     * A recording has ended and its trace is complete. Called on the thread that ends it.
     *
     * @param trace the trace.
     */
    default void onTraceEnd(RuleTrace trace) {}

    /**
     * A recording has ended and its trace was not kept: a {@link TraceWatch}'s keep condition did not hold (or
     * failed). Every {@link #onTraceStart} is followed by exactly one {@link #onTraceEnd} or one of these. Called on
     * the thread that ends the recording.
     *
     * @param info the recording.
     */
    default void onTraceDropped(TraceInfo info) {}
}
