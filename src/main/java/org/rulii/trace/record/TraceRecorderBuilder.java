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

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Builds a {@link TraceRecorder}. Start with {@code TraceRecorder.builder().standard()}.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
public final class TraceRecorderBuilder {

    /** The most nodes (runs and calls) a trace holds unless told otherwise. */
    public static final int DEFAULT_MAX_NODES           = 10_000;
    /** The deepest a node may be unless told otherwise. */
    public static final int DEFAULT_MAX_DEPTH           = 64;
    /** The longest a value's text may be unless told otherwise. */
    public static final int DEFAULT_MAX_VALUE_LENGTH    = 200;

    private boolean values;
    private boolean references;
    private final Set<String> maskedNames = new LinkedHashSet<>();
    private final Set<Class<?>> maskedTypes = new LinkedHashSet<>();
    private int maxNodes = DEFAULT_MAX_NODES;
    private int maxDepth = DEFAULT_MAX_DEPTH;
    private int maxValueLength = DEFAULT_MAX_VALUE_LENGTH;
    private final List<TraceListener> listeners = new ArrayList<>();

    TraceRecorderBuilder() {
        super();
    }

    TraceRecorderBuilder(TraceRecorder recorder) {
        super();
        this.values = recorder.isValues();
        this.references = recorder.isReferences();
        this.maskedNames.addAll(recorder.getMaskedNames());
        this.maskedTypes.addAll(recorder.getMaskedTypes());
        this.maxNodes = recorder.getMaxNodes();
        this.maxDepth = recorder.getMaxDepth();
        this.maxValueLength = recorder.getMaxValueLength();
        this.listeners.addAll(recorder.getListeners());
    }

    /**
     * Whether to record every call the engine makes (condition, action, function) with its arguments, its result
     * and what an action changed, the bindings scripts read, a decision table's inputs and outputs, and a rule
     * set's or rule flow's inputs. Off by default: a trace then holds the runs and what happened in them.
     *
     * @param values true to record values.
     * @return this builder.
     */
    public TraceRecorderBuilder values(boolean values) {
        this.values = values;
        return this;
    }

    /**
     * Whether to keep the values themselves besides their text, the run's bindings and a decision table's
     * {@code Decision}: for unit tests that check values by type. Turns {@link #values(boolean) values} on. Off by
     * default: a kept value stays reachable as long as the trace is.
     *
     * @param references true to keep references.
     * @return this builder.
     */
    public TraceRecorderBuilder references(boolean references) {
        this.references = references;
        if (references) this.values = true;
        return this;
    }

    /**
     * Hides the values of bindings, parameters, script reads, decision table columns and changes with these names:
     * they are recorded as {@value RecordedValue#MASK}, and so is their text where a printed or JSON trace quotes the
     * message of an exception or a violation. The exceptions, violations, bindings and result a trace gives as objects
     * are the run's own, and what a message makes of a value (a part of it, a field of an object) is not recognised.
     *
     * @param names the names; none null.
     * @return this builder.
     */
    public TraceRecorderBuilder mask(String... names) {
        Assert.notNull(names, "names cannot be null.");
        for (String name : names) {
            Assert.notNull(name, "name cannot be null.");
            maskedNames.add(name);
        }
        return this;
    }

    /**
     * Hides every value of these types (subtypes included), as {@link #mask} does for names. It looks at every binding
     * around every call, so with many or large bindings it costs more than masking by name.
     *
     * @param types the types; none null.
     * @return this builder.
     */
    public TraceRecorderBuilder maskType(Class<?>... types) {
        Assert.notNull(types, "types cannot be null.");
        for (Class<?> type : types) {
            Assert.notNull(type, "type cannot be null.");
            maskedTypes.add(type);
        }
        return this;
    }

    /**
     * The most nodes (runs and calls) a trace holds; past it nothing more is recorded and the trace is marked
     * truncated.
     *
     * @param maxNodes at least 1.
     * @return this builder.
     */
    public TraceRecorderBuilder maxNodes(int maxNodes) {
        Assert.isTrue(maxNodes > 0, "maxNodes must be at least 1.");
        this.maxNodes = maxNodes;
        return this;
    }

    /**
     * The deepest a node may be (0 at the top); deeper nodes and everything in them are not recorded and the trace
     * is marked truncated.
     *
     * @param maxDepth at least 0.
     * @return this builder.
     */
    public TraceRecorderBuilder maxDepth(int maxDepth) {
        Assert.isTrue(maxDepth >= 0, "maxDepth cannot be negative.");
        this.maxDepth = maxDepth;
        return this;
    }

    /**
     * The longest a value's text may be; longer text is cut and marked truncated.
     *
     * @param maxValueLength at least 1.
     * @return this builder.
     */
    public TraceRecorderBuilder maxValueLength(int maxValueLength) {
        Assert.isTrue(maxValueLength > 0, "maxValueLength must be at least 1.");
        this.maxValueLength = maxValueLength;
        return this;
    }

    /**
     * Adds a listener told when each recording starts and given each trace.
     *
     * @param listener the listener; must not be null.
     * @return this builder.
     */
    public TraceRecorderBuilder listener(TraceListener listener) {
        Assert.notNull(listener, "listener cannot be null.");
        listeners.add(listener);
        return this;
    }

    /**
     * @return the recorder; it can be used for any number of recordings, from any thread.
     */
    public TraceRecorder build() {
        return new TraceRecorder(values, references, maskedNames, maskedTypes, maxNodes, maxDepth, maxValueLength,
                listeners);
    }
}
