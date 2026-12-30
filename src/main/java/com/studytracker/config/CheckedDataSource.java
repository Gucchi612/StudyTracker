package com.studytracker.config;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

import org.springframework.jdbc.datasource.AbstractDataSource;

// プールと移行処理が新しい物理接続を得るたびに照合する。
final class CheckedDataSource extends AbstractDataSource {
    private final String database;
    private final String role;
    private final String password;

    CheckedDataSource(String database, String role, String password) {
        this.database = database;
        this.role = role;
        this.password = password;
    }

    static String url(String database) {
        return "jdbc:postgresql://127.0.0.1:5432/" + database;
    }

    @Override
    public Connection getConnection() throws SQLException {
        Connection connection = DriverManager.getConnection(url(database), role, password);
        try {
            verify(connection, database, role);
            return connection;
        } catch (SQLException | RuntimeException failure) {
            connection.close();
            throw failure;
        }
    }

    @Override
    public Connection getConnection(String username, String password) throws SQLException {
        throw new SQLException("接続ロールの変更は禁止です");
    }

    static void verify(Connection connection, String database, String role) throws SQLException {
        try (var statement = connection.createStatement();
             var row = statement.executeQuery("SELECT current_database(), current_user, session_user")) {
            if (!row.next() || !database.equals(row.getString(1))
                    || !role.equals(row.getString(2)) || !role.equals(row.getString(3))) {
                throw new SQLException("接続先DBまたはロールの照合に失敗しました");
            }
        }
    }
}
