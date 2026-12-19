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
 * One measure of a {@link CoverageReport}: how many of the measured things were covered.
 *
 * @param measure what is measured.
 * @param covered how many were covered.
 * @param total how many there are.
 * @author Max Arulananthan
 * @since 2.4
 */
public record Metric(Measure measure, int covered, int total) {

    public Metric {
        Assert.notNull(measure, "measure cannot be null.");
        Assert.isTrue(covered >= 0 && covered <= total, "covered must be between 0 and total.");
    }

    /**
     * The share covered, from 0 to 100. Nothing to measure counts as 100.
     *
     * @return percent covered.
     */
    public double percent() {
        return total == 0 ? 100.0 : covered * 100.0 / total;
    }

    /**
     * Whether there is nothing to measure (no rows, no flows ...).
     *
     * @return true when the total is 0.
     */
    public boolean isEmpty() {
        return total == 0;
    }

    @Override
    public String toString() {
        return measure.getLabel() + " " + covered + " / " + total + " " + CoverageText.percent(this);
    }
}
