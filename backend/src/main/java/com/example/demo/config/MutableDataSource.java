package com.example.demo.config;
import com.zaxxer.hikari.HikariDataSource;
import org.springframework.jdbc.datasource.AbstractDataSource;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.concurrent.atomic.AtomicReference;


// --- Clase para permitir el cambio dinámico ---
public class MutableDataSource extends AbstractDataSource {
    private final AtomicReference<DataSource> current = new AtomicReference<>();
    public MutableDataSource(DataSource initial) { this.current.set(initial); }
    public void switchTo(DataSource newDataSource) { this.current.set(newDataSource); }
    public void closeCurrent() throws SQLException {
        DataSource currentDataSource = current.get();
        if (currentDataSource instanceof AutoCloseable closeable) {
            try {
                closeable.close();
            } catch (SQLException e) {
                throw e;
            } catch (Exception e) {
                throw new SQLException(e);
            }
        }
    }
    @Override
    public Connection getConnection() throws SQLException { return identificar(current.get().getConnection()); }

    /**
     * Informa a PostgreSQL quién es el usuario de la aplicación (app.usuario) para que los triggers
     * de auditoría atribuyan el cambio a esa persona y no al usuario técnico de la conexión.
     */
    private Connection identificar(Connection c) {
        // Con PgBouncer en modo transacción (puerto 6543) las variables de sesión no son fiables.
        if (current.get() instanceof HikariDataSource h && h.getJdbcUrl() != null && h.getJdbcUrl().contains(":6543")) return c;
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        String usuario = a != null && a.isAuthenticated() && !"anonymousUser".equals(a.getName()) ? a.getName() : "";
        try (PreparedStatement ps = c.prepareStatement("select set_config('app.usuario', ?, false)")) {
            ps.setString(1, usuario);
            ps.execute();
        } catch (SQLException e) {
            logger.debug("No se pudo identificar al usuario en la conexión: " + e.getMessage());
        }
        return c;
    }

    @Override
    public Connection getConnection(String username, String password) throws SQLException {
        return current.get().getConnection(username, password);
    }
}

