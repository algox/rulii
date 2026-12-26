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

import org.rulii.model.ExpressionInfo;

/**
 * Where a cell's meaning comes from, for tools that show a table without running it: its text as written, the
 * text the table was built from, and, for a cell that is not a literal, what it runs.
 *
 * <p>The two texts differ only when the cell has {@code ${property:default}} placeholders. The resolved text then
 * holds values of the application's configuration: show the written one unless those may be seen.
 *
 * @param written    the text as written, placeholders included; empty for an empty cell.
 * @param resolved   the text with every placeholder replaced by its value.
 * @param expression what a {@code = script} cell, a condition or a function runs; null for a literal cell.
 *
 * @author Max Arulananthan
 * @since 2.4
 * @see DecisionRow#getInputSources()
 */
public record CellSource(String written, String resolved, ExpressionInfo expression) {
}
