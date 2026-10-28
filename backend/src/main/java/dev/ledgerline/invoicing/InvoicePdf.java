package dev.ledgerline.invoicing;

import static dev.ledgerline.PdfLayout.BOLD;
import static dev.ledgerline.PdfLayout.NORMAL;
import static dev.ledgerline.PdfLayout.TITLE;
import static dev.ledgerline.PdfLayout.left;
import static dev.ledgerline.PdfLayout.right;
import static dev.ledgerline.PdfLayout.total;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

import com.lowagie.text.Paragraph;
import com.lowagie.text.pdf.PdfPTable;

import dev.ledgerline.Company;
import dev.ledgerline.PdfLayout;
import dev.ledgerline.invoicing.InvoiceDtos.InvoiceResponse;
import dev.ledgerline.invoicing.InvoiceDtos.LineResponse;
import dev.ledgerline.invoicing.InvoiceDtos.PaymentResponse;
import dev.ledgerline.invoicing.InvoiceDtos.VatResponse;

// La facture en PDF : mêmes données que l'écran (lignes, TVA par taux, paiements, reste dû).
final class InvoicePdf {

	private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

	private InvoicePdf() {
	}

	static byte[] render(Company company, InvoiceResponse invoice) {
		InvoiceDtos.InvoiceSummary s = invoice.summary();
		return PdfLayout.render(company, doc -> {
			doc.add(new Paragraph("FACTURE " + s.number(), TITLE));
			doc.add(new Paragraph("Date : " + date(s.issuedOn()) + " · échéance : " + date(s.dueOn()), NORMAL));
			doc.add(PdfLayout.client(s.partnerName(), invoice.partnerIce()));
			doc.add(new Paragraph("Commande : " + s.orderNumber()
					+ (invoice.deliveryRefs() == null ? "" : " · livraisons : " + invoice.deliveryRefs()), NORMAL));
			doc.add(new Paragraph(" "));

			PdfPTable lines = PdfLayout.table(new float[] { 2, 5, 1.5f, 1.2f, 2, 1.2f, 2 },
					"Réf.", "Désignation", "Qté", "Unité", "PU HT", "TVA %", "Total HT");
			for (LineResponse l : invoice.lines()) {
				lines.addCell(left(l.reference()));
				lines.addCell(left(l.name()));
				lines.addCell(right(l.quantity()));
				lines.addCell(left(l.unit()));
				lines.addCell(right(l.unitPrice()));
				lines.addCell(right(l.vatRate()));
				lines.addCell(right(l.totalExclVat()));
			}
			doc.add(lines);
			doc.add(new Paragraph(" "));

			PdfPTable vat = PdfLayout.table(new float[] { 1, 2, 2 }, "Taux TVA", "Base HT", "TVA");
			for (VatResponse v : invoice.vatByRate()) {
				vat.addCell(right(v.rate() + " %"));
				vat.addCell(right(v.base()));
				vat.addCell(right(v.vat()));
			}
			vat.setWidthPercentage(50);
			vat.setHorizontalAlignment(PdfPTable.ALIGN_RIGHT);
			doc.add(vat);

			doc.add(total("Total HT : " + invoice.totalExclVat(), NORMAL));
			doc.add(total("TVA : " + invoice.totalVat(), NORMAL));
			doc.add(total("Total TTC : " + s.totalInclVat(), BOLD));
			doc.add(new Paragraph(" "));
			doc.add(new Paragraph("Arrêtée la présente facture à la somme de : " + invoice.totalInWords() + " TTC.", NORMAL));
			if (!invoice.payments().isEmpty()) {
				doc.add(new Paragraph(" "));
				doc.add(new Paragraph("Paiements reçus", BOLD));
				for (PaymentResponse p : invoice.payments()) {
					doc.add(new Paragraph("%s · %s%s · %s".formatted(date(p.paidOn()), p.method(),
							p.reference() == null ? "" : " (" + p.reference() + ")", p.amount()), NORMAL));
				}
			}
			doc.add(total("Reste à payer : " + s.remaining(), BOLD));
		});
	}

	private static String date(LocalDate d) {
		return d.format(DATE);
	}

}
