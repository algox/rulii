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
package org.rulii.validation;

import org.rulii.lib.spring.util.Assert;
import org.rulii.model.SourceDefinition;
import org.rulii.model.function.Function;
import org.rulii.rule.ClassBasedRuleBuilder;
import org.rulii.rule.Rule;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Abstract base builder for {@link ValueValidationRule} subclasses. Provides fluent configuration
 * of the error code, severity, error message, and value name, and delegates rule creation to the
 * concrete subclass via {@link #createValueValidationRule()}. Use {@link #build()} to produce the
 * configured {@link org.rulii.rule.Rule}.
 *
 * @param <T> the concrete builder type (for fluent chaining)
 * @param <V> the concrete {@link ValueValidationRule} type produced by this builder
 * @author Max Arulananthan
 * @since 1.2
 */
public abstract class ValueValidationRuleBuilder<T extends ValueValidationRuleBuilder<T, V>, V extends ValueValidationRule> {

    public static final String DEFAULT_VALUE_NAME = "value";

    private String name;
    private String description;
    private String category;
    private final List<String> tags = new ArrayList<>();
    private final Function<?> valueFunction;
    private String errorCode;
    private Severity severity = Severity.ERROR;
    private String errorMessage;
    private String valueName;
    private boolean failOnNull = true;
    private SourceDefinition source;
    private final Map<String, Object> parameters = new LinkedHashMap<>();

    /**
     * Creates a new builder configured with the given value function.
     * If {@code valueFunction} is a {@link BindingFunction}, the binding name is automatically
     * extracted and used as the value name in rule violations.
     *
     * @param valueFunction the function that supplies the value to be validated; must not be null
     */
    protected ValueValidationRuleBuilder(Function<?> valueFunction) {
        super();
        Assert.notNull(valueFunction, "valueFunction cannot be null.");
        this.valueFunction = valueFunction instanceof BindingFunction ? ((BindingFunction<?>) valueFunction).getTargetFunction() : valueFunction;
        this.valueName = valueFunction instanceof BindingFunction ? ((BindingFunction<?>) valueFunction).getBindingName() : DEFAULT_VALUE_NAME;
    }

    @SuppressWarnings("unchecked")
    public T name(String name) {
        this.name = name;
        return (T) this;
    }

    @SuppressWarnings("unchecked")
    public T description(String description) {
        this.description = description;
        return (T) this;
    }

    /**
     * The business category the rule belongs to ({@code /} separates the levels). At most one; blank means none.
     *
     * @param category the category.
     * @return this builder.
     * @since 2.1
     */
    @SuppressWarnings("unchecked")
    public T category(String category) {
        this.category = category;
        return (T) this;
    }

    /**
     * Tags saying what the rule is about, added to any given before.
     *
     * @param tags the tags.
     * @return this builder.
     * @since 2.1
     */
    @SuppressWarnings("unchecked")
    public T tags(String... tags) {
        if (tags != null) this.tags.addAll(Arrays.asList(tags));
        return (T) this;
    }

    /**
     * Tags saying what the rule is about, added to any given before.
     *
     * @param tags the tags; may be null.
     * @return this builder.
     * @since 2.4
     */
    @SuppressWarnings("unchecked")
    public T tags(Collection<String> tags) {
        if (tags != null) this.tags.addAll(tags);
        return (T) this;
    }

    /**
     * Sets the error code used in rule violations.
     *
     * @param errorCode the error code string; overrides the rule's default error code
     * @return this builder for fluent chaining
     */
    @SuppressWarnings("unchecked")
    public T errorCode(String errorCode) {
        Assert.hasText(errorCode, "errorCode cannot be null or empty.");
        this.errorCode = errorCode;
        return (T) this;
    }

    /**
     * Sets the severity of the rule violation.
     *
     * @param severity the violation severity; must not be null
     * @return this builder for fluent chaining
     */
    @SuppressWarnings("unchecked")
    public T severity(Severity severity) {
        Assert.notNull(severity, "severity cannot be null.");
        this.severity = severity;
        return (T) this;
    }

    /**
     * Sets a custom error message for rule violations, overriding the default message.
     *
     * @param errorMessage the custom error message
     * @return this builder for fluent chaining
     */
    @SuppressWarnings("unchecked")
    public T message(String errorMessage) {
        Assert.hasText(errorMessage, "errorMessage cannot be null or empty.");
        this.errorMessage = errorMessage;
        return (T) this;
    }

    /**
     * Sets the value name used as the parameter key in rule violations.
     *
     * @param valueName the parameter key name; defaults to the binding name or {@code "value"}
     * @return this builder for fluent chaining
     */
    @SuppressWarnings("unchecked")
    public T valueName(String valueName) {
        Assert.hasText(valueName, "valueName cannot be null or empty.");
        this.valueName = valueName;
        return (T) this;
    }

    /**
     * Sets the null handling behavior of the rule. When {@code true} (default) a null value is
     * passed on to the rule condition (and typically fails validation); when {@code false} a
     * null value fails the rule's precondition and the rule is skipped.
     *
     * @param failOnNull true to fail on null values (default); false to skip the rule on null values
     * @return this builder for fluent chaining
     */
    @SuppressWarnings("unchecked")
    public T failOnNull(boolean failOnNull) {
        this.failOnNull = failOnNull;
        return (T) this;
    }

    /**
     * Where the rule is declared, when the caller knows better than a stack walk: an XML
     * file and line, for example. Without it, the code that called {@link #build()} is recorded.
     *
     * @param source the source; must not be null
     * @return this builder for fluent chaining
     * @since 2.1
     */
    @SuppressWarnings("unchecked")
    public T source(SourceDefinition source) {
        Assert.notNull(source, "source cannot be null.");
        this.source = source;
        return (T) this;
    }

    /**
     * A parameter every violation of the rule reports beside the validated value and the rule's own
     * parameters, for the message template to refer to: the bound of a constraint under the name the
     * constraint gives it, say. The validated value stays the first parameter and wins on a shared name;
     * the rule's own parameters, reported after these, win too.
     *
     * @param name the parameter name; must not be empty
     * @param value the parameter value; may be null
     * @return this builder for fluent chaining
     * @since 2.2
     */
    @SuppressWarnings("unchecked")
    public T param(String name, Object value) {
        Assert.hasText(name, "name cannot be null or empty.");
        this.parameters.put(name, value);
        return (T) this;
    }

    /**
     * Parameters every violation of the rule reports, added to any given before; see {@link #param}.
     *
     * @param parameters the parameters by name; must not be null
     * @return this builder for fluent chaining
     * @since 2.2
     */
    @SuppressWarnings("unchecked")
    public T params(Map<String, ?> parameters) {
        Assert.notNull(parameters, "parameters cannot be null.");
        this.parameters.putAll(parameters);
        return (T) this;
    }

    protected String getErrorCode() {
        return errorCode;
    }

    protected Severity getSeverity() {
        return severity;
    }

    protected String getErrorMessage() {
        return errorMessage;
    }

    protected Function<?> getValueFunction() {
        return valueFunction;
    }

    public String getValueName() {
        return valueName;
    }

    protected boolean isFailOnNull() {
        return failOnNull;
    }

    /**
     * Creates the concrete {@link ValueValidationRule} instance configured by this builder.
     * Subclasses must implement this method to instantiate their specific rule type.
     *
     * @return a new {@link ValueValidationRule} configured with this builder's settings
     */
    protected abstract V createValueValidationRule();

    /**
     * The description the rule gets when none is set: what it checks, naming the value, as configured so far.
     *
     * @return the description; never null.
     */
    public String describe() {
        return createValueValidationRule().describe();
    }

    /**
     * Builds and returns a {@link Rule} wrapping the configured {@link ValueValidationRule}.
     *
     * @return the fully configured {@link org.rulii.rule.Rule}
     */
    public Rule build() {
        V target = createValueValidationRule();
        target.setFailOnNull(failOnNull);
        target.setParameters(parameters);
        ClassBasedRuleBuilder<?> builder = Rule.builder().with(target);
        if (name != null) builder.name(name);
        // No description given: the rule says what it checks, naming the value.
        builder.description(description != null ? description : target.describe());
        builder.category(category);
        builder.tags(tags);
        // The rule class is one of rulii's validators, which says nothing about where the
        // rule was declared: record the caller unless a source was given.
        builder.source(source != null ? source : SourceDefinition.build());
        return builder.build();
    }
}
