package com.studytracker.config;

import java.util.stream.Stream;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.env.MockEnvironment;

import static org.junit.jupiter.api.Assertions.assertThrows;

class DatabaseConfigTest {
    private static final String URL = "jdbc:postgresql://127.0.0.1:5432/studytracker_test";

    @ParameterizedTest
    @ValueSource(strings = {"", "dev", "dev,test", "other"})
    void rejectsUnsafeProfilesInTests(String profiles) {
        var env = new MockEnvironment();
        if (!profiles.isEmpty()) {
            env.setActiveProfiles(profiles.split(","));
        }
        assertThrows(IllegalStateException.class, () -> new DatabaseConfig().dataSource(env));
    }

    static Stream<Arguments> invalidSettings() {
        return Stream.of("spring.datasource.", "spring.flyway.").flatMap(prefix -> {
            String user = prefix.endsWith("flyway.") ? "user" : "username";
            return Stream.of(
                    Arguments.of(prefix + "url", ""),
                    Arguments.of(prefix + "url", URL.replace("_test", "")),
                    Arguments.of(prefix + "url", URL.replace("5432", "5433")),
                    Arguments.of(prefix + "url", URL.replace("127.0.0.1", "localhost")),
                    Arguments.of(prefix + "url", URL.replace("5432", "5432,127.0.0.1:5432")),
                    Arguments.of(prefix + "url", URL + "?currentSchema=public"),
                    Arguments.of(prefix + user, ""),
                    Arguments.of(prefix + user, user.equals("user") ? "studytracker_test_app" : "studytracker_test_migration"),
                    Arguments.of(prefix + "password", " "));
        });
    }

    @ParameterizedTest
    @MethodSource("invalidSettings")
    void rejectsBeforeOpeningEitherConnection(String key, String value) {
        var env = new MockEnvironment()
                .withProperty("spring.datasource.url", URL)
                .withProperty("spring.datasource.username", "studytracker_test_app")
                .withProperty("spring.datasource.password", "unused")
                .withProperty("spring.flyway.url", URL)
                .withProperty("spring.flyway.user", "studytracker_test_migration")
                .withProperty("spring.flyway.password", "unused")
                .withProperty(key, value);
        env.setActiveProfiles("test");
        assertThrows(IllegalStateException.class, () -> new DatabaseConfig().dataSource(env));
    }
}
