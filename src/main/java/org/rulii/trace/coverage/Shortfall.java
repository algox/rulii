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

import java.util.List;

/**
 * A {@link Minimum} that a {@link CoverageReport} does not meet, with what is missing.
 *
 * @param metric the measure as it stands.
 * @param minimum the least share wanted, in percent.
 * @param missing what was not covered, as the report names it (for example {@code Signup.vip never ran}).
 * @author Max Arulananthan
 * @since 2.4
 */
public record Shortfall(Metric metric, double minimum, List<String> missing) {

    public Shortfall {
        Assert.notNull(metric, "metric cannot be null.");
        missing = missing == null ? List.of() : List.copyOf(missing);
    }

    /**
     * The measure that falls short.
     *
     * @return measure.
     */
    public Measure measure() {
        return metric.measure();
    }

    @Override
    public String toString() {
        return metric.measure().getLabel() + " " + CoverageText.percent(metric) + " (minimum "
                + CoverageText.percent(minimum) + ")" + (missing.isEmpty() ? "" : "  missing: " + String.join(", ", missing));
    }
}
