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

import org.rulii.lib.spring.util.Assert;

/**
 * Entry point for building a {@link TraceRecorder}:
 *
 * <pre>{@code
 * TraceRecorder recorder = TraceRecorder.builder().standard().build();
 * TraceRecorder withValues = TraceRecorder.builder().standard().values(true).mask("password").build();
 * }</pre>
 *
 * @author Max Arulananthan
 * @since 2.4
 * @see TraceRecorderBuilder
 */
public final class TraceRecorderBuilderBuilder {

    private static final TraceRecorderBuilderBuilder instance = new TraceRecorderBuilderBuilder();

    private TraceRecorderBuilderBuilder() {
        super();
    }

    /**
     * @return the singleton instance.
     */
    public static TraceRecorderBuilderBuilder getInstance() {
        return instance;
    }

    /**
     * Starts from the standard settings: no values, no references, nothing masked, at most
     * {@value TraceRecorderBuilder#DEFAULT_MAX_NODES} nodes, a depth of {@value TraceRecorderBuilder#DEFAULT_MAX_DEPTH}
     * and values cut at {@value TraceRecorderBuilder#DEFAULT_MAX_VALUE_LENGTH} characters.
     *
     * @return a builder with the standard settings.
     */
    public TraceRecorderBuilder standard() {
        return new TraceRecorderBuilder();
    }

    /**
     * Starts from an existing recorder's settings.
     *
     * @param recorder the recorder; must not be null.
     * @return a builder with that recorder's settings.
     */
    public TraceRecorderBuilder with(TraceRecorder recorder) {
        Assert.notNull(recorder, "recorder cannot be null.");
        return new TraceRecorderBuilder(recorder);
    }
}
