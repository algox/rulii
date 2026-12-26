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
package org.rulii.script;

import org.rulii.model.UnrulyException;

/**
 * Implemented by a {@link ScriptProcessorFactory} whose language supports init scripts: scripts added once, whose
 * functions every script of that language can call from then on. A factory that does not implement it has none.
 *
 * <p>Applications add them through {@link ScriptProcessorManager#init(String, String)}.
 *
 * @author Max Arulananthan
 * @since 2.4
 * @see ScriptProcessorManager#init(String, String)
 */
public interface InitScriptEnabled {

    /**
     * Adds an init script to the ones already here. One that does not work is refused and changes nothing.
     *
     * @param script the init script, compiled by this factory's {@link ScriptProcessorFactory#getScriptCompiler()
     *               compiler}; must not be null.
     * @throws UnrulyException if the init script does not work.
     */
    void init(Script<?> script);

    /**
     * Takes out every init script; scripts evaluated afterwards run without them.
     */
    void clearInit();
}
