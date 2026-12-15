package demo.invoices.domain.validation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Kombinatory bez domeny: kontekst to lista, do której reguły zapisują, że się uruchomiły. */
class BoundValidatorTest {

    private static BoundValidator<List<String>, Integer> passes(String name) {
        return new BoundValidator<>() {
            @Override
            public Integer validate(List<String> calls, Integer value) {
                calls.add(name);
                return value + 1;
            }
        };
    }

    private static BoundValidator<List<String>, Integer> rejects(String name) {
        return new BoundValidator<>() {
            @Override
            public Integer validate(List<String> calls, Integer value) {
                calls.add(name);
                throw new ValidationException(name + " odrzuca");
            }
        };
    }

    @Test
    void bindRemembersTheContext() {
        var calls = new ArrayList<String>();

        var validator = passes("a").bind(calls);

        assertThat(validator.validate(1)).isEqualTo(2);
        assertThat(calls).containsExactly("a");
    }

    @Test
    void andRunsTheRulesInOrderAndPassesTheResultOn() {
        var calls = new ArrayList<String>();

        var result = passes("a").and(passes("b")).and(passes("c")).bind(calls).validate(0);

        assertThat(calls).containsExactly("a", "b", "c");
        assertThat(result).isEqualTo(3);
    }

    @Test
    void andStopsAtTheFirstRejection() {
        var calls = new ArrayList<String>();

        assertThatThrownBy(() -> passes("a").and(rejects("b")).and(passes("c")).bind(calls).validate(0))
                .isInstanceOf(ValidationException.class)
                .hasMessage("b odrzuca");
        assertThat(calls).containsExactly("a", "b");
    }

    @Test
    void orSkipsTheRightRuleWhenTheLeftPasses() {
        var calls = new ArrayList<String>();

        passes("a").or(passes("b")).bind(calls).validate(0);

        assertThat(calls).containsExactly("a");
    }

    @Test
    void orLetsTheRightRuleDecideWhenTheLeftRejects() {
        var calls = new ArrayList<String>();

        assertThat(rejects("a").or(passes("b")).bind(calls).validate(0)).isEqualTo(1);
        assertThatThrownBy(() -> rejects("a").or(rejects("b")).bind(new ArrayList<>()).validate(0))
                .hasMessage("b odrzuca");
    }

    @Test
    void orDoesNotSwallowOtherExceptions() {
        var broken = new BoundValidator<List<String>, Integer>() {
            @Override
            public Integer validate(List<String> calls, Integer value) {
                throw new IllegalStateException("błąd programu");
            }
        };

        assertThatThrownBy(() -> broken.or(passes("b")).bind(new ArrayList<>()).validate(0))
                .isInstanceOf(IllegalStateException.class);
    }
}
