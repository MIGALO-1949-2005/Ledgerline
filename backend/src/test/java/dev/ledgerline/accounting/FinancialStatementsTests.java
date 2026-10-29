package dev.ledgerline.accounting;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

import dev.ledgerline.accounting.FinancialStatements.AccountTotal;
import dev.ledgerline.accounting.FinancialStatements.BalanceSheet;
import dev.ledgerline.accounting.FinancialStatements.IncomeStatement;
import dev.ledgerline.accounting.FinancialStatements.Line;
import dev.ledgerline.accounting.FinancialStatements.Section;

// Chiffres faits à la main : une facture de 1 200 TTC (1 000 HT + 200 TVA), payée 600 par la banque,
// et un achat de 480 TTC (400 HT + 80 TVA) pas encore payé.
class FinancialStatementsTests {

	private static final LocalDate DAY = LocalDate.of(2026, 12, 31);

	private static AccountTotal total(String code, String debit, String credit) {
		return new AccountTotal(code, "Compte " + code, new BigDecimal(debit), new BigDecimal(credit));
	}

	private static final List<AccountTotal> YEAR = List.of(
			total("3421", "1200.00", "600.00"), // clients : reste 600 à encaisser
			total("3455", "80.00", "0.00"), // TVA récupérable
			total("4411", "0.00", "480.00"), // fournisseurs : 480 à payer
			total("4455", "0.00", "200.00"), // TVA facturée
			total("5141", "600.00", "0.00"), // banque
			total("6111", "400.00", "0.00"), // achats
			total("7111", "0.00", "1000.00")); // ventes

	private static List<Line> lines(List<Section> sections, int index) {
		return sections.get(index).lines();
	}

	@Test
	void theBalanceSheetBalancesWithTheResultInTheLiabilities() {
		BalanceSheet b = FinancialStatements.balanceSheet(DAY, YEAR);

		assertThat(lines(b.assets(), 1)).containsExactly(new Line("3421", "Compte 3421", "600.00"),
				new Line("3455", "Compte 3455", "80.00"));
		assertThat(lines(b.assets(), 2)).containsExactly(new Line("5141", "Compte 5141", "600.00"));
		// Résultat : 1 000 de ventes − 400 d'achats = 600 de bénéfice (1191).
		assertThat(lines(b.liabilities(), 0))
			.containsExactly(new Line("1191", "Résultat net (cumulé, sans clôture)", "600.00"));
		assertThat(lines(b.liabilities(), 1)).containsExactly(new Line("4411", "Compte 4411", "480.00"),
				new Line("4455", "Compte 4455", "200.00"));
		assertThat(b.totalAssets()).isEqualTo("1280.00").isEqualTo(b.totalLiabilities());
	}

	@Test
	void anOverdraftGoesToTheLiabilitiesAndALossIsNegative() {
		// La caisse paie 1 000 de charges qu'elle n'a pas : découvert de 1 000, perte de 1 000.
		BalanceSheet b = FinancialStatements.balanceSheet(DAY,
				List.of(total("5161", "0.00", "1000.00"), total("6111", "1000.00", "0.00")));

		assertThat(b.assets()).allSatisfy(s -> assertThat(s.lines()).isEmpty());
		assertThat(lines(b.liabilities(), 2)).containsExactly(new Line("5161", "Compte 5161", "1000.00"));
		assertThat(lines(b.liabilities(), 0))
			.containsExactly(new Line("1199", "Résultat net (cumulé, sans clôture)", "-1000.00"));
		assertThat(b.totalAssets()).isEqualTo("0.00").isEqualTo(b.totalLiabilities());
	}

	@Test
	void theIncomeStatementGoesFromOperatingToNetResult() {
		List<AccountTotal> year = new java.util.ArrayList<>(YEAR);
		year.add(total("7381", "0.00", "30.00")); // intérêts reçus
		year.add(total("6311", "10.00", "0.00")); // intérêts payés
		year.add(total("6701", "100.00", "0.00")); // impôt sur les résultats

		IncomeStatement c = FinancialStatements.incomeStatement(DAY.withDayOfYear(1), DAY, year);

		assertThat(c.sections().get(0).total()).isEqualTo("1000.00"); // produits d'exploitation
		assertThat(c.sections().get(1).total()).isEqualTo("400.00"); // charges d'exploitation
		assertThat(c.operatingResult()).isEqualTo("600.00");
		assertThat(c.financialResult()).isEqualTo("20.00");
		assertThat(c.nonCurrentResult()).isEqualTo("0.00");
		assertThat(c.sections().get(6).total()).isEqualTo("100.00");
		assertThat(c.netResult()).isEqualTo("520.00"); // 600 + 20 + 0 − 100
	}

	@Test
	void theNetResultIsTheSameInBothStatements() {
		BalanceSheet b = FinancialStatements.balanceSheet(DAY, YEAR);
		IncomeStatement c = FinancialStatements.incomeStatement(DAY.withDayOfYear(1), DAY, YEAR);
		assertThat(lines(b.liabilities(), 0).get(0).amount()).isEqualTo(c.netResult());
	}

	@Test
	void anAccountOutsideTheCgncHeadingsIsAnError() {
		assertThatThrownBy(() -> FinancialStatements.incomeStatement(DAY, DAY, List.of(total("6999", "1.00", "0.00"))))
			.hasMessageContaining("6999");
	}

}
