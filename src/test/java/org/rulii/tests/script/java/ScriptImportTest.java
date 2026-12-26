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
package org.rulii.tests.script.java;

import org.junit.jupiter.api.Test;
import org.rulii.bind.Bindings;
import org.rulii.context.RuleContext;
import org.rulii.model.UnrulyException;
import org.rulii.model.action.Action;
import org.rulii.model.condition.Condition;
import org.rulii.script.BuildScriptException;
import org.rulii.script.Script;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@code import} declarations in {@code java} scripts.
 *
 * @author Max Arulananthan
 */
public class ScriptImportTest {

    private static final LocalDate NEW_YEAR = LocalDate.of(2026, 1, 1);

    /** Static methods to import. */
    public static class Prices {

        public static double round2(double value) {
            return Math.round(value * 100) / 100.0;
        }
    }

    public ScriptImportTest() {
        super();
    }

    private static RuleContext context() {
        Bindings bindings = Bindings.builder().standard();
        bindings.bind("price", 1.239);
        bindings.bind("day", NEW_YEAR);
        return RuleContext.builder().build(bindings);
    }

    private static Object run(String script) {
        return Script.builder().with("java", script).returnType(Object.class).build().run(context());
    }

    @Test
    public void importedClassesAreFound() {
        List<String> scripts = List.of(
                "import java.time.LocalDate; LocalDate.of(2026, 1, 1)",
                "import java.time.*; LocalDate.of(2026, 1, 1)",
                "import java.time.LocalDate;\nimport java.util.*;\nList days = new ArrayList();\ndays.add(LocalDate.of(2026, 1, 1));\nreturn days.get(0);",
                "// the first day\nimport java.time.LocalDate;\nLocalDate first = LocalDate.of(2026, 1, 1);\nfirst",
                "import static java.time.LocalDate.of; of(2026, 1, 1)",
                "java.time.LocalDate.of(2026, 1, 1)");

        for (String script : scripts) assertEquals(NEW_YEAR, run(script), script);
    }

    @Test
    public void staticMethodsOfTheApplicationsOwnClass() {
        String name = Prices.class.getCanonicalName();
        assertEquals(1.24, run("import static " + name + ".*; Double.valueOf(round2(ctx.price))"));
        assertEquals(1.24, run("import " + name + "; Double.valueOf(Prices.round2(ctx.price))"));
    }

    @Test
    public void conditionsAndActions() {
        RuleContext context = context();
        Condition condition = Condition.builder().build(Script.builder().build("java",
                "import java.time.LocalDate; ctx.day.isAfter(LocalDate.of(2025, 12, 31))"));
        Action action = Action.builder().build(Script.builder().build("java",
                "import java.time.LocalDate; ctx.day = LocalDate.of(2027, 1, 1);"));
        assertTrue(condition.run(context));
        action.run(context);
        assertEquals(LocalDate.of(2027, 1, 1), context.getBindings().getValue("day", LocalDate.class));
    }

    @Test
    public void importOfAMissingClassFailsAndNamesIt() {
        UnrulyException e = assertThrows(BuildScriptException.class, () -> run("import com.acme.Nope; Integer.valueOf(1)"));
        assertTrue(e.getMessage().contains("com.acme.Nope"), e.getMessage());
    }
}
