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
package org.rulii.ruleset;

import org.rulii.bind.ReservedBindings;
import org.rulii.bind.match.MatchByTypeMatchingStrategy;
import org.rulii.context.RuleContext;
import org.rulii.lib.spring.core.NestedExceptionUtils;
import org.rulii.lib.spring.util.Assert;
import org.rulii.model.InputParameter;
import org.rulii.model.ResultType;
import org.rulii.model.SourceDefinition;
import org.rulii.model.UnrulyException;
import org.rulii.model.action.Action;
import org.rulii.model.condition.Condition;
import org.rulii.model.function.Function;
import org.rulii.model.function.Functions;
import org.rulii.rule.Rule;
import org.rulii.rule.RuleDefinition;
import org.rulii.util.RuleUtils;
import org.rulii.validation.RuleViolations;
import org.rulii.validation.ValidationException;
import org.rulii.validation.ValidationRule;

import java.lang.reflect.Type;
import java.util.*;

/**
 * A builder class to construct RuleSets with customizable preconditions, stop conditions, initializers,
 * finalizers, and result extractors.
 *
 * @author Max Arulananthan
 * @since 1.0
 *
 */
public class RuleSetBuilder {

    private String name;
    private String description = null;
    private String category = null;
    private final List<String> tags = new ArrayList<>();
    private final Set<InputParameter<?>> inputParameters = new LinkedHashSet<>();
    private Condition preCondition = null;
    private Condition stopCondition = null;
    private Action initializer = null;
    private Action finalizer = null;
    private Function<?> resultExtractor = (RuleContext ruleContext) -> ruleContext.getBindings().getValue(ReservedBindings.RULE_SET_STATUS.getName());
    private Function<?> errorHandler = Functions.function((RuleContext ruleContext, RuleSet<?> ruleSet, RuleSetExecutionStatus ruleSetStatus, Exception ex) ->  {
        Throwable rootCause = NestedExceptionUtils.getRootCause(ex);

        // Check if we got an expected ValidationException then rethrow it
        if (rootCause instanceof ValidationException) {
            throw (ValidationException) rootCause;
        } else {
            ruleContext.getTracer().fireOnRuleSetError(ruleSet, ruleSetStatus, ex);
            throw new UnrulyException("Error trying to run RuleSet [" + ruleSet.getName() + "]", ex);
        }
    });
    private final LinkedList<Rule> ruleSetItems = new LinkedList<>();
    private boolean validating = false;
    private SourceDefinition source;
    // The result type the author stated; null until stated.
    private Type resultType = null;
    // True while the result extractor above is still the engine's own (returns the RuleSetExecutionStatus).
    private boolean defaultExtractor = true;
    // True while the error handler above is still the engine's own.
    private boolean defaultErrorHandler = true;

    /**
     * Constructs a new RuleSetBuilder instance with the provided name.
     *
     * @param name the name of the RuleSetBuilder
     */
    RuleSetBuilder(String name) {
        super();
        name(name);
    }

    /**
     * Initializes a new RuleSetBuilder instance with the provided name and description.
     *
     * @param name        the name of the RuleSetBuilder
     * @param description the description of the RuleSetBuilder
     */
    RuleSetBuilder(String name, String description) {
        super();
        name(name);
        description(description);
    }

    /**
     * Constructs a RuleSetBuilder with the provided RuleSet, initializing the builder with the information from the given rules:
     * name, description, category, tags, input parameters, hooks, result extractor and type, error handler and rules.
     * The source is where the copy is built. A validating rule set's copy still validates (its finalizer carries the
     * check) but its definition does not report {@code validating}.
     *
     * @param rules the RuleSet containing rules to be used for initialization. Must not be null.
     */
    RuleSetBuilder(RuleSet<?> rules) {
        super();
        Assert.notNull(rules, "rules cannot be null.");
        name(rules.getName());
        description(rules.getDescription());
        category(rules.getDefinition().getCategory());
        tags(rules.getDefinition().getTags());
        this.inputParameters.addAll(rules.getInputParameters());
        if (rules.getPreCondition() != null) preCondition(rules.getPreCondition());
        if (rules.getStopCondition() != null) stopCondition(rules.getStopCondition());
        if (rules.getInitializer() != null) initializer(rules.getInitializer());
        if (rules.getFinalizer() != null) finalizer(rules.getFinalizer());
        resultExtractor(rules.getResultExtractor());
        copyResultType(rules.getDefinition().getResolvedResultType());
        if (rules.getErrorHandler() != null) errorHandler(rules.getErrorHandler());
        this.rules(rules.getRules());
    }

