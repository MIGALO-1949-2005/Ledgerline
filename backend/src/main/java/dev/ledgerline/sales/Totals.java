package dev.ledgerline.sales;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

// Règle d'arrondi : chaque ligne est arrondie au centime (HT puis TVA), puis on additionne les lignes.
// Ainsi le total affiché est toujours la somme exacte des lignes affichées.
public record Totals(BigDecimal exclVat, BigDecimal vat, BigDecimal inclVat) {

	private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

	public static BigDecimal lineExclVat(BigDecimal quantity, BigDecimal unitPrice) {
		return quantity.multiply(unitPrice).setScale(2, RoundingMode.HALF_UP);
	}

	public static BigDecimal lineVat(BigDecimal lineExclVat, BigDecimal vatRate) {
		return lineExclVat.multiply(vatRate).divide(HUNDRED, 2, RoundingMode.HALF_UP);
	}

	public static Totals of(List<QuoteLine> lines) {
		BigDecimal exclVat = BigDecimal.ZERO.setScale(2);
		BigDecimal vat = BigDecimal.ZERO.setScale(2);
		for (QuoteLine line : lines) {
			BigDecimal ht = lineExclVat(line.getQuantity(), line.getUnitPrice());
			exclVat = exclVat.add(ht);
			vat = vat.add(lineVat(ht, line.getVatRate()));
		}
		return new Totals(exclVat, vat, exclVat.add(vat));
	}

}
