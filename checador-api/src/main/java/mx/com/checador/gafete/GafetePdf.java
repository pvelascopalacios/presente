package mx.com.checador.gafete;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.Image;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.ColumnText;
import com.lowagie.text.pdf.PdfContentByte;
import com.lowagie.text.pdf.PdfWriter;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.Map;

/**
 * Credenciales tamaño tarjeta (85.6 × 54 mm, como una credencial de banco), 10 por hoja carta,
 * con guías para recortar. Foto a la izquierda, datos al centro y el QR a la derecha.
 * El QR se dibuja como cuadros vectoriales: se imprime nítido en cualquier impresora.
 */
final class GafetePdf {

    record Credencial(String empresa, String nombre, String numero, String puesto, String sucursal, int version,
                      String qr, byte[] foto) {
    }

    private static final float MM = 72f / 25.4f;
    private static final float ANCHO = 85.6f * MM;
    private static final float ALTO = 54f * MM;
    private static final int COLUMNAS = 2;
    private static final int RENGLONES = 5;
    private static final Color TINTA = new Color(17, 24, 39);
    private static final Color GRIS = new Color(100, 108, 120);
    private static final Color GUIA = new Color(200, 200, 200);
    private static final Color ACENTO = new Color(13, 148, 136);

    private GafetePdf() {
    }

    static byte[] crear(List<Credencial> credenciales) {
        try {
            return generar(credenciales);
        } catch (DocumentException | WriterException | java.io.IOException e) {
            throw new IllegalStateException("No se pudo generar el PDF de credenciales.", e);
        }
    }

