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

import org.rulii.bind.Binding;
import org.rulii.bind.Bindings;
import org.rulii.bind.LocalBindings;
import org.rulii.bind.ReservedBindings;
import org.rulii.bind.match.ParameterMatch;
import org.rulii.context.RuleContext;
import org.rulii.validation.RuleViolation;
import org.rulii.validation.RuleViolations;

import java.text.MessageFormat;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The masked values one recording has seen, as text, to hide them in messages: an exception or a rule violation may
 * quote a value the recorder was told to mask. A recording has one only when its recorder masks something.
 *
 * <p>A text is hidden wherever it stands in a message; one shorter than {@value #MIN_ANYWHERE} characters only as a
 * word of its own, so masking {@code 7} does not garble {@code rule17}. What a message makes of a value (a part of
 * it, an upper-case form, a field of a masked object) is not recognised.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
final class MaskedTexts {

    /** The most texts kept, and the most characters in them; past either whole messages are hidden. */
    static final int MAX_TEXTS = 1_000;
    static final int MAX_CHARACTERS = 1_000_000;

    private static final int MIN_ANYWHERE = 4;

    private final TraceRecorder recorder;
    private final Set<String> texts = ConcurrentHashMap.newKeySet();
    private final AtomicInteger characters = new AtomicInteger();
    private volatile Locale locale = Locale.getDefault();
    private volatile boolean full;

    MaskedTexts(TraceRecorder recorder) {
        super();
        this.recorder = recorder;
    }

    /**
     * Notes the masked values bound in the context. A masked name is looked up: going through the bindings hashes every
     * value, at a cost, and into code of the application that may fail.
     */
    void see(RuleContext ruleContext) {
        try {
            locale = ruleContext.getLocale();
            Bindings bindings = ruleContext.getBindings();

            for (String name : recorder.getMaskedNames()) {
                Binding<?> binding = bindings.getBinding(name);
                if (binding != null) see(name, binding.getValue());
            }

            // A masked type can be under any name: there is no way round looking at them all.
            if (recorder.getMaskedTypes().isEmpty()) return;

            for (Binding<?> binding : bindings) {
                if (!ReservedBindings.isReserved(binding.getName())) see(binding.getName(), binding.getValue());
            }
        } catch (RuntimeException | StackOverflowError e) {
            // Bindings that cannot be read: the arguments are still seen.
        }
    }

    /** Notes the masked values among a call's arguments, those in a rule's local bindings included. */
    void see(List<ParameterMatch> matches, List<Object> values) {
        for (int i = 0; i < matches.size() && i < values.size(); i++) {
            Object value = values.get(i);

            if (value instanceof LocalBindings local) {
                for (Binding<?> binding : local) see(binding.getName(), binding.getValue());
                continue;
            }

            Binding<Object> binding = matches.get(i).getBinding();
            if (binding != null) see(binding.getName(), value);
            see(matches.get(i).getDefinition().getName(), value);
        }
    }

    /** Notes the masked values a violation reports: the value of a constant is neither bound nor an argument. */
    void see(RuleViolation violation) {
        violation.getParameterValues().forEach(this::see);
    }

    /** Notes the value when its name or its type is masked. */
    void see(String name, Object value) {
        if (full || value == null || !recorder.isMasked(name, value)) return;
        if (value instanceof Bindings || value instanceof RuleContext || value instanceof RuleViolations) return;

        try {
            note(RecordedValue.textOf(value));
            // As rulii's own messages write it: 1234567 is "1,234,567" there.
            if (value instanceof Number || value instanceof Date) note(new MessageFormat("{0}", locale).format(new Object[] {value}));
        } catch (RuntimeException | StackOverflowError | AssertionError e) {
            // No text: no message can quote it.
        }
    }

    private void note(String text) {
        if (text == null || text.isBlank() || texts.contains(text)) return;
        if (texts.size() >= MAX_TEXTS || characters.addAndGet(text.length()) > MAX_CHARACTERS) full = true;
        else texts.add(text);
    }

    /**
     * @param masks the masked values of the recording; null when it masks nothing.
     * @param message a message; may be null.
     * @return the message with each masked value in it as {@value RecordedValue#MASK}.
     */
    static String hide(MaskedTexts masks, String message) {
        return masks == null || message == null ? message : masks.hide(message);
    }

    private String hide(String message) {
        if (full) return RecordedValue.MASK;
        String result = message;
        // The longest first: one masked text may be a part of another.
        List<String> found = texts.stream().filter(message::contains)
                .sorted(Comparator.comparingInt(String::length).reversed()).toList();
        for (String text : found) {
            result = text.length() >= MIN_ANYWHERE ? result.replace(text, RecordedValue.MASK) : hideWord(result, text);
        }
        return result;
    }

    private static String hideWord(String message, String word) {
        StringBuilder result = new StringBuilder();
        int from = 0;

        for (int at = message.indexOf(word); at >= 0; at = message.indexOf(word, at + 1)) {
            int end = at + word.length();
            if (at < from || at > 0 && Character.isLetterOrDigit(message.charAt(at - 1))
                    || end < message.length() && Character.isLetterOrDigit(message.charAt(end))) continue;
            result.append(message, from, at).append(RecordedValue.MASK);
            from = end;
        }

        return result.append(message, from, message.length()).toString();
    }
}
