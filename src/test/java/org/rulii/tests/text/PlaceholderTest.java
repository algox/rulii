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
package org.rulii.tests.text;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.rulii.text.Placeholder;

import java.lang.reflect.Constructor;

/**
 * Tests for Placeholder.
 *
 * @author Max Arulananthan
 */
public class PlaceholderTest {

    public PlaceholderTest() {
        super();
    }

    @Test
    public void testNullOptions_hasOptionsAndGetMessageFormatTextDoNotThrow() throws Exception {
        // Placeholder's constructor is package-private and explicitly allows a null options
        // array; reach it via reflection since no in-package caller currently passes null.
        Constructor<Placeholder> ctor = Placeholder.class.getDeclaredConstructor(
                String.class, int.class, int.class, String[].class);
        ctor.setAccessible(true);
        Placeholder placeholder = ctor.newInstance("name", 0, 5, (Object) null);

        Assertions.assertFalse(placeholder.hasOptions());
        Assertions.assertEquals("{0}", placeholder.getMessageFormatText(0));
    }
}
