package dev.ledgerline.sales;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.SortedMap;
import java.util.TreeMap;

// Règle d'arrondi : chaque ligne est arrondie au centime (HT puis TVA), puis on additionne les lignes.
// Ainsi le total affiché est toujours la somme exacte des lignes affichées,
// et la facture a exactement le même total que le devis et la commande.
public record Totals(BigDecimal exclVat, BigDecimal vat, BigDecimal inclVat) {

	private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

	// Base HT et TVA pour un taux donné (une facture affiche la TVA taux par taux).
	public record VatLine(BigDecimal base, BigDecimal vat) {
	}

	public static BigDecimal lineExclVat(BigDecimal quantity, BigDecimal unitPrice) {
		return quantity.multiply(unitPrice).setScale(2, RoundingMode.HALF_UP);
	}

	public static BigDecimal lineVat(BigDecimal lineExclVat, BigDecimal vatRate) {
		return lineExclVat.multiply(vatRate).divide(HUNDRED, 2, RoundingMode.HALF_UP);
	}

	public static Totals of(List<? extends PricedLine> lines) {
		BigDecimal exclVat = BigDecimal.ZERO.setScale(2);
		BigDecimal vat = BigDecimal.ZERO.setScale(2);
		for (VatLine v : vatByRate(lines).values()) {
			exclVat = exclVat.add(v.base());
			vat = vat.add(v.vat());
		}
		return new Totals(exclVat, vat, exclVat.add(vat));
	}

	// Clé = taux sans zéros inutiles (20.00 → 20), triée du plus petit au plus grand.
	public static SortedMap<BigDecimal, VatLine> vatByRate(List<? extends PricedLine> lines) {
		SortedMap<BigDecimal, VatLine> byRate = new TreeMap<>();
		for (PricedLine line : lines) {
			BigDecimal ht = lineExclVat(line.getQuantity(), line.getUnitPrice());
			BigDecimal tva = lineVat(ht, line.getVatRate());
			byRate.merge(line.getVatRate().stripTrailingZeros(), new VatLine(ht, tva),
					(a, b) -> new VatLine(a.base().add(b.base()), a.vat().add(b.vat())));
		}
		return byRate;
	}

}
