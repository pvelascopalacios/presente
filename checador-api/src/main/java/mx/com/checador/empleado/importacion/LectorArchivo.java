package mx.com.checador.empleado.importacion;

import mx.com.checador.common.BusinessException;
import org.apache.poi.ss.usermodel.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.*;

/**
 * Lee la plantilla (Excel .xlsx o CSV) y regresa las filas con sus valores por columna, como texto.
 * Las fechas de Excel se regresan en formato ISO (aaaa-mm-dd).
 */
final class LectorArchivo {

    static final int MAX_FILAS = 500;

    /** Una fila del archivo: su número como lo ve el usuario en Excel (1 = encabezado) y sus valores. */
    record FilaLeida(int fila, Map<Campo, String> valores) {
        String get(Campo c) {
            String v = valores.get(c);
            return v == null ? "" : v.trim();
        }
    }

    private LectorArchivo() {
    }

    static List<FilaLeida> leer(MultipartFile archivo) {
        if (archivo == null || archivo.isEmpty()) {
            throw BusinessException.badRequest("Sube un archivo de Excel (.xlsx) o CSV.");
        }
        String nombre = Objects.toString(archivo.getOriginalFilename(), "").toLowerCase(Locale.ROOT);
        try {
            List<List<String>> tabla;
            if (nombre.endsWith(".csv") || nombre.endsWith(".txt")) {
                tabla = leerCsv(archivo.getBytes());
            } else if (nombre.endsWith(".xlsx") || nombre.endsWith(".xls")) {
                try (InputStream in = archivo.getInputStream()) {
                    tabla = leerExcel(in);
                }
            } else {
                throw BusinessException.badRequest("El archivo debe ser Excel (.xlsx) o CSV.");
            }
            return aFilas(tabla);
        } catch (IOException | RuntimeException e) {
            if (e instanceof BusinessException be) {
                throw be;
            }
            throw BusinessException.badRequest("No se pudo leer el archivo. Descarga la plantilla y vuelve a intentarlo.");
        }
    }

    // --- Excel ---

    private static List<List<String>> leerExcel(InputStream in) throws IOException {
        try (Workbook libro = WorkbookFactory.create(in)) {
            Sheet hoja = libro.getSheet("Empleados");
            if (hoja == null) {
                hoja = libro.getSheetAt(0);
            }
            DataFormatter formato = new DataFormatter(new Locale("es", "MX"));
            FormulaEvaluator evaluador = libro.getCreationHelper().createFormulaEvaluator();
            List<List<String>> tabla = new ArrayList<>();
            int ultima = hoja.getLastRowNum();
            for (int i = 0; i <= ultima; i++) {
                Row r = hoja.getRow(i);
                List<String> fila = new ArrayList<>();
                if (r != null) {
                    for (int j = 0; j < Math.max(r.getLastCellNum(), 0); j++) {
                        fila.add(valor(r.getCell(j), formato, evaluador));
                    }
                }
                tabla.add(fila);
            }
            return tabla;
        }
    }

    private static String valor(Cell c, DataFormatter formato, FormulaEvaluator evaluador) {
        if (c == null) {
            return "";
        }
        CellType tipo = c.getCellType() == CellType.FORMULA ? c.getCachedFormulaResultType() : c.getCellType();
        if (tipo == CellType.NUMERIC && DateUtil.isCellDateFormatted(c)) {
            LocalDate f = c.getLocalDateTimeCellValue().toLocalDate();
            return f.toString();
        }
        if (tipo == CellType.NUMERIC) {
            double d = c.getNumericCellValue();
            if (d == Math.rint(d) && Math.abs(d) < 1e15) {
                return String.valueOf((long) d); // números de empleado, PIN, teléfono: sin ".0"
            }
        }
        return formato.formatCellValue(c, evaluador).trim();
    }

    // --- CSV ---

