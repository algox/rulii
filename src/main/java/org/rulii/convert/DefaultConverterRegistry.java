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
package org.rulii.convert;

import org.rulii.convert.text.*;
import org.rulii.lib.spring.util.Assert;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Default implementation of the ConverterRegistry.
 *
 * @author Max Arulananthan.
 * @since 1.0
 */
public class DefaultConverterRegistry implements ConverterRegistry {

    // The built-in converters hold no state: one set serves every registry. A registry (one per RuleContext by
    // default) still has its own list, so what is registered on it stays its own.
    private static final List<Converter<?, ?>> DEFAULTS = List.of(
            new TextToIntegerConverter(), new TextToLongConverter(), new TextToEnumConverter(),
            new TextToDoubleConverter(), new TextToFloatConverter(), new TextToLocalDateConverter(),
            new TextToLocalDateTimeConverter(), new TextToDateConverter(), new TextToUrlConverter(),
            new TextToBigDecimalConverter(), new TextToBooleanConverter(), new TextToCurrencyConverter(),
            new TextToUUIDConverter(), new TextToByteConverter(), new TextToShortConverter(),
            new TextToCharsetConverter(), new TextToBigIntegerConverter(), new TextToStringConverter(),
            new TextToLocalTimeConverter(), new TextToDurationConverter());

    private final List<Converter<?, ?>> converters = Collections.synchronizedList(new ArrayList<>());

    /**
     * Ctor to create a new ConverterRegistry.
     *
     * @param registerDefaults register all the standard converters.
     */
    public DefaultConverterRegistry(boolean registerDefaults) {
        super();
        if (registerDefaults) registerDefaults();
    }

    /**
     * Register a new Converter. It will overwrite any existing converters that have the same source/target combo.
     *
     * @param converter new converter.
     */

    public boolean register(Converter<?, ?> converter) {
        Assert.notNull(converter, "Converter cannot be null.");
        Assert.notNull(converter.getSourceType(), "Source Type cannot be null.");
        Assert.notNull(converter.getTargetType(), "Target Type cannot be null.");
        // Remove by declared source/target type pair (not equals(), which also requires the same
        // concrete class) so a custom converter genuinely overwrites a built-in for the same combo,
        // matching this method's documented contract.
        converters.removeIf(existing -> existing.getSourceType().equals(converter.getSourceType())
                && existing.getTargetType().equals(converter.getTargetType()));
        return converters.add(converter);
    }

    /**
     * Finds a Convert for the desired source/target types.
     *
     * @param source source type.
     * @param target target type.
     * @param <S> source generic type.
     * @param <T> target generic type.
     * @return converter if one is found; null otherwise.
     */
    @SuppressWarnings("unchecked")
    public <S, T> Converter<S, T> find(Type source, Type target) {
        Converter<S, T> result = null;

        for (Converter<?, ?> converter : converters) {
            if (converter.canConvert(source, target)) {
                result = (Converter<S, T>) converter;
                break;
            }
        }

        return result;
    }

    /**
     * Registers all the built-in default converters, appending them after any converters
     * already registered. Because {@link #find(Type, Type)} returns the first match in
     * registration order, callers can register higher-precedence converters first and then
     * invoke this method so the built-ins act as fallbacks (e.g. the Spring integration
     * registers application converters and its ConversionService bridge before the defaults).
     * A built-in converter of exactly the source and target types of one already registered is left out.
     *
     * <p>Invoked automatically by {@link #DefaultConverterRegistry(boolean)} when
     * {@code registerDefaults} is {@code true}.
     *
     * <p>The built-in converters hold no state and are created once: every registry registers the same
     * instances. The registry itself stays its own, so a converter registered on it is seen by no other.
     */
    public void registerDefaults() {
        // Nothing registered yet, so there is no converter of the same types to keep.
        if (converters.isEmpty()) {
            converters.addAll(DEFAULTS);
            return;
        }

        for (Converter<?, ?> converter : DEFAULTS) {
            if (!isRegistered(converter.getSourceType(), converter.getTargetType())) converters.add(converter);
        }
    }

    /** Whether a converter of exactly these types is registered. */
    private boolean isRegistered(Type source, Type target) {
        return converters.stream().anyMatch(existing -> existing.getSourceType().equals(source)
                && existing.getTargetType().equals(target));
    }

    @Override
    public String toString() {
        return "DefaultConverterRegistry{" +
                "converters=" + converters +
                '}';
    }
}
