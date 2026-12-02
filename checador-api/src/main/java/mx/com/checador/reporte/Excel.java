package mx.com.checador.reporte;

import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.time.LocalDate;

/** Ayuda mínima para armar libros de Excel con encabezado fijo, filtros y formatos consistentes. */
final class Excel implements AutoCloseable {

    private final XSSFWorkbook libro = new XSSFWorkbook();
    private final CellStyle encabezado;
    private final CellStyle titulo;
    private final CellStyle fecha;
    private final CellStyle decimal;
    private final CellStyle texto;

    Excel() {
        Font negrita = libro.createFont();
        negrita.setBold(true);
        encabezado = libro.createCellStyle();
        encabezado.setFont(negrita);
        encabezado.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
        encabezado.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        encabezado.setBorderBottom(BorderStyle.THIN);
        encabezado.setWrapText(true);
        encabezado.setVerticalAlignment(VerticalAlignment.CENTER);

        Font grande = libro.createFont();
        grande.setBold(true);
        grande.setFontHeightInPoints((short) 13);
        titulo = libro.createCellStyle();
        titulo.setFont(grande);

        DataFormat formatos = libro.createDataFormat();
        fecha = libro.createCellStyle();
        fecha.setDataFormat(formatos.getFormat("dd/mm/yyyy"));
        decimal = libro.createCellStyle();
        decimal.setDataFormat(formatos.getFormat("0.00"));
        texto = libro.createCellStyle();
        texto.setWrapText(false);
    }

    /** Hoja nueva con una línea de título opcional y una fila de encabezados; regresa la hoja. */
    Hoja hoja(String nombre, String tituloHoja, String[] columnas, int[] anchos) {
        Sheet s = libro.createSheet(nombre);
        int fila = 0;
        if (tituloHoja != null) {
            Cell c = s.createRow(fila++).createCell(0);
            c.setCellValue(tituloHoja);
            c.setCellStyle(titulo);
            fila++;
        }
        Row r = s.createRow(fila);
        for (int i = 0; i < columnas.length; i++) {
            Cell c = r.createCell(i);
            c.setCellValue(columnas[i]);
            c.setCellStyle(encabezado);
            s.setColumnWidth(i, Math.min(anchos[i], 80) * 256);
        }
        s.createFreezePane(0, fila + 1);
        s.setAutoFilter(new CellRangeAddress(fila, fila, 0, columnas.length - 1));
        return new Hoja(s, fila + 1);
    }

    byte[] bytes() {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            libro.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public void close() {
        try {
            libro.close();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Escribe filas: cada valor se pone según su tipo (texto, número, decimal, fecha o vacío). */
    final class Hoja {
        private final Sheet sheet;
        private int siguiente;

        private Hoja(Sheet sheet, int primera) {
            this.sheet = sheet;
            this.siguiente = primera;
        }

        void fila(Object... valores) {
            Row r = sheet.createRow(siguiente++);
            for (int i = 0; i < valores.length; i++) {
                Object v = valores[i];
                if (v == null) {
                    continue;
                }
                Cell c = r.createCell(i);
                if (v instanceof BigDecimal b) {
                    c.setCellValue(b.doubleValue());
                    c.setCellStyle(decimal);
                } else if (v instanceof Integer || v instanceof Long || v instanceof Short) {
                    c.setCellValue(((Number) v).doubleValue());
                } else if (v instanceof LocalDate d) {
                    c.setCellValue(d);
                    c.setCellStyle(fecha);
                } else {
                    c.setCellValue(v.toString());
                    c.setCellStyle(texto);
                }
            }
        }

        /** Una línea suelta (notas al pie). */
        void nota(String texto) {
            siguiente++;
            sheet.createRow(siguiente++).createCell(0).setCellValue(texto);
        }
    }
}
