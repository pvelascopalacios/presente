package mx.com.checador.consola;

/** Precios vigentes y dominio de los paneles, para que la consola calcule lo mismo que el servidor. */
public record ConfiguracionConsolaDto(PlanesProperties planes, String dominioBase) {
}
