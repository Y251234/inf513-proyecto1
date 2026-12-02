package emailcommandsystem_1;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Time;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class CommandParser {

    private static final int MAX_FILAS = 100;

    // ===========================================
    //        ESQUEMA DEL SISTEMA DE PREDIOS
    // ===========================================
    private enum Tipo { TEXTO, ENTERO, DECIMAL, BOOLEANO, FECHA, HORA, FECHAHORA }

    private static final class Tabla {
        final String nombre;                       
        final String busqueda;                      
        final String select;                       
        final boolean escritura;                    
        final LinkedHashMap<String, Tipo> columnas; 

        Tabla(String nombre, String busqueda, String select, boolean escritura,
              LinkedHashMap<String, Tipo> columnas) {
            this.nombre = nombre;
            this.busqueda = busqueda;
            this.select = select;
            this.escritura = escritura;
            this.columnas = columnas;
        }
    }

    private static final Tipo TXT = Tipo.TEXTO;
    private static final Tipo ENT = Tipo.ENTERO;
    private static final Tipo DEC = Tipo.DECIMAL;
    private static final Tipo BOL = Tipo.BOOLEANO;
    private static final Tipo FEC = Tipo.FECHA;
    private static final Tipo HOR = Tipo.HORA;
    private static final Tipo FYH = Tipo.FECHAHORA;

    private static final Map<String, Tabla> TABLAS = new LinkedHashMap<>();

    // Columnas que apuntan a otra tabla
    private static final Map<String, String> FK_TABLA = new LinkedHashMap<>();
    // Cómo encontrar un registro por nombre 
    private static final Map<String, String> CLAVE = new LinkedHashMap<>();

    static {
        FK_TABLA.put("tipo_persona_id", "tipo_personas");
        FK_TABLA.put("tipo_predio_id", "tipo_predios");
        FK_TABLA.put("tipo_evento_id", "tipo_eventos");
        FK_TABLA.put("responsable_id", "responsables");
        FK_TABLA.put("persona_id", "personas");
        FK_TABLA.put("predio_id", "predios");
        FK_TABLA.put("equipo_id", "equipos");
        FK_TABLA.put("solicitud_id", "solicitudes");
        FK_TABLA.put("reserva_id", "reservas");
        FK_TABLA.put("acta_entrega_id", "actas_entrega");
        FK_TABLA.put("personal_limpieza_id", "personal_limpieza");
        FK_TABLA.put("usuario_id", "users");
        FK_TABLA.put("role_id", "roles");

        CLAVE.put("tipo_personas", "lower(descripcion) = lower(?)");
        CLAVE.put("tipo_predios", "lower(descripcion) = lower(?)");
        CLAVE.put("tipo_eventos", "lower(descripcion) = lower(?)");
        CLAVE.put("equipos", "lower(descripcion) = lower(?)");
        CLAVE.put("roles", "lower(descripcion) = lower(?)");
        CLAVE.put("responsables", "lower(nombre || ' ' || apellido) = lower(?)");
        CLAVE.put("personal_limpieza", "lower(nombre || ' ' || apellido) = lower(?)");
        CLAVE.put("personas", "COALESCE(ci, nit) = ?");
        CLAVE.put("predios", "lower(nombre) = lower(?)");
        CLAVE.put("users", "lower(email) = lower(?)");
        CLAVE.put("solicitudes", "lower(referencia) = lower(?)");
        CLAVE.put("reservas", "solicitud_id IN (SELECT id FROM solicitudes WHERE lower(referencia) = lower(?))");
        CLAVE.put("actas_entrega", "reserva_id IN (SELECT r.id FROM reservas r "
                + "JOIN solicitudes s ON s.id = r.solicitud_id WHERE lower(s.referencia) = lower(?))");
    }

    static {
        // ---- Catálogos ----
        registrar("tipo_personas", "descripcion", "*", true, columnasDe("descripcion", TXT));
        registrar("roles", "descripcion", "*", true, columnasDe("descripcion", TXT));
        registrar("tipo_eventos", "descripcion", "*", true, columnasDe("descripcion", TXT));
        registrar("tipo_predios", "descripcion", "*", true, columnasDe("descripcion", TXT));
        registrar("equipos", "descripcion", "*", true, columnasDe("descripcion", TXT));

        // ---- Personas y usuarios ----
        registrar("responsables", "nombre", "*", true,
                columnasDe("nombre", TXT, "apellido", TXT, "cargo", TXT, "celular", TXT, "activo", BOL));
        registrar("personas", "nombre", "*", true,
                columnasDe("nombre", TXT, "apellido", TXT, "ci", TXT, "nit", TXT, "celular", TXT,
                        "tipo_persona_id", ENT));
        // Usuarios: se crean y editan por correo. La contraseña se guarda sin cifrar (pendiente).
        // Por eso LIS y EX no muestran la contraseña.
        registrar("users", "name", "id, name, email, foto, persona_id, role_id, activo, intentos_fallidos, "
                + "bloqueado_hasta, ultimo_acceso, created_at, updated_at", true,
                columnasDe("name", TXT, "email", TXT, "password", TXT, "persona_id", ENT,
                        "role_id", ENT, "activo", BOL));

        // ---- Predios ----
        registrar("predios", "nombre", "*", true,
                columnasDe("nombre", TXT, "capacidad", ENT, "ubicacion", TXT, "link_google_maps", TXT,
                        "estado", TXT, "tipo_predio_id", ENT, "responsable_id", ENT));
        registrar("galeria_predios", "descripcion", "*", true,
                columnasDe("tipo", TXT, "archivo", TXT, "descripcion", TXT, "predio_id", ENT));
        registrar("equipamiento_predios", null, "*", true,
                columnasDe("cantidad", ENT, "estado", TXT, "predio_id", ENT, "equipo_id", ENT));
        registrar("tarifas", "resolucion", "*", true,
                columnasDe("monto", DEC, "resolucion", TXT, "vigente_hasta", FEC, "vigente", BOL,
                        "predio_id", ENT, "tipo_persona_id", ENT));
        registrar("mantenimientos", "descripcion", "*", true,
                columnasDe("fecha", FEC, "fecha_fin", FEC, "descripcion", TXT, "costo", DEC,
                        "predio_id", ENT, "responsable_id", ENT));

        // ---- Solicitudes y reservas ----
        registrar("solicitudes", "referencia", "*", true,
                columnasDe("referencia", TXT, "proveido", TXT, "estado", TXT, "tipo_evento_id", ENT,
                        "persona_id", ENT));
        registrar("solicitud_predios", null, "*", true,
                columnasDe("fecha", FEC, "hora_inicio", HOR, "hora_fin", HOR, "activo", BOL,
                        "solicitud_id", ENT, "predio_id", ENT));
        registrar("respaldos_solicitud", "archivo", "*", true,
                columnasDe("tipo", TXT, "archivo", TXT, "solicitud_id", ENT));
        registrar("reservas", "estado", "*", true,
                columnasDe("estado", TXT, "tipo_prestamo", TXT, "monto_total", DEC, "solicitud_id", ENT));
        registrar("liberaciones_fecha", "motivo", "*", true,
                columnasDe("motivo", TXT, "solicitud_predio_id", ENT, "usuario_id", ENT));
        registrar("reprogramaciones", "motivo", "*", true,
                columnasDe("motivo", TXT, "fecha_anterior", FEC, "hora_inicio_anterior", HOR,
                        "hora_fin_anterior", HOR, "solicitud_predio_id", ENT, "usuario_id", ENT));

        // ---- Pagos ----
        registrar("pagos", "forma_pago", "*", true,
                columnasDe("forma_pago", TXT, "monto_total", DEC, "fecha", FYH, "nro_comprobante", TXT,
                        "comprobante", TXT, "reserva_id", ENT));
        // Las columnas del QR (qr_imagen, etc.) no se muestran ni se escriben por correo.
        registrar("cuotas", null,
                "id, nro_cuota, monto, fecha_vencimiento, fecha_pago, estado, nro_comprobante, comprobante, "
                + "medio_pago, qr_estado, qr_id_empresa, qr_id_transaccion, qr_expira_en, qr_pagado_en, "
                + "pago_id, created_at, updated_at", true,
                columnasDe("nro_cuota", ENT, "monto", DEC, "fecha_vencimiento", FEC, "fecha_pago", FYH,
                        "estado", TXT, "nro_comprobante", TXT, "comprobante", TXT, "medio_pago", TXT,
                        "pago_id", ENT));

        // ---- Entrega, limpieza y sanciones ----
        registrar("actas_entrega", null, "*", true,
                columnasDe("fecha", FYH, "compromiso_buen_uso", BOL, "firmada", BOL,
                        "fecha_devolucion", FYH, "reserva_id", ENT));
        registrar("detalle_actas", null, "*", true,
                columnasDe("cantidad", ENT, "estado_entrega", TXT, "estado_devolucion", TXT,
                        "acta_entrega_id", ENT, "equipamiento_predio_id", ENT));
        registrar("beneficios", "descripcion", "*", true,
                columnasDe("descripcion", TXT, "fecha", FEC, "persona_id", ENT));
        registrar("personal_limpieza", "nombre", "*", true,
                columnasDe("nombre", TXT, "apellido", TXT, "celular", TXT, "activo", BOL));
        registrar("limpiezas", "estado", "*", true,
                columnasDe("fecha", FEC, "estado", TXT, "reserva_id", ENT, "personal_limpieza_id", ENT));
        registrar("incidentes", "descripcion", "*", true,
                columnasDe("descripcion", TXT, "fecha", FYH, "acta_entrega_id", ENT, "persona_id", ENT));
        registrar("sanciones", "motivo", "*", true,
                columnasDe("motivo", TXT, "fecha", FEC, "estado", TXT, "persona_id", ENT, "reserva_id", ENT));
    }

    private static void registrar(String nombre, String busqueda, String select, boolean escritura,
                                  LinkedHashMap<String, Tipo> columnas) {
        TABLAS.put(normalizar(nombre), new Tabla(nombre, busqueda, select, escritura, columnas));
    }

    /** Clave sin mayúsculas, guiones bajos ni espacios: "solicitud_predios" = "SOLICITUDPREDIOS". */
    private static String normalizar(String s) {
        return s.toLowerCase(Locale.ROOT).replace("_", "").replace(" ", "").trim();
    }

    private static LinkedHashMap<String, Tipo> columnasDe(Object... pares) {
        LinkedHashMap<String, Tipo> mapa = new LinkedHashMap<>();
        for (int i = 0; i < pares.length; i += 2) {
            mapa.put((String) pares[i], (Tipo) pares[i + 1]);
        }
        return mapa;
    }

    private static Tabla getTabla(String token) {
        return token == null ? null : TABLAS.get(normalizar(token));
    }

    private static List<String> getTableColumns(Tabla t) {
        return new ArrayList<>(t.columnas.keySet());
    }

    // ===========================================
    //        MÉTODO PRINCIPAL
    // ===========================================
    public static void processCommand(String senderEmail, String subject) {
        String original = subject != null ? subject.trim() : "";
        if (original.isEmpty()) {
            EmailHandler.sendResponse(senderEmail,
                    "⚠️ El asunto está vacío. Escribe un comando (por ejemplo HELP o LISTABLAS).");
            return;
        }
        String upper = original.toUpperCase(Locale.ROOT);

        System.out.println("Procesando comando: " + original);

        try {
            if (upper.equals("LISTABLAS")) {
                handleListTables(senderEmail);
                return;
            }
            if (upper.startsWith("EX")) {
                handleExists(senderEmail, original);
                return;
            }
            if (upper.startsWith("DEL")) {
                handleDelete(senderEmail, original);
                return;
            }
            if (upper.startsWith("EDIT")) {
                handleUpdateCampo(senderEmail, original);
                return;
            }
            if (upper.startsWith("LIS")) {
                if (original.contains("[")) handleListById(senderEmail, original);
                else handleList(senderEmail, original);
                return;
            }
            if (upper.startsWith("INS")) {
                handleGenericInsert(senderEmail, original);
                return;
            }

            String primera = original.split("[\\s\\[]", 2)[0];
            EmailHandler.sendResponse(senderEmail, "Comando no reconocido: '" + primera + "'.\n"
                    + "Comandos válidos: LISTABLAS, LIS<tabla>, EX<tabla>, INS<tabla>, EDIT<tabla>, DEL<tabla>, HELP.\n"
                    + "Usa HELP para ver el detalle.");

        } catch (IllegalArgumentException e) {
            EmailHandler.sendResponse(senderEmail, "Error en el comando: " + e.getMessage());
        } catch (SQLException e) {
            System.err.println("ERROR SQL (" + e.getSQLState() + "): " + e.getMessage());
            EmailHandler.sendResponse(senderEmail, "error" + mensajeErrorSQL(e));
        } catch (Exception e) {
            System.err.println("ERROR INESPERADO: " + e);
            e.printStackTrace();
            EmailHandler.sendResponse(senderEmail, " Error inesperado (" + e.getClass().getSimpleName() + "): "
                    + e.getMessage() + ". Revisa la consola del servidor para ver el detalle.");
        }
    }

    
    private static String mensajeErrorSQL(SQLException e) {
        String estado = e.getSQLState() != null ? e.getSQLState() : "";
        String detalle = e.getMessage() != null ? e.getMessage().trim() : "";

        // Errores de conexión
        if (estado.startsWith("08") || estado.equals("28P01") || estado.equals("28000") || estado.equals("3D000")) {
            return detalle;
        }
        switch (estado) {
            case "23502": return "Falta un valor obligatorio. Detalle: " + detalle;
            case "23505": return "Ya existe un registro con ese valor único (por ejemplo nombre de predio, CI, NIT, referencia o correo). Detalle: " + detalle;
            case "23503": return "Un valor no existe en la tabla relacionada. Revisa el nombre con LIS<tabla>. Detalle: " + detalle;
            case "23514": return "Un valor no cumple una regla de la base de datos (formato o valores permitidos). Detalle: " + detalle;
            case "23P01": return "Conflicto de horario: el predio ya tiene una reserva activa que se cruza en esa fecha y hora. Detalle: " + detalle;
            case "22P02": return "Un valor tiene un tipo incorrecto (por ejemplo texto donde se espera un número). Detalle: " + detalle;
            case "22007":
            case "22008": return "Fecha u hora inválida. Usa YYYY-MM-DD y HH:MM. Detalle: " + detalle;
            case "42P01": return "La tabla no existe en la base de datos db_grupo02cc. Detalle: " + detalle;
            case "42703": return "La columna no existe en la tabla. Detalle: " + detalle;
            default:      return "Error de base de datos (código " + estado + "): " + detalle;
        }
    }

    // ===========================================
    //        LISTAR TODAS LAS TABLAS
    // ===========================================
    private static void handleListTables(String sender) {
        StringBuilder sb = new StringBuilder("Tablas disponibles:\n\n");
        for (Tabla t : TABLAS.values()) {
            sb.append("- ").append(t.nombre);
            if (!t.escritura) sb.append(" (solo lectura)");
            sb.append("\n");
        }
        EmailHandler.sendResponse(sender, sb.toString());
    }

    // ===========================================
    //        LISTAR TODO (LIS<tabla>)
    // ===========================================
    private static void handleList(String sender, String subject) throws SQLException {
        Tabla t = resolverTabla(subject, 3);
        String sql = "SELECT " + t.select + " FROM " + t.nombre + " ORDER BY id LIMIT " + MAX_FILAS;
        ejecutarYEnviar(sender, sql, null, "Resultados: " + t.nombre);
    }

    // ===========================================
    //        LISTAR UNO (LIS<tabla>["nombre o id"])
    // ===========================================
    private static void handleListById(String sender, String subject) throws SQLException {
        Tabla t = resolverTabla(subject, 3);
        String[] p = parseParams(subject);
        if (p.length != 1) {
            throw new IllegalArgumentException("LIS" + t.nombre
                    + " requiere 1 parámetro: [\"nombre o id\"]. Recibió " + p.length + ".");
        }

        long id;
        try (Connection conn = DatabaseManager.getConnection()) {
            id = resolverRegistro(conn, t.nombre, p[0]);
        }
        String sql = "SELECT " + t.select + " FROM " + t.nombre + " WHERE id = ?";
        ejecutarYEnviar(sender, sql, id, "Resultado: " + t.nombre + " id = " + id);
    }

    // ===========================================
    //        EXISTE / BUSCA (EX<tabla>["id" o "texto"])
    // ===========================================
    private static void handleExists(String sender, String subject) throws SQLException {
        Tabla t = resolverTabla(subject, 2);
        String[] p = parseParams(subject);
        if (p.length != 1) {
            throw new IllegalArgumentException("EX" + t.nombre + " requiere 1 parámetro: [\"id\" o \"texto\"]. Recibió " + p.length + ".");
        }

        String valor = p[0].trim();
        if (isLong(valor)) {
            // Un número puede ser ID o clave
            long id;
            try (Connection conn = DatabaseManager.getConnection()) {
                id = resolverRegistro(conn, t.nombre, valor);
            }
            String sql = "SELECT " + t.select + " FROM " + t.nombre + " WHERE id = ?";
            ejecutarYEnviar(sender, sql, id, "Búsqueda en " + t.nombre + " (id = " + id + ")");
        } else {
            if (t.busqueda == null) {
                throw new IllegalArgumentException("En '" + t.nombre + "' solo se puede buscar por ID (número). "
                        + "Ejemplo: EX" + t.nombre + "[\"3\"]");
            }
            String sql = "SELECT " + t.select + " FROM " + t.nombre
                    + " WHERE CAST(" + t.busqueda + " AS text) ILIKE ? ORDER BY id LIMIT " + MAX_FILAS;
            ejecutarYEnviar(sender, sql, "%" + valor + "%", "Búsqueda en " + t.nombre + ": " + valor);
        }
    }

    // ===========================================
    //        INSERTAR (INS<tabla>[...])
    // ===========================================
    private static void handleGenericInsert(String sender, String subject) throws SQLException {
        Tabla t = resolverTabla(subject, 3);
        if (!t.escritura) {
            throw new IllegalArgumentException("'" + t.nombre + "' es de solo lectura por correo. "
                    + "Solo se puede consultar con LIS" + t.nombre + " o EX" + t.nombre + ".");
        }

        String[] params = parseParams(subject);
        List<String> columns = getTableColumns(t);
        if (params.length != columns.size()) {
            throw new IllegalArgumentException("INS" + t.nombre + " requiere " + columns.size()
                    + " parámetros en este orden:\n[" + String.join(", ", columns) + "]\n"
                    + "Recibió " + params.length + ". Para dejar un valor vacío usa \"\".");
        }

        // Los valores vacíos se omiten: la BD usa su valor por defecto o NULL.
        List<String> colsUsadas = new ArrayList<>();
        List<Tipo> tiposUsados = new ArrayList<>();
        List<String> valoresUsados = new ArrayList<>();
        for (int i = 0; i < params.length; i++) {
            if (params[i] == null || params[i].isBlank()) continue;
            String col = columns.get(i);
            colsUsadas.add(col);
            tiposUsados.add(t.columnas.get(col));
            valoresUsados.add(params[i]);
        }

        String sql;
        if (colsUsadas.isEmpty()) {
            sql = "INSERT INTO " + t.nombre + " DEFAULT VALUES RETURNING id";
        } else {
            String marcas = String.join(", ", Collections.nCopies(colsUsadas.size(), "?"));
            sql = "INSERT INTO " + t.nombre + " (" + String.join(", ", colsUsadas)
                    + ") VALUES (" + marcas + ") RETURNING id";
        }

        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {

            for (int i = 0; i < colsUsadas.size(); i++) {
                setByColumn(stmt, i + 1, colsUsadas.get(i), tiposUsados.get(i), valoresUsados.get(i));
            }

            try (ResultSet rs = stmt.executeQuery()) {
                rs.next();
                long nuevoId = rs.getLong(1);
                EmailHandler.sendResponse(sender,
                        "✅ Registro insertado en '" + t.nombre + "' con id = " + nuevoId + ".");
            }
        }
    }

    // ===========================================
    //        EDITAR (EDIT<tabla>["nombre o id","columna","valor"])
    // ===========================================
    private static void handleUpdateCampo(String sender, String subject) throws SQLException {
        Tabla t = resolverTabla(subject, 4);
        if (!t.escritura) {
            throw new IllegalArgumentException("'" + t.nombre + "' es de solo lectura por correo.");
        }

        String[] p = parseParams(subject);
        if (p.length != 3) {
            throw new IllegalArgumentException("EDIT" + t.nombre
                    + " requiere 3 parámetros: [\"nombre o id\",\"columna\",\"nuevo_valor\"]. Recibió "
                    + p.length + ".");
        }

        String columna = p[1].trim().toLowerCase(Locale.ROOT);
        Tipo tipo = t.columnas.get(columna);
        if (tipo == null) {
            throw new IllegalArgumentException("La columna '" + p[1] + "' no existe en '" + t.nombre
                    + "'. Columnas válidas: " + String.join(", ", t.columnas.keySet()));
        }
        if (p[2] == null || p[2].isBlank()) {
            throw new IllegalArgumentException("El nuevo valor de '" + columna + "' no puede estar vacío.");
        }

        try (Connection conn = DatabaseManager.getConnection()) {
            long id = resolverRegistro(conn, t.nombre, p[0]);

            // Cuotas: estado y fecha de pago van juntos (la base lo exige), así que se cambian en un solo paso
            if (t.nombre.equals("cuotas") && (columna.equals("estado") || columna.equals("fecha_pago"))) {
                actualizarCuota(conn, sender, id, columna, p[2]);
                return;
            }

            String sql = "UPDATE " + t.nombre + " SET " + columna + " = ? WHERE id = ?";
            try (PreparedStatement stmt = conn.prepareStatement(sql)) {
                setByColumn(stmt, 1, columna, tipo, p[2]);
                stmt.setLong(2, id);
                int filas = stmt.executeUpdate();
                enviarResultadoUpdate(sender, filas, t.nombre, id, "columna = " + columna
                        + "\nnuevo valor = " + p[2]);
            }
        }
    }

    /** Cuotas: marcar pagada o pendiente/vencida. Al marcar pagada se pone la fecha de pago sola. */
    private static void actualizarCuota(Connection conn, String sender, long id, String columna, String valor)
            throws SQLException {
        if (columna.equals("fecha_pago")) {
            // Poner fecha de pago deja la cuota como pagada
            try (PreparedStatement stmt = conn.prepareStatement(
                    "UPDATE cuotas SET fecha_pago = ?, estado = 'pagada' WHERE id = ?")) {
                stmt.setTimestamp(1, parseFechaHora(valor.trim(), "fecha_pago"));
                stmt.setLong(2, id);
                enviarResultadoUpdate(sender, stmt.executeUpdate(), "cuotas", id,
                        "cuota marcada como pagada (fecha de pago = " + valor.trim() + ")");
            }
            return;
        }

        String estado = valor.trim().toLowerCase(Locale.ROOT);
        if (estado.equals("pagada")) {
            try (PreparedStatement stmt = conn.prepareStatement(
                    "UPDATE cuotas SET estado = 'pagada', fecha_pago = COALESCE(fecha_pago, CURRENT_TIMESTAMP) WHERE id = ?")) {
                stmt.setLong(1, id);
                enviarResultadoUpdate(sender, stmt.executeUpdate(), "cuotas", id,
                        "cuota marcada como pagada (fecha de pago = ahora si no tenia)");
            }
        } else if (estado.equals("pendiente") || estado.equals("vencida")) {
            try (PreparedStatement stmt = conn.prepareStatement(
                    "UPDATE cuotas SET estado = ?, fecha_pago = NULL WHERE id = ?")) {
                stmt.setString(1, estado);
                stmt.setLong(2, id);
                enviarResultadoUpdate(sender, stmt.executeUpdate(), "cuotas", id, "nuevo estado = " + estado);
            }
        } else {
            throw new IllegalArgumentException("El estado de una cuota debe ser pendiente, pagada o vencida. "
                    + "Recibió '" + valor + "'.");
        }
    }

    private static void enviarResultadoUpdate(String sender, int filas, String tabla, long id, String detalle) {
        if (filas > 0) {
            EmailHandler.sendResponse(sender, " Registro actualizado en '" + tabla + "'\n"
                    + "id = " + id + "\n" + detalle);
        } else {
            EmailHandler.sendResponse(sender,
                    "⚠️ No existe registro en '" + tabla + "' con id = " + id + ". No se cambió nada.");
        }
    }

    // ===========================================
    //        ELIMINAR (DEL<tabla>["nombre o id"])
    // ===========================================
    private static void handleDelete(String sender, String subject) throws SQLException {
        Tabla t = resolverTabla(subject, 3);
        if (!t.escritura) {
            throw new IllegalArgumentException("'" + t.nombre + "' es de solo lectura por correo.");
        }

        String[] p = parseParams(subject);
        if (p.length != 1) {
            throw new IllegalArgumentException("DEL" + t.nombre
                    + " requiere 1 parámetro: [\"nombre o id\"]. Recibió " + p.length + ".");
        }

        String sql = "DELETE FROM " + t.nombre + " WHERE id = ?";
        try (Connection conn = DatabaseManager.getConnection()) {
            long id = resolverRegistro(conn, t.nombre, p[0]);

            try (PreparedStatement stmt = conn.prepareStatement(sql)) {
                stmt.setLong(1, id);
                if (stmt.executeUpdate() > 0) {
                    EmailHandler.sendResponse(sender, "✅ Registro eliminado de '" + t.nombre + "' (id = " + id + ").");
                } else {
                    EmailHandler.sendResponse(sender,
                            "⚠️ No existe registro en '" + t.nombre + "' con id = " + id + ". No se borró nada.");
                }
            }
        } catch (SQLException e) {
            // 23503 = llave foránea: otros registros dependen de este
            if ("23503".equals(e.getSQLState())) {
                throw new IllegalArgumentException("No se puede eliminar '" + p[0] + "' de '" + t.nombre
                        + "' porque otros registros dependen de él. Elimina primero los registros relacionados.");
            }
            throw e;
        }
    }

    // ===========================================
    //        NOMBRE O ID -> ID REAL
    // ===========================================
    /** Busca un registro por su clave. Devuelve null si no existe. */
    private static Long buscarPorClave(Connection conn, String tabla, String condicion, String valor)
            throws SQLException {
        String sql = "SELECT id FROM " + tabla + " WHERE " + condicion + " LIMIT 2";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, valor);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return null;
                long id = rs.getLong(1);
                if (rs.next()) {
                    throw new IllegalArgumentException("Hay más de un registro con '" + valor
                            + "' en " + tabla + ". Usa el ID numérico.");
                }
                return id;
            }
        }
    }

    /** Acepta el nombre (o clave) del registro o su ID numérico. */
    private static long resolverRegistro(Connection conn, String tabla, String valor) throws SQLException {
        String v = valor.trim();
        String condicion = CLAVE.get(tabla);
        if (condicion != null) {
            Long id = buscarPorClave(conn, tabla, condicion, v);
            if (id != null) return id;
        }
        if (isLong(v)) return Long.parseLong(v);
        throw new IllegalArgumentException("No existe '" + v + "' en " + tabla + ". "
                + (condicion != null ? "Revisa el nombre con LIS" + tabla + "." : "Usa el ID numérico."));
    }

    // ===========================================
    //        UTILIDADES RESULTSET -> EMAIL
    // ===========================================
    private static void ejecutarYEnviar(String sender, String sql, Object param, String titulo) throws SQLException {
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement stmt = conn.prepareStatement(sql)) {

            if (param instanceof Long) stmt.setLong(1, (Long) param);
            else if (param instanceof String) stmt.setString(1, (String) param);

            sendQueryResults(sender, stmt, titulo);
        }
    }

    private static void sendQueryResults(String sender, PreparedStatement stmt, String title) throws SQLException {
        try (ResultSet rs = stmt.executeQuery()) {
            sendResultSet(sender, rs, title);
        }
    }

    private static void sendResultSet(String sender, ResultSet rs, String title) throws SQLException {
        ResultSetMetaData meta = rs.getMetaData();
        int cols = meta.getColumnCount();

        StringBuilder sb = new StringBuilder(title).append("\n\n");
        int filas = 0;
        while (rs.next()) {
            filas++;
            for (int i = 1; i <= cols; i++) {
                String valor = rs.getString(i);
                sb.append(meta.getColumnName(i)).append(": ").append(valor != null ? valor : "NULL").append("\n");
            }
            sb.append("--------------------------\n");
        }

        if (filas == 0) {
            EmailHandler.sendResponse(sender, " No se encontraron registros para: " + title + ".");
            return;
        }
        if (filas == MAX_FILAS) {
            sb.append("(Se muestran las primeras ").append(MAX_FILAS).append(" filas.)\n");
        }
        EmailHandler.sendResponse(sender, sb.toString());
    }

    // ===========================================
    //        CONVERSIÓN DE VALORES SEGÚN TIPO
    // ===========================================
    private static void setByColumn(PreparedStatement stmt, int idx, String columna, Tipo tipo, String raw)
            throws SQLException {
        String v = raw.trim();
        switch (tipo) {
            case ENTERO    -> {
                // Si la columna apunta a otra tabla, se acepta el nombre o la referencia
                String tablaRef = FK_TABLA.get(columna);
                long valorId = tablaRef != null
                        ? resolverRegistro(stmt.getConnection(), tablaRef, v)
                        : parseEntero(v, columna);
                stmt.setLong(idx, valorId);
            }
            case DECIMAL   -> stmt.setBigDecimal(idx, parseDecimal(v, columna));
            case BOOLEANO  -> stmt.setBoolean(idx, parseBooleano(v, columna));
            case FECHA     -> stmt.setDate(idx, parseFecha(v, columna));
            case HORA      -> stmt.setTime(idx, parseHora(v, columna));
            case FECHAHORA -> stmt.setTimestamp(idx, parseFechaHora(v, columna));
            default        -> stmt.setString(idx, v);
        }
    }

    private static long parseEntero(String v, String campo) {
        try {
            return Long.parseLong(v.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("El campo '" + campo + "' debe ser un número entero, "
                    + "pero recibió '" + v + "'.");
        }
    }

    private static BigDecimal parseDecimal(String v, String campo) {
        try {
            return new BigDecimal(v);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("El campo '" + campo + "' debe ser un número (ejemplo 100.50), "
                    + "pero recibió '" + v + "'.");
        }
    }

    private static boolean parseBooleano(String v, String campo) {
        if (v.equalsIgnoreCase("true")) return true;
        if (v.equalsIgnoreCase("false")) return false;
        throw new IllegalArgumentException("El campo '" + campo + "' debe ser \"true\" o \"false\", "
                + "pero recibió '" + v + "'.");
    }

    private static Date parseFecha(String v, String campo) {
        if (!v.matches("\\d{4}-\\d{2}-\\d{2}")) {
            throw new IllegalArgumentException("El campo '" + campo + "' debe tener formato YYYY-MM-DD, "
                    + "pero recibió '" + v + "'.");
        }
        try {
            return Date.valueOf(v);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("El campo '" + campo + "' tiene una fecha que no existe en el calendario: '" + v + "'.");
        }
    }

    private static Time parseHora(String v, String campo) {
        String completa = v.matches("\\d{2}:\\d{2}") ? v + ":00" : v;
        if (!completa.matches("\\d{2}:\\d{2}:\\d{2}")) {
            throw new IllegalArgumentException("El campo '" + campo + "' debe tener formato HH:MM, "
                    + "pero recibió '" + v + "'.");
        }
        try {
            return Time.valueOf(completa);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("El campo '" + campo + "' tiene una hora que no existe: '" + v + "'.");
        }
    }

    private static Timestamp parseFechaHora(String v, String campo) {
        String completa;
        if (v.matches("\\d{4}-\\d{2}-\\d{2}")) completa = v + " 00:00:00";
        else if (v.matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}")) completa = v + ":00";
        else completa = v;

        if (!completa.matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}")) {
            throw new IllegalArgumentException("El campo '" + campo + "' debe tener formato YYYY-MM-DD HH:MM:SS, "
                    + "pero recibió '" + v + "'.");
        }
        try {
            return Timestamp.valueOf(completa);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("El campo '" + campo + "' tiene una fecha u hora que no existe: '" + v + "'.");
        }
    }

    // ===========================================
    //        AYUDA: TABLAS Y COLUMNAS
    // ===========================================
    public static String textoTablas() {
        StringBuilder sb = new StringBuilder();
        for (Tabla t : TABLAS.values()) {
            sb.append("- ").append(t.nombre);
            if (t.escritura) sb.append(": ").append(String.join(", ", t.columnas.keySet()));
            else sb.append(" (solo lectura)");
            sb.append("\n");
        }
        return sb.toString();
    }

    // ===========================================
    //        PARÁMETROS DEL COMANDO
    // ===========================================
    private static Tabla resolverTabla(String subject, int largoComando) {
        int corchete = subject.indexOf('[');
        String token = (corchete == -1 ? subject.substring(largoComando) : subject.substring(largoComando, corchete))
                .trim();
        if (token.isEmpty()) {
            throw new IllegalArgumentException("Falta el nombre de la tabla. Ejemplo: LISPREDIOS. "
                    + "Usa LISTABLAS para ver las disponibles.");
        }
        Tabla t = getTabla(token);
        if (t == null) {
            throw new IllegalArgumentException("La tabla '" + token + "' no existe en el sistema de predios. "
                    + "Usa LISTABLAS para ver las disponibles.");
        }
        return t;
    }

    private static boolean isLong(String s) {
        return s.matches("\\d+");
    }

    private static String[] parseParams(String subject) {
        int start = subject.indexOf('[');
        if (start == -1) return new String[0];

        int end = subject.lastIndexOf(']');
        if (end < start) {
            throw new IllegalArgumentException("Falta el corchete de cierre ']' en el comando. "
                    + "Ejemplo: LISPREDIOS[\"Coliseo FICH\"]");
        }

        String content = subject.substring(start + 1, end);
        if (content.chars().filter(ch -> ch == '"').count() % 2 != 0) {
            throw new IllegalArgumentException("Faltan comillas de cierre '\"' en los parámetros. "
                    + "Cada valor debe ir entre comillas.");
        }

        String[] parts = content.split(",(?=(?:[^\"]*\"[^\"]*\")*[^\"]*$)");
        String[] cleaned = new String[parts.length];
        for (int i = 0; i < parts.length; i++) {
            cleaned[i] = parts[i].trim().replaceAll("^\"|\"$", "");
        }
        return cleaned;
    }
}