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
 * What a {@link CoverageReport} measures: each gives a {@link Metric} (covered out of total) and can be given a
 * {@link Minimum}.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
public enum Measure {

    /** Rules that ran at least once (a rule of a rule set counts once, however many sets it is in). */
    RULES_RAN("rulesRan", "rules ran"),
    /** Rules that both passed and failed at least once. */
    BOTH_OUTCOMES("rulesBothOutcomes", "rules both outcomes"),
    /** Decision table rows that matched at least once. */
    ROWS("rows", "decision table rows"),
    /** A rule flow's top-level steps that completed at least once (an exit step is not counted). */
    FLOW_STEPS("flowSteps", "flow steps reached"),
    /** The ways through a flow's when and for-each steps: when true and false, for-each with items and empty. */
    FLOW_BRANCHES("flowBranches", "flow branches");

    private final String key;
    private final String label;

    Measure(String key, String label) {
        this.key = key;
        this.label = label;
    }

    /**
     * The measure's name in the JSON report.
     *
     * @return key, for example {@code rulesRan}.
     */
    public String getKey() {
        return key;
    }

    /**
     * The measure's name in the text report.
     *
     * @return label, for example {@code rules ran}.
     */
    public String getLabel() {
        return label;
    }
}
