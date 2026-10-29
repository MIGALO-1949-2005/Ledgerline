package dev.ledgerline.payroll;

import java.math.BigDecimal;
import java.util.List;

// TOUS les taux de la paie, au même endroit : ils changent avec les lois de finances et les décisions de la CNSS.
// À VÉRIFIER CHAQUE ANNÉE (CGI art. 59, 73 et 74 ; cnss.ma). Valeurs 2025 :
// - CNSS (prestations sociales) : 4,48 % salarié, 8,98 % employeur, sur le brut plafonné à 6 000 DH/mois ;
// - IPE (perte d'emploi) : 0,19 % salarié, 0,38 % employeur, même plafond ;
// - AMO : 2,26 % salarié, 4,11 % employeur, sans plafond ;
// - allocations familiales 6,40 % et formation professionnelle 1,60 %, employeur, sans plafond ;
// - frais professionnels : 35 % du brut s'il est ≤ 6 500 DH/mois (78 000/an), sinon 25 %, plafond 35 000 DH/an ;
// - IR : barème annuel de la LF 2025 (exonéré jusqu'à 40 000 DH/an), ici ramené au mois ;
// - charges de famille : 500 DH/an par personne à charge, 6 au plus ;
// - éléments variables : 191 h par mois (durée légale), 26 jours ouvrables, heures sup. majorées de 25 %
//   (heures de jour en semaine ; 50 % la nuit et 100 % la nuit d'un jour de repos ne sont pas gérés).
final class PayrollRates {

	private PayrollRates() {
	}

	static final BigDecimal SOCIAL_CEILING = new BigDecimal("6000.00");

	static final BigDecimal CNSS_EMPLOYEE = new BigDecimal("0.0448");
	static final BigDecimal IPE_EMPLOYEE = new BigDecimal("0.0019");
	static final BigDecimal AMO_EMPLOYEE = new BigDecimal("0.0226");

	static final BigDecimal CNSS_EMPLOYER = new BigDecimal("0.0898");
	static final BigDecimal IPE_EMPLOYER = new BigDecimal("0.0038");
	static final BigDecimal AMO_EMPLOYER = new BigDecimal("0.0411");
	static final BigDecimal FAMILY_ALLOWANCE = new BigDecimal("0.0640");
	static final BigDecimal TRAINING_TAX = new BigDecimal("0.0160");

	static final BigDecimal PRO_EXPENSES_LIMIT = new BigDecimal("6500.00"); // brut mensuel
	static final BigDecimal PRO_EXPENSES_LOW = new BigDecimal("0.35");
	static final BigDecimal PRO_EXPENSES_HIGH = new BigDecimal("0.25");
	static final BigDecimal PRO_EXPENSES_CAP = new BigDecimal("2916.67"); // 35 000 / 12

	static final BigDecimal MONTHLY_HOURS = new BigDecimal("191");
	static final BigDecimal WORKING_DAYS = new BigDecimal("26");
	static final BigDecimal OVERTIME_PREMIUM = new BigDecimal("1.25");

	static final BigDecimal FAMILY_DEDUCTION = new BigDecimal("41.67"); // 500 / 12, par personne
	static final int MAX_DEPENDENTS = 6;

	// Une tranche du barème mensuel : jusqu'à « upTo » (null = au-delà), IR = revenu × taux − somme à déduire.
	record Bracket(BigDecimal upTo, BigDecimal rate, BigDecimal deduction) {
	}

	static final List<Bracket> IR_BRACKETS = List.of(
			new Bracket(new BigDecimal("3333.33"), new BigDecimal("0.00"), new BigDecimal("0.00")),
			new Bracket(new BigDecimal("5000.00"), new BigDecimal("0.10"), new BigDecimal("333.33")),
			new Bracket(new BigDecimal("6666.67"), new BigDecimal("0.20"), new BigDecimal("833.33")),
			new Bracket(new BigDecimal("8333.33"), new BigDecimal("0.30"), new BigDecimal("1500.00")),
			new Bracket(new BigDecimal("15000.00"), new BigDecimal("0.34"), new BigDecimal("1833.33")),
			new Bracket(null, new BigDecimal("0.37"), new BigDecimal("2283.33")));

}
