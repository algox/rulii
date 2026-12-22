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
package org.rulii.ruleflow.command;

import org.rulii.bind.NamedScope;
import org.rulii.lib.spring.util.Assert;
import org.rulii.model.ScopeDefining;
import org.rulii.model.UnrulyException;
import org.rulii.model.condition.Condition;
import org.rulii.model.function.Function;
import org.rulii.ruleflow.RuleFlowExecutionContext;
import org.rulii.ruleflow.RuleFlowReturn;
import org.rulii.ruleflow.info.CommandInfo;
import org.rulii.trace.ContextTracer;

import java.util.Collection;

/**
 * Pipeline command that iterates a collection and executes the body commands for each element.
 *
 * <p>Each iteration runs in its own scope. Two bindings are automatically added to that
 * scope before the body executes: the current element (bound under {@link #elementBindingName})
 * and its 0-based position (bound as {@code "index"}).
 *
 * <p>Iteration stops early if the optional {@link #stopCondition} evaluates to {@code true}
 * after an element's body completes.
 *
 * @author Max Arulananthan
 * @since 2.0
 */
public class ForEachCommand extends ContainerCommand implements ScopeDefining {

    public static final String INDEX_BINDING_NAME = "index";

    private final Function<?> listSource;
    private final String elementBindingName;
    private final Condition stopCondition;

    public ForEachCommand(Function<?> listSource, String elementBindingName, Condition stopCondition) {
        super();
        Assert.notNull(listSource, "listSource cannot be null.");
        Assert.hasText(elementBindingName, "elementBindingName cannot be empty/null.");
        this.listSource = listSource;
        this.elementBindingName = elementBindingName;
        this.stopCondition = stopCondition;
    }

    @Override
    public void execute(RuleFlowExecutionContext ctx) {
        Object list = listSource.apply(ctx.getRuleContext());

        if (list != null && !(list instanceof Collection)) throw new UnrulyException("listSource must return a Collection.");
        Collection<?> items = (Collection<?>) list;
        boolean taken = items != null && !items.isEmpty();
        ContextTracer tracer = ctx.getRuleContext().getContextTracer();
        if (tracer.hasCallListeners()) tracer.fireOnBranch(ctx.getRuleContext(), ctx.getRuleFlow(), this, taken);
        if (!taken) return;

        int index = 0;
        for (Object item : items) {
            NamedScope scope = ctx.getRuleContext().getBindings().addScope(getScopeName(index));
            ContextTracer announced = null;
            Exception failure = null;

            try {
                ctx.getRuleContext().getBindings().bind(elementBindingName, item);
                ctx.getRuleContext().getBindings().bind(INDEX_BINDING_NAME, index);
                if (tracer.hasCallListeners()) {
                    tracer.fireOnIteration(ctx.getRuleContext(), ctx.getRuleFlow(), this, index, item);
                    announced = tracer;     // the end event is owed from here, whatever happens next
                }

                for (RuleFlowCommand cmd : getBody()) {
                    cmd.execute(ctx);
                }

                if (stopCondition != null && stopCondition.isTrue(ctx.getRuleContext())) break;

            } catch (RuleFlowReturn exit) {
                throw exit;                 // an exit from the flow, not a failure of the iteration
            } catch (RuntimeException e) {
                failure = e;
                throw e;
            } finally {
                if (announced != null) announced.fireOnIterationEnd(ctx.getRuleContext(), ctx.getRuleFlow(), this, index, failure);
                ctx.getRuleContext().getBindings().removeScope(scope);
            }

            index++;
        }
    }

    /**
     * The function that produces the collection to iterate over.
     *
     * @return source function; never null.
     */
    public Function<?> getListSource() {
        return listSource;
    }

    /**
     * The binding name of the current element inside the body.
     *
     * @return element binding name; never empty.
     */
    public String getElementBindingName() {
        return elementBindingName;
    }

    /**
     * The condition checked after each iteration to stop early.
     *
     * @return stop condition, or null when there is none.
     */
    public Condition getStopCondition() {
        return stopCondition;
    }

    @Override
    public CommandInfo getInfo() {
        return new CommandInfo.ForEach(elementBindingName, listSource.getExpression(),
                stopCondition != null ? stopCondition.getExpression() : null, CommandInfo.of(getBody()));
    }

    protected String getScopeName(int index) {
        return "forEach-scope-" + NamedScope.nextGeneratedId() + "-" + index;
    }
}