    private static byte[] generar(List<Credencial> lista) throws DocumentException, WriterException, java.io.IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.LETTER, 0, 0, 0, 0);
        PdfWriter w = PdfWriter.getInstance(doc, out);
        doc.open();
        float margenX = (PageSize.LETTER.getWidth() - COLUMNAS * ANCHO) / 2;
        float margenY = (PageSize.LETTER.getHeight() - RENGLONES * ALTO) / 2;
        int porHoja = COLUMNAS * RENGLONES;
        for (int i = 0; i < lista.size(); i++) {
            if (i > 0 && i % porHoja == 0) {
                doc.newPage();
            }
            int k = i % porHoja;
            float x = margenX + (k % COLUMNAS) * ANCHO;
            float y = PageSize.LETTER.getHeight() - margenY - (k / COLUMNAS + 1) * ALTO;
            tarjeta(w.getDirectContent(), lista.get(i), x, y);
        }
        doc.close();
        return out.toByteArray();
    }

    private static void tarjeta(PdfContentByte cb, Credencial c, float x, float y)
            throws DocumentException, WriterException, java.io.IOException {
        // Guía de corte.
        cb.saveState();
        cb.setColorStroke(GUIA);
        cb.setLineWidth(0.4f);
        cb.setLineDash(3, 2, 0);
        cb.rectangle(x, y, ANCHO, ALTO);
        cb.stroke();
        cb.restoreState();

        float pad = 3.5f * MM;
        // Franja superior con el nombre de la empresa.
        float franja = 6.5f * MM;
        cb.saveState();
        cb.setColorFill(ACENTO);
        cb.rectangle(x + 0.6f, y + ALTO - franja - 0.6f, ANCHO - 1.2f, franja);
        cb.fill();
        cb.restoreState();
        Font fEmpresa = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 8f, Color.WHITE);
        ColumnText.showTextAligned(cb, Element.ALIGN_LEFT, new Phrase(corta(c.empresa(), 48), fEmpresa),
                x + pad, y + ALTO - franja + 1.7f * MM, 0);

        // Foto (o iniciales), recortada al centro para llenar el recuadro.
        float fotoW = 19f * MM, fotoH = 24f * MM;
        float fx = x + pad, fy = y + pad + 4.5f * MM;
        cb.saveState();
        cb.rectangle(fx, fy, fotoW, fotoH);
        cb.clip();
        cb.newPath();
        boolean conFoto = false;
        if (c.foto() != null) {
            try {
                Image img = Image.getInstance(c.foto());
                float escala = Math.max(fotoW / img.getWidth(), fotoH / img.getHeight());
                float iw = img.getWidth() * escala, ih = img.getHeight() * escala;
                img.scaleAbsolute(iw, ih);
                // Centrado a lo ancho y cargado arriba (la cara suele estar en el tercio superior).
                img.setAbsolutePosition(fx - (iw - fotoW) / 2, fy - (ih - fotoH) * 0.25f);
                cb.addImage(img);
                conFoto = true;
            } catch (Exception ignorada) {
                // Foto ilegible: se imprimen las iniciales.
            }
        }
        if (!conFoto) {
            cb.setColorFill(new Color(229, 242, 240));
            cb.rectangle(fx, fy, fotoW, fotoH);
            cb.fill();
        }
        cb.restoreState();
        if (!conFoto) {
            Font fIni = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 20f, ACENTO);
            ColumnText.showTextAligned(cb, Element.ALIGN_CENTER, new Phrase(iniciales(c.nombre()), fIni),
                    fx + fotoW / 2, fy + fotoH / 2 - 7, 0);
        }
        cb.saveState();
        cb.setColorStroke(new Color(210, 214, 220));
        cb.setLineWidth(0.5f);
        cb.rectangle(fx, fy, fotoW, fotoH);
        cb.stroke();
        cb.restoreState();

        // QR a la derecha.
        float qrLado = 27f * MM;
        float qx = x + ANCHO - pad - qrLado, qy = y + pad + 3.5f * MM;
        qr(cb, c.qr(), qx, qy, qrLado);

        // Datos al centro.
        float tx = fx + fotoW + 3f * MM;
        float tAncho = qx - 2f * MM - tx;
        Font fNombre = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10f, TINTA);
        Font fDato = FontFactory.getFont(FontFactory.HELVETICA, 7.5f, GRIS);
        Font fNumero = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 8.5f, TINTA);
        ColumnText col = new ColumnText(cb);
        col.setSimpleColumn(tx, fy - 1f * MM, tx + tAncho, y + ALTO - franja - 2.5f * MM);
        Paragraph pNombre = new Paragraph(11f, c.nombre(), fNombre);
        col.addElement(pNombre);
        Paragraph pNumero = new Paragraph(11f, "No. " + c.numero(), fNumero);
        pNumero.setSpacingBefore(3f);
        col.addElement(pNumero);
        if (c.puesto() != null && !c.puesto().isBlank()) {
            col.addElement(new Paragraph(9.5f, c.puesto(), fDato));
        }
        if (c.sucursal() != null && !c.sucursal().isBlank()) {
            col.addElement(new Paragraph(9.5f, c.sucursal(), fDato));
        }
        col.go();

        // Pie: versión del gafete (para saber cuál es el vigente al reponer).
        Font fPie = FontFactory.getFont(FontFactory.HELVETICA, 6.5f, GRIS);
        ColumnText.showTextAligned(cb, Element.ALIGN_LEFT, new Phrase("Gafete " + c.version() + " · Presente", fPie),
                fx, y + pad - 0.5f * MM, 0);
        ColumnText.showTextAligned(cb, Element.ALIGN_RIGHT, new Phrase("Muéstralo a la cámara", fPie),
                x + ANCHO - pad, y + pad - 0.5f * MM, 0);
    }

    /** QR como cuadros vectoriales, con margen blanco de 2 módulos (lo que piden los lectores). */
    private static void qr(PdfContentByte cb, String contenido, float x, float y, float lado) throws WriterException {
        BitMatrix m = new QRCodeWriter().encode(contenido, BarcodeFormat.QR_CODE, 0, 0,
                Map.of(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M, EncodeHintType.MARGIN, 2));
        int n = m.getWidth();
        float modulo = lado / n;
        cb.saveState();
        cb.setColorFill(Color.WHITE);
        cb.rectangle(x, y, lado, lado);
        cb.fill();
        cb.setColorFill(Color.BLACK);
        for (int fila = 0; fila < n; fila++) {
            for (int col = 0; col < n; col++) {
                if (m.get(col, fila)) {
                    cb.rectangle(x + col * modulo, y + lado - (fila + 1) * modulo, modulo + 0.05f, modulo + 0.05f);
                }
            }
        }
        cb.fill();
        cb.restoreState();
    }

    private static String iniciales(String nombre) {
        StringBuilder sb = new StringBuilder();
        for (String p : nombre.trim().split("\\s+")) {
            if (!p.isEmpty() && sb.length() < 2) {
                sb.append(Character.toUpperCase(p.charAt(0)));
            }
        }
        return sb.toString();
    }

    private static String corta(String s, int max) {
        return s == null ? "" : s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }
}
