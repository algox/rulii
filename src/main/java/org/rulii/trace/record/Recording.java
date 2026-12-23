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
 * A recording started by {@link TraceRecorder#attach}: it records until {@link #stop()}, or until it is closed.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
public final class Recording implements AutoCloseable {

    private final RecordingSession session;

    Recording(RecordingSession session) {
        super();
        this.session = session;
    }

    /**
     * @return the recording's id, start time and mode.
     */
    public TraceInfo getInfo() {
        return session.getInfo();
    }

    /**
     * @return whether {@link #stop()} was called.
     */
    public boolean isStopped() {
        return !session.isActive();
    }

    /**
     * Ends the recording and returns what ran while it was on. Work still running is in the trace, marked as not
     * finished. Call it on the thread that started the recording (or that owns the context): it reads the context's
     * bindings, which are not safe to read while another thread runs with them.
     *
     * @return the trace; never null.
     * @throws IllegalStateException when the recording was already stopped.
     */
    public RuleTrace stop() {
        return session.finish(null, null, false);
    }

    /**
     * Ends the recording when it is still on, as {@link #stop()} does (the recorder's listeners get the trace); does
     * nothing once stopped. Call it on the same thread as {@link #stop()}.
     */
    @Override
    public void close() {
        if (!isStopped()) stop();
    }

    @Override
    public String toString() {
        return "Recording{" + getInfo() + "}";
    }
}
