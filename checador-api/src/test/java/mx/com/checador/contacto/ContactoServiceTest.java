package mx.com.checador.contacto;

import mx.com.checador.common.BusinessException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Reglas del formulario de contacto: qué se acepta y cómo se limpia antes de guardar y mandar por correo. */
class ContactoServiceTest {

    private static ContactoRequest req(String motivo, String nombre, String tel, String correo, String empleados,
                                       String mensaje, Boolean acepta) {
        return new ContactoRequest(motivo, nombre, "Seguros del Valle", tel, correo, empleados, mensaje, acepta, null);
    }

    @Test
    void limpiaEspaciosSaltosYMayusculas() {
        var s = ContactoService.revisar(new ContactoRequest("demo", "  Mariana   López ", "Seguros\r\ndel Valle",
                "55 1234 5678", "M@X.MX", "6-10", "", true, null));
        assertThat(s.motivo()).isEqualTo("DEMO");
        assertThat(s.nombre()).isEqualTo("Mariana López");
        assertThat(s.empresa()).isEqualTo("Seguros del Valle");
        assertThat(s.correo()).isEqualTo("m@x.mx");
        assertThat(s.mensaje()).isNull();
        assertThat(ContactoService.asunto(s)).isEqualTo("Demostración: Seguros del Valle (6-10 empleados)");
    }

    @Test
    void rechazaDatosIncompletosOMalos() {
        assertThatThrownBy(() -> ContactoService.revisar(req("OTRO", "Ana", "5512345678", null, null, null, true)))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> ContactoService.revisar(req("PREGUNTA", "A", "5512345678", null, null, null, true)))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> ContactoService.revisar(req("PREGUNTA", "Ana", "12345", null, null, null, true)))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> ContactoService.revisar(req("PREGUNTA", "Ana", "5512345678", "malo", null, null, true)))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> ContactoService.revisar(req("PREGUNTA", "Ana", "5512345678", null, null, null, false)))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void demoPideEmpleadosYSoportePideMensaje() {
        assertThatThrownBy(() -> ContactoService.revisar(req("DEMO", "Ana", "5512345678", null, null, null, true)))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> ContactoService.revisar(req("SOPORTE", "Ana", "5512345678", null, null, "", true)))
                .isInstanceOf(BusinessException.class);
        var soporte = ContactoService.revisar(req("SOPORTE", "Ana", "+52 (55) 1234-5678", null, null,
                "No abre la app", true));
        assertThat(ContactoService.asunto(soporte)).isEqualTo("Soporte: Seguros del Valle");
    }

    @Test
    void preguntaIgnoraEmpleadosYConservaSaltosDelMensaje() {
        var s = ContactoService.revisar(req("PREGUNTA", "Ana", "5512345678", "", "6-10", "hola\r\nmundo", true));
        assertThat(s.empleados()).isNull();
        assertThat(s.correo()).isNull();
        assertThat(s.mensaje()).isEqualTo("hola\nmundo");
    }
}