    private static List<List<String>> leerCsv(byte[] bytes) {
        String texto = decodificar(bytes);
        if (texto.startsWith("﻿")) {
            texto = texto.substring(1);
        }
        String primera = texto.lines().findFirst().orElse("");
        char separador = primera.chars().filter(ch -> ch == ';').count() > primera.chars().filter(ch -> ch == ',').count() ? ';' : ',';
        List<List<String>> tabla = new ArrayList<>();
        List<String> fila = new ArrayList<>();
        StringBuilder campo = new StringBuilder();
        boolean comillas = false;
        for (int i = 0; i < texto.length(); i++) {
            char ch = texto.charAt(i);
            if (comillas) {
                if (ch == '"' && i + 1 < texto.length() && texto.charAt(i + 1) == '"') {
                    campo.append('"');
                    i++;
                } else if (ch == '"') {
                    comillas = false;
                } else {
                    campo.append(ch);
                }
            } else if (ch == '"') {
                comillas = true;
            } else if (ch == separador) {
                fila.add(campo.toString().trim());
                campo.setLength(0);
            } else if (ch == '\n' || ch == '\r') {
                if (ch == '\r' && i + 1 < texto.length() && texto.charAt(i + 1) == '\n') {
                    i++;
                }
                fila.add(campo.toString().trim());
                campo.setLength(0);
                tabla.add(fila);
                fila = new ArrayList<>();
            } else {
                campo.append(ch);
            }
        }
        if (campo.length() > 0 || !fila.isEmpty()) {
            fila.add(campo.toString().trim());
            tabla.add(fila);
        }
        return tabla;
    }

    /** Excel en México suele guardar el CSV en Windows-1252; si no es UTF-8 válido, se lee así. */
    private static String decodificar(byte[] bytes) {
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException e) {
            return new String(bytes, Charset.forName("windows-1252"));
        }
    }

    // --- Encabezado y filas ---

    private static List<FilaLeida> aFilas(List<List<String>> tabla) {
        int filaEncabezado = -1;
        Map<Integer, Campo> columnas = new HashMap<>();
        for (int i = 0; i < Math.min(tabla.size(), 6) && filaEncabezado < 0; i++) {
            Map<Integer, Campo> encontradas = new HashMap<>();
            List<String> f = tabla.get(i);
            for (int j = 0; j < f.size(); j++) {
                Campo c = Campo.deEncabezado(f.get(j));
                if (c != null && !encontradas.containsValue(c)) {
                    encontradas.put(j, c);
                }
            }
            if (encontradas.containsValue(Campo.NOMBRE) && encontradas.containsValue(Campo.SUCURSAL)) {
                filaEncabezado = i;
                columnas = encontradas;
            }
        }
        if (filaEncabezado < 0) {
            throw BusinessException.unprocessable("No encontramos los encabezados de la plantilla. Descarga la plantilla y copia tus datos en ella.");
        }
        List<String> faltan = new ArrayList<>();
        for (Campo c : Campo.values()) {
            if (c.obligatorio && !columnas.containsValue(c)) {
                faltan.add(c.titulo);
            }
        }
        if (!faltan.isEmpty()) {
            throw BusinessException.unprocessable("Faltan columnas en el archivo: " + String.join(", ", faltan) + ".");
        }

        List<FilaLeida> filas = new ArrayList<>();
        for (int i = filaEncabezado + 1; i < tabla.size(); i++) {
            List<String> f = tabla.get(i);
            Map<Campo, String> valores = new EnumMap<>(Campo.class);
            boolean algo = false;
            for (Map.Entry<Integer, Campo> col : columnas.entrySet()) {
                String v = col.getKey() < f.size() ? f.get(col.getKey()) : "";
                valores.put(col.getValue(), v);
                algo |= !Texto.vacio(v);
            }
            if (algo) {
                filas.add(new FilaLeida(i + 1, valores));
            }
        }
        if (filas.isEmpty()) {
            throw BusinessException.unprocessable("El archivo no trae empleados debajo de los encabezados.");
        }
        if (filas.size() > MAX_FILAS) {
            throw BusinessException.unprocessable("El archivo trae " + filas.size() + " empleados. El máximo por archivo es "
                    + MAX_FILAS + ": divídelo en varios.");
        }
        return filas;
    }
}
