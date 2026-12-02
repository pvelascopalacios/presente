package mx.com.checador.domain.horario;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "turno_dia")
public class TurnoDia {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "turno_dia_id")
    private Long turnoDiaId;

    @Column(name = "empresa_id", nullable = false)
    private Long empresaId;

    @Column(name = "turno_id", nullable = false)
    private Long turnoId;

    /** ISO: 1 = lunes … 7 = domingo (igual que java.time.DayOfWeek#getValue). */
    @Column(name = "dia_semana", nullable = false)
    private Short diaSemana;

    @Column(name = "es_descanso", nullable = false)
    private Boolean esDescanso = Boolean.FALSE;
}
