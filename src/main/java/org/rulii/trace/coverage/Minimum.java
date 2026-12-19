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

import org.rulii.lib.spring.util.Assert;

/**
 * The least coverage wanted for a {@link Measure}, in percent; checked with {@link CoverageReport#check(Minimum...)}.
 *
 * <pre>{@code
 * List<Shortfall> missing = report.check(Minimum.rulesRan(100), Minimum.rows(90));
 * }</pre>
 *
 * @param measure what is measured.
 * @param percent the least share covered, from 0 to 100.
 * @author Max Arulananthan
 * @since 2.4
 */
public record Minimum(Measure measure, double percent) {

    public Minimum {
        Assert.notNull(measure, "measure cannot be null.");
        Assert.isTrue(percent >= 0 && percent <= 100, "percent must be between 0 and 100.");
    }

    /**
     * @param measure what is measured.
     * @param percent the least share covered, from 0 to 100.
     * @return the minimum.
     */
    public static Minimum of(Measure measure, double percent) {
        return new Minimum(measure, percent);
    }

    /**
     * @param percent the least share of rules that ran.
     * @return the minimum.
     */
    public static Minimum rulesRan(double percent) {
        return new Minimum(Measure.RULES_RAN, percent);
    }

    /**
     * @param percent the least share of rules that both passed and failed.
     * @return the minimum.
     */
    public static Minimum bothOutcomes(double percent) {
        return new Minimum(Measure.BOTH_OUTCOMES, percent);
    }

    /**
     * @param percent the least share of decision table rows that matched.
     * @return the minimum.
     */
    public static Minimum rows(double percent) {
        return new Minimum(Measure.ROWS, percent);
    }

    /**
     * @param percent the least share of top-level flow steps that completed.
     * @return the minimum.
     */
    public static Minimum flowSteps(double percent) {
        return new Minimum(Measure.FLOW_STEPS, percent);
    }

    /**
     * @param percent the least share of flow branch ways taken.
     * @return the minimum.
     */
    public static Minimum flowBranches(double percent) {
        return new Minimum(Measure.FLOW_BRANCHES, percent);
    }
}