    /**
     * Carries a declared or default result type over from a copied rule set, so that the copy resolves to the
     * same type as the original. A derived or unknown type is left to derive again from the copied extractor.
     */
    private void copyResultType(ResultType original) {
        if (original == null) return;

        if (original.getOrigin() == ResultType.Origin.DECLARED || original.getOrigin() == ResultType.Origin.DEFAULT) {
            resultType(original.getType());
        }
    }

    /**
     * Sets the name of the RuleSetBuilder.
     *
     * @param name the name to set for the RuleSetBuilder
     * @return this RuleSetBuilder instance for method chaining
     */
    public RuleSetBuilder name(String name) {
        Assert.isTrue(RuleUtils.isValidName(name), "RuleSet name [" + name + "] not valid. It must conform to ["
                + RuleUtils.NAME_REGEX + "]");
        this.name = name;
        return this;
    }

    /**
     * Sets the description for the RuleSetBuilder.
     *
     * @param description the description to be set for the RuleSetBuilder
     * @return this RuleSetBuilder instance for method chaining
     */
    public RuleSetBuilder description(String description) {
        this.description = description;
        return this;
    }

    /**
     * The business category the rule set belongs to, such as {@code "Pricing"} or
     * {@code "Pricing/Discounts"} ({@code /} separates the levels). At most one; blank means none.
     *
     * @param category the category.
     * @return this RuleSetBuilder instance for method chaining
     * @since 2.1
     */
    public RuleSetBuilder category(String category) {
        this.category = category;
        return this;
    }

    /**
     * Tags saying what the rule set is about, added to any given before. Blanks are dropped and
     * duplicates kept once.
     *
     * @param tags the tags.
     * @return this RuleSetBuilder instance for method chaining
     * @since 2.1
     */
    public RuleSetBuilder tags(String... tags) {
        if (tags != null) this.tags.addAll(Arrays.asList(tags));
        return this;
    }

    /**
     * Tags saying what the rule set is about, added to any given before.
     *
     * @param tags the tags; may be null.
     * @return this RuleSetBuilder instance for method chaining
     * @since 2.1
     */
    public RuleSetBuilder tags(Collection<String> tags) {
        if (tags != null) this.tags.addAll(tags);
        return this;
    }

    /** @since 2.1 */
    public String getCategory() {
        return category;
    }

    /** @since 2.1 */
    public List<String> getTags() {
        return Collections.unmodifiableList(tags);
    }

    /**
     * Where the rule set is declared, when the caller knows better than a stack walk: an XML
     * file and line, for example. Without it, the code that called {@link #build()} is recorded.
     *
     * @param source the source; must not be null.
     * @return this RuleSetBuilder instance for method chaining
     * @since 2.1
     */
    public RuleSetBuilder source(SourceDefinition source) {
        Assert.notNull(source, "source cannot be null.");
        this.source = source;
        return this;
    }

    /**
     * Adds a parameter to the RuleSetBuilder for defining input parameters.
     *
     * @param name the name of the parameter. Must not be empty or null.
     * @param type the Class representing the type of the parameter. Must not be null.
     * @param required specifies if the parameter is required or optional.
     * @return this RuleSetBuilder instance for method chaining.
     */
    public <T> RuleSetBuilder param(String name, Class<T> type, boolean required) {
        Assert.hasText(name, "name cannot be empty/null.");
        Assert.notNull(type, "type cannot be null.");
        this.inputParameters.add(new InputParameter<>(name, type, required, null));
        return this;
    }

