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
package org.rulii.tests.script.mvel;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.rulii.bind.Bindings;
import org.rulii.context.RuleContext;
import org.rulii.model.UnrulyException;
import org.rulii.model.action.Action;
import org.rulii.model.condition.Condition;
import org.rulii.model.function.Function;
import org.rulii.rule.Rule;
import org.rulii.rule.RuleExecutionStatus;
import org.rulii.rule.RuleResult;
import org.rulii.script.Script;
import org.rulii.script.ScriptProcessorManager;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * MVEL has no factory of rulii's own: with {@code org.mvel:mvel2} on the classpath it runs through the
 * JSR-223 fallback under the language name {@code mvel}. These tests keep that working and pin down how
 * it behaves there, quirks included: the bindings are the {@code ctx} {@link java.util.Map}, so a binding
 * named after a Map method reads as {@code ctx['size']}, and a missing binding is an error.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
public class MvelFallbackTest {

    private static final String MVEL = "mvel";

    public static class Person {
        private final String name;
        private final int age;
        private boolean adult;

        public Person(String name, int age) {
            super();
            this.name = name;
            this.age = age;
        }

        public String getName() {
            return name;
        }

        public int getAge() {
            return age;
        }

        public boolean isAdult() {
            return adult;
        }

        public void setAdult(boolean adult) {
            this.adult = adult;
        }
    }

    public MvelFallbackTest() {
        super();
    }

    private static RuleContext context(Bindings bindings) {
        return RuleContext.builder().with(bindings).build();
    }

    private static Bindings personBindings(Person person) {
        Bindings bindings = Bindings.builder().standard();
        bindings.bind("person", Person.class, person);
        return bindings;
    }

    @Test
    public void testMvelIsFoundThroughTheFallback() {
        Assertions.assertTrue(ScriptProcessorManager.getInstance().getAvailableLanguages().contains(MVEL));
        Script<Object> script = Script.builder().build(MVEL, "1 + 2");
        Assertions.assertEquals(MVEL, script.getLanguageName());
    }

    @Test
    public void testCondition() {
        Bindings bindings = Bindings.builder().standard();
        bindings.bind("age", Integer.class, 21);
        Condition condition = Condition.builder().build(Script.builder().build(MVEL, "ctx.age >= 18"));
        Assertions.assertTrue(condition.isTrue(context(bindings)));
        bindings.setValue("age", 12);
        Assertions.assertFalse(condition.isTrue(context(bindings)));
    }

    @Test
    public void testBeanProperties() {
        RuleContext ctx = context(personBindings(new Person("Alice", 40)));
        Condition condition = Condition.builder().build(
                Script.builder().build(MVEL, "ctx.person.age > 18 && ctx.person.name == 'Alice'"));
        Assertions.assertTrue(condition.isTrue(ctx));
    }

    @Test
    public void testActionWritesABeanAndABinding() {
        Person person = new Person("Alice", 40);
        Bindings bindings = personBindings(person);
        bindings.bind("total", Integer.class, 0);
        Action action = Action.builder().build(
                Script.builder().build(MVEL, "ctx.person.adult = true; ctx.total = 10"));
        action.run(context(bindings));
        Assertions.assertTrue(person.isAdult());
        Assertions.assertEquals(10, bindings.getValue("total", Integer.class));
    }

    @Test
    public void testFunction() {
        Bindings bindings = Bindings.builder().standard();
        bindings.bind("age", Integer.class, 41);
        Function<Object> function = Function.builder().build(Script.builder().build(MVEL, "ctx.age + 1"));
        Assertions.assertEquals(42, ((Number) function.apply(context(bindings))).intValue());
    }

    @Test
    public void testEasyRulesMigrationExample() {
        // The example on the "Migrating from Easy Rules" page
        Rule adultRule = Rule.builder()
                .name("AdultRule")
                .given(Condition.builder().build(
                        Script.builder().with(MVEL, "ctx.person.age > 18").build()))
                .then(Action.builder().build(
                        Script.builder().with(MVEL, "ctx.person.adult = true").build()))
                .build();

        Person adult = new Person("Alice", 40);
        RuleResult result = adultRule.run(context(personBindings(adult)));
        Assertions.assertEquals(RuleExecutionStatus.PASS, result.status());
        Assertions.assertTrue(adult.isAdult());

        Person child = new Person("Bob", 12);
        result = adultRule.run(context(personBindings(child)));
        Assertions.assertEquals(RuleExecutionStatus.FAIL, result.status());
        Assertions.assertFalse(child.isAdult());
    }

    @Test
    public void testBindingNamedAfterAMapMethodNeedsBrackets() {
        Bindings bindings = Bindings.builder().standard();
        bindings.bind("size", String.class, "XL");
        Function<Object> dotted = Function.builder().build(Script.builder().build(MVEL, "ctx.size"));
        Function<Object> bracketed = Function.builder().build(Script.builder().build(MVEL, "ctx['size']"));
        // ctx is a Map to MVEL: ctx.size is the Map's size(), not the binding
        Assertions.assertNotEquals("XL", dotted.apply(context(bindings)));
        Assertions.assertEquals("XL", bracketed.apply(context(bindings)));
    }

    @Test
    public void testMissingBindingIsAnError() {
        Condition condition = Condition.builder().build(Script.builder().build(MVEL, "ctx.missing > 1"));
        Assertions.assertThrows(UnrulyException.class, () -> condition.isTrue(context(Bindings.builder().standard())));
    }

    @Test
    public void testOneCompiledScriptOnManyThreads() throws Exception {
        Condition condition = Condition.builder().build(Script.builder().build(MVEL, "ctx.age >= 18"));
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Future<Integer>> futures = new ArrayList<>();
            for (int t = 0; t < 8; t++) {
                futures.add(pool.submit(() -> {
                    int wrong = 0;
                    for (int i = 0; i < 2_000; i++) {
                        int age = i % 40;
                        Bindings bindings = Bindings.builder().standard();
                        bindings.bind("age", Integer.class, age);
                        if (condition.isTrue(context(bindings)) != (age >= 18)) wrong++;
                    }
                    return wrong;
                }));
            }
            for (Future<Integer> future : futures) Assertions.assertEquals(0, future.get());
        } finally {
            pool.shutdownNow();
        }
    }
}
