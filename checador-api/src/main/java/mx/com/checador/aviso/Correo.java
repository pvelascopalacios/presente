package mx.com.checador.aviso;

import java.util.ArrayList;
import java.util.List;

/**
 * Arma un correo en HTML (tablas y estilos en línea, que es lo único que respetan Gmail y Outlook) y su versión
 * en texto plano al mismo tiempo. Todo el texto que entra se escapa.
 */
final class Correo {

    static final String TONO_NORMAL = "#16202c";
    static final String TONO_MAL = "#c0392b";
    static final String TONO_BIEN = "#1e8449";

    private static final String GRIS = "#5f6b7a";
    private static final String LINEA = "#e6e9ee";
    private static final String FONDO = "#f3f5f8";
    private static final String FUENTE = "font-family:Segoe UI,Roboto,Helvetica,Arial,sans-serif;";
    private static final int MAX_FILAS = 10;

    record Numero(String valor, String etiqueta, String tono) {
    }

    record Fila(String izquierda, String derecha) {
    }

    private final StringBuilder html = new StringBuilder();
    private final StringBuilder texto = new StringBuilder();
    private final String asunto;

    Correo(String asunto, String empresa) {
        this.asunto = asunto;
        html.append("<!doctype html><html lang=\"es\"><head><meta charset=\"utf-8\">")
                .append("<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"><title>")
                .append(e(asunto)).append("</title></head>")
                .append("<body style=\"margin:0;padding:0;background:").append(FONDO).append(";\">")
                .append("<div style=\"display:none;max-height:0;overflow:hidden;\">").append(e(asunto)).append("</div>")
                .append("<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" style=\"background:")
                .append(FONDO).append(";\"><tr><td align=\"center\" style=\"padding:24px 12px;\">")
                .append("<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" style=\"max-width:560px;\">")
                .append("<tr><td style=\"").append(FUENTE).append("font-size:13px;color:").append(GRIS)
                .append(";padding:0 4px 10px;\"><b style=\"color:").append(TONO_NORMAL).append(";\">")
                .append(e(empresa)).append("</b> · Presente</td></tr>")
                .append("<tr><td style=\"background:#ffffff;border:1px solid ").append(LINEA)
                .append(";border-radius:12px;padding:24px;").append(FUENTE).append("color:").append(TONO_NORMAL)
                .append(";\">");
        texto.append(empresa).append(" · Presente\n\n");
    }

    String asunto() {
        return asunto;
    }

    Correo titulo(String t) {
        html.append("<h1 style=\"margin:0 0 4px;font-size:20px;font-weight:700;\">").append(e(t)).append("</h1>");
        texto.append(t).append("\n");
        return this;
    }

    Correo parrafo(String t) {
        html.append("<p style=\"margin:0 0 16px;font-size:14px;line-height:1.5;color:").append(GRIS).append(";\">")
                .append(e(t)).append("</p>");
        texto.append(t).append("\n\n");
        return this;
    }

    /** Franja de aviso (ámbar), para lo que hay que atender ya. */
    Correo banda(String t) {
        html.append("<div style=\"margin:0 0 14px;padding:10px 12px;border-radius:8px;background:#fdf3dc;color:#7a4f00;")
                .append("font-size:14px;font-weight:700;\">").append(e(t)).append("</div>");
        texto.append(">> ").append(t).append("\n\n");
        return this;
    }

    /** Cuadros con números, de dos en dos. */
    Correo numeros(List<Numero> numeros) {
        html.append("<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" style=\"margin:0 0 8px;\">");
        for (int i = 0; i < numeros.size(); i += 2) {
            html.append("<tr>");
            for (int j = i; j < i + 2; j++) {
                html.append("<td width=\"50%\" style=\"padding:0 ").append(j == i ? "6px" : "0").append(" 8px ")
                        .append(j == i ? "0" : "6px").append(";\">");
                if (j < numeros.size()) {
                    Numero n = numeros.get(j);
                    html.append("<div style=\"background:").append(FONDO).append(";border-radius:8px;padding:10px 12px;\">")
                            .append("<div style=\"font-size:22px;font-weight:700;color:").append(n.tono()).append(";\">")
                            .append(e(n.valor())).append("</div><div style=\"font-size:12px;color:").append(GRIS)
                            .append(";\">").append(e(n.etiqueta())).append("</div></div>");
                    texto.append("  ").append(n.valor()).append("  ").append(n.etiqueta()).append("\n");
                }
                html.append("</td>");
            }
            html.append("</tr>");
        }
        html.append("</table>");
        texto.append("\n");
        return this;
    }

    /** Una lista con título; muestra hasta 10 filas y dice cuántas faltan. */
    Correo seccion(String titulo, List<Fila> filas) {
        if (filas.isEmpty()) {
            return this;
        }
        html.append("<h2 style=\"margin:18px 0 6px;font-size:14px;font-weight:700;\">").append(e(titulo)).append("</h2>")
                .append("<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\">");
        texto.append(titulo).append("\n");
        List<Fila> visibles = filas.size() > MAX_FILAS ? filas.subList(0, MAX_FILAS) : filas;
        for (Fila f : visibles) {
            fila(f.izquierda(), f.derecha());
        }
        if (filas.size() > MAX_FILAS) {
            fila("+" + (filas.size() - MAX_FILAS) + " más", "");
        }
        html.append("</table>");
        texto.append("\n");
        return this;
    }

    private void fila(String izq, String der) {
        html.append("<tr><td style=\"padding:7px 0;border-bottom:1px solid ").append(LINEA).append(";font-size:13px;\">")
                .append(e(izq)).append("</td><td align=\"right\" style=\"padding:7px 0 7px 8px;border-bottom:1px solid ")
                .append(LINEA).append(";font-size:13px;color:").append(GRIS).append(";\">").append(e(der))
                .append("</td></tr>");
        texto.append("  - ").append(izq).append(der.isEmpty() ? "" : " · " + der).append("\n");
    }

    Correo boton(String etiqueta, String url) {
        html.append("<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" style=\"margin-top:20px;\">")
                .append("<tr><td align=\"center\" style=\"background:#0f1b2d;border-radius:8px;\">")
                .append("<a href=\"").append(e(url)).append("\" style=\"display:block;padding:11px 16px;color:#ffffff;")
                .append("font-size:14px;font-weight:600;text-decoration:none;").append(FUENTE).append("\">")
                .append(e(etiqueta)).append("</a></td></tr></table>");
        texto.append(etiqueta).append(": ").append(url).append("\n\n");
        return this;
    }

    /** Cierra el correo con el motivo y la liga de baja. */
    String html(String motivo, String ligaBaja, String ligaAvisos) {
        html.append("</td></tr><tr><td style=\"").append(FUENTE).append("font-size:12px;line-height:1.5;color:")
                .append(GRIS).append(";padding:14px 4px;\">").append(e(motivo))
                .append(" <a href=\"").append(e(ligaBaja)).append("\" style=\"color:").append(GRIS)
                .append(";\">Dejar de recibirlo</a> · <a href=\"").append(e(ligaAvisos)).append("\" style=\"color:")
                .append(GRIS).append(";\">Mis avisos</a></td></tr></table></td></tr></table></body></html>");
        return html.toString();
    }

    /** Cierre para correos de la cuenta (no son avisos que se puedan apagar). */
    String htmlSinBaja(String motivo) {
        html.append("</td></tr><tr><td style=\"").append(FUENTE).append("font-size:12px;line-height:1.5;color:")
                .append(GRIS).append(";padding:14px 4px;\">").append(e(motivo))
                .append("</td></tr></table></td></tr></table></body></html>");
        return html.toString();
    }

    String textoSinBaja(String motivo) {
        return texto + "--\n" + motivo + "\n";
    }

    String texto(String motivo, String ligaBaja) {
        return texto + "--\n" + motivo + "\nDejar de recibirlo: " + ligaBaja + "\n";
    }

    static List<Fila> filas() {
        return new ArrayList<>();
    }

    static String e(String s) {
        if (s == null) {
            return "";
        }
        StringBuilder b = new StringBuilder(s.length() + 16);
        for (char c : s.toCharArray()) {
            switch (c) {
                case '<' -> b.append("&lt;");
                case '>' -> b.append("&gt;");
                case '&' -> b.append("&amp;");
                case '"' -> b.append("&quot;");
                case '\'' -> b.append("&#39;");
                default -> b.append(c);
            }
        }
        return b.toString();
    }
}
