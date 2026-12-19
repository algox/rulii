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
package org.rulii.trace.record;

/**
 * One argument of a recorded call (or one input of a rule set's or rule flow's input check): the parameter, the
 * binding its value came from, and the value at the moment of the call.
 *
 * @param name the parameter's name.
 * @param typeName the parameter's declared type, in full ({@code java.util.List<java.lang.String>}; a lambda's
 *                 generic arguments are erased, so {@code java.util.List});
 *                 {@code java.lang.Object} for a for-each item (no declared type). The value carries its own
 *                 runtime class.
 * @param bindingName the name of the binding the value came from; null when no binding matched and the parameter
 *                    got its default (null, 0, false, an empty Optional or its declared default value).
 * @param value the value; never null.
 * @author Max Arulananthan
 * @since 2.4
 */
public record Argument(String name, String typeName, String bindingName, RecordedValue value) {

    /**
     * @return whether no binding matched, so the parameter got its default.
     */
    public boolean isDefaulted() {
        return bindingName == null;
    }

    @Override
    public String toString() {
        String text = name + "=" + value;
        if (bindingName == null) return text + " (default)";
        return bindingName.equals(name) ? text : text + " (from " + bindingName + ")";
    }
}
