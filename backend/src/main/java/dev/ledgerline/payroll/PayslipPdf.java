package dev.ledgerline.payroll;

import static dev.ledgerline.PdfLayout.BOLD;
import static dev.ledgerline.PdfLayout.NORMAL;
import static dev.ledgerline.PdfLayout.TITLE;
import static dev.ledgerline.PdfLayout.left;
import static dev.ledgerline.PdfLayout.right;

import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

import org.openpdf.text.Element;
import org.openpdf.text.Paragraph;
import org.openpdf.text.pdf.PdfPTable;

import dev.ledgerline.Company;
import dev.ledgerline.PdfLayout;
import dev.ledgerline.payroll.PayrollDtos.PayslipResponse;

// Le bulletin de paie en PDF : les gains, chaque retenue avec sa base et son taux, le net, puis la part patronale.
final class PayslipPdf {

	private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.FRENCH);

	private PayslipPdf() {
	}

	static byte[] render(Company company, PayslipResponse p) {
		BigDecimal capped = new BigDecimal(p.gross()).min(PayrollRates.SOCIAL_CEILING);
		return PdfLayout.render(company, doc -> {
			doc.add(new Paragraph("BULLETIN DE PAIE – " + p.period().format(MONTH), TITLE));
			doc.add(new Paragraph("Salarié : " + p.employeeName() + (p.jobTitle() == null ? "" : " · " + p.jobTitle()), NORMAL));
			doc.add(new Paragraph("N° CNSS : " + (p.cnssNumber() == null ? "—" : p.cnssNumber()) + " · Personnes à charge : "
					+ p.dependents(), NORMAL));
			doc.add(new Paragraph(" "));

			PdfPTable t = PdfLayout.table(new float[] { 5, 2, 1.3f, 2 }, "Rubrique", "Base", "Taux", "Montant");
			row(t, "Salaire de base", "", "", p.baseSalary());
			if (new BigDecimal(p.absenceDeduction()).signum() != 0) {
				row(t, "Absences non payées (" + p.absenceDays() + " j)", p.baseSalary(), "÷ 26 j", "-" + p.absenceDeduction());
			}
			if (new BigDecimal(p.overtimePay()).signum() != 0) {
				row(t, "Heures supplémentaires (" + p.overtimeHours() + " h)", p.baseSalary(), "÷ 191 h × 125 %", p.overtimePay());
			}
			if (new BigDecimal(p.bonus()).signum() != 0) {
				row(t, "Prime", "", "", p.bonus());
			}
			row(t, "Salaire brut", "", "", p.gross());
			row(t, "CNSS (prestations sociales)", capped.toPlainString(), "4,48 %", "-" + p.cnss());
			row(t, "IPE (perte d'emploi)", capped.toPlainString(), "0,19 %", "-" + p.ipe());
			row(t, "AMO", p.gross(), "2,26 %", "-" + p.amo());
			row(t, "Frais professionnels (déduction pour l'IR)", "", "", p.professionalExpenses());
			row(t, "Revenu net imposable", "", "", p.taxableIncome());
			row(t, "IR selon le barème", p.taxableIncome(), "", p.irBeforeFamily());
			row(t, "Charges de famille", "", "", "-" + p.familyDeduction());
			row(t, "IR retenu", "", "", "-" + p.ir());
			t.addCell(PdfLayout.cell("NET À PAYER", BOLD, Element.ALIGN_LEFT));
			t.addCell(left(""));
			t.addCell(left(""));
			t.addCell(PdfLayout.cell(p.net(), BOLD, Element.ALIGN_RIGHT));
			doc.add(t);
			doc.add(new Paragraph(" "));

			doc.add(new Paragraph("Part patronale (payée en plus par l'employeur)", BOLD));
			PdfPTable e = PdfLayout.table(new float[] { 5, 2, 1.3f, 2 }, "Cotisation", "Base", "Taux", "Montant");
			row(e, "CNSS (prestations sociales)", capped.toPlainString(), "8,98 %", p.employerCnss());
			row(e, "IPE (perte d'emploi)", capped.toPlainString(), "0,38 %", p.employerIpe());
			row(e, "AMO", p.gross(), "4,11 %", p.employerAmo());
			row(e, "Allocations familiales", p.gross(), "6,40 %", p.familyAllowance());
			row(e, "Taxe de formation professionnelle", p.gross(), "1,60 %", p.trainingTax());
			doc.add(e);
			doc.add(PdfLayout.total("Coût total pour l'employeur : " + p.employerCost() + " DH", BOLD));
		});
	}

	private static void row(PdfPTable t, String label, String base, String rate, String amount) {
		t.addCell(left(label));
		t.addCell(right(base));
		t.addCell(right(rate));
		t.addCell(right(amount));
	}

}
