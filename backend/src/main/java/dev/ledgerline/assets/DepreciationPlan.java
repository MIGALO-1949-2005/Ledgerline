package dev.ledgerline.assets;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

// Plan d'amortissement linéaire : la même dotation chaque année (coût ÷ durée), au prorata la première année.
// Acheté en avril : 9 mois sur 12 la 1re année (le mois d'achat compte en entier) ; le reste part la dernière année.
// La somme des dotations est exactement le coût : la dernière année prend ce qui reste, au centime près.
// shortcut: prorata au mois (le CGNC l'admet) et non au jour ; pas de cession ni de mise au rebut avant la fin.
public final class DepreciationPlan {

	// Une ligne du plan : la dotation de l'année, le cumul des amortissements et la valeur nette comptable (VNC).
	public record Annuity(int year, BigDecimal amount, BigDecimal accumulated, BigDecimal netValue) {
	}

	private DepreciationPlan() {
	}

	public static List<Annuity> of(BigDecimal cost, LocalDate acquiredOn, int years) {
		int firstMonths = 13 - acquiredOn.getMonthValue();
		int lastYear = acquiredOn.getYear() + years - (firstMonths == 12 ? 1 : 0);
		BigDecimal yearly = cost.divide(BigDecimal.valueOf(years), 10, RoundingMode.HALF_UP);
		List<Annuity> plan = new ArrayList<>();
		BigDecimal accumulated = BigDecimal.ZERO.setScale(2);
		for (int year = acquiredOn.getYear(); year <= lastYear; year++) {
			int months = year == acquiredOn.getYear() ? firstMonths : 12;
			BigDecimal amount = year == lastYear ? cost.subtract(accumulated)
					: yearly.multiply(BigDecimal.valueOf(months)).divide(BigDecimal.valueOf(12), 2, RoundingMode.HALF_UP);
			accumulated = accumulated.add(amount);
			plan.add(new Annuity(year, amount, accumulated, cost.subtract(accumulated)));
		}
		return plan;
	}

}
