package mx.com.checador.privacidad;

import mx.com.checador.privacidad.dto.AvisoRequest;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/**
 * Texto del aviso de privacidad integral para el control de asistencia. La empresa llena sus datos;
 * el resto describe lo que hace el sistema. Debe revisarlo el abogado de cada empresa antes de publicarlo.
 */
final class PlantillaAviso {

    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private PlantillaAviso() {
    }

    static String texto(AvisoRequest r, int version, LocalDate fecha, String liga) {
        String responsable = r.responsable().trim();
        return """
                AVISO DE PRIVACIDAD INTEGRAL · CONTROL DE ASISTENCIA
                Versión %d · última actualización: %s

                1. Responsable
                %s, con domicilio en %s, es responsable del tratamiento de tus datos personales.
                Las solicitudes sobre tus datos las atiende %s en el correo %s.

                2. Datos que tratamos
                · De identificación y laborales: nombre, número de empleado, sucursal, área, puesto, turno, fechas de ingreso y baja.
                · Registro de tu jornada: fecha y hora de cada entrada y salida, la tablet o el celular donde checaste, correcciones e incidencias.
                · Foto de evidencia que toma la tablet o el celular en cada checada.
                · Si aceptas checar con tu rostro: una plantilla biométrica (una serie de números que se calcula a partir de tu cara; no es una foto). Es un dato personal sensible.
                · Un PIN de 4 a 6 dígitos, guardado cifrado.
                · Si checas desde tu celular porque trabajas fuera de la oficina (checada móvil): la ubicación y la dirección aproximada del lugar donde checaste, tomadas solo en el momento de checar, y la marca y modelo del celular. No te rastreamos ni tomamos tu ubicación en ningún otro momento.

                3. Para qué los usamos
                Finalidades necesarias para la relación de trabajo:
                · Llevar el registro electrónico de tu jornada (artículo 132, fracción XXXIV, de la Ley Federal del Trabajo).
                · Calcular asistencia, retardos, tiempo extra, descansos e incidencias para el pago de tu salario.
                · Atender inspecciones de las autoridades del trabajo y defender los derechos de ambas partes en un juicio.
                No usamos tus datos para fines distintos a estos ni para publicidad.

                4. Tu rostro es opcional
                Usamos tu plantilla biométrica solo si nos das tu consentimiento expreso y por escrito, que firmas en la tablet.
                Si no lo das, o si después lo retiras, checas con tu número y tu PIN, sin ninguna consecuencia para ti.

                5. Cuánto tiempo los guardamos
                · La plantilla de tu rostro se borra en cuanto retiras tu consentimiento o termina tu relación de trabajo.
                · Tus checadas, correcciones y fotos de evidencia se conservan mientras trabajes con nosotros y hasta un año después de tu baja (artículo 804 de la Ley Federal del Trabajo); después las fotos se eliminan. El registro de tus checadas puede conservarse más tiempo cuando lo exija la ley o un juicio.

                6. Con quién los compartimos
                · Con las autoridades del trabajo y judiciales cuando lo pidan conforme a la ley.
                · Con el despacho contable que lleva la nómina, si lo hay, solo los datos de asistencia necesarios para ello.
                · El sistema de control de asistencia está alojado por un proveedor de servicios en la nube que trata los datos por cuenta nuestra y bajo nuestras instrucciones; no los usa para sí mismo.

                7. Tus derechos (ARCO) y cómo retirar tu consentimiento
                Puedes pedir acceso a tus datos, que los corrijamos, que los cancelemos u oponerte a su uso, y retirar tu consentimiento para usar tu rostro.
                Escribe a %s con tu nombre, número de empleado, lo que pides y una copia de tu identificación. Te responderemos en los plazos que marca la ley.
                Si quieres ver o aclarar una checada, también puedes pedirlo a Recursos Humanos.

                8. Cambios a este aviso
                Si cambia este aviso, la tablet te pedirá leer y firmar la versión nueva la próxima vez que cheques.%s

                Si consideras que tus derechos no fueron atendidos, puedes acudir a la autoridad en materia de protección de datos personales.
                """.formatted(version, FECHA.format(fecha), responsable, r.domicilio().trim(), r.encargado().trim(),
                r.correoArco().trim().toLowerCase(), r.correoArco().trim().toLowerCase(),
                liga == null ? "" : " La versión vigente está siempre en " + liga + ".");
    }
}
