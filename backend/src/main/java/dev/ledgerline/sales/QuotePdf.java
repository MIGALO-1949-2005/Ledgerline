package dev.ledgerline.sales;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.time.format.DateTimeFormatter;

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

import dev.ledgerline.sales.SalesDtos.LineResponse;
import dev.ledgerline.sales.SalesDtos.QuoteResponse;

// Dessine le devis en PDF à partir des mêmes données que l'API : le PDF et l'écran affichent les mêmes montants.
final class QuotePdf {

	private static final Font TITLE = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 18);

	private static final Font NORMAL = FontFactory.getFont(FontFactory.HELVETICA, 10);

	private static final Font BOLD = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10);

	private static final Font SMALL = FontFactory.getFont(FontFactory.HELVETICA_OBLIQUE, 8, Color.GRAY);

	private QuotePdf() {
	}

	static byte[] render(QuoteResponse quote) {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		Document doc = new Document(PageSize.A4, 40, 40, 40, 40);
		PdfWriter.getInstance(doc, out);
		doc.open();

		doc.add(new Paragraph("DEVIS " + quote.number(), TITLE));
		doc.add(new Paragraph("Date : " + quote.createdAt().format(DateTimeFormatter.ofPattern("dd/MM/yyyy")), NORMAL));
		doc.add(new Paragraph("Client : " + quote.partnerName(), NORMAL));
		doc.add(new Paragraph("État : " + quote.status(), NORMAL));
		doc.add(new Paragraph(" "));

		PdfPTable table = new PdfPTable(new float[] { 2, 5, 1.5f, 1.2f, 2, 1.2f, 2 });
		table.setWidthPercentage(100);
		for (String h : new String[] { "Réf.", "Désignation", "Qté", "Unité", "PU HT", "TVA %", "Total HT" }) {
			table.addCell(cell(h, BOLD, Element.ALIGN_LEFT));
		}
		for (LineResponse l : quote.lines()) {
			table.addCell(cell(l.reference(), NORMAL, Element.ALIGN_LEFT));
			table.addCell(cell(l.name(), NORMAL, Element.ALIGN_LEFT));
			table.addCell(cell(l.quantity(), NORMAL, Element.ALIGN_RIGHT));
			table.addCell(cell(l.unit(), NORMAL, Element.ALIGN_LEFT));
			table.addCell(cell(l.unitPrice(), NORMAL, Element.ALIGN_RIGHT));
			table.addCell(cell(l.vatRate(), NORMAL, Element.ALIGN_RIGHT));
			table.addCell(cell(l.totalExclVat(), NORMAL, Element.ALIGN_RIGHT));
		}
		doc.add(table);

		doc.add(total("Total HT : " + quote.totalExclVat(), NORMAL));
		doc.add(total("TVA : " + quote.totalVat(), NORMAL));
		doc.add(total("Total TTC : " + quote.totalInclVat(), BOLD));
		doc.add(new Paragraph(" "));
		doc.add(new Paragraph("Document d'exemple généré par Ledgerline (projet d'apprentissage).", SMALL));

		doc.close();
		return out.toByteArray();
	}

	private static PdfPCell cell(String text, Font font, int align) {
		PdfPCell cell = new PdfPCell(new Phrase(text, font));
		cell.setHorizontalAlignment(align);
		cell.setPadding(4);
		return cell;
	}

	private static Paragraph total(String text, Font font) {
		Paragraph p = new Paragraph(text, font);
		p.setAlignment(Element.ALIGN_RIGHT);
		return p;
	}

}
