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
     * quoted text, so "Customer's age {0}" lost the apostrophe and the value after it. An apostrophe is a
     * MessageFormat quote only where a quote is needed: when a closing apostrophe follows and the text between the
     * two holds a brace that is not a placeholder ({@code 'key={value}'}, {@code '[A-Z]{2,4}'}, {@code '{'},
     * {@code '}}'}, {@code '{literal}'}); that text is then printed without the two apostrophes, its braces as
     * written, as MessageFormat always did.
     * {@code ''} is an apostrophe. Any other apostrophe is text, so a quote around a placeholder ({@code '{0}'},
     * {@code '${name}'}) prints the value between apostrophes. A placeholder is {@code ${name...}} or a MessageFormat
     * argument: an index, alone or followed by a format type ({@code {0}}, {@code {1,number,#}}). Apostrophes whose
     * text holds braces that are not placeholders pair up as quotes even when meant as text ({@code It's {x}, isn't
     * it} prints {@code Its {x}, isnt it}, as before 2.4): unquoted, such braces cannot be formatted. A brace holding
     * a lone number is an argument even between apostrophes ({@code '[0-9]{3}'} prints its apostrophes and
     * {@code {3}}; write {@code {3,3}}). Inside braces
     * (a placeholder, with its format options) the text is left as written, so {@code {1,number,'#'0}} still works.
     *
     * @param message the message as written.
     * @return the message with each apostrophe that is text doubled; the message itself when it has none.
     * @since 2.4
     */
    static String quoteApostrophes(String message) {
        if (message.indexOf('\'') < 0) return message;

        StringBuilder result = new StringBuilder(message.length() + 8);
        int length = message.length();
        int depth = 0;
        boolean quoted = false;     // inside a quote within a placeholder's options

        for (int i = 0; i < length; i++) {
            char c = message.charAt(i);

            if (depth > 0) {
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
            } else {
                int close = closingQuote(message, i + 1);
                if (close > 0 && quotesBraces(message, i + 1, close)) {
                    result.append(message, i, close + 1);   // a quote around braces: MessageFormat quoting, as before
                    i = close;
                } else {
                    result.append("''");                    // any other apostrophe is text
                }
            }
        }

        return result.toString();
    }

    /**
     * The apostrophe closing a quote whose text starts at {@code from}: {@code ''} inside is an apostrophe, and the
     * apostrophes inside a placeholder's format options ({@code {0,number,'#'0}}) belong to the placeholder.
     *
     * @return its index; -1 if there is none.
     */
    private static int closingQuote(String message, int from) {
        int length = message.length();
        for (int i = from; i < length; i++) {
            char c = message.charAt(i);
            if (c == '{') {
                int end = placeholderEnd(message, i);
                if (end > 0) i = end;
            } else if (c == '\'') {
                if (i + 1 < length && message.charAt(i + 1) == '\'') {
                    i++;
                    continue;
                }
                return i;
            }
        }
        return -1;
    }

    /**
     * The brace closing the one at {@code open}, counted as MessageFormat does: a quoted brace inside does not count.
     *
     * @return its index; -1 if there is none.
     */
    private static int placeholderEnd(String message, int open) {
        int depth = 0;
        boolean quoted = false;
        for (int i = open; i < message.length(); i++) {
            char c = message.charAt(i);
            if (c == '\'') quoted = !quoted;
            else if (!quoted && c == '{') depth++;
            else if (!quoted && c == '}' && --depth == 0) return i;
        }
        return -1;
    }

    /**
     * Tells whether the text between {@code from} (inclusive) and {@code to} (exclusive) holds a brace that is not
     * a placeholder: braces a quote is there to protect.
     */
    private static boolean quotesBraces(String message, int from, int to) {
        for (int i = from; i < to; i++) {
            char c = message.charAt(i);
            if (c == '}') return true;
            if (c != '{') continue;
            int end = matchingBrace(message, i, to);
            if (end < 0) return true;
            boolean placeholder = (i > from && message.charAt(i - 1) == '$') || isArgument(message, i + 1, end);
            if (!placeholder) return true;
            i = end;
        }
        return false;
    }

    /**
     * The brace closing the one at {@code open}, before {@code to}.
     *
     * @return its index; -1 if there is none.
     */
    private static int matchingBrace(String message, int open, int to) {
        int depth = 0;
        for (int i = open; i < to; i++) {
            char c = message.charAt(i);
            if (c == '{') depth++;
            else if (c == '}' && --depth == 0) return i;
        }
        return -1;
    }

    /**
     * Tells whether the text inside braces ({@code from} to {@code end}) is a MessageFormat argument: an index, alone
     * or followed by a format type ({@code {0}}, {@code {1,number,#}}).
     */
    private static boolean isArgument(String message, int from, int end) {
        String body = message.substring(from, end);
        int comma = body.indexOf(',');
        String index = (comma < 0 ? body : body.substring(0, comma)).trim();
        if (index.isEmpty() || !index.chars().allMatch(Character::isDigit)) return false;
        if (comma < 0) return true;
        int next = body.indexOf(',', comma + 1);
        String type = (next < 0 ? body.substring(comma + 1) : body.substring(comma + 1, next)).trim().toLowerCase(Locale.ROOT);
        return type.equals("number") || type.equals("date") || type.equals("time") || type.equals("choice");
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
