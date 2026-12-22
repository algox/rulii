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

import org.rulii.bind.Bindings;
import org.rulii.bind.LocalBindings;
import org.rulii.bind.ReadRecordingBindings;
import org.rulii.bind.RuleRunBindings;
import org.rulii.bind.ScopedBindings;
import org.rulii.bind.match.BindingMatchingStrategy;
import org.rulii.bind.match.ParameterResolver;
import org.rulii.convert.ConverterRegistry;
import org.rulii.lib.spring.util.Assert;
import org.rulii.model.Immutator;
import org.rulii.model.UnrulyException;
import org.rulii.registry.RuleRegistry;
import org.rulii.script.ScriptProcessor;
import org.rulii.script.ScriptProcessorFactory;
import org.rulii.script.ScriptProcessorManager;
import org.rulii.text.MessageFormatter;
import org.rulii.text.MessageResolver;
import org.rulii.trace.ContextTracer;
import org.rulii.trace.Tracer;
import org.rulii.util.reflect.ObjectFactory;

import java.security.SecureRandom;
import java.time.Clock;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Carries all state and services needed during rule execution.
 *
 * <p>A {@code RuleContext} is the single object passed through the rule engine pipeline. It bundles
 * the active {@link ScopedBindings}, the locale, the matching strategy, message handling, conversion,
 * tracing, scripting support, and the executor service into one cohesive unit.
 *
 * <p>Instances are created via the fluent builder API:
 * <pre>{@code
 * RuleContext ctx = RuleContext.builder().build(bindings);
 * }</pre>
 *
 * @author Max Arulananthan
 * @since 1.0
 * @see RuleContextBuilder
 * @see RuleContextOptions
 */
public class RuleContext implements Immutator<RuleContext> {

    /**
     * Returns the entry point for the fluent rule-context building DSL.
     *
     * @return the singleton {@link RuleContextBuilderBuilder}; never null.
     */
    public static RuleContextBuilderBuilder builder() {
        return RuleContextBuilderBuilder.getInstance();
    }

    // Drawn once per JVM, so a context id costs no SecureRandom: ids from two JVMs (or two restarts) differ in this tag.
    private static final String JVM_TAG = Long.toString(new SecureRandom().nextInt() & 0xffffffffL, 36);
    private static final AtomicLong SEQUENCE = new AtomicLong();

    private final String id;
    private final Date creationTime;
    private final ScopedBindings bindings;
    private final Locale locale;
    private final BindingMatchingStrategy matchingStrategy;
    private final ParameterResolver parameterResolver;
    private final MessageResolver messageResolver;
    private final MessageFormatter messageFormatter;
    private final ObjectFactory objectFactory;
    private final ContextTracer tracer;
    private final ConverterRegistry converterRegistry;
    private final Clock clock;
    private final ExecutorService executorService;
    private final RuleRegistry ruleRegistry;

    private final ScriptProcessorManager scriptProcessorManager = ScriptProcessorManager.getInstance();

    // Shared with the contexts derived from this one (asImmutable, withLocalBindings): a condition or function
    // runs on an immutable view, and a view with a cache of its own would create a processor on every evaluation.
    private final Map<String, ScriptProcessor> scriptProcessors;

    /**
     * Package-private constructor — use {@link RuleContext#builder()} to obtain instances.
     *
     * @param bindings           the scoped bindings for this context; must not be null.
     * @param locale             the locale; must not be null.
     * @param matchingStrategy   the binding-matching strategy; must not be null.
     * @param parameterResolver  the parameter resolver; must not be null.
     * @param messageResolver    the message resolver; must not be null.
     * @param messageFormatter   the message formatter; must not be null.
     * @param objectFactory      the object factory; must not be null.
     * @param tracer             the execution tracer; must not be null.
     * @param converterRegistry  the type-converter registry; must not be null.
     * @param clock              the clock used for time-sensitive operations; must not be null.
     * @param executorService    the executor for async tasks; must not be null.
     * @param ruleRegistry       the rule registry; may be null.
     */
    RuleContext(ScopedBindings bindings, Locale locale, BindingMatchingStrategy matchingStrategy,
                ParameterResolver parameterResolver, MessageResolver messageResolver,
                MessageFormatter messageFormatter, ObjectFactory objectFactory,
                Tracer tracer, ConverterRegistry converterRegistry,
                Clock clock, ExecutorService executorService, RuleRegistry ruleRegistry) {
        this(nextId(), new Date(), bindings, locale, matchingStrategy, parameterResolver,
                messageResolver, messageFormatter, objectFactory, tracer, converterRegistry, clock,
                executorService, ruleRegistry, Collections.synchronizedMap(new HashMap<>()));
    }

