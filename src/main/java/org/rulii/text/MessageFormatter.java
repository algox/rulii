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
package org.rulii.text;

import java.util.Locale;

/**
 * Formats messages with placeholders, in a locale. Two forms:
 * <ul>
 *   <li>{@link #format(Locale, String, Object...)}: plain {@link java.text.MessageFormat}, with positional arguments
 *   ({@code {0}}, {@code {1,number,#}}) and MessageFormat's quoting rules.</li>
 *   <li>{@link #format(Locale, String, ParameterInfo...)}: named placeholders ({@code ${age}}), the form violation
 *   messages are written in, with apostrophes read as text.</li>
 * </ul>
 *
 * @author Max Arulananthan
 * @since 1.0
 */
public interface MessageFormatter {

    /**
     * Returns an instance of {@code MessageFormatterBuilder}.
     *
     * @return the instance of {@code MessageFormatterBuilder}
     */
    static MessageFormatterBuilder builder() {
        return MessageFormatterBuilder.getInstance();
    }

    /**
     * Formats a message as {@link java.text.MessageFormat} does: positional arguments ({@code {0}}), and an apostrophe
     * starts quoted text ({@code Customer's age {0}} prints {@code Customers age {0}}; write {@code ''} for an
     * apostrophe).
     *
     * @param locale   the locale to be used for formatting
     * @param message  the message to be formatted
     * @param args     the optional arguments to be inserted into the placeholders
     * @return the formatted message
     */
    String format(Locale locale, String message, Object...args);

    /**
     * Formats a message with named placeholders, in the given locale: the path of violation messages
     * ({@link org.rulii.validation.RuleViolationBuilder}).
     *
     * <p>Placeholders: {@code ${name}} is the value of the parameter of that name, optionally with a MessageFormat
     * format type and style ({@code ${age,number,#.0}}); a name no parameter has prints {@code [name not found]}. A
     * positional argument ({@code {0}}) is the value of the parameter of that index.</p>
     *
     * <p>Apostrophes (since 2.4): an apostrophe is text ({@code Customer's age ${age}}), so a quote around a
     * placeholder prints the value between apostrophes ({@code '${name}'}, {@code '{0}'}). {@code ''} is an
     * apostrophe too. An apostrophe is a MessageFormat quote only when a closing apostrophe follows and the text
     * between the two holds a brace that is not a placeholder ({@code 'key={value}'}, {@code '[A-Z]{2,4}'},
     * <code>'&#123;'</code>): that text is printed without the two apostrophes, its braces as written
     * ({@code key={value}}).
     * Quotes inside a placeholder's format options ({@code {0,number,'#'0}}) keep their MessageFormat meaning.</p>
     *
     * <p>Two limits follow from that rule. Apostrophes meant as text still pair up as a quote when the text between
     * them holds a brace that is not a placeholder ({@code It's {x}, isn't it} prints {@code Its {x}, isnt it}):
     * write {@code ''} for each. A brace holding a lone number is an argument even between apostrophes
     * ({@code '[0-9]{3}'} prints its apostrophes, and {@code {3}} as an argument): write {@code {3,3}}.</p>
     *
     * @param locale     the locale to be used for formatting
     * @param message    the message to be formatted
     * @param parameters the parameter information to be inserted into the placeholders
     * @return the formatted message
     */
    String format(Locale locale, String message, ParameterInfo...parameters);
}
