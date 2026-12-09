package ua.ztu.mapz.searchtalent.app;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/**
 * Журнал у PostgreSQL: окрема схема модуля «Найм» (hiring) у контейнері «База даних» (Лаб. 9).
 * Облікові дані — лише зі змінних середовища.
 */
public class JdbcVacancyEventLog implements VacancyEventLog {
    private final String url;
    private final String user;
    private final String password;

    public JdbcVacancyEventLog(String url, String user, String password) {
        this.url = url;
        this.user = user;
        this.password = password;
        execute("CREATE SCHEMA IF NOT EXISTS hiring");
        execute("CREATE TABLE IF NOT EXISTS hiring.vacancy_events (id BIGSERIAL PRIMARY KEY, vacancy_id TEXT NOT NULL, "
                + "event TEXT NOT NULL, new_state TEXT NOT NULL, created_at TIMESTAMPTZ NOT NULL DEFAULT now())");
    }

    private Connection connect() throws SQLException {
        return DriverManager.getConnection(url, user, password);
    }

    private void execute(String sql) {
        try (Connection c = connect(); PreparedStatement st = c.prepareStatement(sql)) {
            st.execute();
        } catch (SQLException e) {
            throw new IllegalStateException("Помилка бази даних: " + e.getMessage(), e);
        }
    }

    @Override
    public void append(String vacancyId, String event, String newState) {
        try (Connection c = connect();
             PreparedStatement st = c.prepareStatement(
                     "INSERT INTO hiring.vacancy_events (vacancy_id, event, new_state) VALUES (?, ?, ?)")) {
            st.setString(1, vacancyId);
            st.setString(2, event);
            st.setString(3, newState);
            st.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Помилка бази даних: " + e.getMessage(), e);
        }
    }

    @Override
    public List<String> history(String vacancyId) {
        List<String> result = new ArrayList<>();
        try (Connection c = connect();
             PreparedStatement st = c.prepareStatement(
                     "SELECT event, new_state FROM hiring.vacancy_events WHERE vacancy_id = ? ORDER BY id")) {
            st.setString(1, vacancyId);
            try (ResultSet rs = st.executeQuery()) {
                while (rs.next()) result.add(rs.getString(1) + " -> " + rs.getString(2));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Помилка бази даних: " + e.getMessage(), e);
        }
        return result;
    }
}
