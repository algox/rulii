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
package org.rulii.validation.rules.max;

import org.rulii.annotation.Description;
import org.rulii.annotation.Rule;
import org.rulii.context.RuleContext;
import org.rulii.lib.spring.util.Assert;
import org.rulii.model.function.Function;
import org.rulii.util.NumberComparator;
import org.rulii.validation.RuleViolationBuilder;
import org.rulii.validation.Severity;
import org.rulii.validation.ValidationRuleException;
import org.rulii.validation.ValueValidationRule;

import java.math.BigDecimal;
import java.util.List;

/**
 * Validation Rule to make sure the value is less the desired Max.
 *
 * @author Max Arulananthan
 * @since 1.0
 *
 */
@Rule
@Description("Value is less than the desired Max.")
public class DecimalMaxValidationRule extends ValueValidationRule {

    public static final List<Class<?>> SUPPORTED_TYPES = List.of(Number.class, CharSequence.class);

    public static final String ERROR_CODE       = "decimalMaxValidationRule.errorCode";
    public static final String DEFAULT_MESSAGE  = "Value {0} must not be greater than {1}.";

    private final BigDecimal max;
    private final boolean inclusive;

    /**
     * Creates a new builder for this validation rule.
     *
     * @param function the function that supplies the value to validate
     * @param max      the maximum allowed decimal value
     * @return a new {@link DecimalMaxValidationRuleBuilder}
     */
    public static DecimalMaxValidationRuleBuilder builder(Function<?> function, BigDecimal max) {
        return new DecimalMaxValidationRuleBuilder(function, max);
    }

    DecimalMaxValidationRule(Function<?> valueFunction, String errorCode, Severity severity,
                             String errorMessage, String valueName, BigDecimal max, boolean inclusive) {
        super(valueFunction, errorCode, severity, errorMessage, DEFAULT_MESSAGE, valueName);
        Assert.notNull(max, "max cannot be null.");
        this.max = max;
        this.inclusive = inclusive;
    }

    @Override
    protected boolean isValid(RuleContext ruleContext, Object value) {
        if (value == null) return false;

        Number number = toNumber(value);

        if (number == null) {
            if (value instanceof CharSequence) return false;
            throw new ValidationRuleException("DecimalMaxValidationRule only applies to Numbers/CharSequences."
                    + "Supplied Class [" + value.getClass() + "] value [" + value + "]");
        }

        Integer result = NumberComparator.compare(number, max);
        return result != null && (isInclusive() ? result <= 0 : result < 0);   // NaN (null) is not in range
    }

    @Override
    protected void customizeViolation(RuleContext ruleContext, RuleViolationBuilder builder) {
        builder.param("max", max).param("inclusive", inclusive);
    }

    public BigDecimal getMax() {
        return max;
    }

    public boolean isInclusive() {
        return inclusive;
    }

    @Override
    public List<Class<?>> getSupportedTypes() {
        return SUPPORTED_TYPES;
    }

    @Override
    public String describe() {
        return getValueName() + " must be " + (inclusive ? "less than or equal to " : "less than ") + max;
    }

    @Override
    public String toString() {
        return "DecimalMaxValidationRule{" +
                "max=" + max +
                ", inclusive=" + inclusive +
                '}';
    }
}
