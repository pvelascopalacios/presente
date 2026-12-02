package mx.com.checador.security;

/**
 * Aparato autenticado con su token.
 * tipo: TABLET (fija en una sucursal), CUADRILLA (celular que va con un equipo de trabajo: checan los de
 * su sucursal y guarda ubicación) o PERSONAL (celular de un empleado: solo él checa, con ubicación;
 * sucursalId = la del empleado).
 */
public record DispositivoPrincipal(Long dispositivoId, Long empresaId, Long sucursalId, String codigo, Long empleadoId,
                                   String tipo) {

    public boolean personal() {
        return empleadoId != null;
    }

    public boolean cuadrilla() {
        return "CUADRILLA".equals(tipo);
    }

    /** Celular (personal o de cuadrilla): cada checada lleva la ubicación del momento. */
    public boolean movil() {
        return personal() || cuadrilla();
    }
}
