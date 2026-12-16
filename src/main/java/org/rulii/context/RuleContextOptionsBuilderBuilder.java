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
package org.rulii.context;

import org.rulii.lib.spring.util.Assert;

/**
 * Entry point for building {@link RuleContextOptions}; obtained through {@link RuleContextOptions#builder()}.
 *
 * <pre>{@code
 * RuleContextOptions options = RuleContextOptions.builder().standard()
 *         .clock(Clock.fixed(Instant.parse("2026-12-16T09:00:00Z"), ZoneOffset.UTC))
 *         .locale(Locale.UK)
 *         .build();
 *
 * RuleContext context = RuleContext.builder().with(options).bindings(Bindings.builder().standard(age -> 17)).build();
 * }</pre>
 *
 * @author Max Arulananthan
 * @since 2.4
 * @see RuleContextOptionsBuilder
 */
public final class RuleContextOptionsBuilderBuilder {

    private static final RuleContextOptionsBuilderBuilder instance = new RuleContextOptionsBuilderBuilder();

    private RuleContextOptionsBuilderBuilder() {
        super();
    }

    /**
     * @return the singleton instance.
     */
    public static RuleContextOptionsBuilderBuilder getInstance() {
        return instance;
    }

    /**
     * Starts from the standard options ({@link RuleContextOptions#standard()}).
     *
     * @return a builder holding the standard options' services.
     */
    public RuleContextOptionsBuilder standard() {
        return new RuleContextOptionsBuilder(RuleContextOptions.standard());
    }

    /**
     * Starts from existing options, of any implementation. Their values are read once, here: later changes to the
     * given options do not reach the builder.
     *
     * @param options the options to start from; must not be null.
     * @return a builder holding the given options' services.
     */
    public RuleContextOptionsBuilder with(RuleContextOptions options) {
        Assert.notNull(options, "options cannot be null.");
        return new RuleContextOptionsBuilder(options);
    }
}
