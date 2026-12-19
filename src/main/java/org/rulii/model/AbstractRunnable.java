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
package org.rulii.model;

import org.rulii.bind.match.ParameterMatch;
import org.rulii.context.RuleContext;
import org.rulii.lib.spring.util.Assert;
import org.rulii.trace.ContextTracer;
import org.rulii.util.reflect.MethodExecutor;

import java.util.List;
import java.util.Optional;

/**
 * Parent class for all Runnable(s).
 *
 * @author Max Arulananthan
 * @since 1.0
 *
 */
public abstract class AbstractRunnable implements Identifiable, Definable<MethodDefinition> {

    private final MethodDefinition methodDefinition;
    private final MethodExecutor methodExecutor;
    private final Object target;
    private final String name;
    private final String description;

    protected AbstractRunnable(MethodDefinition methodDefinition, MethodExecutor methodExecutor,
                               Object target, String name, String description) {
        super();
        Assert.notNull(methodDefinition, "methodDefinition cannot be null.");
        Assert.notNull(methodExecutor, "methodExecutor cannot be null.");
        Assert.notNull(name, "name cannot be null.");
        this.methodDefinition = methodDefinition;
        this.methodExecutor = methodExecutor;
        this.target = target;
        this.name = name;
        this.description = description != null
                ? description
                : getName() + "(" + (methodDefinition.getMethodParameterSignature()) + ")";
    }

    /**
     * Executes the given runnable with the matched Bindings.
     *
     * @param matches matched Bindings.
     * @param args actual method args.
     * @return result of the execution.
     */
    protected Object run(List<ParameterMatch> matches, List<Object> args) {
        // Execute the target method
        try {
            List<Object> arguments = !couldChangeState() ? immutable(args) : args;
            // The resolver's own list gives up its array as it is; any other list is copied out as before.
            Object[] values = arguments instanceof ArgumentList
                    ? ((ArgumentList) arguments).values()
                    : (arguments != null ? arguments.toArray() : null);
            return methodExecutor.execute(target, values);
        } catch (ClassCastException e) {
            throw new ParameterMismatchException(getDefinition().getMethod(), matches, args, e);
        } catch (UnrulyException e) {
            throw e;
        } catch (Throwable e) {
            throw new UnrulyException("Error trying to execute [" + getDefinition().getMethod()
                    + "] with arguments [" + args + "]", e);
        }
    }

    /**
     * Executes as {@link #run(List, List)} does, telling the context's call listeners about the call first and
     * about its outcome after. Called instead of {@code run(matches, args)} only when the context's tracer
     * {@link ContextTracer#hasCallListeners() has call listeners}.
     *
     * @param ruleContext the context the call runs in.
     * @param matches matched Bindings.
     * @param args actual method args.
     * @return result of the execution.
     * @since 2.4
     */
    protected Object runTraced(RuleContext ruleContext, List<ParameterMatch> matches, List<Object> args) {
        ContextTracer tracer = ruleContext.getContextTracer();
        Runnable<?> runnable = (Runnable<?>) this;
        tracer.fireOnCallStart(ruleContext, runnable, matches, args);
        Object result = null;
        Exception failure = null;

        try {
            result = run(matches, args);
            return result;
        } catch (RuntimeException e) {
            failure = e;
            throw e;
        } finally {
            tracer.fireOnCallEnd(ruleContext, runnable, result, failure);
        }
    }

    /**
     * Determines if the runnable could change state. ie: create scopes/add bindings/change bindings.
     * @return true if this runnable can change state; false otherwise.
     */
    protected abstract boolean couldChangeState();

    /**
     * Change Bindings/RuleContext into Immutable versions.
     *
     * @param args supplied args.
     * @return converted args.
     */
    protected List<Object> immutable(List<Object> args) {
        if (args == null || args.isEmpty()) return args;

        // Plain values (the common case) need no copy: the resolver already hands us a read-only list.
        boolean needsCopy = false;
        for (Object value : args) {
            if (value instanceof Immutator || value instanceof Optional<?>) {
                needsCopy = true;
                break;
            }
        }
        if (!needsCopy) return args;

        // One copy, converted in place; the caller's list is left as it was.
        Object[] result = args.toArray();

        for (int i = 0; i < result.length; i++) {
            Object value = result[i];

            // Check if the argument could be converted to an Immutable version.
            if (value instanceof Immutator) {
                result[i] = ((Immutator<?>) value).asImmutable();
            } else if (value instanceof Optional<?> optional) {
                // Looks like an Optional value; convert the value if needed.
                if (optional.isPresent() && optional.get() instanceof Immutator) {
                    result[i] = Optional.of(((Immutator<?>) optional.get()).asImmutable());
                }
            }
        }

        return ArgumentList.wrap(result);
    }

    public MethodDefinition getDefinition() {
        return methodDefinition;
    }

    public Object getTarget() {
        return target;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    protected MethodExecutor getMethodExecutor() {
        return methodExecutor;
    }

    @Override
    public String toString() {
        return getDescription();
    }
}
