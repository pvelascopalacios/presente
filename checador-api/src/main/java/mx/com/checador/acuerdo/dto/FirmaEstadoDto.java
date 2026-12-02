package mx.com.checador.acuerdo.dto;

import mx.com.checador.domain.empleado.MetodoChecada;

import java.time.Instant;

public record FirmaEstadoDto(Long empleadoId, String numeroEmpleado, String empleado, boolean firmado,
                             Instant firmadoEn, MetodoChecada metodoElegido, Boolean consentimientoBiometrico,
                             String hashFirma) {
}
