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
package org.rulii.bind;

import org.rulii.lib.spring.util.Assert;
import org.rulii.util.TypeReference;

import java.lang.reflect.Type;
import java.util.Collection;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * A view of a {@link ScopedBindings} that behaves exactly like it and also notes each binding read through it: its
 * name and the value it held when first read. A script is evaluated over one of these while a
 * {@link org.rulii.trace.CallListener} is listening (see {@code RuleContext.withReadRecording()}), so a trace can
 * show which bindings the script used.
 *
 * <p>A read is a lookup by name that finds a binding: {@code getBinding(name...)}, {@code getValue(name...)},
 * {@code getOptionalValue(name...)}, and {@code get}/{@code getOrDefault} on the {@link Map} it also is (the form
 * the JavaScript and JSR-223 engines read through). Checking whether a binding exists, iterating, and writing are
 * not reads. Everything else, writes, binds, scopes and forks included, goes to the bindings underneath.
 *
 * <p>One view serves one evaluation, on one thread.
 *
 * @author Max Arulananthan
 * @since 2.4
 */
public final class ReadRecordingBindings implements ScopedBindings, Map<String, Object> {

    private final ScopedBindings delegate;
    private final Map<String, Object> reads = new LinkedHashMap<>();

    /**
     * Creates a view of the given bindings.
     *
     * @param delegate the bindings underneath; must not be null.
     */
    public ReadRecordingBindings(ScopedBindings delegate) {
        super();
        Assert.notNull(delegate, "delegate cannot be null.");
        this.delegate = delegate;
    }

    /**
     * Returns the bindings underneath.
     *
     * @return the delegate; never null.
     */
    public ScopedBindings getDelegate() {
        return delegate;
    }

    /**
     * Returns the bindings read so far, by name, with the value each held when first read, in the order first read.
     *
     * @return the reads; read-only.
     */
    public Map<String, Object> getReads() {
        return Collections.unmodifiableMap(reads);
    }

    private <T> Binding<T> noted(Binding<T> binding) {
        if (binding != null && !reads.containsKey(binding.getName())) reads.put(binding.getName(), binding.getValue());
        return binding;
    }

    private void noted(String name, Object value) {
        if (!reads.containsKey(name)) reads.put(name, value);
    }

    // --- reads ---------------------------------------------------------------------------------------

    @Override
    public <T> Binding<T> getBinding(String name) {
        return noted(delegate.getBinding(name));
    }

    @Override
    public <T> Binding<T> getBinding(String name, Type type) {
        return noted(delegate.getBinding(name, type));
    }

    @Override
    public <T> T getValue(String name) {
        T result = delegate.getValue(name);
        noted(name, result);
        return result;
    }

    @Override
    public <T> T getValue(String name, Class<T> type) {
        T result = delegate.getValue(name, type);
        noted(name, result);
        return result;
    }

    @Override
    public <T> Optional<T> getOptionalValue(String name) {
        Optional<T> result = delegate.getOptionalValue(name);
        result.ifPresent(value -> noted(name, value));
        return result;
    }

    @Override
    public <T> Optional<T> getOptionalValue(String name, Class<T> type) {
        Optional<T> result = delegate.getOptionalValue(name, type);
        result.ifPresent(value -> noted(name, value));
        return result;
    }

    @Override
    public Object get(Object key) {
        Map<String, Object> map = delegate.asMap();
        Object result = map.get(key);
        if (key != null && (result != null || map.containsKey(key))) noted(key.toString(), result);
        return result;
    }

    @Override
    public Object getOrDefault(Object key, Object defaultValue) {
        Map<String, Object> map = delegate.asMap();
        if (key != null && map.containsKey(key)) {
            Object result = map.get(key);
            noted(key.toString(), result);
            return result;
        }
        return map.getOrDefault(key, defaultValue);
    }

    // --- not reads: the delegate's -------------------------------------------------------------------

    @Override
    public boolean contains(String name) {
        return delegate.contains(name);
    }

    @Override
    public <T> boolean contains(String name, Class<T> type) {
        return delegate.contains(name, type);
    }

    @Override
    public <T> boolean contains(String name, TypeReference<T> type) {
        return delegate.contains(name, type);
    }

    @Override
    public <T> T setValue(String name, T value) {
        return delegate.setValue(name, value);
    }

