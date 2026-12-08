package mx.com.checador.empleado.importacion;

import java.util.List;

/** Columnas de la plantilla de importación. El encabezado se reconoce sin importar acentos, mayúsculas ni el "*". */
enum Campo {
    NUMERO("Número", true, "numero", "numero de empleado", "no empleado", "no. empleado"),
    NOMBRE("Nombre", true, "nombre", "nombres", "nombre(s)"),
    APELLIDO_PATERNO("Apellido paterno", true, "apellido paterno", "paterno", "primer apellido"),
    APELLIDO_MATERNO("Apellido materno", false, "apellido materno", "materno", "segundo apellido"),
    FECHA_INGRESO("Fecha de ingreso", true, "fecha de ingreso", "ingreso", "fecha ingreso"),
    SUCURSAL("Sucursal", true, "sucursal"),
    AREA("Área", false, "area"),
    PUESTO("Puesto", false, "puesto"),
    TURNO("Turno", false, "turno"),
    JEFE("Número del jefe", false, "numero del jefe", "jefe", "numero de jefe"),
    CORREO("Correo", false, "correo", "correo electronico", "email"),
    TELEFONO("Teléfono", false, "telefono", "celular"),
    METODO("Cómo checa", false, "como checa", "metodo", "metodo de checada"),
    PIN("PIN", false, "pin"),
    NSS("NSS", false, "nss", "numero de seguridad social", "numero de seguro social", "imss"),
    CURP("CURP", false, "curp"),
    RFC("RFC", false, "rfc"),
    REGISTRO_PATRONAL("Registro patronal", false, "registro patronal", "registro imss", "nrp");

    final String titulo;
    final boolean obligatorio;
    final List<String> alias;

    Campo(String titulo, boolean obligatorio, String... alias) {
        this.titulo = titulo;
        this.obligatorio = obligatorio;
        this.alias = List.of(alias);
    }

    /** Encabezado tal como va en la plantilla. */
    String encabezado() {
        return obligatorio ? titulo + " *" : titulo;
    }

    static Campo deEncabezado(String encabezado) {
        String n = Texto.normalizar(encabezado.replace("*", ""));
        for (Campo c : values()) {
            if (c.alias.contains(n)) {
                return c;
            }
        }
        return null;
    }
}
