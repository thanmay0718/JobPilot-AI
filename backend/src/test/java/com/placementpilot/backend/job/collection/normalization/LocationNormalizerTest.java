package com.placementpilot.backend.job.collection.normalization;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class LocationNormalizerTest {

    @Test
    void normalizesEquivalentIndianCityNames() {
        assertThat(LocationNormalizer.canonicalCity("Bangalore")).isEqualTo("Bengaluru");
        assertThat(LocationNormalizer.canonicalCity("bangalore")).isEqualTo("Bengaluru");
        assertThat(LocationNormalizer.canonicalCity("Gurgaon")).isEqualTo("Gurugram");
        assertThat(LocationNormalizer.canonicalCity("Bombay")).isEqualTo("Mumbai");
        assertThat(LocationNormalizer.canonicalCity("Trivandrum")).isEqualTo("Thiruvananthapuram");
        assertThat(LocationNormalizer.canonicalCity("Hyderabad")).isEqualTo("Hyderabad");
        assertThat(LocationNormalizer.canonicalCity("Coimbatore")).isEqualTo("Coimbatore");
    }

    @Test
    void producesBidirectionalAliasesForQuerying() {
        assertThat(LocationNormalizer.aliasesLower("Bengaluru"))
                .containsExactlyInAnyOrder("bangalore", "bengaluru", "blr");
        assertThat(LocationNormalizer.aliasesLower("Bangalore"))
                .containsExactlyInAnyOrder("bangalore", "bengaluru", "blr");
        assertThat(LocationNormalizer.aliasesLower("Gurugram"))
                .containsExactlyInAnyOrder("gurgaon", "gurugram");
        assertThat(LocationNormalizer.aliasesLower("NCR"))
                .contains("delhi", "new delhi", "noida", "gurugram", "gurgaon");
    }
}