    /**
     * Adds a parameter to the RuleSetBuilder for defining input parameters.
     *
     * @param name the name of the parameter. Must not be empty or null.
     * @param type the Class representing the type of the parameter. Must not be null.
     * @return this RuleSetBuilder instance for method chaining.
     */
    public <T> RuleSetBuilder param(String name, Class<T> type) {
        return param(name, type, true);
    }

    /**
     * Adds a parameter to the RuleSetBuilder for defining input parameters.
     *
     * @param <T> the generic type for the parameter value
     * @param name the name of the parameter. Must not be empty or null.
     * @param type the Class representing the type of the parameter. Must not be null.
     * @param defaultValue the default value for the parameter.
     * @return this RuleSetBuilder instance for method chaining
     */
    public <T> RuleSetBuilder param(String name, Class<T> type, Function<T> defaultValue) {
        Assert.hasText(name, "name cannot be empty/null.");
        Assert.notNull(type, "type cannot be null.");
        this.inputParameters.add(new InputParameter<>(name, type, false, defaultValue));
        return this;
    }

    /**
     * Adds a described parameter.
     *
     * @param name        the name of the parameter. Must not be empty or null.
     * @param type        the Class representing the type of the parameter. Must not be null.
     * @param required    specifies if the parameter is required or optional.
     * @param description what the parameter is for; may be null.
     * @return this RuleSetBuilder instance for method chaining.
     * @since 2.1
     */
    public <T> RuleSetBuilder param(String name, Class<T> type, boolean required, String description) {
        Assert.hasText(name, "name cannot be empty/null.");
        Assert.notNull(type, "type cannot be null.");
        this.inputParameters.add(new InputParameter<>(name, type, required, null, description));
        return this;
    }

    /**
     * Adds a described optional parameter with a default value.
     *
     * @param <T>          the generic type for the parameter value
     * @param name         the name of the parameter. Must not be empty or null.
     * @param type         the Class representing the type of the parameter. Must not be null.
     * @param defaultValue the default value for the parameter. Must not be null.
     * @param description  what the parameter is for; may be null.
     * @return this RuleSetBuilder instance for method chaining
     * @since 2.1
     */
    public <T> RuleSetBuilder param(String name, Class<T> type, Function<T> defaultValue, String description) {
        Assert.hasText(name, "name cannot be empty/null.");
        Assert.notNull(type, "type cannot be null.");
        Assert.notNull(defaultValue, "defaultValue cannot be null.");
        this.inputParameters.add(new InputParameter<>(name, type, false, defaultValue, description));
        return this;
    }

    /**
     * PreCondition(Optional) Condition to be met before the execution of the RuleSet.
     *
     * @param preCondition pre-check before execution of the RuleSet.
     * @return this for fluency.
     */
    public RuleSetBuilder preCondition(Condition preCondition) {
        Assert.notNull(preCondition, "preCondition cannot be null.");
        this.preCondition = preCondition;
        return this;
    }

    /**
     * Condition that determines when execution should stop.
     *
     * @param condition stopping condition.
     * @return this for fluency.
     */
    public RuleSetBuilder stopCondition(Condition condition) {
        Assert.notNull(condition, "stopCondition cannot be null.");
        this.stopCondition = condition;
        return this;
    }

    /**
     * PreAction(Optional) Action to be executed before the execution of the RuleSet.
     *
     * @param initializer action before execution of the RuleSet.
     * @return this for fluency.
     */
    public RuleSetBuilder initializer(Action initializer) {
        Assert.notNull(initializer, "initializer cannot be null.");
        this.initializer = initializer;
        return this;
    }

    /**
     * PostAction(Optional) Action to be executed after the execution of the RuleSet.
     *
     * @param finalizer post-action before execution of the RuleSet.
     * @return this for fluency.
     */
    public RuleSetBuilder finalizer(Action finalizer) {
        Assert.notNull(finalizer, "finalizer cannot be null.");
        this.finalizer = finalizer;
        return this;
    }

