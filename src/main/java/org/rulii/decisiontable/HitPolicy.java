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

/**
 * Which of the rows that match decide the result: the first, the only one, or all of them. The names
 * and meanings are DMN's.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
public enum HitPolicy {

    /** The first matching row, in row order. The rows after it are not checked. */
    FIRST,

    /** At most one row may match: every row is checked, and two or more matches fail the run, naming them. */
    UNIQUE,

    /** Every matching row, in row order. */
    COLLECT
}
