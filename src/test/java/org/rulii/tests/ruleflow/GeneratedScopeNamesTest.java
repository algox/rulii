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
package org.rulii.tests.ruleflow;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.rulii.bind.NamedScope;
import org.rulii.context.RuleContext;
import org.rulii.model.UnrulyException;
import org.rulii.rule.Rule;
import org.rulii.ruleflow.RuleFlow;
import org.rulii.ruleset.RuleSet;

import java.util.ArrayList;
import java.util.List;

import static org.rulii.model.action.Actions.action;
import static org.rulii.model.function.Functions.function;

/**
 * Scope names the engine generates never meet on one stack: one counter numbers every kind of generated scope, so a
 * rule set or flow whose name matches an engine prefix ({@code run}, {@code exception}), or a flow and a rule set of
 * the same name, run without {@code BindingsAlreadyExistsException}.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
public class GeneratedScopeNamesTest {

    public GeneratedScopeNamesTest() {
        super();
    }

    private static RuleSet<?> ruleSet(String name, List<String> scopes) {
        return RuleSet.builder().with(name)
                .rule(Rule.builder().name("r")
                        .then(action((RuleContext ruleContext) -> scopes.add(ruleContext.getBindings().getCurrentScope().getName())))
                        .build())
                .build();
    }

    @Test
    public void aRuleSetNamedRunInAStepWithParameters() {
        List<String> scopes = new ArrayList<>();
        RuleSet<?> run = ruleSet("run", scopes);
        RuleFlow<Object> flow = RuleFlow.builder().name("F")
                .run(run, spec -> spec.with(x -> 1))
                .returning(function((RuleContext ruleContext) -> "done"))
                .build();

        for (int i = 0; i < 3; i++) {
            Assertions.assertEquals("done", flow.run());
        }
        Assertions.assertEquals(3, scopes.size());
        Assertions.assertTrue(scopes.stream().allMatch(name -> name.startsWith("run-scope-")), scopes.toString());
    }

    @Test
    public void aRuleSetNamedExceptionInAnExceptionHandler() {
        List<String> scopes = new ArrayList<>();
        RuleSet<?> exception = ruleSet("exception", scopes);
        RuleFlow<Object> flow = RuleFlow.builder().name("G")
                .execute(action(() -> { throw new IllegalStateException("boom"); }))
                .returning(function((RuleContext ruleContext) -> "done"))
                .onException(UnrulyException.class, body -> body.run(exception))
                .build();

        for (int i = 0; i < 3; i++) {
            Assertions.assertEquals("done", flow.run());
        }
        Assertions.assertEquals(3, scopes.size());
    }

    @Test
    public void aFlowAndARuleSetOfTheSameName() {
        List<String> scopes = new ArrayList<>();
        RuleSet<?> x = ruleSet("x", scopes);
        RuleFlow<Object> flow = RuleFlow.builder().name("x")
                .run(x)
                .returning(function((RuleContext ruleContext) -> "done"))
                .build();

        for (int i = 0; i < 3; i++) {
            Assertions.assertEquals("done", flow.run());
        }
        Assertions.assertEquals(3, scopes.size());
    }

    @Test
    public void everyGeneratedNumberIsNew() {
        long first = NamedScope.nextGeneratedId();
        long second = NamedScope.nextGeneratedId();
        Assertions.assertTrue(second > first);
    }
}
