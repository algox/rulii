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
 * Something an action changed: a binding it bound or whose value it changed, or an argument that did not come from
 * a binding and whose value changed during the call.
 *
 * <p>Changes are found by comparing each value before and after the action. A different object is a change when the two
 * are not {@code equals}. The same object is a change when its hash code or its text ({@code toString()}) is different, so
 * a change that shows in neither is not seen, and a value whose hash code or text changes on its own is reported.
 *
 * @param name the binding's name, or the parameter's name for an argument.
 * @param before the value before the action; null when the action bound it.
 * @param after the value after the action; null when it is no longer visible.
 * @param argument true for an argument that did not come from a binding.
 * @author Max Arulananthan
 * @since 2.4
 */
public record Change(String name, RecordedValue before, RecordedValue after, boolean argument) {

    /**
     * @return whether the action bound it (it was not there before).
     */
    public boolean isBound() {
        return before == null;
    }

    @Override
    public String toString() {
        if (before == null) return name + " bound: " + after;
        if (after == null) return name + " removed (was " + before + ")";
        return name + ": " + before + " -> " + after;
    }
}
