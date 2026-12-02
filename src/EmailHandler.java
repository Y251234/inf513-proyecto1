package emailcommandsystem_1;

import jakarta.mail.*;
import jakarta.mail.internet.*;

import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class EmailHandler {

    // ==== CONFIGURACIÓN SERVIDOR CORREO TECNOWEB ====
    private static final String POP_HOST  = "mail.tecnoweb.org.bo";   // POP3
    private static final String SMTP_HOST = "mail.tecnoweb.org.bo";   // SMTP
    private static final int POP_PORT  = 110;
    private static final int SMTP_PORT = 25;

    private static final String EMAIL    = "grupo02cc";
    private static final String PASSWORD = "grup002grup002*";

    // Reintentos y tiempo de espera de la conexión
    private static final int MAX_INTENTOS = 3;
    private static final long ESPERA_MS = 3000;
    private static final int TIMEOUT_MS = 15000;

    // Solo estos correos pueden usar el sistema. Escribirlos en minúsculas.
    private static final Set<String> AUTHORIZED_SENDERS = Set.of(
            "celinbarrios123@gmail.com",
           "yohairamoscoso@gmail.com"
    );

    // ================================
    //        LEER CORREOS (POP3)
    // ================================
    public static void checkInbox() {
        Store store = null;
        Folder inbox = null;
        try {
            store = conectarPop();

            inbox = store.getFolder("INBOX");
            inbox.open(Folder.READ_WRITE);

            Message[] messages = inbox.getMessages();
            System.out.println("Correos en la bandeja: " + messages.length);

            for (Message msg : messages) {
                try {
                    procesarCorreo(msg);
                } catch (Exception e) {
                    System.err.println("ERROR al procesar un correo: " + explicarErrorCorreo(e, POP_HOST, POP_PORT));
                }
                try {
                    msg.setFlag(Flags.Flag.DELETED, true); // se borra al cerrar la bandeja
                } catch (MessagingException e) {
                    System.err.println("ERROR: no se pudo marcar el correo para borrarlo: " + e.getMessage());
                }
            }
        } catch (AuthenticationFailedException e) {
            System.err.println("ERROR DE LOGIN POP3: usuario o contraseña incorrectos para '" + EMAIL
                    + "' en " + POP_HOST + ". Revisa EMAIL y PASSWORD en EmailHandler.java. Detalle: " + e.getMessage());
        } catch (Exception e) {
            System.err.println(explicarErrorCorreo(e, POP_HOST, POP_PORT));
        } finally {
            cerrarSilencioso(inbox, store);
        }
    }

    private static Store conectarPop() throws MessagingException {
        Properties props = new Properties();

        // POP3 por puerto 110 (sin SSL)
        props.setProperty("mail.store.protocol", "pop3");
        props.setProperty("mail.pop3.host", POP_HOST);
        props.setProperty("mail.pop3.port", String.valueOf(POP_PORT));
        props.setProperty("mail.pop3.connectiontimeout", String.valueOf(TIMEOUT_MS));
        props.setProperty("mail.pop3.timeout", String.valueOf(TIMEOUT_MS));

        Session session = Session.getInstance(props);

        for (int intento = 1; intento <= MAX_INTENTOS; intento++) {
            try {
                Store store = session.getStore("pop3");
                store.connect(EMAIL, PASSWORD);
                return store;
            } catch (AuthenticationFailedException e) {
                throw e; // la clave está mal: reintentar no sirve
            } catch (MessagingException e) {
                System.err.println("Intento " + intento + " de " + MAX_INTENTOS + " fallido (POP3): "
                        + explicarErrorCorreo(e, POP_HOST, POP_PORT));
                if (intento < MAX_INTENTOS) esperar();
            }
        }

        throw new MessagingException("SERVIDOR POP3 NO DISPONIBLE en " + POP_HOST + ":" + POP_PORT
                + " después de " + MAX_INTENTOS + " intentos. Revisa que el servidor esté activo "
                + "y que tu IP esté habilitada.");
    }

    private static void procesarCorreo(Message msg) throws MessagingException {
        Address[] from = msg.getFrom();
        String fromTexto = from != null ? InternetAddress.toString(from) : "";
        String senderEmail = extraerCorreo(fromTexto);
        String subject = msg.getSubject() != null ? msg.getSubject() : "";

        System.out.println("Correo recibido de: " + senderEmail);
        System.out.println("Asunto: " + subject);

        if (senderEmail.isEmpty()) {
            System.err.println("ERROR: el correo no trae un remitente válido. Se ignora. Remitente recibido: '" + fromTexto + "'");
            return;
        }

        if (!AUTHORIZED_SENDERS.contains(senderEmail.toLowerCase(Locale.ROOT))) {
            System.err.println("RECHAZADO: '" + senderEmail + "' no está en AUTHORIZED_SENDERS (EmailHandler.java).");
            sendResponse(senderEmail, "No estás autorizado para usar este sistema. Tu correo ("
                    + senderEmail + ") no está en la lista de remitentes autorizados. Pide al administrador que te habilite.");
            return;
        }

        if (subject.trim().isEmpty()) {
            sendResponse(senderEmail, "️ El asunto está vacío. Escribe un comando en el asunto (por ejemplo HELP o LISTABLAS).");
            return;
        }

        if (subject.trim().equalsIgnoreCase("HELP")) {
            sendHelp(senderEmail);
        } else {
            CommandParser.processCommand(senderEmail, subject);
        }
    }

    private static String extraerCorreo(String from) {
        String emailRegex = "([a-zA-Z0-9._%-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,})";
        Pattern pattern = Pattern.compile(emailRegex);
        Matcher matcher = pattern.matcher(from);
        return matcher.find() ? matcher.group(1) : from.trim();
    }

    // ================================
    //        ENVIAR RESPUESTA (SMTP 25)
    // ================================
    public static void sendResponse(String to, String body) {
        System.out.println("Enviando respuesta a: " + to);

        Properties props = new Properties();
        props.put("mail.smtp.host", SMTP_HOST);
        props.put("mail.smtp.port", String.valueOf(SMTP_PORT));
        props.put("mail.smtp.auth", "false");
        props.put("mail.smtp.connectiontimeout", String.valueOf(TIMEOUT_MS));
        props.put("mail.smtp.timeout", String.valueOf(TIMEOUT_MS));

        Session session = Session.getInstance(props);

        InternetAddress[] destino;
        try {
            destino = InternetAddress.parse(to);
        } catch (AddressException e) {
            System.err.println("ERROR: el destinatario '" + to + "' no es una dirección de correo válida. Detalle: " + e.getMessage());
            return;
        }
        if (destino.length == 0) {
            System.err.println("ERROR: no hay destinatario para la respuesta.");
            return;
        }

        for (int intento = 1; intento <= MAX_INTENTOS; intento++) {
            try {
                MimeMessage message = new MimeMessage(session);
                message.setFrom(new InternetAddress("grupo02cc@tecnoweb.org.bo"));
                message.setRecipients(Message.RecipientType.TO, destino);
                message.setSubject("Resultado de tu solicitud - Grupo 02", "UTF-8");
                message.setText(body, "UTF-8");

                Transport.send(message);
                System.out.println("Respuesta enviada correctamente.");
                return;
            } catch (SendFailedException e) {
                System.err.println("ERROR: el servidor rechazó el envío a '" + to + "'. "
                        + explicarErrorCorreo(e, SMTP_HOST, SMTP_PORT));
                return; // la dirección fue rechazada: reintentar no sirve
            } catch (MessagingException e) {
                System.err.println("Intento " + intento + " de " + MAX_INTENTOS + " fallido (SMTP): "
                        + explicarErrorCorreo(e, SMTP_HOST, SMTP_PORT));
                if (intento < MAX_INTENTOS) esperar();
            }
        }

        System.err.println("ERROR: SERVIDOR SMTP NO DISPONIBLE en " + SMTP_HOST + ":" + SMTP_PORT
                + " después de " + MAX_INTENTOS + " intentos. No se envió la respuesta a " + to + ".");
    }

    // ================================
    //        EXPLICAR ERRORES DE CORREO
    // ================================
    private static String explicarErrorCorreo(Throwable e, String servidor, int puerto) {
        String ubicacion = servidor + ":" + puerto;
        for (Throwable c = e; c != null; c = c.getCause()) {
            if (c instanceof UnknownHostException) {
                return "ERROR: no se encuentra el servidor '" + servidor + "' (DNS). Revisa tu conexión a internet. Detalle: " + c.getMessage();
            }
            if (c instanceof ConnectException) {
                return "ERROR: SERVIDOR NO DISPONIBLE en " + ubicacion + ". La conexión fue rechazada: el servidor puede estar apagado, "
                        + "el puerto cerrado, o tu IP no está habilitada en ese servidor (pide al administrador que la habilite). Detalle: " + c.getMessage();
            }
            if (c instanceof SocketTimeoutException) {
                return "ERROR: tiempo de espera agotado con " + ubicacion + ". El servidor no responde o tu IP no está habilitada en su firewall. Detalle: " + c.getMessage();
            }
            if (c instanceof AuthenticationFailedException) {
                return "ERROR DE LOGIN: usuario o contraseña incorrectos para '" + EMAIL + "' en " + ubicacion + ". Revisa EMAIL y PASSWORD.";
            }
            if (c instanceof AddressException) {
                return "ERROR: dirección de correo inválida. Detalle: " + c.getMessage();
            }
        }

        String detalle = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
        String minusculas = detalle.toLowerCase(Locale.ROOT);
        if (minusculas.contains("closed") || minusculas.contains("eof") || minusculas.contains("reset")) {
            return "ERROR: SERVIDOR NO DISPONIBLE o cerró la conexión en " + ubicacion
                    + ". Puede estar caído, o tu IP no está habilitada en el servidor. Detalle: " + detalle;
        }
        return "ERROR de correo con " + ubicacion + ": " + detalle;
    }

    private static void esperar() {
        try {
            Thread.sleep(ESPERA_MS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void cerrarSilencioso(Folder inbox, Store store) {
        try {
            if (inbox != null && inbox.isOpen()) inbox.close(true); // expunge
        } catch (MessagingException e) {
            System.err.println("Aviso: no se pudo cerrar la bandeja: " + e.getMessage());
        }
        try {
            if (store != null && store.isConnected()) store.close();
        } catch (MessagingException e) {
            System.err.println("Aviso: no se pudo cerrar la conexión: " + e.getMessage());
        }
    }

    // ================================
    //        HELP
    // ================================
     public static void sendHelp(String to) {
        String helpMessage = """
GUIA RAPIDA - SISTEMA DE PREDIOS FICH (UAGRM)
Grupo 02 CC

================================================================
COMO ENVIAR (SIEMPRE IGUAL)
================================================================
Cada comando va en un correo NUEVO. Ejemplo de correo:

  Para:    grupo02cc@tecnoweb.org.bo
  Asunto:  INSpersonas["Carlos","Mendoza","1234567","","71234567","Estudiante"]
  Cuerpo:  (vacio)

- Pega el comando en el ASUNTO. El cuerpo va vacio.
- No uses RESPONDER: el asunto queda con "Re:" y no se reconoce.
- Usa comillas rectas (").
- Espera la respuesta (menos de un minuto) antes de enviar el siguiente paso.
- Respuesta de ejemplo: ✅ Registro insertado en 'personas' con id = 1.
- Para ver esta guia: asunto HELP

================================================================
COMO ESCRIBIR LOS DATOS
================================================================
- Escribe NOMBRES, no numeros. Ejemplos:
    predio:        "Coliseo FICH"
    solicitud:     "SOL-2026-001"   (la referencia de la solicitud)
    persona:       "1234567"        (su CI, o su NIT si es empresa)
    usuario:       "carlos@prueba.com" (su correo)
    responsable:   "Juan Perez"     (nombre y apellido)
    rol:           "Estudiante"
    tipo:          "Estudiante", "Particular", "Coliseo", "Titulación"
- No distingue mayusculas ni minusculas.
- Valor vacio: ""
- Fecha: "AAAA-MM-DD"     Hora: "HH:MM"
- Si un nombre no existe, el sistema lo dice y te indica donde revisarlo.

================================================================
FLUJO PRINCIPAL
================================================================
Cada paso tiene un EJEMPLO ya llenado y una PLANTILLA. Para usar la
plantilla, copiala, pegala en el asunto y cambia SOLO lo que esta en
MAYUSCULAS. Deja las comillas y las comas.

--- PASO 1: PREPARAR (solo la primera vez) ---
Roles (un correo por cada linea):
  Ejemplo:    INSroles["Estudiante"]
  Plantilla:  INSroles["DESCRIPCION"]
  Los roles son: Decano, Secretaría General, Director, Estudiante, Cliente.

Tipos de persona (un correo por cada linea):
  Ejemplo:    INStipo_personas["Estudiante"]
  Plantilla:  INStipo_personas["DESCRIPCION"]

  Ejemplo:    INStipo_personas["Particular"]
  Plantilla:  INStipo_personas["DESCRIPCION"]

Tipos de predio y de evento:
  Ejemplo:    INStipo_predios["Coliseo"]
  Plantilla:  INStipo_predios["DESCRIPCION"]

  Ejemplo:    INStipo_eventos["Titulación"]
  Plantilla:  INStipo_eventos["DESCRIPCION"]

Responsable:
  Ejemplo:    INSresponsables["Juan","Perez","Encargado","71234567","true"]
  Plantilla:  INSresponsables["NOMBRE","APELLIDO","CARGO","CELULAR","true"]

Predio (usa el tipo y el responsable que ya registraste):
  Ejemplo:    INSpredios["Coliseo FICH","500","Campus universitario","","disponible","Coliseo","Juan Perez"]
  Plantilla:  INSpredios["NOMBRE_PREDIO","CAPACIDAD","UBICACION","","disponible","TIPO_PREDIO","NOMBRE_RESPONSABLE"]

--- PASO 2: CREAR USUARIO ---
Primero la persona:
  Ejemplo:    INSpersonas["Carlos","Mendoza","1234567","","71234567","Estudiante"]
  Plantilla:  INSpersonas["NOMBRE","APELLIDO","CI","","CELULAR","TIPO_PERSONA"]
  El NIT va vacio, salvo en empresas.

Despues el usuario (con su correo y su rol):
  Ejemplo:    INSusers["Carlos Mendoza","carlos@prueba.com","clave123","1234567","Estudiante","true"]
  Plantilla:  INSusers["NOMBRE_COMPLETO","CORREO","CONTRASENA","CI_PERSONA","ROL","true"]
  El correo debe ser valido y no repetirse. La contraseña se guarda sin
  cifrar por ahora.

Para ver el usuario:
  Ejemplo:    LISusers["carlos@prueba.com"]

Para cambiar la contraseña:
  Ejemplo:    EDITusers["carlos@prueba.com","password","nueva123"]

--- PASO 3: SOLICITAR EL PREDIO ---
Solicitud:
  Ejemplo:    INSsolicitudes["SOL-2026-001","","pendiente","Titulación","1234567"]
  Plantilla:  INSsolicitudes["REFERENCIA","","pendiente","TIPO_EVENTO","CI_PERSONA"]

Fecha y horario del predio:
  Ejemplo:    INSsolicitud_predios["2026-12-05","08:00","12:00","true","SOL-2026-001","cancha sintetica fich"]
  Plantilla:  INSsolicitud_predios["FECHA","HORA_INICIO","HORA_FIN","true","REFERENCIA","NOMBRE_PREDIO"]
  Si esa fecha se cruza con otra del mismo predio, el sistema la rechaza.

--- PASO 4: APROBAR ---
Proveido:
  Ejemplo:    EDITsolicitudes["SOL-2026-001","proveido","Visto bueno"]
  Plantilla:  EDITsolicitudes["REFERENCIA","proveido","TEXTO_PROVEIDO"]

Aprobar:
  Ejemplo:    EDITsolicitudes["SOL-2026-001","estado","aprobada"]
  Plantilla:  EDITsolicitudes["REFERENCIA","estado","aprobada"]

Crear la reserva (uso interno, gratuito):
  Ejemplo:    INSreservas["pendiente","gratuito","0","SOL-2026-001"]
  Plantilla:  INSreservas["pendiente","gratuito","0","REFERENCIA"]

--- PASO 5: ENTREGAR EL PREDIO ---
  Ejemplo:    INSactas_entrega["","true","true","","SOL-2026-001"]
  Plantilla:  INSactas_entrega["","true","true","","REFERENCIA"]
  La fecha va vacia y se pone la de hoy.

--- PASO 6: RECIBIR EL PREDIO (devolucion) ---
Fecha de devolucion:
  Ejemplo:    EDITactas_entrega["SOL-2026-001","fecha_devolucion","2026-12-05 13:00:00"]
  Plantilla:  EDITactas_entrega["REFERENCIA","fecha_devolucion","AAAA-MM-DD HH:MM:SS"]

Cerrar la reserva:
  Ejemplo:    EDITreservas["SOL-2026-001","estado","finalizada"]
  Plantilla:  EDITreservas["REFERENCIA","estado","finalizada"]

--- PASO 7: CAMBIAR EL RESPONSABLE DE UN PREDIO ---
  Ejemplo:    EDITpredios["Coliseo FICH","responsable_id","Juan Perez"]
  Plantilla:  EDITpredios["NOMBRE_PREDIO","responsable_id","NOMBRE_RESPONSABLE"]

================================================================
EXTERNOS (solo si cobran)
================================================================
Antes del paso 4, registra la tarifa:
  Ejemplo:    INStarifas["100","Res. 001/2026 Consejo Facultativo","","true","Coliseo FICH","Particular"]
  Plantilla:  INStarifas["MONTO","RESOLUCION","","true","NOMBRE_PREDIO","TIPO_PERSONA"]

En el paso 4, usa la reserva cobrada en lugar de la gratuita:
  Ejemplo:    INSreservas["pendiente","cobrado","100","SOL-2026-001"]
  Plantilla:  INSreservas["pendiente","cobrado","MONTO","REFERENCIA"]

================================================================
CONSULTAS
================================================================
LISpredios                        lista los predios
LISpredios["Coliseo FICH"]        muestra un predio
LISsolicitudes                    lista las solicitudes
LISsolicitudes["SOL-2026-001"]    muestra una solicitud
LISreservas                       lista las reservas
LISusers                          lista los usuarios (sin contraseña)
EXpersonas["Mendoza"]             busca una persona por nombre

================================================================
ERRORES COMUNES
================================================================
"Comando no reconocido": el asunto debe empezar con el comando, sin "Re:".
"requiere N parametros": cuenta los valores que pide la lista de abajo.
"No existe 'X' en ...": revisa el nombre con LIS<tabla> (por ejemplo LISpredios).
  Si X esta en MAYUSCULAS, es que olvidaste cambiar la plantilla.
"Hay mas de un registro con 'X'": hay dos iguales. Usa el ID numerico.
"Conflicto de horario": el predio ya tiene una fecha en ese horario.
"Ya existe un registro": un valor unico se repite (nombre de predio, CI,
  NIT, referencia o correo de usuario).

================================================================
OTRAS TABLAS
================================================================
Pagos, cuotas, liberaciones, reprogramaciones, mantenimientos, sanciones
y demas: se usan con LIS, INS, EDIT y DEL. Usa LISTABLAS para verlas.

================================================================
COMANDOS
================================================================
LISTABLAS                                     lista las tablas
LIS<tabla>                                    lista hasta 100 registros
LIS<tabla>["nombre o id"]                     muestra un registro
EX<tabla>["id" o "texto"]                     busca por ID o por texto
INS<tabla>["v1","v2",...]                     inserta (orden de columnas abajo)
EDIT<tabla>["nombre o id","columna","valor"]  cambia una columna
DEL<tabla>["nombre o id"]                     elimina un registro
HELP                                          muestra esta guia

================================================================
TABLAS Y COLUMNAS PARA INS (en este orden)
================================================================
""" + CommandParser.textoTablas();

        sendResponse(to, helpMessage);
    }
}
