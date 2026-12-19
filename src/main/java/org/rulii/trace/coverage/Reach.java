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
 * How far a rule was covered.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
public enum Reach {

    /** It both passed and failed. */
    COVERED("covered", "covered"),
    /** It never ran. */
    NEVER_RAN("neverRan", "never ran"),
    /** It ran and failed, but never passed. */
    NEVER_PASSED("neverPassed", "never passed"),
    /** It ran and passed, but never failed. */
    NEVER_FAILED("neverFailed", "never failed"),
    /** It ran, but was only ever skipped or ended in error. */
    NO_OUTCOME("noOutcome", "never passed or failed");

    private final String key;
    private final String label;

    Reach(String key, String label) {
        this.key = key;
        this.label = label;
    }

    /**
     * The name in the JSON report.
     *
     * @return key, for example {@code neverRan}.
     */
    public String getKey() {
        return key;
    }

    /**
     * The name in the text report.
     *
     * @return label, for example {@code never ran}.
     */
    public String getLabel() {
        return label;
    }

    static Reach of(long runs, long passed, long failed) {
        if (runs == 0) return NEVER_RAN;
        if (passed > 0 && failed > 0) return COVERED;
        if (passed > 0) return NEVER_FAILED;
        if (failed > 0) return NEVER_PASSED;
        return NO_OUTCOME;
    }
}
