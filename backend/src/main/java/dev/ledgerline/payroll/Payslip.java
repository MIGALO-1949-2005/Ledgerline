package dev.ledgerline.payroll;

import static dev.ledgerline.payroll.PayrollRates.*;

import java.math.BigDecimal;
import java.math.RoundingMode;

// Le calcul d'un bulletin de paie, sans base de données : facile à vérifier au centime près.
// Chaque montant est arrondi au centime dès qu'il est calculé, comme sur un bulletin papier.
public record Payslip(BigDecimal gross, int dependents, BigDecimal cnss, BigDecimal ipe, BigDecimal amo,
		BigDecimal professionalExpenses, BigDecimal taxableIncome, BigDecimal irBeforeFamily, BigDecimal familyDeduction,
		BigDecimal ir, BigDecimal net, BigDecimal employerCnss, BigDecimal employerIpe, BigDecimal employerAmo,
		BigDecimal familyAllowance, BigDecimal trainingTax) {

	public static Payslip of(BigDecimal gross, int dependents) {
		gross = gross.setScale(2, RoundingMode.HALF_UP);
		BigDecimal capped = gross.min(SOCIAL_CEILING);
		BigDecimal cnss = pct(capped, CNSS_EMPLOYEE);
		BigDecimal ipe = pct(capped, IPE_EMPLOYEE);
		BigDecimal amo = pct(gross, AMO_EMPLOYEE);
		BigDecimal expenses = pct(gross, gross.compareTo(PRO_EXPENSES_LIMIT) <= 0 ? PRO_EXPENSES_LOW : PRO_EXPENSES_HIGH)
			.min(PRO_EXPENSES_CAP);
		BigDecimal taxable = gross.subtract(cnss).subtract(ipe).subtract(amo).subtract(expenses).max(BigDecimal.ZERO.setScale(2));
		BigDecimal irBefore = irOf(taxable);
		BigDecimal family = FAMILY_DEDUCTION.multiply(BigDecimal.valueOf(Math.min(Math.max(dependents, 0), MAX_DEPENDENTS)));
		BigDecimal ir = irBefore.subtract(family).max(BigDecimal.ZERO.setScale(2));
		BigDecimal net = gross.subtract(cnss).subtract(ipe).subtract(amo).subtract(ir);
		return new Payslip(gross, dependents, cnss, ipe, amo, expenses, taxable, irBefore, family.min(irBefore), ir, net,
				pct(capped, CNSS_EMPLOYER), pct(capped, IPE_EMPLOYER), pct(gross, AMO_EMPLOYER), pct(gross, FAMILY_ALLOWANCE),
				pct(gross, TRAINING_TAX));
	}

	// Barème progressif : on prend la tranche où tombe le revenu, et IR = revenu × taux − somme à déduire.
	static BigDecimal irOf(BigDecimal taxable) {
		for (Bracket b : IR_BRACKETS) {
			if (b.upTo() == null || taxable.compareTo(b.upTo()) <= 0) {
				return taxable.multiply(b.rate()).subtract(b.deduction()).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
			}
		}
		throw new IllegalStateException("Barème sans dernière tranche.");
	}

	// Retenu sur le salaire : CNSS, IPE et AMO du salarié.
	public BigDecimal employeeContributions() {
		return cnss.add(ipe).add(amo);
	}

	// Payé en plus par l'employeur : CNSS, IPE, AMO, allocations familiales, formation professionnelle.
	public BigDecimal employerContributions() {
		return employerCnss.add(employerIpe).add(employerAmo).add(familyAllowance).add(trainingTax);
	}

	// Ce que l'entreprise dépense en tout pour ce salarié ce mois-ci.
	public BigDecimal employerCost() {
		return gross.add(employerContributions());
	}

	private static BigDecimal pct(BigDecimal base, BigDecimal rate) {
		return base.multiply(rate).setScale(2, RoundingMode.HALF_UP);
	}

}
