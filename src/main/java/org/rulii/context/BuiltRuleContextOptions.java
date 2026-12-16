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
import org.rulii.registry.RuleRegistry;
import org.rulii.text.MessageFormatter;
import org.rulii.text.MessageResolver;
import org.rulii.trace.Tracer;
import org.rulii.util.reflect.ObjectFactory;

import java.time.Clock;
import java.util.Locale;
import java.util.concurrent.ExecutorService;

/**
 * The options {@link RuleContextOptionsBuilder#build()} makes: the services it held when built, never changed.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
final class BuiltRuleContextOptions implements RuleContextOptions {

    private final BindingMatchingStrategy matchingStrategy;
    private final ParameterResolver parameterResolver;
    private final MessageResolver messageResolver;
    private final MessageFormatter messageFormatter;
    private final ObjectFactory objectFactory;
    private final ConverterRegistry converterRegistry;
    private final Clock clock;
    private final Locale locale;
    private final ExecutorService executorService;
    private final RuleRegistry ruleRegistry;
    private final Tracer tracer;

    BuiltRuleContextOptions(BindingMatchingStrategy matchingStrategy, ParameterResolver parameterResolver,
                            MessageResolver messageResolver, MessageFormatter messageFormatter,
                            ObjectFactory objectFactory, ConverterRegistry converterRegistry, Clock clock,
                            Locale locale, ExecutorService executorService, RuleRegistry ruleRegistry,
                            Tracer tracer) {
        super();
        this.matchingStrategy = matchingStrategy;
        this.parameterResolver = parameterResolver;
        this.messageResolver = messageResolver;
        this.messageFormatter = messageFormatter;
        this.objectFactory = objectFactory;
        this.converterRegistry = converterRegistry;
        this.clock = clock;
        this.locale = locale;
        this.executorService = executorService;
        this.ruleRegistry = ruleRegistry;
        this.tracer = tracer;
    }

    @Override
    public BindingMatchingStrategy getMatchingStrategy() {
        return matchingStrategy;
    }

    @Override
    public ParameterResolver getParameterResolver() {
        return parameterResolver;
    }

    @Override
    public MessageResolver getMessageResolver() {
        return messageResolver;
    }

    @Override
    public MessageFormatter getMessageFormatter() {
        return messageFormatter;
    }

    @Override
    public ObjectFactory getObjectFactory() {
        return objectFactory;
    }

    @Override
    public ConverterRegistry getConverterRegistry() {
        return converterRegistry;
    }

    @Override
    public Clock getClock() {
        return clock;
    }

    @Override
    public Locale getLocale() {
        return locale;
    }

    @Override
    public ExecutorService getExecutorService() {
        return executorService;
    }

    @Override
    public RuleRegistry getRuleRegistry() {
        return ruleRegistry;
    }

    @Override
    public Tracer getTracer() {
        return tracer;
    }

    @Override
    public String toString() {
        return "RuleContextOptions{" +
                "clock=" + clock +
                ", locale=" + locale +
                ", matchingStrategy=" + matchingStrategy +
                ", parameterResolver=" + parameterResolver +
                ", messageResolver=" + messageResolver +
                ", messageFormatter=" + messageFormatter +
                ", objectFactory=" + objectFactory +
                ", converterRegistry=" + converterRegistry +
                ", executorService=" + executorService +
                ", ruleRegistry=" + ruleRegistry +
                ", tracer=" + tracer +
                '}';
    }
}
