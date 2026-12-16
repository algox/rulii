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
package org.rulii.tests.script.js;

import com.oracle.truffle.js.scriptengine.GraalJSScriptEngine;
import org.graalvm.polyglot.Context;
import org.graalvm.polyglot.Engine;
import org.rulii.script.ScriptOptions;
import org.rulii.script.graaljs.GraalJsHostAccess;
import org.rulii.script.ScriptProcessorFactory;
import org.rulii.script.graaljs.GraalJsScriptProcessorFactory;

import javax.script.ScriptEngine;

public final class TestScriptUtils {

    private TestScriptUtils() {
        super();
    }

    public static ScriptProcessorFactory createFactory() {
        return new GraalJsScriptProcessorFactory("ECMAScript", ScriptOptions.DEFAULT.bindingsName());
    }

    public static ScriptEngine createEngine() {
        Engine engine = Engine.newBuilder("js")
                .allowExperimentalOptions(true)
                .option("engine.WarnInterpreterOnly", "false")
                .option("js.nashorn-compat", "true")
                .build();
        return GraalJSScriptEngine.create(engine,
                Context.newBuilder("js")
                        .allowHostAccess(GraalJsHostAccess.DETACHING)
                        .allowHostClassLookup(s -> true)
                        .option("js.ecmascript-version", "2022"));
    }
}
