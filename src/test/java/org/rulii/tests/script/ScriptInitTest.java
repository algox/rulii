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
package org.rulii.tests.script;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.rulii.bind.Bindings;
import org.rulii.context.RuleContext;
import org.rulii.model.UnrulyException;
import org.rulii.model.condition.Condition;
import org.rulii.model.function.Function;
import org.rulii.script.BuildScriptException;
import org.rulii.script.EvaluationException;
import org.rulii.script.InitScriptEnabled;
import org.rulii.script.Script;
import org.rulii.script.ScriptProcessorFactory;
import org.rulii.script.ScriptProcessorManager;
import org.rulii.script.graaljs.GraalJsPoolOptions;
import org.rulii.script.graaljs.GraalJsScriptProcessorFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.UnaryOperator;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for init scripts: {@link ScriptProcessorManager#init(String, String)} and
 * {@link ScriptProcessorManager#clearInit(String)}.
 *
 * @author Max Arulananthan
 */
public class ScriptInitTest {

    static {
        System.setProperty("polyglot.engine.WarnInterpreterOnly", "false");
    }

    private static final String JS_ROUND2       = "function round2(v) { return Math.round(v * 100) / 100; }";

    private final ScriptProcessorManager manager = ScriptProcessorManager.getInstance();
    private ScriptProcessorFactory registered;

    private static volatile boolean hostDown;

    /** Called by an init script. */
    public static double loadRate() {
        if (hostDown) throw new IllegalStateException("host down");
        return 2;
    }

    public ScriptInitTest() {
        super();
    }

    @AfterEach
    public void clearInits() {
        manager.clearInit("js");
        if (registered != null) manager.unregister(registered);
    }

    private void init(String language, String script) {
        manager.init(language, script);
    }

    private GraalJsScriptProcessorFactory reusing(String language) {
        GraalJsScriptProcessorFactory result = new GraalJsScriptProcessorFactory(language, "ctx", GraalJsPoolOptions.DEFAULT);
        manager.register(result);
        registered = result;
        return result;
    }

    private static RuleContext context(double v) {
        Bindings bindings = Bindings.builder().standard();
        bindings.bind("v", v);
        return RuleContext.builder().build(bindings);
    }

    private static Object run(String language, String script) {
        return run(context(1.23456), language, script);
    }

    private static Object run(RuleContext context, String language, String script) {
        return Script.builder().with(language, script).returnType(Object.class).build().run(context);
    }

    private static double number(String language, String script) {
        return ((Number) run(language, script)).doubleValue();
    }

    @Test
    public void jsFunctionIsCallableFromEveryScript() {
        init("js", JS_ROUND2);
        assertEquals(1.23, number("js", "round2(ctx.v)"));
        Condition condition = Condition.builder().build(Script.builder().build("js", "round2(ctx.v) == 1.23"));
        Function<Number> function = Function.builder().build(Script.builder().build("js", "round2(ctx.v) * 2"));
        assertTrue(condition.run(context(1.23456)));
        assertEquals(2.46, function.run(context(1.23456)).doubleValue());
    }

    @Test
    public void secondInitAddsToTheFirst() {
        init("js", JS_ROUND2);
        init("js", "const RATE = 2; function twice(v) { return round2(v) * RATE; }");
        assertEquals(2.46, number("js", "twice(ctx.v)"));
        assertEquals(1.23, number("js", "round2(ctx.v)"));
    }

    @Test
    public void functionSeesTheBindingsOfItsEvaluation() {
        init("js", "function rounded() { return Math.round(ctx.v); }");
        Script<Object> script = Script.builder().with("js", "rounded()").returnType(Object.class).build();
        assertEquals(1, ((Number) script.run(context(1.2))).intValue());
        assertEquals(7, ((Number) script.run(context(6.9))).intValue());
    }

    @Test
    public void scriptAndContextFromBeforeTheInitSeeIt() {
        RuleContext context = context(1.23456);
        Script<Object> script = Script.builder().with("js", "typeof round2").returnType(Object.class).build();
        assertEquals("undefined", script.run(context));
        init("js", JS_ROUND2);
        assertEquals("function", script.run(context));
    }

    @Test
    public void whatAScriptDoesToAFunctionEndsWithIt() {
        init("js", JS_ROUND2);
        run("js", "round2 = function(v) { return -1; }; round2(1)");
        assertEquals(1.23, number("js", "round2(ctx.v)"));
    }

    @Test
    public void bindingsAreNotThereWhileAnInitRuns() {
        assertThrows(UnrulyException.class, () -> manager.init("js", "var copy = ctx.v;"));
        assertEquals("undefined", run("js", "typeof copy"));
    }

    @Test
    public void brokenInitFailsAtOnceAndChangesNothing() {
        init("js", JS_ROUND2);
        assertThrows(BuildScriptException.class, () -> manager.init("js", "function broken( {"));
        assertThrows(UnrulyException.class, () -> manager.init("js", "nope();"));
        assertThrows(IllegalArgumentException.class, () -> manager.init("js", " "));
        assertThrows(UnrulyException.class, () -> manager.init("no-such-language", "x"));
        assertEquals(1.23, number("js", "round2(ctx.v)"));
    }

    @Test
    public void sameInitTwiceIsAddedOnce() {
        init("js", "const RATE = 2;");
        init("js", "const RATE = 2;");
        assertEquals(2, number("js", "RATE"));
    }

    @Test
    public void clearInitTakesOutAll() {
        init("js", JS_ROUND2);
        init("js", "const RATE = 2;");
        manager.clearInit("js");
        assertEquals("undefined", run("js", "typeof round2"));
        assertEquals("undefined", run("js", "typeof RATE"));
        init("js", "const RATE = 3;");
        assertEquals(3, number("js", "RATE"));
    }

    @Test
    public void anyNameOfTheLanguageWillDo() {
        init("javascript", JS_ROUND2);
        assertEquals(1.23, number("js", "round2(ctx.v)"));
        manager.clearInit("ECMAScript");
        assertEquals("undefined", run("js", "typeof round2"));
    }

    @Test
    public void textIsResolved() {
        UnaryOperator<String> resolver = text -> text.replace("${rate}", "3");
        manager.setScriptTextResolver(resolver);

        try {
            manager.init("js", "const RATE = ${rate};");
        } finally {
            manager.clearScriptTextResolver(resolver);
        }

        assertEquals(3, number("js", "RATE"));
    }

    @Test
    public void languageWithoutInitRefusesIt() {
        assertTrue(manager.getScriptProcessorFactory("js") instanceof InitScriptEnabled);

        for (String language : List.of("java", "mvel", "jakarta-el")) {
            assertFalse(manager.getScriptProcessorFactory(language) instanceof InitScriptEnabled);
            UnrulyException e = assertThrows(UnrulyException.class, () -> manager.init(language, "1"));
            assertTrue(e.getMessage().contains("does not support init scripts"));
            assertThrows(UnrulyException.class, () -> manager.clearInit(language));
        }
    }

    @Test
    public void languageOfItsOwnKeepsItsInitsApart() {
        registered = new GraalJsScriptProcessorFactory("pricing-js", "ctx");
        manager.register(registered);
        init("js", "const rate = () => 1; const shared = 1;");
        init("pricing-js", "const rate = () => 9; const own = 1;");
        assertEquals(1, number("js", "rate()"));
        assertEquals(9, number("pricing-js", "rate()"));
        assertEquals("undefined", run("js", "typeof own"));
        assertEquals("undefined", run("pricing-js", "typeof shared"));
        manager.clearInit("js");
        assertEquals(9, number("pricing-js", "rate()"));
    }

    @Test
    public void scriptOfAnotherLanguageIsRefused() {
        InitScriptEnabled factory = (InitScriptEnabled) manager.getScriptProcessorFactory("js");
        UnrulyException e = assertThrows(UnrulyException.class, () -> factory.init(Script.builder().build("java", "1 + 1")));
        assertTrue(e.getMessage().contains("cannot be written in [java]"), e.getMessage());
    }

    @Test
    public void reusedContextsHaveTheInit() {
        GraalJsScriptProcessorFactory factory = reusing("js-reuse");
        assertEquals("undefined", run("js-reuse", "typeof round2"));
        init("js-reuse", JS_ROUND2);
        init("js-reuse", "const RATE = 2; var twice = v => round2(v) * RATE;");
        for (int i = 0; i < 5; i++) assertEquals(2.46, number("js-reuse", "twice(ctx.v)"));
        assertEquals(2, factory.getPoolStatistics().created());
        assertEquals(0, factory.getPoolStatistics().cleaned());
        manager.clearInit("js-reuse");
        assertEquals("undefined", run("js-reuse", "typeof round2"));
    }

    @Test
    public void initThatFailsLaterIsReportedTheSameWithAndWithoutReuse() {
        String init = "const RATE = Java.type('" + ScriptInitTest.class.getName() + "').loadRate();";
        reusing("js-reuse");
        init("js", init);
        init("js-reuse", init);
        hostDown = true;

        try {
            EvaluationException plain = assertThrows(EvaluationException.class, () -> run("js", "RATE"));
            EvaluationException reused = assertThrows(EvaluationException.class, () -> run("js-reuse", "RATE"));
            assertTrue(plain.getMessage().contains("host down"), plain.getMessage());
            assertEquals(plain.getMessage(), reused.getMessage());
        } finally {
            hostDown = false;
        }

        assertEquals(2.0, number("js-reuse", "RATE"));
    }

    @Test
    public void constFunctionCannotBeReplacedInReusedContexts() {
        GraalJsScriptProcessorFactory factory = reusing("js-reuse");
        init("js-reuse", "const round2 = v => Math.round(v * 100) / 100;");
        UnrulyException e = assertThrows(UnrulyException.class, () -> run("js-reuse", "round2 = v => -1; round2(1)"));
        assertTrue(e.getMessage().contains("round2"), e.getMessage());
        assertEquals(1.23, number("js-reuse", "round2(ctx.v)"));
        assertEquals(1, factory.getPoolStatistics().failed());
    }

    @Test
    public void whatAScriptDeclaresOrLeavesEndsWithItInReusedContexts() {
        GraalJsScriptProcessorFactory factory = reusing("js-reuse");
        init("js-reuse", JS_ROUND2);
        run("js-reuse", "function round2(v) { return -1; } round2(1)");
        assertEquals(1.23, number("js-reuse", "round2(ctx.v)"));
        run("js-reuse", "var round2 = function(v) { return -1; }; round2(1)");
        assertEquals(1.23, number("js-reuse", "round2(ctx.v)"));
        run("js-reuse", "leftover = 5; 1");
        assertEquals("undefined", run("js-reuse", "typeof leftover"));
        assertEquals(1.23, number("js-reuse", "round2(ctx.v)"));
        assertEquals(1, factory.getPoolStatistics().created());
    }

    @Test
    public void initAddedWhileOthersEvaluate() throws Exception {
        addWhileOthersEvaluate("js");
        reusing("js-reuse");
        addWhileOthersEvaluate("js-reuse");
    }

    private void addWhileOthersEvaluate(String language) throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(4);

        try {
            for (int round = 0; round < 10; round++) {
                String text = "function f" + round + "() { return " + round + " + ctx.v; }";
                List<Future<?>> running = new ArrayList<>();

                for (int t = 0; t < 3; t++) {
                    running.add(executor.submit(() -> {
                        for (int i = 0; i < 20; i++) assertEquals(1.0, number(language, "1.0"));
                    }));
                }

                init(language, text);
                assertEquals(round + 1.23456, number(language, "f" + round + "()"), 0.000001);
                for (Future<?> future : running) assertDoesNotThrow(() -> { future.get(); });
                for (int i = 0; i < 5; i++) assertEquals("function", run(language, "typeof f" + round));
            }
        } finally {
            executor.shutdownNow();
        }
    }
}
