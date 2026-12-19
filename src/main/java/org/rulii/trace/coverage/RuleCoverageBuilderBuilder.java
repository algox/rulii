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

import org.rulii.model.Runnable;
import org.rulii.registry.RuleRegistry;

/**
 * The entry point of {@link RuleCoverage#builder()}: name what to measure.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
public final class RuleCoverageBuilderBuilder {

    private static final RuleCoverageBuilderBuilder instance = new RuleCoverageBuilderBuilder();

    private RuleCoverageBuilderBuilder() {
        super();
    }

    /**
     * @return the single instance.
     */
    public static RuleCoverageBuilderBuilder getInstance() {
        return instance;
    }

    /**
     * Measures everything in a registry: its rules, rule sets (decision tables included) and rule flows.
     *
     * @param registry the registry.
     * @return a builder; more can be measured with it.
     */
    public RuleCoverageBuilder measure(RuleRegistry registry) {
        return new RuleCoverageBuilder().measure(registry);
    }

    /**
     * Measures the given rules, rule sets, decision tables and rule flows (and what they hold or run).
     *
     * @param targets what to measure.
     * @return a builder; more can be measured with it.
     */
    public RuleCoverageBuilder measure(Runnable<?>... targets) {
        return new RuleCoverageBuilder().measure(targets);
    }
}