    /**
     * Full constructor allowing the id/creationTime and the script processor cache to be carried over
     * from another context — used by {@link #asImmutable()} and {@link #withLocalBindings()} so the
     * derived context keeps the same identity as its source instead of minting a new one, and reuses
     * the script processors its source already created.
     */
    private RuleContext(String id, Date creationTime, ScopedBindings bindings, Locale locale,
                BindingMatchingStrategy matchingStrategy, ParameterResolver parameterResolver,
                MessageResolver messageResolver, MessageFormatter messageFormatter, ObjectFactory objectFactory,
                Tracer tracer, ConverterRegistry converterRegistry, Clock clock,
                ExecutorService executorService, RuleRegistry ruleRegistry,
                Map<String, ScriptProcessor> scriptProcessors) {
        super();
        Assert.notNull(id, "id cannot be null.");
        Assert.notNull(creationTime, "creationTime cannot be null.");
        Assert.notNull(bindings, "bindings cannot be null.");
        Assert.notNull(locale, "locale cannot be null.");
        Assert.notNull(matchingStrategy, "matchingStrategy cannot be null.");
        Assert.notNull(parameterResolver, "parameterResolver cannot be null.");
        Assert.notNull(messageFormatter, "messageFormatter cannot be null.");
        Assert.notNull(messageResolver, "messageResolver cannot be null.");
        Assert.notNull(objectFactory, "objectFactory cannot be null.");
        Assert.notNull(tracer, "tracer cannot be null.");
        Assert.notNull(converterRegistry, "converterRegistry cannot be null.");
        Assert.notNull(clock, "clock cannot be null.");
        Assert.notNull(executorService, "executorService cannot be null.");
        this.id = id;
        this.creationTime = creationTime;
        this.bindings = bindings;
        this.locale = locale;
        this.matchingStrategy = matchingStrategy;
        this.parameterResolver = parameterResolver;
        this.messageFormatter = messageFormatter;
        this.messageResolver = messageResolver;
        this.objectFactory = objectFactory;
        this.tracer = ContextTracer.wrap(tracer);
        this.converterRegistry = converterRegistry;
        this.clock = clock;
        this.executorService = executorService;
        this.ruleRegistry = ruleRegistry;
        this.scriptProcessors = scriptProcessors;
    }

    /**
     * Returns the scoped bindings for this context.
     *
     * @return the bindings; never null.
     */
    public ScopedBindings getBindings() {
        return bindings;
    }

    /**
     * Returns the binding-matching strategy used to resolve parameters.
     *
     * @return the matching strategy; never null.
     */
    public BindingMatchingStrategy getMatchingStrategy() {
        return matchingStrategy;
    }

    /**
     * Returns the parameter resolver used to match method parameters against bindings.
     *
     * @return the parameter resolver; never null.
     */
    public ParameterResolver getParameterResolver() {
        return parameterResolver;
    }

    /**
     * Returns the message resolver used to look up message codes.
     *
     * @return the message resolver; never null.
     */
    public MessageResolver getMessageResolver() {
        return messageResolver;
    }

    /**
     * Returns the message formatter used to format messages with dynamic content.
     *
     * @return the message formatter; never null.
     */
    public MessageFormatter getMessageFormatter() {
        return messageFormatter;
    }

