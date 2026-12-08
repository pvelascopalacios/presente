package mx.com.checador.empleado.importacion;

import com.lowagie.text.*;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Lista de PINs asignados en una importación. Los PIN se guardan cifrados, así que este PDF
 * se genera una sola vez, al momento, y no se puede volver a pedir.
 */
final class PdfPines {

    record Renglon(String numero, String nombre, String sucursal, String pin) {
    }

    private PdfPines() {
    }

    static byte[] crear(List<Renglon> renglones) {
        try {
            return generar(renglones);
        } catch (DocumentException e) {
            throw new IllegalStateException("No se pudo generar el PDF de PINs.", e);
        }
    }

    private static byte[] generar(List<Renglon> renglones) throws DocumentException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.LETTER, 40, 40, 40, 40);
        PdfWriter.getInstance(doc, out);
        Font titulo = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 14);
        Font normal = FontFactory.getFont(FontFactory.HELVETICA, 9.5f);
        Font chica = FontFactory.getFont(FontFactory.HELVETICA, 8.5f, new Color(90, 90, 90));
        Font enc = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9.5f);
        Font pin = FontFactory.getFont(FontFactory.COURIER_BOLD, 14);
        doc.open();

        doc.add(new Paragraph("Presente · PINs de empleados nuevos", titulo));
        String cuando = LocalDateTime.now(ZoneId.of("America/Mexico_City"))
                .format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"));
        doc.add(new Paragraph("Generado el " + cuando + " · " + renglones.size() + " empleados", chica));
        Paragraph aviso = new Paragraph(
                "Entrega a cada empleado su PIN en persona y pídele que no lo comparta. "
                        + "Este documento no se puede volver a generar: guárdalo en un lugar seguro o destrúyelo al terminar. "
                        + "Si un empleado olvida su PIN, cámbialo desde su ficha en el panel.", normal);
        aviso.setSpacingBefore(8);
        aviso.setSpacingAfter(12);
        doc.add(aviso);

        PdfPTable tabla = new PdfPTable(new float[]{1.2f, 4.2f, 2.4f, 1.6f});
        tabla.setWidthPercentage(100);
        tabla.setHeaderRows(1);
        for (String h : new String[]{"Número", "Empleado", "Sucursal", "PIN"}) {
            PdfPCell c = new PdfPCell(new Phrase(h, enc));
            c.setBackgroundColor(new Color(204, 251, 241));
            c.setPadding(6);
            tabla.addCell(c);
        }
        for (Renglon r : renglones) {
            tabla.addCell(celda(r.numero(), normal));
            tabla.addCell(celda(r.nombre(), normal));
            tabla.addCell(celda(r.sucursal(), normal));
            PdfPCell c = celda(r.pin(), pin);
            c.setHorizontalAlignment(Element.ALIGN_CENTER);
            tabla.addCell(c);
        }
        doc.add(tabla);
        doc.close();
        return out.toByteArray();
    }

    private static PdfPCell celda(String texto, Font f) {
        PdfPCell c = new PdfPCell(new Phrase(texto == null ? "" : texto, f));
        c.setPadding(7);
        c.setVerticalAlignment(Element.ALIGN_MIDDLE);
        return c;
    }
}
