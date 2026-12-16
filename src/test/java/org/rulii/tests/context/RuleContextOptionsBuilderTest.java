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
package org.rulii.tests.context;

import org.junit.jupiter.api.Test;
import org.rulii.bind.Bindings;
import org.rulii.bind.match.BindingMatchingStrategy;
import org.rulii.bind.match.ParameterResolver;
import org.rulii.context.RuleContext;
import org.rulii.context.RuleContextOptions;
import org.rulii.context.RuleContextOptionsBuilder;
import org.rulii.convert.ConverterRegistry;
import org.rulii.registry.RuleRegistry;
import org.rulii.rule.Rule;
import org.rulii.rule.RuleExecutionStatus;
import org.rulii.text.MessageFormatter;
import org.rulii.text.MessageResolver;
import org.rulii.trace.ContextTracer;
import org.rulii.trace.Tracer;
import org.rulii.util.reflect.ObjectFactory;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.rulii.model.condition.Conditions.condition;

/**
 * Tests for {@link RuleContextOptions#builder()}.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
public class RuleContextOptionsBuilderTest {

    private static final Clock FIXED = Clock.fixed(Instant.parse("2026-12-16T09:00:00Z"), ZoneId.of("Europe/London"));

    public RuleContextOptionsBuilderTest() {
        super();
    }

    private static Tracer delegate(RuleContext context) {
        return ((ContextTracer) context.getTracer()).getDelegate();
    }

    @Test
    void standardGivesEveryServiceOfTheStandardOptions() {
        RuleContextOptions options = RuleContextOptions.builder().standard().build();

        assertNotNull(options.getMatchingStrategy());
        assertNotNull(options.getParameterResolver());
        assertNotNull(options.getMessageResolver());
        assertNotNull(options.getMessageFormatter());
        assertNotNull(options.getObjectFactory());
        assertNotNull(options.getConverterRegistry());
        assertNotNull(options.getExecutorService());
        assertNotNull(options.getRuleRegistry());
        assertNotNull(options.getTracer());
        assertEquals(Locale.getDefault(), options.getLocale());
        assertEquals(ZoneId.systemDefault(), options.getClock().getZone());
    }

    @Test
    void everySetterReachesTheContext() {
        BindingMatchingStrategy matchingStrategy = BindingMatchingStrategy.builder().build();
        ParameterResolver parameterResolver = ParameterResolver.builder().build();
        MessageResolver messageResolver = MessageResolver.builder("message-resolver").build();
        MessageFormatter messageFormatter = MessageFormatter.builder().build();
        ObjectFactory objectFactory = ObjectFactory.builder().build();
        ConverterRegistry converterRegistry = ConverterRegistry.builder().build();
        ExecutorService executor = Executors.newSingleThreadExecutor();
        RuleRegistry registry = RuleRegistry.builder().build();
        Tracer tracer = Tracer.builder().build();

        try {
            RuleContextOptions options = RuleContextOptions.builder().standard()
                    .matchUsing(matchingStrategy)
                    .paramResolver(parameterResolver)
                    .messageResolver(messageResolver)
                    .messageFormatter(messageFormatter)
                    .objectFactory(objectFactory)
                    .converterRegistry(converterRegistry)
                    .clock(FIXED)
                    .locale(Locale.UK)
                    .executeUsing(executor)
                    .registry(registry)
                    .traceUsing(tracer)
                    .build();

            RuleContext context = RuleContext.builder().with(options).build();

            assertSame(matchingStrategy, context.getMatchingStrategy());
            assertSame(parameterResolver, context.getParameterResolver());
            assertSame(messageResolver, context.getMessageResolver());
            assertSame(messageFormatter, context.getMessageFormatter());
            assertSame(objectFactory, context.getObjectFactory());
            assertSame(converterRegistry, context.getConverterRegistry());
            assertSame(FIXED, context.getClock());
            assertSame(Locale.UK, context.getLocale());
            assertSame(executor, context.getExecutorService());
            assertSame(registry, context.getRuleRegistry());
            assertSame(tracer, delegate(context));
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void messageResolverFromBundles() {
        RuleContextOptions options = RuleContextOptions.builder().standard().messageResolver("message-resolver").build();
        assertEquals("testing", options.getMessageResolver().resolve(null, "test.001"));
    }

    @Test
    void aFixedClockReachesTheRules() {
        RuleContextOptions options = RuleContextOptions.builder().standard().clock(FIXED).build();
        Rule today = Rule.builder().name("today")
                .given(condition((RuleContext ruleContext) -> LocalDate.now(ruleContext.getClock()).equals(LocalDate.of(2026, 12, 16))))
                .build();

        assertEquals(RuleExecutionStatus.PASS, today.run(RuleContext.builder().with(options).build()).status());
    }

    @Test
    void withStartsFromExistingOptions() {
        RuleContextOptions base = RuleContextOptions.builder().standard().clock(FIXED).locale(Locale.UK).build();
        RuleContextOptions changed = RuleContextOptions.builder().with(base).locale(Locale.FRANCE).build();

        assertSame(FIXED, changed.getClock());
        assertSame(Locale.FRANCE, changed.getLocale());
        assertSame(Locale.UK, base.getLocale(), "the base is not changed");
        assertSame(base.getTracer(), changed.getTracer(), "services are shared, not copied");
        assertSame(base.getRuleRegistry(), changed.getRuleRegistry());
    }

    @Test
    void withReadsTheBaseOnce() {
        MutableOptions base = new MutableOptions();
        RuleContextOptionsBuilder builder = RuleContextOptions.builder().with(base);
        base.locale = Locale.FRANCE;

        assertEquals(Locale.GERMANY, builder.build().getLocale());
    }

    @Test
    void withKeepsWhatACustomImplementationReturns() {
        MutableOptions base = new MutableOptions();
        base.registry = null;

        RuleContextOptions options = RuleContextOptions.builder().with(base).build();

        assertNull(options.getRuleRegistry(), "copied as is, as the context would have taken it");
        assertNull(RuleContext.builder().with(options).build().getRuleRegistry());
        assertNull(RuleContext.builder().with(base).build().getRuleRegistry());
    }

    @Test
    void eachBuildIsIndependent() {
        RuleContextOptionsBuilder builder = RuleContextOptions.builder().standard().locale(Locale.UK);
        RuleContextOptions first = builder.build();
        RuleContextOptions second = builder.locale(Locale.FRANCE).build();

        assertSame(Locale.UK, first.getLocale());
        assertSame(Locale.FRANCE, second.getLocale());
        assertNotSame(first, second);
    }

    @Test
    void contextsFromTheSameOptionsShareTheirServicesButNotTheirBindings() {
        RuleContextOptions options = RuleContextOptions.builder().standard().build();
        RuleContext one = RuleContext.builder().with(options).bindings(Bindings.builder().standard(age -> 17)).build();
        RuleContext two = RuleContext.builder().with(options).bindings(Bindings.builder().standard(age -> 40)).build();

        assertSame(delegate(one), delegate(two));
        assertSame(one.getRuleRegistry(), two.getRuleRegistry());
        assertEquals(17, (int) one.getBindings().getValue("age"));
        assertEquals(40, (int) two.getBindings().getValue("age"));
    }

    @Test
    void nullsAreRejected() {
        RuleContextOptionsBuilder builder = RuleContextOptions.builder().standard();

        assertThrows(IllegalArgumentException.class, () -> RuleContextOptions.builder().with(null));
        assertThrows(IllegalArgumentException.class, () -> builder.matchUsing(null));
        assertThrows(IllegalArgumentException.class, () -> builder.paramResolver(null));
        assertThrows(IllegalArgumentException.class, () -> builder.messageResolver((MessageResolver) null));
        assertThrows(IllegalArgumentException.class, () -> builder.messageResolver((String[]) null));
        assertThrows(IllegalArgumentException.class, () -> builder.messageFormatter(null));
        assertThrows(IllegalArgumentException.class, () -> builder.objectFactory(null));
        assertThrows(IllegalArgumentException.class, () -> builder.converterRegistry(null));
        assertThrows(IllegalArgumentException.class, () -> builder.clock(null));
        assertThrows(IllegalArgumentException.class, () -> builder.locale(null));
        assertThrows(IllegalArgumentException.class, () -> builder.executeUsing(null));
        assertThrows(IllegalArgumentException.class, () -> builder.registry(null));
        assertThrows(IllegalArgumentException.class, () -> builder.traceUsing(null));
    }

    @Test
    void toStringNamesTheClockAndLocale() {
        String text = RuleContextOptions.builder().standard().clock(FIXED).locale(Locale.UK).build().toString();
        assertNotNull(text);
        assertEquals(true, text.contains("2026-12-16T09:00:00Z") && text.contains("en_GB"), text);
    }

    /** Options whose values can change after a builder has read them. */
    private static final class MutableOptions implements RuleContextOptions {
        private final RuleContextOptions standard = RuleContextOptions.standard();
        private Locale locale = Locale.GERMANY;
        private RuleRegistry registry = standard.getRuleRegistry();

        @Override public BindingMatchingStrategy getMatchingStrategy() { return standard.getMatchingStrategy(); }
        @Override public ParameterResolver getParameterResolver() { return standard.getParameterResolver(); }
        @Override public MessageResolver getMessageResolver() { return standard.getMessageResolver(); }
        @Override public MessageFormatter getMessageFormatter() { return standard.getMessageFormatter(); }
        @Override public ObjectFactory getObjectFactory() { return standard.getObjectFactory(); }
        @Override public ConverterRegistry getConverterRegistry() { return standard.getConverterRegistry(); }
        @Override public Clock getClock() { return standard.getClock(); }
        @Override public Locale getLocale() { return locale; }
        @Override public ExecutorService getExecutorService() { return standard.getExecutorService(); }
        @Override public RuleRegistry getRuleRegistry() { return registry; }
        @Override public Tracer getTracer() { return standard.getTracer(); }
    }
}
