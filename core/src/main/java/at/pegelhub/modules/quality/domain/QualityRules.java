package at.pegelhub.modules.quality.domain;

/**
 * The optional checks of a profile: null switches a rule off, while zero is a valid threshold.
 * Values are in the inputs' canonical unit.
 */
public record QualityRules(Range range, Double jumpThreshold, Integer frozenSeconds, Double maxDeviation) {

    public static final QualityRules NONE = new QualityRules(null, null, null, null);

    public QualityRules {
        requireThreshold(jumpThreshold);
        requireThreshold(maxDeviation);
        if (frozenSeconds != null && frozenSeconds < 1) {
            throw new IllegalArgumentException("Frozen duration must be positive");
        }
    }

    public record Range(double min, double max) {

        public Range {
            if (!Double.isFinite(min) || !Double.isFinite(max) || min > max) {
                throw new IllegalArgumentException("Range must be finite and ordered");
            }
        }
    }

    private static void requireThreshold(Double value) {
        if (value != null && (!Double.isFinite(value) || value < 0)) {
            throw new IllegalArgumentException("Threshold must be finite and not negative");
        }
    }
}
