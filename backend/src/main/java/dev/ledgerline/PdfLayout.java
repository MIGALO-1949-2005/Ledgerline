package dev.ledgerline;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.util.function.Consumer;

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

// Mise en page commune des documents PDF (devis, facture) : mêmes polices, mêmes tableaux, même pied de page.
public final class PdfLayout {

	public static final Font TITLE = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 18);

	public static final Font NORMAL = FontFactory.getFont(FontFactory.HELVETICA, 10);

	public static final Font BOLD = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10);

	private static final Font SMALL = FontFactory.getFont(FontFactory.HELVETICA_OBLIQUE, 8, Color.GRAY);

	private PdfLayout() {
	}

	// Ouvre un A4, laisse `body` écrire le contenu, ajoute le pied de page et renvoie les octets du PDF.
	public static byte[] render(Consumer<Document> body) {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		Document doc = new Document(PageSize.A4, 40, 40, 40, 40);
		PdfWriter.getInstance(doc, out);
		doc.open();
		body.accept(doc);
		doc.add(new Paragraph(" "));
		doc.add(new Paragraph("Document d'exemple généré par Ledgerline (projet d'apprentissage).", SMALL));
		doc.close();
		return out.toByteArray();
	}

	public static PdfPTable table(float[] widths, String... headers) {
		PdfPTable table = new PdfPTable(widths);
		table.setWidthPercentage(100);
		for (String h : headers) {
			table.addCell(cell(h, BOLD, Element.ALIGN_LEFT));
		}
		return table;
	}

	public static PdfPCell cell(String text, Font font, int align) {
		PdfPCell cell = new PdfPCell(new Phrase(text, font));
		cell.setHorizontalAlignment(align);
		cell.setPadding(4);
		return cell;
	}

	public static PdfPCell left(String text) {
		return cell(text, NORMAL, Element.ALIGN_LEFT);
	}

	public static PdfPCell right(String text) {
		return cell(text, NORMAL, Element.ALIGN_RIGHT);
	}

	public static Paragraph total(String text, Font font) {
		Paragraph p = new Paragraph(text, font);
		p.setAlignment(Element.ALIGN_RIGHT);
		return p;
	}

}
