package dev.ledgerline.stock;

import java.math.BigDecimal;
import java.math.RoundingMode;

// Calculs de valorisation du stock, sans base de données : faciles à tester au centime près.
public final class Valuation {

	private Valuation() {
	}

	// Coût moyen pondéré après une ENTRÉE :
	//   (stock actuel × coût moyen actuel + quantité entrée × coût de l'entrée) / (stock actuel + quantité entrée)
	// Exemple : 10 vis à 0.20 en stock, on en reçoit 30 à 0.16 → (2.00 + 4.80) / 40 = 0.17.
	// Une SORTIE ne change pas le coût moyen : on sort des unités « au coût moyen ».
	public static BigDecimal averageAfterEntry(BigDecimal stock, BigDecimal averageCost, BigDecimal quantity,
			BigDecimal unitCost) {
		if (stock.signum() <= 0) {
			return unitCost.setScale(4, RoundingMode.HALF_UP); // plus rien en stock : le nouveau coût est celui de l'entrée
		}
		BigDecimal totalValue = stock.multiply(averageCost).add(quantity.multiply(unitCost));
		return totalValue.divide(stock.add(quantity), 4, RoundingMode.HALF_UP);
	}

	// Valeur d'une quantité au coût unitaire donné, arrondie au centime (même règle que les lignes de devis).
	public static BigDecimal value(BigDecimal quantity, BigDecimal unitCost) {
		return quantity.multiply(unitCost).setScale(2, RoundingMode.HALF_UP);
	}

	// Coût d'une unité fabriquée = coût total des composants consommés / nombre d'unités produites.
	public static BigDecimal unitCostOf(BigDecimal totalCost, BigDecimal quantity) {
		return totalCost.divide(quantity, 4, RoundingMode.HALF_UP);
	}

}
