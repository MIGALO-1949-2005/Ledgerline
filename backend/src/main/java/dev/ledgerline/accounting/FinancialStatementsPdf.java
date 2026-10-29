package dev.ledgerline.accounting;

import static dev.ledgerline.PdfLayout.BOLD;
import static dev.ledgerline.PdfLayout.NORMAL;
import static dev.ledgerline.PdfLayout.TITLE;
import static dev.ledgerline.PdfLayout.left;
import static dev.ledgerline.PdfLayout.right;

import java.time.format.DateTimeFormatter;
import java.util.List;

import com.lowagie.text.Element;
import com.lowagie.text.Paragraph;
import com.lowagie.text.pdf.PdfPTable;

import dev.ledgerline.Company;
import dev.ledgerline.PdfLayout;
import dev.ledgerline.accounting.FinancialStatements.BalanceSheet;
import dev.ledgerline.accounting.FinancialStatements.IncomeStatement;
import dev.ledgerline.accounting.FinancialStatements.Line;
import dev.ledgerline.accounting.FinancialStatements.Section;

// Le bilan et le CPC en PDF : chaque rubrique, ses comptes, son total ; puis les totaux ou les résultats.
final class FinancialStatementsPdf {

	private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

	private FinancialStatementsPdf() {
	}

	static byte[] balanceSheet(Company company, BalanceSheet b) {
		return PdfLayout.render(company, doc -> {
			doc.add(new Paragraph("BILAN au " + b.at().format(DATE), TITLE));
			doc.add(new Paragraph("Résultat cumulé, sans écriture de clôture ; stock au dernier inventaire.", NORMAL));
			doc.add(new Paragraph(" "));
			doc.add(table("ACTIF", b.assets(), "TOTAL ACTIF", b.totalAssets()));
			doc.add(new Paragraph(" "));
			doc.add(table("PASSIF", b.liabilities(), "TOTAL PASSIF", b.totalLiabilities()));
		});
	}

	static byte[] incomeStatement(Company company, IncomeStatement c) {
		return PdfLayout.render(company, doc -> {
			doc.add(new Paragraph("COMPTE DE PRODUITS ET CHARGES (CPC)", TITLE));
			doc.add(new Paragraph("Du " + c.from().format(DATE) + " au " + c.to().format(DATE), NORMAL));
			doc.add(new Paragraph(" "));
			List<Section> s = c.sections();
			PdfPTable table = PdfLayout.table(new float[] { 1.5f, 6, 2 }, "Compte", "Rubrique", "Montant");
			rows(table, s.subList(0, 2));
			result(table, "RÉSULTAT D'EXPLOITATION", c.operatingResult());
			rows(table, s.subList(2, 4));
			result(table, "RÉSULTAT FINANCIER", c.financialResult());
			rows(table, s.subList(4, 6));
			result(table, "RÉSULTAT NON COURANT", c.nonCurrentResult());
			rows(table, s.subList(6, 7));
			result(table, "RÉSULTAT NET", c.netResult());
			doc.add(table);
		});
	}

	private static PdfPTable table(String side, List<Section> sections, String totalLabel, String total) {
		PdfPTable table = PdfLayout.table(new float[] { 1.5f, 6, 2 }, "Compte", side, "Montant");
		rows(table, sections);
		result(table, totalLabel, total);
		return table;
	}

	// Une rubrique : son titre, ses comptes, puis son total.
	private static void rows(PdfPTable table, List<Section> sections) {
		for (Section s : sections) {
			table.addCell(left(""));
			table.addCell(PdfLayout.cell(s.title(), BOLD, Element.ALIGN_LEFT));
			table.addCell(left(""));
			for (Line l : s.lines()) {
				table.addCell(left(l.accountCode()));
				table.addCell(left(l.accountName()));
				table.addCell(right(l.amount()));
			}
			table.addCell(left(""));
			table.addCell(left("Total " + s.title()));
			table.addCell(right(s.total()));
		}
	}

	private static void result(PdfPTable table, String label, String amount) {
		table.addCell(left(""));
		table.addCell(PdfLayout.cell(label, BOLD, Element.ALIGN_LEFT));
		table.addCell(PdfLayout.cell(amount, BOLD, Element.ALIGN_RIGHT));
	}

}
