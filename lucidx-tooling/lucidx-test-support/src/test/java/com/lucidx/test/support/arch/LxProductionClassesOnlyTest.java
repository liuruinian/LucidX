package com.lucidx.test.support.arch;

import com.tngtech.archunit.core.importer.Location;
import org.junit.jupiter.api.Test;

import java.net.URI;

import static org.assertj.core.api.Assertions.assertThat;

class LxProductionClassesOnlyTest {
    private final LxProductionClassesOnly option = new LxProductionClassesOnly();

    @Test
    void regularAndIsolatedMavenTestOutputsShouldBeExcluded() {
        assertThat(option.includes(location("target/test-classes/Fixture.class"))).isFalse();
        assertThat(option.includes(location("target/a1-verify/test-classes/Fixture.class"))).isFalse();
        assertThat(option.includes(location("target/ci/test-classes/Fixture.class"))).isFalse();
    }

    @Test
    void productionOutputsShouldRemainIncluded() {
        assertThat(option.includes(location("target/classes/Production.class"))).isTrue();
        assertThat(option.includes(location("target/a1-verify/classes/Production.class"))).isTrue();
    }

    private Location location(String path) {
        return Location.of(URI.create("file:///project/" + path));
    }
}
