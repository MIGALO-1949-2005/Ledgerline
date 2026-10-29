package dev.ledgerline.accounting;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// États de synthèse CGNC, calculés depuis les écritures :
// - bilan à une date : actif (ce que l'entreprise possède) = passif (ce qu'elle doit + son résultat) ;
// - CPC sur une période : produits (classe 7) − charges (classe 6) = résultat.
// Le stock (3111 / 6114) est à jour au dernier inventaire (étape 17) : avant le premier, les achats non revendus
// restent en charges.
// shortcut: pas de clôture d'exercice : le résultat du bilan cumule toutes les années. Pour un vrai exercice,
// passer l'écriture d'affectation du résultat.
@Service
public class FinancialStatements {

	public record Line(String accountCode, String accountName, String amount) {
	}

	public record Section(String title, List<Line> lines, String total) {
	}

	public record BalanceSheet(LocalDate at, List<Section> assets, String totalAssets, List<Section> liabilities,
			String totalLiabilities) {
	}

	public record IncomeStatement(LocalDate from, LocalDate to, List<Section> sections, String operatingResult,
			String financialResult, String nonCurrentResult, String netResult) {
	}

	// Les totaux d'un compte sur la période demandée : la matière première des deux états.
	record AccountTotal(String code, String name, BigDecimal debit, BigDecimal credit) {

		BigDecimal debitBalance() {
			return debit.subtract(credit);
		}

		int accountClass() {
			return code.charAt(0) - '0';
		}

	}