    /**
     * Returns the object factory used to create rule, condition, and converter instances.
     *
     * @return the object factory; never null.
     */
    public ObjectFactory getObjectFactory() {
        return objectFactory;
    }

    /**
     * Returns the tracer used to record rule execution events: a {@link ContextTracer} wrapping the tracer this
     * context was given, which tells that tracer first and then any global listeners. Listeners added through it
     * reach the given tracer; {@link ContextTracer#getDelegate()} returns the given tracer itself. A custom tracer
     * that decorates another should decorate {@code getDelegate()}, not this: the wrapper tells the global listeners,
     * so decorating it tells them twice.
     *
     * @return the tracer; never null.
     */
    public Tracer getTracer() {
        return tracer;
    }

    /**
     * Returns the same tracer as {@link #getTracer()}, typed as the {@link ContextTracer} it always is: the one to
     * attach a {@link org.rulii.trace.CallListener} to.
     *
     * @return the tracer; never null.
     * @since 2.4
     */
    public ContextTracer getContextTracer() {
        return tracer;
    }

    /**
     * Returns the converter registry used to look up type converters.
     *
     * @return the converter registry; never null.
     */
    public ConverterRegistry getConverterRegistry() {
        return converterRegistry;
    }

    /**
     * Returns the locale used for message resolution and formatting.
     *
     * @return the locale; never null.
     */
    public Locale getLocale() {
        return locale;
    }

    /**
     * Returns the clock used for time-sensitive rule operations.
     *
     * @return the clock; never null.
     */
    public Clock getClock() {
        return clock;
    }

    /**
     * Returns the unique identifier of this context, assigned at creation: {@code <jvm tag>-<creation millis>-<sequence>},
     * each part in base 36. The sequence makes it unique within the JVM, the tag across JVMs, and the time keeps ids
     * readable in creation order.
     *
     * @return the context ID; never null.
     */
    public String getId() {
        return id;
    }

    /**
     * The next context id: the JVM tag, the current time in milliseconds and a JVM-wide sequence number.
     *
     * @return a new id; never null.
     */
    private static String nextId() {
        return JVM_TAG + "-" + Long.toString(System.currentTimeMillis(), 36) + "-" + Long.toString(SEQUENCE.incrementAndGet(), 36);
    }

    /**
     * Returns the timestamp at which this context was created.
     *
     * @return the creation time; never null.
     */
    public Date getCreationTime() {
        return creationTime;
    }

    /**
     * Returns the executor service used for async rule execution.
     *
     * @return the executor service; never null.
     */
    public ExecutorService getExecutorService() {
        return executorService;
    }

    /**
     * Returns the rule registry associated with this context, or {@code null} if none was configured.
     *
     * @return the rule registry; may be null.
     */
    public RuleRegistry getRuleRegistry() {
        return ruleRegistry;
    }

    /**
     * Returns the {@link ScriptProcessor} for the given scripting language, creating and caching it on first access.
     *
     * @param languageName the scripting language name (e.g. {@code "js"}); must not be null or empty.
     * @return the processor for the language; never null.
     * @throws UnrulyException if no factory is registered for the language or the processor cannot be created.
     */
    public ScriptProcessor getScriptProcessor(String languageName) {
        Assert.hasText(languageName, "languageName cannot be null or empty.");

        ScriptProcessor cached = scriptProcessors.get(languageName);
        if (cached != null) return cached;
        ScriptProcessorFactory scriptProcessorFactory = scriptProcessorManager.getScriptProcessorFactory(languageName);
        if (scriptProcessorFactory == null) throw new UnrulyException("No ScriptProcessor found for language: " + languageName);
        ScriptProcessor scriptProcessor = scriptProcessorFactory.getScriptProcessor();
        if (scriptProcessor == null) throw new UnrulyException("Unable to create ScriptProcessor for language: " + languageName);
        ScriptProcessor existing = scriptProcessors.putIfAbsent(languageName, scriptProcessor);
        return existing != null ? existing : scriptProcessor;
    }

