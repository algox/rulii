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

import java.util.List;

/**
 * The check a rule set or rule flow makes of its declared input parameters before it starts.
 *
 * @param failure the exception the check failed with; null when it passed.
 * @param inputs each declared input with the value bound under its name when the check ran (a binding of that name
 *               missing: no binding, null value); empty when the recorder does not record values.
 * @author Max Arulananthan
 * @since 2.4
 */
public record InputCheck(RuntimeException failure, List<Argument> inputs) {

    /**
     * @return whether the check passed.
     */
    public boolean passed() {
        return failure == null;
    }
}
