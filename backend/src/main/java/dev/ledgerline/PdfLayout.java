package dev.ledgerline;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.openpdf.text.Document;
import org.openpdf.text.Element;
import org.openpdf.text.Font;
import org.openpdf.text.FontFactory;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Phrase;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPTable;
import org.openpdf.text.pdf.PdfWriter;

// Mise en page commune des documents PDF (devis, facture, avoir, lettres) : mêmes polices, mêmes tableaux,
// même en-tête et même pied de page avec l'identité légale de la société.
public final class PdfLayout {

	public static final Font TITLE = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 18);

	public static final Font NORMAL = FontFactory.getFont(FontFactory.HELVETICA, 10);

	public static final Font BOLD = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10);

	private static final Font SMALL = FontFactory.getFont(FontFactory.HELVETICA_OBLIQUE, 8, Color.GRAY);

	private PdfLayout() {
	}

	// Ouvre un A4 : en-tête de la société, contenu écrit par `body`, puis pied de page avec les identifiants légaux.
	public static byte[] render(Company company, Consumer<Document> body) {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		Document doc = new Document(PageSize.A4, 40, 40, 40, 40);
		PdfWriter.getInstance(doc, out);
		doc.open();
		doc.add(new Paragraph(company.name(), BOLD));
		doc.add(new Paragraph(company.address(), NORMAL));
		String contact = Stream.of(company.phone(), company.email())
			.filter(s -> s != null && !s.isBlank())
			.collect(Collectors.joining(" · "));
		if (!contact.isEmpty()) {
			doc.add(new Paragraph(contact, NORMAL));
		}
		doc.add(new Paragraph(" "));
		body.accept(doc);
		doc.add(new Paragraph(" "));
		doc.add(new Paragraph(company.name() + " · " + company.legalLine(), SMALL));
		doc.add(new Paragraph("Document d'exemple généré par Ledgerline (projet d'apprentissage).", SMALL));
		doc.close();
		return out.toByteArray();
	}

	// « Client : Alpha · ICE : 001… » ; l'ICE n'apparaît que s'il est connu (un particulier n'en a pas).
	public static Paragraph client(String name, String ice) {
		return new Paragraph("Client : " + name + (ice == null ? "" : " · ICE : " + ice), NORMAL);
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
