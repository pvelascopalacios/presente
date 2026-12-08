package mx.com.checador.consola.dto;

import java.util.List;

public record EmpresaDetalleDto(EmpresaConsolaDto empresa, List<PagoDto> pagos, List<EquipoConsolaDto> equipos,
                                TitularConsolaDto titular) {
}