    /**
     * Returns an immutable view of this context with immutable bindings.
     *
     * @return a new {@code RuleContext} backed by immutable bindings; never null.
     */
    @Override
    public RuleContext asImmutable() {
        return new RuleContext(id, creationTime, bindings.asImmutable(), locale, matchingStrategy, parameterResolver,
                messageResolver, messageFormatter, objectFactory, tracer, converterRegistry, clock, executorService, ruleRegistry,
                scriptProcessors);
    }

    /**
     * Creates a fork of this context for work that proceeds independently of the caller, typically on another
     * thread. The fork is a new context (new id) with the same services and a {@link ScopedBindings#fork() fork} of
     * the bindings: it shares every scope present at the time of the call, by reference, and owns a fresh scope on
     * top. Values set through either context are seen by both; Bindings and scopes added by the fork are never seen
     * here, and scopes added here after the call are never seen by the fork. The reserved {@code ruleContext} and
     * {@code bindings} resolve to the fork inside the fork.
     *
     * <p>Take the fork on the calling thread at the moment of the hand-off, so that it captures the caller's scopes
     * as they stand then.
     *
     * @return a new {@code RuleContext} over forked bindings; never null.
     */
    public RuleContext fork() {
        ScopedBindings forked = bindings.fork();
        RuleContext result = new RuleContext(forked, locale, matchingStrategy, parameterResolver, messageResolver,
                messageFormatter, objectFactory, tracer, converterRegistry, clock, executorService, ruleRegistry);
        RuleContextBuilder.bindReserved(forked.getCurrentScope().getBindings(), forked, result);
        return result;
    }

    /**
     * Creates the context for one run of a rule that declared a {@link LocalBindings} parameter: this context's id
     * and services, over a {@link RuleRunBindings} view of these very bindings that adds the run's fresh
     * {@code localBindings} and nothing else. Binds, scopes, listeners and forks through the view go to these
     * bindings, so the caller sees everything the rule's actions bind, and nothing of the local bindings. The
     * reserved {@code ruleContext} and {@code bindings} still resolve to this context and these bindings.
     *
     * <p>Called by the rule execution strategy; the local bindings live as long as the returned context is used.
     *
     * @return a per-run {@code RuleContext} with local bindings; never null.
     */
    public RuleContext withLocalBindings() {
        return new RuleContext(id, creationTime, new RuleRunBindings(bindings, Bindings.builder().local()), locale,
                matchingStrategy, parameterResolver, messageResolver, messageFormatter, objectFactory, tracer,
                converterRegistry, clock, executorService, ruleRegistry, scriptProcessors);
    }

    /**
     * Creates the context a script is evaluated with while a {@link org.rulii.trace.CallListener} is listening:
     * this context's id and services over a {@link ReadRecordingBindings} view of these very bindings, which
     * behaves exactly like them and also notes the name and value of each binding read through it. Writes, binds,
     * scopes and forks through the view go to these bindings. The reserved {@code ruleContext} and
     * {@code bindings} still resolve to this context and these bindings.
     *
     * @return a context over a read-recording view of this context's bindings; never null.
     * @since 2.4
     */
    public RuleContext withReadRecording() {
        return new RuleContext(id, creationTime, new ReadRecordingBindings(bindings), locale,
                matchingStrategy, parameterResolver, messageResolver, messageFormatter, objectFactory, tracer,
                converterRegistry, clock, executorService, ruleRegistry, scriptProcessors);
    }

    @Override
    public String toString() {
        return "RuleContext{" +
                "id='" + id + '\'' +
                ", creationTime=" + creationTime +
                ", bindings=" + bindings +
                ", locale=" + locale +
                ", matchingStrategy=" + matchingStrategy +
                ", parameterResolver=" + parameterResolver +
                ", messageResolver=" + messageResolver +
                ", messageFormatter=" + messageFormatter +
                ", objectFactory=" + objectFactory +
                ", tracer=" + tracer +
                ", converterRegistry=" + converterRegistry +
                ", clock=" + clock  +
                ", executorService=" + executorService +
                ", ruleRegistry=" + ruleRegistry +
                '}';
    }
}
