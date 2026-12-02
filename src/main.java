package emailcommandsystem_1;

public class main {
    public static void main(String[] args) {
        System.out.println(" Servidor de Comandos Automatico - Grupo 02 cc");
        System.out.println("Escuchando correos en: grupo02cc@tecnoweb.org.bo");
        System.out.println("Base de datos: db_grupo02cc");
        System.out.println("Revisando cada 10 segundos...\n");

        while (true) {
            try {
                EmailHandler.checkInbox();
                Thread.sleep(10_000);
            } catch (InterruptedException e) {
                System.err.println("Programa interrumpido.");
                break;
            } catch (NoClassDefFoundError e) {
                System.err.println("ERROR: falta una librería del proyecto (" + e.getMessage() + "). "
                        + "Agrega en Libraries: jakarta.mail.jar, jakarta.activation.jar y postgresql.jar. Programa detenido.");
                break;
            } catch (Exception e) {
                System.err.println("ERROR inesperado en el ciclo principal: " + e
                        + ". El programa sigue y volverá a revisar en 10 segundos.");
                e.printStackTrace();
            }
        }
    }
}
