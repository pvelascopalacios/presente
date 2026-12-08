package mx.com.checador.empleado.importacion;

import org.apache.poi.ss.SpreadsheetVersion;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddressList;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;

/**
 * Plantilla de Excel para la importación: hoja "Empleados" con los encabezados y listas para elegir
 * sucursal, área, puesto, turno y cómo checa (de la hoja oculta "Listas"), más una hoja de instrucciones.
 */
final class PlantillaEmpleados {

    private static final int FILAS = LectorArchivo.MAX_FILAS;

    private PlantillaEmpleados() {
    }

    static byte[] crear(List<String> sucursales, List<String> areas, List<String> puestos, List<String> turnos) {
        try (XSSFWorkbook libro = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet hoja = libro.createSheet("Empleados");
            Sheet listas = libro.createSheet("Listas");
            Sheet ayuda = libro.createSheet("Instrucciones");

            // Encabezados
            Font negrita = libro.createFont();
            negrita.setBold(true);
            CellStyle obligatorio = estilo(libro, negrita, IndexedColors.LIGHT_TURQUOISE);
            CellStyle opcional = estilo(libro, negrita, IndexedColors.GREY_25_PERCENT);
            DataFormat formatos = libro.createDataFormat();
            CellStyle texto = libro.createCellStyle();
            texto.setDataFormat(formatos.getFormat("@"));
            CellStyle fecha = libro.createCellStyle();
            fecha.setDataFormat(formatos.getFormat("dd/mm/yyyy"));

            Campo[] campos = Campo.values();
            Row enc = hoja.createRow(0);
            enc.setHeightInPoints(30);
            for (int i = 0; i < campos.length; i++) {
                Campo c = campos[i];
                Cell cell = enc.createCell(i);
                cell.setCellValue(c.encabezado());
                cell.setCellStyle(c.obligatorio ? obligatorio : opcional);
                hoja.setColumnWidth(i, ancho(c) * 256);
                // número, jefe, teléfono y PIN como texto: así no se pierden los ceros a la izquierda
                if (c == Campo.NUMERO || c == Campo.JEFE || c == Campo.TELEFONO || c == Campo.PIN || c == Campo.NSS) {
                    hoja.setDefaultColumnStyle(i, texto);
                } else if (c == Campo.FECHA_INGRESO) {
                    hoja.setDefaultColumnStyle(i, fecha);
                }
            }
            hoja.createFreezePane(0, 1);

            // Listas para elegir (hoja oculta)
            lista(libro, listas, 0, "Sucursales", sucursales);
            lista(libro, listas, 1, "Areas", areas);
            lista(libro, listas, 2, "Puestos", puestos);
            lista(libro, listas, 3, "Turnos", turnos);
            lista(libro, listas, 4, "ComoChecaLista", List.of("Rostro", "PIN"));
            libro.setSheetHidden(libro.getSheetIndex(listas), true);

            DataValidationHelper dv = hoja.getDataValidationHelper();
            validar(hoja, dv, Campo.SUCURSAL, "Sucursales", sucursales, true,
                    "Elige una sucursal de la lista. Si es nueva, créala primero en Configuración.");
            validar(hoja, dv, Campo.AREA, "Areas", areas, false, null);
            validar(hoja, dv, Campo.PUESTO, "Puestos", puestos, false, null);
            validar(hoja, dv, Campo.TURNO, "Turnos", turnos, true, "Elige un turno de la lista o déjalo vacío.");
            validar(hoja, dv, Campo.METODO, "ComoChecaLista", List.of("Rostro", "PIN"), true, "Escribe Rostro o PIN.");

            instrucciones(ayuda, negrita, libro);
            libro.setActiveSheet(0);
            libro.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static CellStyle estilo(Workbook libro, Font f, IndexedColors color) {
        CellStyle s = libro.createCellStyle();
        s.setFont(f);
        s.setFillForegroundColor(color.getIndex());
        s.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        s.setBorderBottom(BorderStyle.THIN);
        s.setVerticalAlignment(VerticalAlignment.CENTER);
        s.setWrapText(true);
        return s;
    }

    private static int ancho(Campo c) {
        return switch (c) {
            case NUMERO, PIN -> 11;
            case FECHA_INGRESO, METODO -> 15;
            case JEFE -> 14;
            case CORREO -> 28;
            case NSS, RFC, REGISTRO_PATRONAL -> 16;
            case CURP -> 22;
            default -> 20;
        };
    }

    private static void lista(Workbook libro, Sheet hoja, int columna, String nombre, List<String> valores) {
        Row titulo = fila(hoja, 0);
        titulo.createCell(columna).setCellValue(nombre);
        for (int i = 0; i < valores.size(); i++) {
            fila(hoja, i + 1).createCell(columna).setCellValue(valores.get(i));
        }
        if (!valores.isEmpty()) {
            Name n = libro.createName();
            n.setNameName(nombre);
            String col = String.valueOf((char) ('A' + columna));
            n.setRefersToFormula("Listas!$" + col + "$2:$" + col + "$" + (valores.size() + 1));
        }
    }

    private static Row fila(Sheet hoja, int i) {
        Row r = hoja.getRow(i);
        return r != null ? r : hoja.createRow(i);
    }

    /** Lista desplegable en la columna. Si `estricta`, Excel no deja escribir otra cosa. */
    private static void validar(Sheet hoja, DataValidationHelper dv, Campo campo, String nombre, List<String> valores,
                                boolean estricta, String mensaje) {
        if (valores.isEmpty()) {
            return;
        }
        int col = campo.ordinal();
        CellRangeAddressList rango = new CellRangeAddressList(1, Math.min(FILAS, SpreadsheetVersion.EXCEL2007.getLastRowIndex()), col, col);
        DataValidation v = dv.createValidation(dv.createFormulaListConstraint(nombre), rango);
        v.setSuppressDropDownArrow(true); // en .xlsx, true = mostrar la flecha
        v.setShowErrorBox(estricta);
        if (estricta) {
            v.setErrorStyle(DataValidation.ErrorStyle.STOP);
            v.createErrorBox("Valor no válido", mensaje);
        }
        hoja.addValidationData(v);
    }

    private static void instrucciones(Sheet s, Font negrita, Workbook libro) {
        CellStyle titulo = libro.createCellStyle();
        titulo.setFont(negrita);
        String[] lineas = {
                "Cómo llenar la plantilla",
                "",
                "1. Escribe un empleado por fila en la hoja Empleados, desde la fila 2. No cambies los encabezados.",
                "2. Las columnas con * son obligatorias: Número, Nombre, Apellido paterno, Fecha de ingreso y Sucursal.",
                "3. Número: solo dígitos, hasta 8. No puede repetirse ni ser de un empleado que ya existe.",
                "4. Fecha de ingreso: día/mes/año, por ejemplo 15/03/2024.",
                "5. Sucursal y Turno: elígelos de la lista. Las sucursales nuevas se crean antes en Configuración.",
                "6. Área y Puesto: elige de la lista o escribe uno nuevo; los nuevos se crean al guardar.",
                "7. Número del jefe: el número de un empleado que ya existe o que viene en este mismo archivo.",
                "8. Cómo checa: Rostro (con reconocimiento facial) o PIN. Vacío = Rostro.",
                "9. PIN: de 4 a 6 dígitos. Si lo dejas vacío, el sistema asigna uno y te da un PDF para entregarlos.",
                "10. NSS (11 números), CURP (18) y RFC (13): opcionales; se revisa que estén bien escritos.",
                "11. Registro patronal: opcional. Vacío = el de su sucursal. Si lo escribes, debe existir en Configuración.",
                "",
                "Al subir el archivo verás cada fila revisada antes de guardar. Máximo " + FILAS + " empleados por archivo.",
        };
        for (int i = 0; i < lineas.length; i++) {
            Cell c = s.createRow(i).createCell(0);
            c.setCellValue(lineas[i]);
            if (i == 0) {
                c.setCellStyle(titulo);
            }
        }
        s.setColumnWidth(0, 110 * 256);
    }
}
