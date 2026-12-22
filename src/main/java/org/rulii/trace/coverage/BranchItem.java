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
package org.rulii.trace.coverage;

/**
 * A when or for-each step of a measured rule flow (at any depth) and the ways it went: for a when, its condition
 * true ({@code taken}: the then body ran) or false ({@code notTaken}); for a for-each, with items ({@code taken}:
 * the body ran) or empty ({@code notTaken}).
 *
 * <p>Branches are measured when the coverage was started with branches on (else each is listed with
 * {@code measured} false and the note {@code branches off}). They are counted by the step itself, from the engine's
 * {@link org.rulii.trace.CallListener#onBranch} event, so any condition or list source is measured: one combined
 * with {@code and}/{@code or}/{@code not}, one shared with another step or a rule, the same singleton as a rule's
 * default condition.
 *
 * @param path the step's position: {@code 3} for the third top-level step, {@code 3.then.1} for the first step of
 *             its then body ({@code else}, {@code body} for the other bodies).
 * @param label what the step does, for example {@code when(expired)}.
 * @param kind when or for-each.
 * @param measured whether its ways are measured.
 * @param note why not, when not measured; else null.
 * @param taken how many times the condition was true, or the list had items.
 * @param notTaken how many times the condition was false, or the list was empty.
 * @author Max Arulananthan
 * @since 2.4
 */
public record BranchItem(String path, String label, Kind kind, boolean measured, String note, long taken,
                         long notTaken) {

    /** The kind of step. */
    public enum Kind {
        /** A when step. */
        WHEN,
        /** A for-each step. */
        FOR_EACH
    }

    /**
     * How many of its two ways were taken at least once (0 when not measured).
     *
     * @return 0, 1 or 2.
     */
    public int waysCovered() {
        return measured ? (taken > 0 ? 1 : 0) + (notTaken > 0 ? 1 : 0) : 0;
    }

    /**
     * Whether both ways were taken.
     *
     * @return true when both were.
     */
    public boolean covered() {
        return waysCovered() == 2;
    }
}
