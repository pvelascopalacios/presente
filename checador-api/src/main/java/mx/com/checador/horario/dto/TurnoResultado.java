package mx.com.checador.horario.dto;

import java.util.List;

/** El turno guardado y avisos legales que conviene mostrar (p. ej. el cambio de 2027). */
public record TurnoResultado(TurnoDto turno, List<String> avisos) {
}
