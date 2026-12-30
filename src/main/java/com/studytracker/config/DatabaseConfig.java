package com.studytracker.config;

import java.sql.SQLException;
import java.util.Map;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.flywaydb.core.Flyway;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

@Configuration(proxyBeanMethods = false)
class DatabaseConfig {
    @Bean
    HikariDataSource dataSource(Environment env) throws SQLException {
        String[] profiles = env.getActiveProfiles();
        if (profiles.length != 1 || (getClass().getResource("/test-only.marker") != null
                && !"test".equals(profiles[0]))) {
            throw new IllegalStateException("単一の実行環境を指定してください。テスト時はtest限定です");
        }
        String database = switch (profiles[0]) {
            case "dev" -> "studytracker";
            case "test" -> "studytracker_test";
            default -> throw new IllegalStateException("許可されていないProfileです");
        };
        String appRole = database + "_app";
        var app = checked(env, "spring.datasource.", "username", database, appRole);
        var migration = checked(env, "spring.flyway.", "user", database, database + "_migration");

        // 通常接続も成功するまでは履歴表の作成を含む移行を始めない。
        try (var appCheck = app.getConnection(); var migrationCheck = migration.getConnection()) {
            Flyway.configure().dataSource(migration).schemas("study").createSchemas(false)
                    .placeholders(Map.of("appRole", appRole)).cleanDisabled(true).load().migrate();
        }
        var pool = new HikariConfig();
        pool.setDataSource(app);
        return new HikariDataSource(pool);
    }

    private CheckedDataSource checked(Environment env, String prefix, String userKey,
                                      String database, String role) {
        String password = env.getProperty(prefix + "password", "");
        if (!CheckedDataSource.url(database).equals(env.getProperty(prefix + "url"))
                || !role.equals(env.getProperty(prefix + userKey)) || password.isBlank()) {
            throw new IllegalStateException(prefix + "接続設定の不足または許可リストとの不一致");
        }
        return new CheckedDataSource(database, role, password);
    }
}
