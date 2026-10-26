package dev.ledgerline.sales;

import static dev.ledgerline.PdfLayout.BOLD;
import static dev.ledgerline.PdfLayout.NORMAL;
import static dev.ledgerline.PdfLayout.TITLE;
import static dev.ledgerline.PdfLayout.left;
import static dev.ledgerline.PdfLayout.right;
import static dev.ledgerline.PdfLayout.total;

import java.time.format.DateTimeFormatter;

import com.lowagie.text.Paragraph;
import com.lowagie.text.pdf.PdfPTable;

import dev.ledgerline.Company;
import dev.ledgerline.PdfLayout;
import dev.ledgerline.sales.SalesDtos.LineResponse;
import dev.ledgerline.sales.SalesDtos.QuoteResponse;

// Dessine le devis en PDF à partir des mêmes données que l'API : le PDF et l'écran affichent les mêmes montants.
final class QuotePdf {

	private QuotePdf() {
	}

	static byte[] render(Company company, QuoteResponse quote) {
		return PdfLayout.render(company, doc -> {
			doc.add(new Paragraph("DEVIS " + quote.number(), TITLE));
			doc.add(new Paragraph("Date : " + quote.createdAt().format(DateTimeFormatter.ofPattern("dd/MM/yyyy")), NORMAL));
			doc.add(PdfLayout.client(quote.partnerName(), quote.partnerIce()));
			doc.add(new Paragraph("État : " + quote.status(), NORMAL));
			doc.add(new Paragraph(" "));

			PdfPTable table = PdfLayout.table(new float[] { 2, 5, 1.5f, 1.2f, 2, 1.2f, 2 },
					"Réf.", "Désignation", "Qté", "Unité", "PU HT", "TVA %", "Total HT");
			for (LineResponse l : quote.lines()) {
				table.addCell(left(l.reference()));
				table.addCell(left(l.name()));
				table.addCell(right(l.quantity()));
				table.addCell(left(l.unit()));
				table.addCell(right(l.unitPrice()));
				table.addCell(right(l.vatRate()));
				table.addCell(right(l.totalExclVat()));
			}
			doc.add(table);

			doc.add(total("Total HT : " + quote.totalExclVat(), NORMAL));
			doc.add(total("TVA : " + quote.totalVat(), NORMAL));
			doc.add(total("Total TTC : " + quote.totalInclVat(), BOLD));
		});
	}

}
