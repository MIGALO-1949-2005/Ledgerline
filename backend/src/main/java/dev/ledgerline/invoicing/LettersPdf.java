package dev.ledgerline.invoicing;

import static dev.ledgerline.PdfLayout.BOLD;
import static dev.ledgerline.PdfLayout.NORMAL;
import static dev.ledgerline.PdfLayout.TITLE;
import static dev.ledgerline.PdfLayout.left;
import static dev.ledgerline.PdfLayout.right;
import static dev.ledgerline.PdfLayout.total;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;

import com.lowagie.text.Document;
import com.lowagie.text.Paragraph;
import com.lowagie.text.pdf.PdfPTable;

import dev.ledgerline.AmountInWords;
import dev.ledgerline.Company;
import dev.ledgerline.PdfLayout;

// L'avoir et les lettres de relance, avec la même mise en page que le devis et la facture.
final class LettersPdf {

	private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

	private LettersPdf() {
	}

	static byte[] creditNote(Company company, Invoice invoice) {
		CreditNote c = invoice.getCreditNote();
		return PdfLayout.render(company, doc -> {
			doc.add(new Paragraph("AVOIR " + c.number(), TITLE));
			doc.add(new Paragraph("Date : " + date(c.getIssuedOn()), NORMAL));
			doc.add(PdfLayout.client(invoice.getPartnerName(), invoice.getPartnerIce()));
			doc.add(new Paragraph("Annule la facture " + invoice.number() + " du " + date(invoice.getIssuedOn()), BOLD));
			doc.add(new Paragraph("Motif : " + c.getReason(), NORMAL));
			doc.add(new Paragraph(" "));

			PdfPTable lines = PdfLayout.table(new float[] { 2, 5, 1.5f, 1.2f, 2 }, "Réf.", "Désignation", "Qté", "Unité", "PU HT");
			for (InvoiceLine l : invoice.getLines()) {
				lines.addCell(left(l.getReference()));
				lines.addCell(left(l.getName()));
				lines.addCell(right(l.getQuantity().stripTrailingZeros().toPlainString()));
				lines.addCell(left(l.getUnit()));
				lines.addCell(right(l.getUnitPrice().toPlainString()));
			}
			doc.add(lines);
			// Un avoir porte des montants « en faveur du client » : on les écrit en négatif.
			doc.add(total("Total HT : -" + c.getTotalExclVat(), NORMAL));
			doc.add(total("TVA : -" + c.getTotalVat(), NORMAL));
			doc.add(total("Total TTC : -" + c.getTotalInclVat(), BOLD));
			doc.add(new Paragraph(" "));
			doc.add(new Paragraph("Arrêté le présent avoir à la somme de : " + AmountInWords.sentence(c.getTotalInclVat()) + " TTC.", NORMAL));
		});
	}

	static byte[] reminder(Company company, Invoice invoice, Reminder reminder) {
		return PdfLayout.render(company, doc -> {
			doc.add(new Paragraph("À l'attention de : " + invoice.getPartnerName()
					+ (invoice.getPartnerIce() == null ? "" : " (ICE : " + invoice.getPartnerIce() + ")"), NORMAL));
			doc.add(new Paragraph("Le " + date(reminder.getSentOn()), NORMAL));
			doc.add(new Paragraph(" "));
			doc.add(new Paragraph(reminder.getLevel().title().toUpperCase() + " – facture " + invoice.number(), TITLE));
			doc.add(new Paragraph(" "));
			doc.add(new Paragraph("Madame, Monsieur,", NORMAL));
			doc.add(new Paragraph(" "));
			body(doc, invoice, reminder);
			doc.add(new Paragraph(" "));
			doc.add(new Paragraph("Si votre règlement a été envoyé entre-temps, merci de ne pas tenir compte de ce courrier.", NORMAL));
			doc.add(new Paragraph(" "));
			doc.add(new Paragraph("Veuillez agréer, Madame, Monsieur, nos salutations distinguées.", NORMAL));
			doc.add(new Paragraph(" "));
			doc.add(new Paragraph("Le service comptabilité", BOLD));
		});
	}

	// Le ton monte avec le niveau : rappel courtois, relance ferme, puis mise en demeure avec délai.
	private static void body(Document doc, Invoice invoice, Reminder reminder) {
		String facts = "la facture %s du %s, d'un montant restant dû de %s TTC, échue le %s (%d jours de retard)"
			.formatted(invoice.number(), date(invoice.getIssuedOn()), invoice.remaining(), date(invoice.getDueOn()),
					ChronoUnit.DAYS.between(invoice.getDueOn(), reminder.getSentOn()));
		String text = switch (reminder.getLevel()) {
			case RAPPEL -> "Sauf erreur de notre part, " + facts
					+ " n'a pas encore été réglée. Nous vous remercions de bien vouloir procéder à son paiement.";
			case RELANCE -> "Malgré notre précédent rappel, " + facts
					+ " reste impayée. Nous vous demandons de la régler sous 8 jours.";
			case MISE_EN_DEMEURE -> "Malgré nos relances, " + facts
					+ " reste impayée. Par la présente, nous vous mettons en demeure de la régler sous 8 jours. "
					+ "À défaut, nous engagerons une procédure de recouvrement.";
		};
		doc.add(new Paragraph(text, NORMAL));
	}

	private static String date(LocalDate d) {
		return d.format(DATE);
	}

}
