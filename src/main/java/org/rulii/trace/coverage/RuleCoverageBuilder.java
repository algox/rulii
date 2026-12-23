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
import org.rulii.model.Runnable;
import org.rulii.registry.RuleRegistry;
import org.rulii.util.RuleUtils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Builds and starts a {@link RuleCoverage}: what to measure, what to leave out, and whether flow branches are
 * measured.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
public final class RuleCoverageBuilder {

    private final List<RuleRegistry> registries = new ArrayList<>();
    private final List<Runnable<?>> targets = new ArrayList<>();
    private final Set<String> excludeNames = new LinkedHashSet<>();
    private final Set<String> excludeCategories = new LinkedHashSet<>();
    private final Set<String> excludeTags = new LinkedHashSet<>();
    private boolean branches = true;
    private String name;

    RuleCoverageBuilder() {
        super();
    }

    /**
     * Measures everything in a registry: its rules, rule sets (decision tables included) and rule flows.
     *
     * @param registry the registry.
     * @return this builder.
     */
    public RuleCoverageBuilder measure(RuleRegistry registry) {
        Assert.notNull(registry, "registry cannot be null.");
        registries.add(registry);
        return this;
    }

    /**
     * Measures the given rules, rule sets, decision tables and rule flows (and what they hold or run).
     *
     * @param targets what to measure.
     * @return this builder.
     */
    public RuleCoverageBuilder measure(Runnable<?>... targets) {
        Assert.notNull(targets, "targets cannot be null.");
        for (Runnable<?> target : targets) {
            Assert.notNull(target, "targets cannot hold a null.");
            this.targets.add(target);
        }
        return this;
    }

    /**
     * Leaves out the rules, rule sets, decision tables and rule flows with these names.
     *
     * @param names names.
     * @return this builder.
     */
    public RuleCoverageBuilder excludeNames(String... names) {
        Assert.notNull(names, "names cannot be null.");
        for (String value : names) {
            Assert.hasText(value, "names cannot hold an empty name.");
            excludeNames.add(value);
        }
        return this;
    }

    /**
     * Leaves out what is in these categories (a category includes its sub-categories: {@code billing} leaves out
     * {@code billing/tax}).
     *
     * @param categories categories.
     * @return this builder.
     */
    public RuleCoverageBuilder excludeCategories(String... categories) {
        Assert.notNull(categories, "categories cannot be null.");
        for (String value : categories) {
            String category = RuleUtils.normalizeCategory(value);
            Assert.hasText(category, "categories cannot hold an empty category.");
            excludeCategories.add(category);
        }
        return this;
    }

    /**
     * Leaves out what carries any of these tags.
     *
     * @param tags tags.
     * @return this builder.
     */
    public RuleCoverageBuilder excludeTags(String... tags) {
        Assert.notNull(tags, "tags cannot be null.");
        excludeTags.addAll(RuleUtils.normalizeTags(Arrays.asList(tags)));
        return this;
    }

    /**
     * Whether to measure the way flow when and for-each steps go; on unless turned off. When a measured flow has
     * such a step, measuring listens to call events, which puts every call in the JVM on the engine's traced call path
     * while the coverage runs.
     *
     * @param branches false to measure flow steps only.
     * @return this builder.
     */
    public RuleCoverageBuilder branches(boolean branches) {
        this.branches = branches;
        return this;
    }

    /**
     * A name for the coverage, shown in its report.
     *
     * @param name the name.
     * @return this builder.
     */
    public RuleCoverageBuilder name(String name) {
        this.name = name;
        return this;
    }

    /**
     * Works out what is measured and starts counting.
     *
     * @return the running coverage; stop or close it when done.
     * @throws IllegalArgumentException when a target is not a rule, rule set, decision table or rule flow.
     * @throws IllegalStateException when nothing was given to measure.
     */
    public RuleCoverage start() {
        if (registries.isEmpty() && targets.isEmpty())
            throw new IllegalStateException("Nothing to measure: give measure(...) a RuleRegistry or targets.");
        Plan plan = new Plan(List.copyOf(registries), List.copyOf(targets), Set.copyOf(excludeNames),
                Set.copyOf(excludeCategories), Set.copyOf(excludeTags), branches);
        return new RuleCoverage(name, plan).start();
    }

    @Override
    public String toString() {
        return "RuleCoverageBuilder{registries=" + registries.size() + ", targets=" + targets.size()
                + ", branches=" + branches + "}";
    }
}
