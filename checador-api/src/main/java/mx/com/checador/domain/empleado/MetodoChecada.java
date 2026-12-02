package mx.com.checador.domain.empleado;

public enum MetodoChecada {
    /** Reconocimiento facial en la tablet; si falla, PIN con foto. */
    FACIAL,
    /** Sin biometría: siempre PIN con foto (empleado que no dio consentimiento biométrico). */
    PIN
}
