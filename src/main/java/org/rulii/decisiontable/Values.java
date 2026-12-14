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

import org.rulii.convert.Converter;
import org.rulii.convert.ConverterRegistry;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Map;

/**
 * Converting values to a column's type and comparing them: text through the converter registry, numbers
 * between their types without loss, and equality of comparable values by {@code compareTo} (so
 * {@code 1.0} equals {@code 1.00}, as in DMN).
 *
 * @author Max Arulananthan
 * @since 2.4
 */
final class Values {

    private static final Map<Class<?>, Class<?>> WRAPPERS = Map.of(boolean.class, Boolean.class, byte.class, Byte.class,
            short.class, Short.class, int.class, Integer.class, long.class, Long.class, float.class, Float.class,
            double.class, Double.class, char.class, Character.class);

    private Values() {
        super();
    }

    /** @return the wrapper of a primitive type; any other type as it is. */
    static Class<?> boxed(Class<?> type) {
        return type.isPrimitive() ? WRAPPERS.get(type) : type;
    }

    static boolean comparable(Class<?> type) {
        return Comparable.class.isAssignableFrom(boxed(type));
    }

    /**
     * Parses text written in a table into a column's type.
     *
     * @throws IllegalArgumentException when no converter reads the text or it does not parse.
     */
    static Object fromText(String text, Class<?> type, ConverterRegistry registry) {
        Class<?> target = boxed(type);
        if (target == String.class || target == Object.class || target == CharSequence.class) return text;

        Converter<CharSequence, Object> converter = registry.find(String.class, target);
        if (converter == null) {
            throw new IllegalArgumentException("no converter reads text as " + target.getSimpleName());
        }

        Object result;
        try {
            result = converter.convert(text, target);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("[" + text + "] is not a " + target.getSimpleName(), e);
        }
        if (result == null) throw new IllegalArgumentException("[" + text + "] is not a " + target.getSimpleName());
        return result;
    }

    /**
     * Converts a value to a column's type: as it is when it already has the type, between number types without
     * loss, from text, else through the converter registry.
     *
     * @throws IllegalArgumentException when the value cannot be converted.
     */
    static Object coerce(Object value, Class<?> type, ConverterRegistry registry) {
        if (value == null) return null;
        Class<?> target = boxed(type);
        if (target.isInstance(value)) return value;
        if (value instanceof Number number && Number.class.isAssignableFrom(target)) return number(number, target);
        if (value instanceof CharSequence text) return fromText(text.toString(), target, registry);

        Converter<Object, Object> converter = registry.find(value.getClass(), target);
        if (converter == null) {
            throw new IllegalArgumentException("a " + value.getClass().getSimpleName() + " [" + value + "] is not a "
                    + target.getSimpleName() + " and no converter makes it one");
        }
        return converter.convert(value, target);
    }

    private static Object number(Number value, Class<?> target) {
        BigDecimal decimal = decimal(value);
        try {
            if (target == BigDecimal.class) return decimal;
            if (target == Integer.class) return decimal.intValueExact();
            if (target == Long.class) return decimal.longValueExact();
            if (target == Short.class) return decimal.shortValueExact();
            if (target == Byte.class) return decimal.byteValueExact();
            if (target == BigInteger.class) return decimal.toBigIntegerExact();
            if (target == Double.class) return decimal.doubleValue();
            if (target == Float.class) return decimal.floatValue();
        } catch (ArithmeticException e) {
            throw new IllegalArgumentException("[" + value + "] is not a " + target.getSimpleName() + " without loss", e);
        }
        throw new IllegalArgumentException("[" + value + "] cannot be made a " + target.getSimpleName());
    }

    private static BigDecimal decimal(Number value) {
        if (value instanceof BigDecimal decimal) return decimal;
        if (value instanceof BigInteger integer) return new BigDecimal(integer);
        if (value instanceof Double || value instanceof Float) return BigDecimal.valueOf(value.doubleValue());
        return BigDecimal.valueOf(value.longValue());
    }

    /** Equality as a table cell means it: {@code compareTo} for comparable values of one class, else {@code equals}. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    static boolean equal(Object left, Object right) {
        if (left == null || right == null) return left == right;
        if (left instanceof Comparable comparable && left.getClass() == right.getClass()) return comparable.compareTo(right) == 0;
        return left.equals(right);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    static int compare(Object left, Object right) {
        return ((Comparable) left).compareTo(right);
    }
}
