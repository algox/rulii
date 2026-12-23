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

import org.rulii.annotation.Given;
import org.rulii.annotation.Otherwise;
import org.rulii.annotation.Param;
import org.rulii.annotation.Rule;
import org.rulii.bind.Bindings;
import org.rulii.bind.match.MatchByNameThenTypeMatchingStrategy;
import org.rulii.bind.match.ParameterMatch;
import org.rulii.context.RuleContext;
import org.rulii.lib.spring.util.Assert;
import org.rulii.model.UnrulyException;
import org.rulii.model.condition.Condition;
import org.rulii.util.RuleUtils;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The SuppliedValidationRule class represents a validation rule that can be used to perform validation based on a supplied Condition.
 * It extends the ValidationRule abstract class and implements methods for checking validity and handling failed validation cases.
 *
 * This class requires a Condition to be supplied during instantiation, and it implements the isValid method to define the validation logic.
 * In case the validation fails, the otherwise method is invoked to handle the failed validation case.
 *
 * @author Max Arulananthan
 * @since 1.0
 */
@Rule
public class SuppliedValidationRule extends ValidationRule {

    private final Condition condition;

    public SuppliedValidationRule(Condition condition, String errorCode, Severity severity, String errorMessage, String defaultMessage) {
        super(errorCode, severity, errorMessage, defaultMessage);
        Assert.notNull(condition, "condition must not be null.");
        this.condition = condition;
    }

    /**
     * The supplied condition this rule checks.
     *
     * @return the condition; never null.
     * @since 2.1
     */
    public Condition getCondition() {
        return condition;
    }

    @Given
    public boolean isValid(@Param(matchUsing = MatchByNameThenTypeMatchingStrategy.class) RuleContext ruleContext) {
        return condition.isTrue(ruleContext);
    }

    @Otherwise
    public void otherwise(@Param(matchUsing = MatchByNameThenTypeMatchingStrategy.class) RuleContext ruleContext,
                          @Param(matchUsing = MatchByNameThenTypeMatchingStrategy.class) RuleViolations ruleViolations) {
        if (ruleContext == null) throw new UnrulyException("RuleContext not defined.");
        if (ruleViolations == null) throw new UnrulyException("RuleViolations not defined. Please define org.rulii.validation.RuleViolations binding and try again.");

        List<ParameterMatch> matches = ruleContext.getParameterResolver().match(condition.getDefinition(),
                ruleContext.getBindings(), ruleContext.getMatchingStrategy(), ruleContext.getObjectFactory());
        List<Object> arguments = ruleContext.getParameterResolver().resolve(matches, condition.getDefinition(),
                ruleContext.getBindings(), ruleContext.getMatchingStrategy(), ruleContext.getConverterRegistry(),
                ruleContext.getObjectFactory());
        Map<String, Object> params = RuleUtils.convert(matches, arguments);
        RuleViolationBuilder builder = RuleViolation.builder().with(this);

        for (Map.Entry<String, Object> entry : params.entrySet()) {
            builder.param(entry.getKey(), entry.getValue());
        }

        // The message counts every parameter of the condition ({0}, {1}); the violation keeps the values checked,
        // not the engine's own objects: a script condition always takes the RuleContext.
        RuleViolation violation = builder.build(ruleContext);
        Map<String, Object> values = new LinkedHashMap<>(params);
        values.values().removeIf(SuppliedValidationRule::isEngineObject);
        ruleViolations.add(new RuleViolation(violation.getRuleName(), violation.getErrorCode(), violation.getSeverity(),
                violation.getErrorMessage(), values));
    }

    private static boolean isEngineObject(Object value) {
        return value instanceof RuleContext || value instanceof Bindings || value instanceof RuleViolations;
    }

}