    /**
     * Sets the result extractor function for the RuleSetBuilder. The result type is derived from the
     * extractor's declared return type (see {@link ResultType}); a type stated with {@link #resultType(Type)}
     * or {@link #resultExtractor(Class, Function)} is kept.
     *
     * @param resultExtractor the function used to extract results
     * @return this RuleSetBuilder instance for method chaining
     */
    public RuleSetBuilder resultExtractor(Function<?> resultExtractor) {
        Assert.notNull(resultExtractor, "resultExtractor cannot be null.");
        this.resultExtractor = resultExtractor;
        this.defaultExtractor = false;
        return this;
    }

    /**
     * Sets the result extractor and states the result type, for when the extractor's declared return type
     * is not specific enough (a script, or a generic lambda).
     *
     * @param type            the result type recorded in the {@link RuleSetDefinition}; must not be null.
     * @param resultExtractor the function used to extract results; must not be null.
     * @param <T>             the result type.
     * @return this RuleSetBuilder instance for method chaining
     * @since 2.2
     */
    public <T> RuleSetBuilder resultExtractor(Class<T> type, Function<T> resultExtractor) {
        resultType(type);
        return resultExtractor(resultExtractor);
    }

    /**
     * States the result type on its own: with the default result extractor (which returns the
     * {@link RuleSetExecutionStatus}) or with an extractor given separately. The type is a declaration,
     * recorded in the definition; the engine does not convert the result to it. At {@link #build()} an
     * extractor or error handler whose declared return type contradicts it fails with an
     * {@link UnrulyException}.
     *
     * @param type the result type; must not be null. A {@link Class}, or a parameterized type.
     * @return this RuleSetBuilder instance for method chaining
     * @since 2.2
     */
    public RuleSetBuilder resultType(Type type) {
        Assert.notNull(type, "type cannot be null.");
        this.resultType = type;
        return this;
    }

    public RuleSetBuilder errorHandler(Function<?> errorHandler) {
        Assert.notNull(errorHandler, "errorHandler cannot be null.");
        this.errorHandler = errorHandler;
        this.defaultErrorHandler = false;
        return this;
    }

    /**
     * Adds a rule to the RuleSetBuilder.
     *
     * @param rule the rule to be added to the RuleSetBuilder. Must not be null.
     * @return this RuleSetBuilder instance for method chaining.
     */
    public RuleSetBuilder rule(Rule rule) {
        Assert.notNull(rule, "rule cannot be null");
        this.ruleSetItems.add(rule);
        return this;
    }

    /**
     * Adds a rule at the specified index in the RuleSetBuilder.
     *
     * @param index the index at which the rule should be added. Must be >= 0.
     * @param rule the rule to be added to the RuleSetBuilder. Must not be null.
     * @return this RuleSetBuilder instance for method chaining.
     */
    public RuleSetBuilder rule(int index, Rule rule) {
        Assert.notNull(rule, "rule cannot be null");
        Assert.isTrue(index >= 0, "index must be >= 0");
        this.ruleSetItems.add(index, rule);
        return this;
    }

    /**
     * Sets the rules for this RuleSetBuilder.
     *
     * @param rules the array of rules to set for this RuleSetBuilder. Must not be null.
     * @return this RuleSetBuilder instance for method chaining
     */
    public RuleSetBuilder rules(Rule...rules) {
        Assert.notNullArray(rules, "rules cannot be null.");
        Arrays
                .stream(rules)
                .filter(Objects::nonNull)
                .forEach(this::rule);
        return this;
    }

    /**
     * Sets the rules for this RuleSetBuilder.
     *
     * @param rules the collection of rules to be set for this RuleSetBuilder. Must not be null.
     * @return this RuleSetBuilder instance for method chaining
     */
    public RuleSetBuilder rules(Collection<Rule> rules) {
        Assert.notNull(rules, "rules cannot be null.");
        rules
                .stream()
                .filter(Objects::nonNull)
                .forEach(this::rule);
        return this;
    }

