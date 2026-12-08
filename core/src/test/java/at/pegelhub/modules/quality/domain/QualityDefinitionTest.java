package at.pegelhub.modules.quality.domain;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class QualityDefinitionTest {

    private final UUID input = UUID.randomUUID();

    @Test
    void inputsAreDistinctAndNeverTheOutput() {
        var rules = QualityRules.NONE;

        assertThatIllegalArgumentException().isThrownBy(() -> definition(List.of(), rules, null));
        assertThatIllegalArgumentException().isThrownBy(() -> definition(List.of(input, input), rules, null));
        assertThatIllegalArgumentException().isThrownBy(() -> definition(List.of(input), rules, input));
    }

    @Test
    void aFrozenDurationMustFitIntoTheLookback() {
        var rules = new QualityRules(null, null, 1200, null);

        assertThatIllegalArgumentException().isThrownBy(() -> definition(List.of(input), rules, null))
                .withMessage("Frozen duration must be shorter than the lookback");
    }

    @Test
    void thresholdsAreFiniteAndNotNegative() {
        assertThatIllegalArgumentException().isThrownBy(() -> new QualityRules(null, Double.NaN, null, null));
        assertThatIllegalArgumentException().isThrownBy(() -> new QualityRules(null, null, null, -1.0));
        assertThatIllegalArgumentException().isThrownBy(() -> new QualityRules.Range(1, 0));
        assertThat(new QualityRules(null, 0.0, null, 0.0)).isNotNull();
    }

    @Test
    void anEvaluationIsOverdueAfterThreeIntervalsPlusTwoMinutes() {
        assertThat(definition(List.of(input), QualityRules.NONE, null).overdueAfter()).isEqualTo(Duration.ofMinutes(5));
    }

    private static QualityDefinition definition(List<UUID> inputs, QualityRules rules, UUID output) {
        return new QualityDefinition(inputs, rules, 1200, 60, output);
    }
}
