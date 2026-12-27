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

import org.rulii.bind.Bindings;
import org.rulii.context.RuleContext;
import org.rulii.validation.RuleViolation;
import org.rulii.validation.RuleViolations;

import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * A value as the recorder saw it at the moment it was recorded: its type and its text ({@code String.valueOf}, or
 * the contents of an array), cut to the recorder's maximum length, or a mask when the recorder was told to hide it.
 * The value itself is kept only when the recorder keeps references (an option for unit tests).
 *
 * @author Max Arulananthan
 * @since 2.4
 */
public final class RecordedValue {

    /** The text a masked value is recorded as. */
    public static final String MASK = "****";

    private static final RecordedValue NULL = new RecordedValue(null, "null", false, false, false, false, null);

    private final String typeName;
    private final String text;
    private final boolean textual;
    private final boolean truncated;
    private final boolean masked;
    private final boolean toStringFailed;
    private final Object value;

    private RecordedValue(String typeName, String text, boolean textual, boolean truncated, boolean masked,
                          boolean toStringFailed, Object value) {
        super();
        this.typeName = typeName;
        this.text = text;
        this.textual = textual;
        this.truncated = truncated;
        this.masked = masked;
        this.toStringFailed = toStringFailed;
        this.value = value;
    }

    /**
     * Records a value.
     *
     * @param value the value; may be null.
     * @param masked whether to hide it.
     * @param maxLength the longest text kept.
     * @param keepReference whether to keep the value itself.
     * @param masks the masked values to hide in the text of an exception or a violation; null for none.
     * @return the recorded value; never null.
     */
    static RecordedValue of(Object value, boolean masked, int maxLength, boolean keepReference, MaskedTexts masks) {
        if (value == null) return NULL;
        String typeName = value.getClass().getName();
        if (masked) return new RecordedValue(typeName, MASK, false, false, true, false, null);

        String text;
        boolean failed = false;

        try {
            text = textOf(value);
            if (text == null) text = "null";
        } catch (RuntimeException | StackOverflowError e) {
            text = "toString() threw " + e.getClass().getName() + ": " + e.getMessage();
            failed = true;
        }

        // An exception or a violation (a handler's argument, say), or a collection of them, may quote a masked value.
        if (masks != null && (failed || quotesMessages(value))) text = MaskedTexts.hide(masks, text);
        boolean truncated = text.length() > maxLength;
        if (truncated) text = text.substring(0, maxLength);
        boolean textual = !failed && (value instanceof CharSequence || value instanceof Character);
        return new RecordedValue(typeName, text, textual, truncated, false, failed, keepReference ? value : null);
    }

    private static boolean quotesMessages(Object value) {
        if (value instanceof Throwable || value instanceof RuleViolation) return true;
        if (value instanceof Optional<?> optional) return optional.isPresent() && quotesMessages(optional.get());
        Collection<?> elements = value instanceof Collection<?> collection ? collection
                : value instanceof Map<?, ?> map ? map.values()
                : value instanceof Object[] array ? Arrays.asList(array) : List.of();

        try {
            for (Object element : elements) if (element instanceof Throwable || element instanceof RuleViolation) return true;
            return false;
        } catch (RuntimeException e) {
            return true;    // it cannot be looked into: hide what is known
        }
    }

    static String textOf(Object value) {
        // A context, bindings or violations print everything they hold: name them instead (the trace records
        // violations per rule and per run).
        if (value instanceof RuleContext) return "RuleContext";
        if (value instanceof Bindings bindings) return value.getClass().getSimpleName() + "(" + bindings.size() + " bindings)";
        if (value instanceof RuleViolations violations) return "RuleViolations(" + violations.size() + ")";
        if (!value.getClass().isArray()) return String.valueOf(value);
        if (value instanceof Object[] array) return Arrays.deepToString(array);
        if (value instanceof int[] array) return Arrays.toString(array);
        if (value instanceof long[] array) return Arrays.toString(array);
        if (value instanceof double[] array) return Arrays.toString(array);
        if (value instanceof float[] array) return Arrays.toString(array);
        if (value instanceof boolean[] array) return Arrays.toString(array);
        if (value instanceof char[] array) return Arrays.toString(array);
        if (value instanceof byte[] array) return Arrays.toString(array);
        if (value instanceof short[] array) return Arrays.toString(array);
        return String.valueOf(value);
    }

    /**
     * @return the class name of the value; null when the value was null.
     */
    public String getTypeName() {
        return typeName;
    }

    /**
     * @return the value as text: {@code "null"} for null, {@value #MASK} when masked; never null.
     */
    public String getText() {
        return text;
    }

    /**
     * @return whether the text was cut to the recorder's maximum length.
     */
    public boolean isTruncated() {
        return truncated;
    }

    /**
     * @return whether the value was hidden (by its name or its type).
     */
    public boolean isMasked() {
        return masked;
    }

    /**
     * @return whether the value's {@code toString()} threw; the text then says what it threw.
     */
    public boolean isToStringFailed() {
        return toStringFailed;
    }

    /**
     * @return whether the value was null.
     */
    public boolean isNull() {
        return typeName == null;
    }

    /**
     * Returns the value itself, kept only when the recorder keeps references; never for a masked value.
     *
     * @param <T> the type the caller expects.
     * @return the value, or null.
     */
    @SuppressWarnings("unchecked")
    public <T> T getValue() {
        return (T) value;
    }

    /**
     * @return the text, in quotes for text (a string, any other character sequence, a character).
     */
    @Override
    public String toString() {
        if (textual) {
            return "\"" + text + (truncated ? "...\"" : "\"");
        }
        return truncated ? text + "..." : text;
    }
}
