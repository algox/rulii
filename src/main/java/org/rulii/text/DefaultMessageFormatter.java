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

import java.text.MessageFormat;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The DefaultMessageFormatter class is an implementation of the MessageFormatter interface.
 * It provides methods to format messages with placeholders using the specified locale and parameters.
 *
 * @author Max Arulananthan
 * @since 1.0
 */
public class DefaultMessageFormatter implements MessageFormatter {

    // Message templates are fixed, author-supplied strings (validation-rule DEFAULT_MESSAGE
    // constants, resource-bundle entries, or literal errorMessage(...) calls) - never built by
    // interpolating runtime data into the template text itself - so caching by template string
    // is bounded by the number of distinct templates an application defines, not by call volume.
    private final Map<String, FormattedText> cache = new ConcurrentHashMap<>();

    public DefaultMessageFormatter() {
        super();
    }

    public String format(Locale locale, String message, Object...args) {
        MessageFormat format = new MessageFormat(message, locale);
        return format.format(args);
    }

    /**
     * Formats the given message with placeholders using the specified locale and parameters.
     *
     * @param locale     the locale to use for formatting the message
     * @param message    the message string containing placeholders
     * @param parameters optional parameters to replace the placeholders
     * @return the formatted message string
     */
    @Override
    public String format(Locale locale, String message, ParameterInfo...parameters) {
        FormattedText formattedText = cache.computeIfAbsent(message, text -> FormattedTextParser.parse(quoteApostrophes(text)));
        String template = formattedText.hasPlaceholders() ? formattedText.replaceWithIndex(parameters) : formattedText.getTemplate();
        return format(locale, template, createArguments(parameters));
    }

    /**
     * Makes an apostrophe in the text of a message literal. MessageFormat takes a single quote as the start of
     * quoted text, so "Customer's age {0}" lost the apostrophe and the value after it. The three escapes
     * MessageFormat users write keep their meaning: {@code ''} is an apostrophe, {@code '{'} and {@code '}'} a brace,
     * and a quote around braces that hold no argument index ({@code '{literal}'}) still quotes them. A quote around an
     * argument ({@code '{0}'}) is text, so the value is printed between apostrophes. Inside braces (a placeholder,
     * {@code ${name}} included, with its format options) the text is left as written, so {@code {1,number,'#'0}}
     * still works.
     *
     * @param message the message as written.
     * @return the message with each lone apostrophe outside braces doubled; the message itself when it has none.
     * @since 2.4
     */
    static String quoteApostrophes(String message) {
        if (message.indexOf('\'') < 0) return message;

        StringBuilder result = new StringBuilder(message.length() + 8);
        int length = message.length();
        int depth = 0;
        boolean quoted = false;     // inside a quote within a placeholder's options
        boolean quotedText = false; // inside a quote around braces that are not an argument ('{literal}')

        for (int i = 0; i < length; i++) {
            char c = message.charAt(i);

            if (quotedText) {
                // MessageFormat quoting, copied as written: '' stays an apostrophe, a single quote ends it
                if (c == '\'' && i + 1 < length && message.charAt(i + 1) == '\'') {
                    result.append("''");
                    i++;
                } else {
                    if (c == '\'') quotedText = false;
                    result.append(c);
                }
            } else if (depth > 0) {
                // inside {...}: copy as is, counting braces the way MessageFormat does (a quoted brace does not count)
                if (c == '\'') quoted = !quoted;
                else if (!quoted && c == '{') depth++;
                else if (!quoted && c == '}') depth--;
                result.append(c);
            } else if (c == '{') {
                depth++;
                result.append(c);
            } else if (c != '\'') {
                result.append(c);
            } else if (i + 1 < length && message.charAt(i + 1) == '\'') {
                result.append("''");                        // '' : an apostrophe, as before
                i++;
            } else if (i + 2 < length && (message.charAt(i + 1) == '{' || message.charAt(i + 1) == '}')
                    && message.charAt(i + 2) == '\'') {
                result.append(message, i, i + 3);           // '{' or '}' : a brace, as before
                i += 2;
            } else if (i + 1 < length && message.charAt(i + 1) == '{' && !isArgument(message, i + 1)) {
                result.append(c);                           // '{literal}' : quoted braces, as before
                quotedText = true;
            } else {
                result.append("''");                        // any other apostrophe is text
            }
        }

        return result.toString();
    }

    /**
     * Tells whether the braces opening at {@code brace} hold a MessageFormat argument: an index, optionally
     * followed by format options ({@code {0}}, {@code {1,number}}).
     */
    private static boolean isArgument(String message, int brace) {
        int i = brace + 1;
        int length = message.length();
        while (i < length && message.charAt(i) == ' ') i++;
        int digits = i;
        while (i < length && Character.isDigit(message.charAt(i))) i++;
        if (i == digits) return false;
        while (i < length && message.charAt(i) == ' ') i++;
        return i < length && (message.charAt(i) == ',' || message.charAt(i) == '}');
    }

    /**
     * Creates an array of objects from the specified ParameterInfo array.
     *
     * <p>Each value is placed at its declared {@link ParameterInfo#getIndex()} position, not its
     * position within the {@code parameters} array, so this agrees with the same
     * {@code getIndex()} value {@link FormattedText#replaceWithIndex} embeds as the MessageFormat
     * positional placeholder.
     *
     * @param parameters the ParameterInfo array to create arguments from
     * @return the array of objects created from the ParameterInfo values
     */
    private Object[] createArguments(ParameterInfo...parameters) {
        if (parameters == null || parameters.length == 0) return new Object[0];

        int maxIndex = 0;

        for (ParameterInfo parameter : parameters) {
            maxIndex = Math.max(maxIndex, parameter.getIndex());
        }

        Object[] result = new Object[maxIndex + 1];

        for (ParameterInfo parameter : parameters) {
            result[parameter.getIndex()] = parameter.getValue();
        }

        return result;
    }

    @Override
    public String toString() {
        return "DefaultMessageFormatter{}";
    }
}
