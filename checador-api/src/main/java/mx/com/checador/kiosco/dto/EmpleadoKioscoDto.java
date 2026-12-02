package mx.com.checador.kiosco.dto;

import mx.com.checador.domain.empleado.MetodoChecada;

/** Lo que la tablet muestra al teclear el número: nombre para que el empleado confirme que es su cuenta. */
public record EmpleadoKioscoDto(String numeroEmpleado, String nombre, MetodoChecada metodoChecada, boolean acuerdoPendiente) {
}
