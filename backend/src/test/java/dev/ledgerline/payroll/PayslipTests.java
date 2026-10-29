package dev.ledgerline.payroll;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

// Chaque cas est calculé à la main (le détail est en commentaire) : si un taux change, ces tests le montrent.
class PayslipTests {

	private static void is(BigDecimal actual, String expected) {
		assertThat(actual).isEqualByComparingTo(expected);
	}

	@Test
	void aLowSalaryPaysContributionsButNoIncomeTax() {
		// 3 000 : CNSS 134,40 ; IPE 5,70 ; AMO 67,80 ; frais pro 35 % = 1 050 ; imposable 1 742,10 → IR 0.
		Payslip p = Payslip.of(new BigDecimal("3000"), 0);
		is(p.cnss(), "134.40");
		is(p.ipe(), "5.70");
		is(p.amo(), "67.80");
		is(p.professionalExpenses(), "1050.00");
		is(p.taxableIncome(), "1742.10");
		is(p.ir(), "0.00");
		is(p.net(), "2792.10");
		// Employeur : CNSS 269,40 + IPE 11,40 + AMO 123,30 + allocations 192 + formation 48 = 644,10.
		is(p.employerContributions(), "644.10");
		is(p.employerCost(), "3644.10");
	}

	@Test
	void theSocialCeilingAndTheThirtyPercentBracket() {
		// 10 000 : CNSS et IPE plafonnées à 6 000 → 268,80 et 11,40 ; AMO 226 ; frais pro 25 % = 2 500.
		// Imposable 6 993,80 → tranche 30 % : 2 098,14 − 1 500 = 598,14 ; 2 personnes : − 83,34 → IR 514,80.
		Payslip p = Payslip.of(new BigDecimal("10000"), 2);
		is(p.cnss(), "268.80");
		is(p.ipe(), "11.40");
		is(p.amo(), "226.00");
		is(p.professionalExpenses(), "2500.00");
		is(p.taxableIncome(), "6993.80");
		is(p.irBeforeFamily(), "598.14");
		is(p.familyDeduction(), "83.34");
		is(p.ir(), "514.80");
		is(p.net(), "8979.00");
		// Employeur : 538,80 + 22,80 + 411 + 640 + 160 = 1 772,60.
		is(p.employerContributions(), "1772.60");
	}

	@Test
	void aHighSalaryHitsTheExpensesCapTheTopBracketAndSixDependentsAtMost() {
		// 30 000 : frais pro 25 % = 7 500, plafonnés à 2 916,67 ; imposable 26 125,13 → 37 % : 9 666,30 − 2 283,33 = 7 382,97.
		// 7 personnes déclarées, 6 comptées : − 250,02 → IR 7 132,95.
		Payslip p = Payslip.of(new BigDecimal("30000"), 7);
		is(p.professionalExpenses(), "2916.67");
		is(p.taxableIncome(), "26125.13");
		is(p.irBeforeFamily(), "7382.97");
		is(p.familyDeduction(), "250.02");
		is(p.ir(), "7132.95");
		is(p.net(), "21908.85");
	}

	@Test
	void familyDeductionNeverMakesTheTaxNegative() {
		// 5 000, 3 personnes : imposable 2 903,50 → IR 0 ; rien à déduire de plus.
		Payslip p = Payslip.of(new BigDecimal("5000"), 3);
		is(p.ir(), "0.00");
		is(p.familyDeduction(), "0.00");
		is(p.net(), "4653.50");
	}

	@Test
	void absencesOvertimeAndBonusChangeTheGrossThenEverythingFollows() {
		// Base 10 000 ; 2 jours d'absence : 10 000 × 2 / 26 = 769,23 ; 10 h sup. : 10 000 × 10 × 1,25 / 191 = 654,45 ;
		// prime 500 → brut 10 385,22. AMO 234,71 ; frais pro 25 % = 2 596,31 ; imposable 7 274,00 ;
		// IR 30 % : 2 182,20 − 1 500 = 682,20 ; 2 personnes : − 83,34 → 598,86 ; net 9 271,45.
		Payslip p = Payslip.of(new BigDecimal("10000"), new BigDecimal("2"), new BigDecimal("10"), new BigDecimal("500"), 2);
		is(p.absenceDeduction(), "769.23");
		is(p.overtimePay(), "654.45");
		is(p.bonus(), "500.00");
		is(p.gross(), "10385.22");
		is(p.amo(), "234.71");
		is(p.professionalExpenses(), "2596.31");
		is(p.taxableIncome(), "7274.00");
		is(p.ir(), "598.86");
		is(p.net(), "9271.45");
	}

	@Test
	void anAbsenceNeverTakesMoreThanTheBase() {
		Payslip p = Payslip.of(new BigDecimal("3000"), new BigDecimal("30"), BigDecimal.ZERO, BigDecimal.ZERO, 0);
		is(p.absenceDeduction(), "3000.00");
		is(p.gross(), "0.00");
		is(p.net(), "0.00");
	}

	@Test
	void theScaleIsContinuousAtEachLimit() {
		is(Payslip.irOf(new BigDecimal("3333.33")), "0.00");
		is(Payslip.irOf(new BigDecimal("5000.00")), "166.67");
		is(Payslip.irOf(new BigDecimal("6666.67")), "500.00");
		is(Payslip.irOf(new BigDecimal("8333.33")), "1000.00");
		is(Payslip.irOf(new BigDecimal("15000.00")), "3266.67");
		is(Payslip.irOf(new BigDecimal("15000.01")), "3266.67"); // juste au-dessus : pas de saut
	}

	@Test
	void netPlusDeductionsGivesBackTheGross() {
		for (String gross : new String[] { "2828.71", "6500.00", "6500.01", "12345.67", "45000.00" }) {
			Payslip p = Payslip.of(new BigDecimal(gross), 1);
			is(p.net().add(p.employeeContributions()).add(p.ir()), gross);
		}
	}

}
