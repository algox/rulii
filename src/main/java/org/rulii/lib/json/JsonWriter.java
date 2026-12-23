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
package org.rulii.lib.json;

/**
 * Writes JSON text: keeps track of whether a comma is due, and quotes and escapes text. Internal: used by the trace
 * and coverage reports.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
public class JsonWriter {

    private final StringBuilder text = new StringBuilder();
    private boolean first = true;

    public JsonWriter() {
        super();
    }

    public JsonWriter open(char c) {
        text.append(c);
        first = true;
        return this;
    }

    public JsonWriter close(char c) {
        text.append(c);
        first = false;
        return this;
    }

    public JsonWriter field(String name) {
        if (!first) text.append(',');
        first = false;
        quote(name);
        text.append(':');
        return this;
    }

    public JsonWriter element() {
        if (!first) text.append(',');
        first = false;
        return this;
    }

    public JsonWriter raw(String value) {
        text.append(value);
        first = false;
        return this;
    }

    public JsonWriter string(String value) {
        if (value == null) return raw("null");
        quote(value);
        first = false;
        return this;
    }

    private void quote(String value) {
        text.append('"');
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"' -> text.append("\\\"");
                case '\\' -> text.append("\\\\");
                case '\n' -> text.append("\\n");
                case '\r' -> text.append("\\r");
                case '\t' -> text.append("\\t");
                case '\b' -> text.append("\\b");
                case '\f' -> text.append("\\f");
                default -> {
                    if (c < 0x20) text.append(String.format("\\u%04x", (int) c));
                    else text.append(c);
                }
            }
        }
        text.append('"');
    }

    @Override
    public String toString() {
        return text.toString();
    }
}
