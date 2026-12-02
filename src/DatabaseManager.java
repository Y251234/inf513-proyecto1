package emailcommandsystem_1;

import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Locale;

public class DatabaseManager {
    // Conexión a la BD de la facultad
    private static final String URL = "jdbc:postgresql://mail.tecnoweb.org.bo:5432/db_grupo02cc";
    private static final String USER = "grupo02cc";
    private static final String PASSWORD = "grup002grup002*";

    // Reintentos cuando el servidor no responde
    private static final int MAX_INTENTOS = 3;
    private static final long ESPERA_MS = 3000;
    private static final int TIMEOUT_SEG = 10;

    public static Connection getConnection() throws SQLException {
        DriverManager.setLoginTimeout(TIMEOUT_SEG);
        SQLException ultimo = null;

        for (int intento = 1; intento <= MAX_INTENTOS; intento++) {
            try {
                return DriverManager.getConnection(URL, USER, PASSWORD);
            } catch (SQLException e) {
                SQLException clara = explicar(e);
                if (!esCaidaDeRed(e)) {
                    throw clara; 
                }
                ultimo = clara;
                System.err.println("Intento " + intento + " de " + MAX_INTENTOS + " fallido: " + clara.getMessage());
                if (intento < MAX_INTENTOS) esperar();
            }
        }

        throw new SQLException("BASE DE DATOS NO DISPONIBLE: no se pudo conectar a " + URL
                + " después de " + MAX_INTENTOS + " intentos. Último error: " + ultimo.getMessage(),
                ultimo.getSQLState(), ultimo);
    }

    /** Convierte el error técnico de JDBC en un mensaje que explica qué pasó y qué falta. */
    private static SQLException explicar(SQLException e) {
        String estado = e.getSQLState() != null ? e.getSQLState() : "";
        String detalle = e.getMessage() != null ? e.getMessage().trim() : "";
        String minusculas = detalle.toLowerCase(Locale.ROOT);
        String mensaje;

        if (minusculas.contains("no suitable driver")) {
            mensaje = "FALTA EL DRIVER: no se encuentra el driver JDBC de PostgreSQL. "
                    + "Agrega postgresql.jar en Libraries del proyecto.";
        } else if (estado.equals("28P01") || minusculas.contains("password authentication failed")) {
            mensaje = "CLAVE INCORRECTA: el usuario '" + USER + "' o su contraseña no son válidos. "
                    + "Revisa USER y PASSWORD en DatabaseManager.java.";
        } else if (estado.equals("3D000") || (minusculas.contains("database") && minusculas.contains("does not exist"))) {
            mensaje = "BASE NO EXISTE: la base de datos 'db_grupo02cc' no existe en el servidor. "
                    + "Revisa la URL en DatabaseManager.java.";
        } else if (minusculas.contains("pg_hba.conf") || estado.equals("28000")) {
            mensaje = "IP NO HABILITADA: el servidor de base de datos rechazó la conexión desde tu IP. "
                    + "Pide al administrador que habilite tu IP para la base db_grupo02cc.";
        } else if (tieneCausa(e, UnknownHostException.class)) {
            mensaje = "SERVIDOR NO ENCONTRADO: no se encuentra el host 'mail.tecnoweb.org.bo' (DNS). "
                    + "Revisa tu conexión a internet o el nombre del servidor en URL.";
        } else if (esCaidaDeRed(e)) {
            mensaje = "SERVIDOR NO DISPONIBLE: la conexión a " + URL + " fue rechazada o no respondió. "
                    + "El servidor puede estar apagado, el puerto 5432 cerrado, o tu IP no habilitada en su firewall.";
        } else {
            mensaje = "ERROR DE BASE DE DATOS (código " + estado + "): " + detalle;
        }
        return new SQLException(mensaje, estado, e);
    }

    private static boolean esCaidaDeRed(Throwable e) {
        String texto = e.getMessage() != null ? e.getMessage().toLowerCase(Locale.ROOT) : "";
        return tieneCausa(e, ConnectException.class)
                || tieneCausa(e, SocketTimeoutException.class)
                || texto.contains("connection attempt failed")
                || texto.contains("refused")
                || texto.contains("timed out");
    }

    private static boolean tieneCausa(Throwable e, Class<?> tipo) {
        for (Throwable c = e; c != null; c = c.getCause()) {
            if (tipo.isInstance(c)) return true;
        }
        return false;
    }

    private static void esperar() {
        try {
            Thread.sleep(ESPERA_MS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