	private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2);

	private final JdbcTemplate jdbc;

	public FinancialStatements(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	// Le bilan regarde TOUT ce qui s'est passé jusqu'à la date (une photo), le CPC seulement la période (un film).
	@Transactional(readOnly = true)
	public BalanceSheet balanceSheet(LocalDate at) {
		return balanceSheet(at, totals(LocalDate.of(1900, 1, 1), at, ""));
	}

	@Transactional(readOnly = true)
	public IncomeStatement incomeStatement(LocalDate from, LocalDate to) {
		// La clôture solde les comptes 6 et 7 : le CPC d'une année close l'ignore, sinon il serait vide.
		return incomeStatement(from, to, totals(from, to, " AND e.source_type <> 'CLOTURE'"));
	}

	// Actif : classes 2 et 3, et la trésorerie (classe 5) quand elle est positive.
	// Passif : classes 1 et 4, la trésorerie négative (un découvert), et le résultat (produits − charges).
	// Un compte de classe 3 ou 4 au solde « à l'envers » (client qui a trop payé) garde sa place, en négatif.
	static BalanceSheet balanceSheet(LocalDate at, List<AccountTotal> totals) {
		List<Line> c2 = new ArrayList<>(), c3 = new ArrayList<>(), cashAssets = new ArrayList<>();
		List<Line> c1 = new ArrayList<>(), c4 = new ArrayList<>(), cashLiabilities = new ArrayList<>();
		BigDecimal result = ZERO;
		for (AccountTotal t : totals) {
			BigDecimal asset = t.debitBalance();
			switch (t.accountClass()) {
				case 1 -> add(c1, t, asset.negate());
				case 2 -> add(c2, t, asset);
				case 3 -> add(c3, t, asset);
				case 4 -> add(c4, t, asset.negate());
				case 5 -> add(asset.signum() >= 0 ? cashAssets : cashLiabilities, t, asset.abs());
				case 6, 7 -> result = result.subtract(asset); // produits (crédit) − charges (débit)
				default -> throw new IllegalStateException("Classe de compte inconnue : " + t.code());
			}
		}
		if (result.signum() != 0) {
			// 1191 si bénéfice, 1199 si perte : la ligne « résultat net de l'exercice » du CGNC.
			c1.add(new Line(result.signum() > 0 ? "1191" : "1199", "Résultat net (cumulé, sans clôture)", text(result)));
		}
		List<Section> assets = List.of(section("Actif immobilisé (classe 2)", c2),
				section("Actif circulant hors trésorerie (classe 3)", c3), section("Trésorerie – actif (classe 5)", cashAssets));
		List<Section> liabilities = List.of(section("Financement permanent (classe 1)", c1),
				section("Passif circulant hors trésorerie (classe 4)", c4),
				section("Trésorerie – passif (classe 5)", cashLiabilities));
		return new BalanceSheet(at, assets, total(assets), liabilities, total(liabilities));
	}

	// Le CPC par niveaux : exploitation (71 / 61), financier (73 / 63), non courant (75 / 65), puis l'impôt (67).
	static IncomeStatement incomeStatement(LocalDate from, LocalDate to, List<AccountTotal> totals) {
		List<Line> p71 = new ArrayList<>(), c61 = new ArrayList<>(), p73 = new ArrayList<>(), c63 = new ArrayList<>();
		List<Line> p75 = new ArrayList<>(), c65 = new ArrayList<>(), c67 = new ArrayList<>();
		for (AccountTotal t : totals) {
			if (t.accountClass() < 6) {
				continue; // les classes 1 à 5 vont au bilan
			}
			BigDecimal charge = t.debitBalance();
			switch (t.code().substring(0, 2)) {
				case "71" -> add(p71, t, charge.negate());
				case "61" -> add(c61, t, charge);
				case "73" -> add(p73, t, charge.negate());
				case "63" -> add(c63, t, charge);
				case "75" -> add(p75, t, charge.negate());
				case "65" -> add(c65, t, charge);
				case "67" -> add(c67, t, charge);
				default -> throw new IllegalStateException("Compte hors des rubriques du CPC : " + t.code());
			}
		}
		Section operatingIncome = section("Produits d'exploitation (71)", p71);
		Section operatingCharges = section("Charges d'exploitation (61)", c61);
		Section financialIncome = section("Produits financiers (73)", p73);
		Section financialCharges = section("Charges financières (63)", c63);
		Section nonCurrentIncome = section("Produits non courants (75)", p75);
		Section nonCurrentCharges = section("Charges non courantes (65)", c65);
		Section tax = section("Impôts sur les résultats (67)", c67);
		BigDecimal operating = minus(operatingIncome, operatingCharges);
		BigDecimal financial = minus(financialIncome, financialCharges);
		BigDecimal nonCurrent = minus(nonCurrentIncome, nonCurrentCharges);
		BigDecimal net = operating.add(financial).add(nonCurrent).subtract(new BigDecimal(tax.total()));
		return new IncomeStatement(from, to, List.of(operatingIncome, operatingCharges, financialIncome, financialCharges,
				nonCurrentIncome, nonCurrentCharges, tax), text(operating), text(financial), text(nonCurrent), text(net));
	}

	private List<AccountTotal> totals(LocalDate from, LocalDate to, String filter) {
		return jdbc.query("""
				SELECT a.code, a.name, sum(l.debit) AS debit, sum(l.credit) AS credit
				FROM journal_line l JOIN journal_entry e ON e.id = l.entry_id JOIN account a ON a.code = l.account_code
				WHERE e.entry_date BETWEEN ? AND ?%s
				GROUP BY a.code, a.name ORDER BY a.code""".formatted(filter),
				(rs, i) -> new AccountTotal(rs.getString("code"), rs.getString("name"), rs.getBigDecimal("debit"),
						rs.getBigDecimal("credit")),
				Date.valueOf(from), Date.valueOf(to));
	}

	// Un compte soldé (0) n'apparaît pas : rien à présenter.
	private static void add(List<Line> lines, AccountTotal t, BigDecimal amount) {
		if (amount.signum() != 0) {
			lines.add(new Line(t.code(), t.name(), text(amount)));
		}
	}

	private static Section section(String title, List<Line> lines) {
		return new Section(title, lines, text(lines.stream().map(l -> new BigDecimal(l.amount())).reduce(ZERO, BigDecimal::add)));
	}

	private static String total(List<Section> sections) {
		return text(sections.stream().map(s -> new BigDecimal(s.total())).reduce(ZERO, BigDecimal::add));
	}

	private static BigDecimal minus(Section income, Section charges) {
		return new BigDecimal(income.total()).subtract(new BigDecimal(charges.total()));
	}

	private static String text(BigDecimal amount) {
		return amount.setScale(2).toPlainString();
	}

}