    /**
     * Sets the rules at the specified index in the RuleSetBuilder.
     *
     * @param index the index at which the rules should be added. Must be >= 0.
     * @param rules the array of rules to be added to the RuleSetBuilder. Must not be null.
     * @return this RuleSetBuilder instance for method chaining
     */
    public RuleSetBuilder rules(int index, Rule...rules) {
        Assert.notNullArray(rules, "rules cannot be null.");

        for (int i = rules.length - 1; i >= 0; i--) {
            rule(index, rules[i]);
        }

        return this;
    }

    /**
     * Adds a validation rule to the RuleSetBuilder.
     *
     * @param rule the validation rule to be added
     * @return the RuleSetBuilder instance with the added validation rule
     */
    public RuleSetBuilder rule(ValidationRule rule) {
        return rule(Rule.builder().build(rule));
    }

    /**
     * Adds a validation rule at the specified index in the RuleSetBuilder.
     *
     * @param index the index at which the rule should be added. Must be >= 0.
     * @param rule the validation rule to be added. Must not be null.
     * @return the RuleSetBuilder instance with the added validation rule at the specified index
     */
    public RuleSetBuilder rule(int index, ValidationRule rule) {
        return rule(index, Rule.builder().build(rule));
    }

    /**
     * Adds an error container and sets up a ValidationException throw action if errors are present.
     *
     * @return this RuleSetBuilder instance for method chaining
     */
    public RuleSetBuilder validating() {
        // Make ruleViolations are defined
        param("ruleViolations", RuleViolations.class, Functions.function(() -> new RuleViolations()));
        this.validating = true;
        return this;
    }

    /**
     * Computes the finalizer that will actually run: if validating() was called, the violation-checking
     * action is appended (via andThen) to whatever finalizer is set, regardless of call order.
     *
     * @return the effective finalizer for this builder.
     */
    private Action getEffectiveFinalizer() {
        if (!validating) return finalizer;

        // Throw a ValidationException if there are any errors during the run.
        Action validationCheck = Action.builder().with((RuleViolations ruleViolations) -> {
                    if (ruleViolations.hasSevereErrors()) throw new ValidationException("RuleSet [" + getName()
                            + "] validation rules have failed. " + System.lineSeparator() + ruleViolations, ruleViolations);
                }).param(0).matchUsing(MatchByTypeMatchingStrategy.class).build()
                .build();

        return finalizer != null ? finalizer.andThen(validationCheck) : validationCheck;
    }
    /**
     * Returns the size of the RuleSetItems.
     *
     * @return the size of the RuleSetItems
     */
    public int size() {
        return ruleSetItems.size();
    }

    /**
     * Retrieves the list of rules associated with this RuleSetBuilder.
     *
     * @return LinkedList of Rule objects representing the rules in this RuleSetBuilder
     */
    public List<Rule> getRules() {
        return Collections.unmodifiableList(ruleSetItems);
    }

    /**
     * Retrieves the rule at the specified index from the RuleSetItems.
     *
     * @param index the index of the rule to retrieve. Must be >= 0.
     * @return the Rule object at the specified index.
     */
    public Rule getRule(int index) {
        return ruleSetItems.get(index);
    }

    /**
     * Removes the RuleSetItem at the specified index.
     *
     * @param index the index of the RuleSetItem to be removed. Must be >= 0.
     * @return this RuleSetBuilder instance for method chaining
     */
    public RuleSetBuilder remove(int index) {
        this.ruleSetItems.remove(index);
        return this;
    }

    /**
     * Removes the specified Rule from the RuleSetBuilder.
     *
     * @param rule the rule to be removed from the RuleSetBuilder
     * @return this RuleSetBuilder instance for method chaining
     */
    public RuleSetBuilder remove(Rule rule) {
        this.ruleSetItems.remove(rule);
        return this;
    }

