package dev.ledgerline.sales;

import static dev.ledgerline.PdfLayout.BOLD;
import static dev.ledgerline.PdfLayout.NORMAL;
import static dev.ledgerline.PdfLayout.TITLE;
import static dev.ledgerline.PdfLayout.left;
import static dev.ledgerline.PdfLayout.right;

import java.time.format.DateTimeFormatter;

import com.lowagie.text.Paragraph;
import com.lowagie.text.pdf.PdfPTable;

import dev.ledgerline.Company;
import dev.ledgerline.PdfLayout;

// Le bon de livraison en PDF : il part avec la marchandise, sans prix, et le client le signe à la réception.
final class DeliveryPdf {

	private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

	private DeliveryPdf() {
	}

	static byte[] render(Company company, DeliveryNote note) {
		SalesOrder order = note.getSalesOrder();
		return PdfLayout.render(company, doc -> {
			doc.add(new Paragraph("BON DE LIVRAISON " + note.number(), TITLE));
			doc.add(new Paragraph("Date : " + note.getDeliveredOn().format(DATE), NORMAL));
			doc.add(PdfLayout.client(order.getQuote().getPartner().getName(), order.getQuote().getPartner().getIce()));
			doc.add(new Paragraph("Commande : " + order.number(), NORMAL));
			doc.add(new Paragraph(" "));

			PdfPTable lines = PdfLayout.table(new float[] { 2, 6, 1.2f, 1.8f }, "Réf.", "Désignation", "Unité", "Qté livrée");
			for (DeliveryLine l : note.getLines()) {
				lines.addCell(left(l.getQuoteLine().getProduct().getReference()));
				lines.addCell(left(l.getQuoteLine().getProduct().getName()));
				lines.addCell(left(l.getQuoteLine().getProduct().getUnit().name()));
				lines.addCell(right(l.getQuantity().stripTrailingZeros().toPlainString()));
			}
			doc.add(lines);
			doc.add(new Paragraph(" "));
			doc.add(new Paragraph("Marchandise reçue en bon état.", NORMAL));
			doc.add(new Paragraph(" "));
			doc.add(new Paragraph("Signature et cachet du client :", BOLD));
			doc.add(new Paragraph(" "));
			doc.add(new Paragraph(" "));
		});
	}

}
