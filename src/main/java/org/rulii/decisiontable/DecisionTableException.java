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
package org.rulii.decisiontable;

import org.rulii.model.UnrulyException;

/**
 * A decision table that cannot be built (a cell that does not parse, a row of the wrong width, two rows
 * that overlap under {@link HitPolicy#UNIQUE}, ...) or a run that cannot decide (two matches under
 * {@link HitPolicy#UNIQUE}, no match under {@link NoMatchPolicy#ERROR}, an input that cannot be read). The
 * message names the table and, where there is one, the row, the column, the file and the line.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
public class DecisionTableException extends UnrulyException {

    public DecisionTableException(String message) {
        super(message);
    }

    public DecisionTableException(String message, Throwable cause) {
        super(message, cause);
    }
}