    @Override
    public <T> T setValueOrBind(String name, T value) {
        return delegate.setValueOrBind(name, value);
    }

    @Override
    public <T> List<Binding<T>> getBindings(Type type) {
        return delegate.getBindings(type);
    }

    @Override
    public <T> List<Binding<T>> getAllBindings(Type type) {
        return delegate.getAllBindings(type);
    }

    @Override
    public <T> List<Binding<T>> getAllBindings(String name) {
        return delegate.getAllBindings(name);
    }

    @Override
    public int size() {
        return delegate.size();
    }

    @Override
    public boolean isEmpty() {
        return delegate.isEmpty();
    }

    @Override
    public Set<String> getNames() {
        return delegate.getNames();
    }

    @Override
    public Iterator<Binding<?>> iterator() {
        return delegate.iterator();
    }

    @Override
    public Map<String, Object> asMap() {
        return this;
    }

    @Override
    public String prettyPrint(String prefix) {
        return delegate.prettyPrint(prefix);
    }

    @Override
    public <T> void bind(Binding<T> binding) {
        delegate.bind(binding);
    }

    @Override
    public void addBindingListener(BindingListener listener) {
        delegate.addBindingListener(listener);
    }

    @Override
    public boolean removeBindingListener(BindingListener listener) {
        return delegate.removeBindingListener(listener);
    }

    @Override
    public Bindings getCurrentBindings() {
        return delegate.getCurrentBindings();
    }

    @Override
    public NamedScope getCurrentScope() {
        return delegate.getCurrentScope();
    }

    @Override
    public NamedScope getParentScope() {
        return delegate.getParentScope();
    }

    @Override
    public NamedScope getRootScope() {
        return delegate.getRootScope();
    }

    @Override
    public NamedScope getGlobalScope() {
        return delegate.getGlobalScope();
    }

    @Override
    public NamedScope addScope() {
        return delegate.addScope();
    }

    @Override
    public NamedScope addScope(String name) {
        return delegate.addScope(name);
    }

    @Override
    public NamedScope addScope(String name, Bindings bindings) {
        return delegate.addScope(name, bindings);
    }

    @Override
    public NamedScope getScope(String name) {
        return delegate.getScope(name);
    }

    @Override
    public Bindings getScopeBindings(String name) {
        return delegate.getScopeBindings(name);
    }

    @Override
    public boolean containsScope(String name) {
        return delegate.containsScope(name);
    }

    @Override
    public String getScopeName(Bindings bindings) {
        return delegate.getScopeName(bindings);
    }

    @Override
    public NamedScope removeScope() {
        return delegate.removeScope();
    }

    @Override
    public NamedScope removeScope(String name) {
        return delegate.removeScope(name);
    }

    @Override
    public NamedScope removeScope(Bindings target) {
        return delegate.removeScope(target);
    }

    @Override
    public void removeScope(NamedScope scope) {
        delegate.removeScope(scope);
    }

    @Override
    public int getScopeSize() {
        return delegate.getScopeSize();
    }

    @Override
    public int uniqueSize() {
        return delegate.uniqueSize();
    }

    @Override
    public ScopedBindings fork() {
        return delegate.fork();
    }

    // --- the Map it also is: the delegate's map -------------------------------------------------------

    @Override
    public boolean containsKey(Object key) {
        return delegate.asMap().containsKey(key);
    }

    @Override
    public boolean containsValue(Object value) {
        return delegate.asMap().containsValue(value);
    }

    @Override
    public Object put(String key, Object value) {
        return delegate.asMap().put(key, value);
    }

    @Override
    public Object remove(Object key) {
        return delegate.asMap().remove(key);
    }

    @Override
    public void putAll(Map<? extends String, ?> m) {
        delegate.asMap().putAll(m);
    }

    @Override
    public void clear() {
        delegate.asMap().clear();
    }

    @Override
    public Set<String> keySet() {
        return delegate.asMap().keySet();
    }

    @Override
    public Collection<Object> values() {
        return delegate.asMap().values();
    }

    @Override
    public Set<Entry<String, Object>> entrySet() {
        return delegate.asMap().entrySet();
    }

    @Override
    public String toString() {
        return "ReadRecordingBindings(" + delegate + ")";
    }
}
