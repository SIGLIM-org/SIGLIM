package mx.tecnm.morelia.siglim.reportes;

import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.dhatim.fastexcel.Workbook;
import org.dhatim.fastexcel.Worksheet;

/**
 * Exportación de un reporte a Excel ({@code .xlsx}) o PDF (RF-092, REP-011, DEC-221). Escribe el
 * título, los filtros aplicados y la fecha de generación, y después la tabla con los encabezados del
 * catálogo. Solo da formato: las filas ya vienen filtradas y acotadas al ámbito por el servicio.
 *
 * <p>Refs: B-28.1, RF-092, DEC-221, DEC-222
 */
final class ExportadorReportes {

    static final String TIPO_EXCEL = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    static final String TIPO_PDF = "application/pdf";

    private static final DateTimeFormatter FECHA_HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final Color ENCABEZADO = new Color(0xE8, 0xF0, 0xEA);

    private ExportadorReportes() {
    }

    /** Libro de Excel con una hoja: encabezado del reporte y tabla; los números quedan como números. */
    static byte[] excel(ReporteDto reporte) {
        ByteArrayOutputStream salida = new ByteArrayOutputStream();
        try {
            Workbook libro = new Workbook(salida, "SIGLIM", "1.0");
            Worksheet hoja = libro.newWorksheet(reporte.codigo());
            hoja.value(0, 0, reporte.codigo() + " · " + reporte.titulo());
            hoja.style(0, 0).bold().set();
            hoja.value(1, 0, subtitulo(reporte));
            List<ReporteDto.ColumnaDto> columnas = reporte.columnas();
            for (int c = 0; c < columnas.size(); c++) {
                hoja.value(3, c, columnas.get(c).titulo());
                hoja.style(3, c).bold().fillColor("E8F0EA").set();
            }
            int renglon = 4;
            for (Map<String, Object> fila : reporte.filas()) {
                for (int c = 0; c < columnas.size(); c++) {
                    Object valor = fila.get(columnas.get(c).clave());
                    if (valor instanceof Number numero) {
                        hoja.value(renglon, c, numero);
                    } else {
                        hoja.value(renglon, c, texto(valor));
                    }
                }
                renglon++;
            }
            libro.finish();
        } catch (IOException e) {
            throw new UncheckedIOException("No se pudo generar el Excel del reporte.", e);
        }
        return salida.toByteArray();
    }

    /** PDF carta horizontal con el encabezado del reporte y la tabla, que repite encabezados por página. */
    static byte[] pdf(ReporteDto reporte) {
        ByteArrayOutputStream salida = new ByteArrayOutputStream();
        Document documento = new Document(PageSize.LETTER.rotate(), 28, 28, 28, 28);
        PdfWriter.getInstance(documento, salida);
        documento.open();
        documento.add(new Paragraph(reporte.codigo() + " · " + reporte.titulo(),
                FontFactory.getFont(FontFactory.HELVETICA_BOLD, 14)));
        Paragraph subtitulo = new Paragraph(subtitulo(reporte), FontFactory.getFont(FontFactory.HELVETICA, 8));
        subtitulo.setSpacingAfter(8);
        documento.add(subtitulo);

        List<ReporteDto.ColumnaDto> columnas = reporte.columnas();
        PdfPTable tabla = new PdfPTable(columnas.size());
        tabla.setWidthPercentage(100);
        tabla.setHeaderRows(1);
        Font negrita = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 7);
        Font normal = FontFactory.getFont(FontFactory.HELVETICA, 7);
        for (ReporteDto.ColumnaDto columna : columnas) {
            PdfPCell celda = new PdfPCell(new Phrase(columna.titulo(), negrita));
            celda.setBackgroundColor(ENCABEZADO);
            tabla.addCell(celda);
        }
        for (Map<String, Object> fila : reporte.filas()) {
            for (ReporteDto.ColumnaDto columna : columnas) {
                Object valor = fila.get(columna.clave());
                PdfPCell celda = new PdfPCell(new Phrase(texto(valor), normal));
                if (valor instanceof Number) {
                    celda.setHorizontalAlignment(Element.ALIGN_RIGHT);
                }
                tabla.addCell(celda);
            }
        }
        if (reporte.filas().isEmpty()) {
            PdfPCell vacio = new PdfPCell(new Phrase("Sin filas con estos filtros.", normal));
            vacio.setColspan(columnas.size());
            tabla.addCell(vacio);
        }
        documento.add(tabla);
        documento.close();
        return salida.toByteArray();
    }

    /** Nombre del archivo: código del reporte y día de generación ({@code REP-001_2027-01-10}). */
    static String nombreArchivo(ReporteDto reporte, String extension) {
        return reporte.codigo() + "_" + reporte.generadoEn().toLocalDate() + "." + extension;
    }

    private static String subtitulo(ReporteDto reporte) {
        String filtros = reporte.filtros().isEmpty() ? "sin filtros"
                : reporte.filtros().entrySet().stream()
                        .map(filtro -> filtro.getKey() + " = " + filtro.getValue())
                        .collect(Collectors.joining(", "));
        return "Generado el " + reporte.generadoEn().format(FECHA_HORA) + " · " + reporte.filas().size()
                + " filas · Filtros: " + filtros;
    }

    private static String texto(Object valor) {
        return switch (valor) {
            case null -> "";
            case OffsetDateTime fecha -> fecha.format(FECHA_HORA);
            case LocalDate dia -> dia.format(FECHA);
            case Boolean si -> si ? "Sí" : "No";
            default -> valor.toString();
        };
    }
}
