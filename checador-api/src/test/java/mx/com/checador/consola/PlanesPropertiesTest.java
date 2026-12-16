package mx.com.checador.consola;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

/** Precios aprobados (dic 2026): Básico 499 (1-5), Negocio 749 (6-10), Pyme 999 (11-15), Empresa 999 + 45 arriba de 15. */
class PlanesPropertiesTest {

    private final PlanesProperties p = new PlanesProperties(
            new BigDecimal("499"), 5, new BigDecimal("749"), 10, new BigDecimal("999"), 15,
            new BigDecimal("999"), 15, new BigDecimal("45"),
            new BigDecimal("250"), new BigDecimal("1500"), 10);

    @Test
    void sugiereElPlanPorEmpleados() {
        assertThat(p.sugerido(1)).isEqualTo("BASICO");
        assertThat(p.sugerido(5)).isEqualTo("BASICO");
        assertThat(p.sugerido(6)).isEqualTo("NEGOCIO");
        assertThat(p.sugerido(10)).isEqualTo("NEGOCIO");
        assertThat(p.sugerido(11)).isEqualTo("PYME");
        assertThat(p.sugerido(15)).isEqualTo("PYME");
        assertThat(p.sugerido(16)).isEqualTo("EMPRESA");
    }

    @Test
    void mensualidadDeCadaPlan() {
        assertThat(p.mensualidad("BASICO", 3)).isEqualByComparingTo("499");
        assertThat(p.mensualidad("NEGOCIO", 8)).isEqualByComparingTo("749");
        assertThat(p.mensualidad("PYME", 8)).isEqualByComparingTo("999");
        // Sin brinco de 15 a 16: 16 empleados = 999 + 45.
        assertThat(p.mensualidad("EMPRESA", 15)).isEqualByComparingTo("999");
        assertThat(p.mensualidad("EMPRESA", 16)).isEqualByComparingTo("1044");
        assertThat(p.mensualidad("EMPRESA", 30)).isEqualByComparingTo("1674");
        assertThat(p.mensualidad(null, 30)).isEqualByComparingTo("0");
    }

    @Test
    void limiteDeEmpleados() {
        assertThat(p.limite("BASICO")).isEqualTo(5);
        assertThat(p.limite("NEGOCIO")).isEqualTo(10);
        assertThat(p.limite("PYME")).isEqualTo(15);
        assertThat(p.limite("EMPRESA")).isNull();
    }
}
