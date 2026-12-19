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

import java.time.Instant;

/**
 * What is known about a recording when it starts.
 *
 * @param id the recording's id, unique in the JVM; the trace it produces carries the same id.
 * @param mode how it records.
 * @param startTime when it started.
 * @param threadName the thread that started it.
 * @param name what it runs: the runnable's name for {@link Mode#RUN} and {@link Mode#WATCH}; null otherwise.
 * @author Max Arulananthan
 * @since 2.4
 */
public record TraceInfo(long id, Mode mode, Instant startTime, String threadName, String name) {

    /** How a recording records. */
    public enum Mode {
        /** {@link TraceRecorder#run}: one run, on the calling thread and the work it hands off. */
        RUN,
        /** {@link TraceRecorder#capture}: whatever runs on the calling thread while a piece of code runs. */
        CAPTURE,
        /** {@link TraceRecorder#attach}: whatever runs with a context until the recording is stopped. */
        ATTACH,
        /** {@link TraceWatch}: one top-level run a watch chose, on its thread and the work it hands off. */
        WATCH
    }
}