    /**
     * Builds a RuleSetDefinition based on the rules provided in the RuleSetBuilder instance.
     *
     * @return a RuleSetDefinition object containing the name, description, source definition, pre-condition,
     * stop condition, and an array of rule definitions for the rules in the RuleSetBuilder.
     */
    protected RuleSetDefinition buildRuleSetDefinition() {
        List<RuleDefinition> definitions = new ArrayList<>(getRules().size());

        getRules().forEach(r -> {
            definitions.add(r.getDefinition());
        });

        return new RuleSetDefinition(getName(), getDescription(), category, tags, source != null ? source : SourceDefinition.build(),
                getInputParameters(),
                getInitializer() != null ? getInitializer().getDefinition() : null,
                getPreCondition() != null ? getPreCondition().getDefinition() : null,
                getStopCondition() != null ? getStopCondition().getDefinition() : null,
                getEffectiveFinalizer() != null ? getEffectiveFinalizer().getDefinition() : null,
                getResultExtractor() != null ? getResultExtractor().getDefinition() : null,
                getErrorHandler() != null ? getErrorHandler().getDefinition() : null,
                definitions, validating, resolveResultType());
    }

    /**
     * The result type recorded in the definition: the stated type, else the engine's own default extractor's
     * {@link RuleSetExecutionStatus}, else what the extractor declares, else unknown. A stated type is checked
     * against the extractor and a user-given error handler (both produce the result) when their declared
     * return types are concrete.
     *
     * @return the resolved result type; never null.
     * @throws UnrulyException when a stated type contradicts the extractor or the error handler.
     */
    protected ResultType resolveResultType() {
        if (resultType == null) {
            return defaultExtractor ? ResultType.byDefault(RuleSetExecutionStatus.class) : ResultType.resolve(null, resultExtractor);
        }

        ResultType declared = ResultType.declared(resultType);
        checkProduces(declared, resultExtractor, "result extractor");
        if (!defaultErrorHandler) checkProduces(declared, errorHandler, "error handler");

        return declared;
    }

    private void checkProduces(ResultType declared, Function<?> producer, String role) {
        Type actual = ResultType.concreteReturnType(producer);

        if (actual != null && !declared.accepts(actual)) {
            throw new UnrulyException("RuleSet [" + getName() + "] declares result type [" + ResultType.simpleName(resultType)
                    + "] but its " + role + " returns [" + ResultType.simpleName(actual)
                    + "]; declare the type the " + role + " returns, or change the " + role + ".");
        }
    }

    /**
     * Builds and returns a RuleSet instance based on the current configuration of the RuleSetBuilder.
     *
     * @return a RuleSet instance constructed with the defined RuleSetDefinition, pre-condition, stop-condition,
     *         initializer, finalizer, result-extractor, and list of rules.
     */
    @SuppressWarnings("unchecked")
    public <T> RuleSet<T> build() {
        return new RulingFamily<>(buildRuleSetDefinition(), getInputParameters(), getPreCondition(), getStopCondition(),
                getInitializer(), getEffectiveFinalizer(), (Function<T>) getResultExtractor(), (Function<T>) getErrorHandler(),
                Collections.unmodifiableList(getRules()));
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public List<InputParameter<?>> getInputParameters() {
        return inputParameters.stream().toList();
    }

    public Condition getPreCondition() {
        return preCondition;
    }

    public Condition getStopCondition() {
        return stopCondition;
    }

    public Action getInitializer() {
        return initializer;
    }

    public Action getFinalizer() {
        return finalizer;
    }

    public Function<?> getResultExtractor() {
        return resultExtractor;
    }

    public Function<?> getErrorHandler() {
        return errorHandler;
    }

    /**
     * The result type the author stated.
     *
     * @return the stated type, or null when none was stated (the definition then derives it).
     * @since 2.2
     */
    public Type getResultType() {
        return resultType;
    }

    @Override
    public String toString() {
        return "RuleSetBuilder{" +
                "name='" + name + '\'' +
                ", description='" + description + '\'' +
                ", inputParameters=" + inputParameters +
                ", preCondition=" + preCondition +
                ", stopCondition=" + stopCondition +
                ", initializer=" + initializer +
                ", finalizer=" + finalizer +
                ", resultExtractor=" + resultExtractor +
                ", resultType=" + resultType +
                ", ruleSetItems=" + ruleSetItems +
                '}';
    }
}
