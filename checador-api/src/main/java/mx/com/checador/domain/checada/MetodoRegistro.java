package mx.com.checador.domain.checada;

public enum MetodoRegistro {
    FACIAL,
    PIN,
    /** Gafete con QR mostrado a la tablet o al celular de cuadrilla. */
    GAFETE,
    /** Alta aprobada por RH a partir de una corrección. */
    CORRECCION
}
