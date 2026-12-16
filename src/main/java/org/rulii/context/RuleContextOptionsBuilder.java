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

import org.rulii.bind.match.BindingMatchingStrategy;
import org.rulii.bind.match.ParameterResolver;
import org.rulii.convert.ConverterRegistry;
import org.rulii.lib.spring.util.Assert;
import org.rulii.registry.RuleRegistry;
import org.rulii.text.MessageFormatter;
import org.rulii.text.MessageResolver;
import org.rulii.trace.Tracer;
import org.rulii.util.reflect.ObjectFactory;

import java.time.Clock;
import java.util.Locale;
import java.util.concurrent.ExecutorService;

/**
 * Builds {@link RuleContextOptions}: start from the standard options or existing ones, change what you need, then
 * {@link #build()}. The setters are named as on {@link RuleContextBuilder}.
 *
 * <p>{@link #build()} captures the values as they are when it is called; the builder can go on being changed and
 * build again, and each build is independent. The services themselves are shared, not copied: every context made
 * from the same options shares its tracer, registry and executor, as contexts made from
 * {@link StandardRuleContextOptions} do (a listener added through one context's tracer is seen by the others).
 *
 * @author Max Arulananthan
 * @since 2.4
 */
public final class RuleContextOptionsBuilder {

    private BindingMatchingStrategy matchingStrategy;
    private ParameterResolver parameterResolver;
    private MessageResolver messageResolver;
    private MessageFormatter messageFormatter;
    private ObjectFactory objectFactory;
    private ConverterRegistry converterRegistry;
    private Clock clock;
    private Locale locale;
    private ExecutorService executorService;
    private RuleRegistry ruleRegistry;
    private Tracer tracer;

    /**
     * Copies the values of the given options, as they are (a null from a custom implementation is kept, so options
     * built without changes behave as the given ones do).
     */
    RuleContextOptionsBuilder(RuleContextOptions options) {
        super();
        this.matchingStrategy = options.getMatchingStrategy();
        this.parameterResolver = options.getParameterResolver();
        this.messageResolver = options.getMessageResolver();
        this.messageFormatter = options.getMessageFormatter();
        this.objectFactory = options.getObjectFactory();
        this.converterRegistry = options.getConverterRegistry();
        this.clock = options.getClock();
        this.locale = options.getLocale();
        this.executorService = options.getExecutorService();
        this.ruleRegistry = options.getRuleRegistry();
        this.tracer = options.getTracer();
    }

    /**
     * Sets the binding-matching strategy.
     *
     * @param strategy the strategy to use; must not be null.
     * @return this builder, for method chaining.
     */
    public RuleContextOptionsBuilder matchUsing(BindingMatchingStrategy strategy) {
        Assert.notNull(strategy, "strategy cannot be null.");
        this.matchingStrategy = strategy;
        return this;
    }

    /**
     * Sets the parameter resolver.
     *
     * @param parameterResolver the resolver to use; must not be null.
     * @return this builder, for method chaining.
     */
    public RuleContextOptionsBuilder paramResolver(ParameterResolver parameterResolver) {
        Assert.notNull(parameterResolver, "parameterResolver cannot be null.");
        this.parameterResolver = parameterResolver;
        return this;
    }

    /**
     * Sets the message resolver.
     *
     * @param messageResolver the resolver to use; must not be null.
     * @return this builder, for method chaining.
     */
    public RuleContextOptionsBuilder messageResolver(MessageResolver messageResolver) {
        Assert.notNull(messageResolver, "messageResolver cannot be null.");
        this.messageResolver = messageResolver;
        return this;
    }

    /**
     * Sets the message resolver by creating one from the given resource-bundle base names.
     *
     * @param baseNames the resource-bundle base names; must not be null.
     * @return this builder, for method chaining.
     */
    public RuleContextOptionsBuilder messageResolver(String...baseNames) {
        Assert.notNull(baseNames, "baseNames cannot be null.");
        this.messageResolver = MessageResolver.builder(baseNames).build();
        return this;
    }

    /**
     * Sets the message formatter.
     *
     * @param messageFormatter the formatter to use; must not be null.
     * @return this builder, for method chaining.
     */
    public RuleContextOptionsBuilder messageFormatter(MessageFormatter messageFormatter) {
        Assert.notNull(messageFormatter, "messageFormatter cannot be null.");
        this.messageFormatter = messageFormatter;
        return this;
    }

    /**
     * Sets the object factory.
     *
     * @param objectFactory the factory to use; must not be null.
     * @return this builder, for method chaining.
     */
    public RuleContextOptionsBuilder objectFactory(ObjectFactory objectFactory) {
        Assert.notNull(objectFactory, "objectFactory cannot be null.");
        this.objectFactory = objectFactory;
        return this;
    }

    /**
     * Sets the converter registry.
     *
     * @param converterRegistry the registry to use; must not be null.
     * @return this builder, for method chaining.
     */
    public RuleContextOptionsBuilder converterRegistry(ConverterRegistry converterRegistry) {
        Assert.notNull(converterRegistry, "converterRegistry cannot be null.");
        this.converterRegistry = converterRegistry;
        return this;
    }

    /**
     * Sets the clock used for time-sensitive rule operations.
     *
     * @param clock the clock to use; must not be null.
     * @return this builder, for method chaining.
     */
    public RuleContextOptionsBuilder clock(Clock clock) {
        Assert.notNull(clock, "clock cannot be null.");
        this.clock = clock;
        return this;
    }

    /**
     * Sets the locale used for message resolution and formatting.
     *
     * @param locale the locale to use; must not be null.
     * @return this builder, for method chaining.
     */
    public RuleContextOptionsBuilder locale(Locale locale) {
        Assert.notNull(locale, "locale cannot be null.");
        this.locale = locale;
        return this;
    }

    /**
     * Sets the executor service used for async rule execution.
     *
     * @param executorService the executor service to use; must not be null.
     * @return this builder, for method chaining.
     */
    public RuleContextOptionsBuilder executeUsing(ExecutorService executorService) {
        Assert.notNull(executorService, "executorService cannot be null.");
        this.executorService = executorService;
        return this;
    }

    /**
     * Sets the rule registry used to look up rules, rule sets, and rule flows by name.
     *
     * @param ruleRegistry the registry to use; must not be null.
     * @return this builder, for method chaining.
     */
    public RuleContextOptionsBuilder registry(RuleRegistry ruleRegistry) {
        Assert.notNull(ruleRegistry, "ruleRegistry cannot be null.");
        this.ruleRegistry = ruleRegistry;
        return this;
    }

    /**
     * Sets the tracer used to record rule execution events.
     *
     * @param tracer the tracer to use; must not be null.
     * @return this builder, for method chaining.
     */
    public RuleContextOptionsBuilder traceUsing(Tracer tracer) {
        Assert.notNull(tracer, "tracer cannot be null.");
        this.tracer = tracer;
        return this;
    }

    /**
     * Builds the options from the values set so far.
     *
     * @return new, immutable options; never null.
     */
    public RuleContextOptions build() {
        return new BuiltRuleContextOptions(matchingStrategy, parameterResolver, messageResolver, messageFormatter,
                objectFactory, converterRegistry, clock, locale, executorService, ruleRegistry, tracer);
    }
}
