package dev.ledgerline.vat;

import java.math.BigDecimal;
import java.util.List;

// Les seuls taux de TVA du Maroc : 20 % (normal), 14, 10 et 7 % (réduits), 0 % (exonéré).
public final class MoroccanVat {

	public static final List<BigDecimal> RATES = List.of(BigDecimal.ZERO, BigDecimal.valueOf(7), BigDecimal.TEN,
			BigDecimal.valueOf(14), BigDecimal.valueOf(20));

	public static final String MESSAGE = "Taux de TVA marocain : 0, 7, 10, 14 ou 20 %.";

	private MoroccanVat() {
	}

	// compareTo et non equals : 20, 20.0 et 20.00 sont le même taux.
	public static boolean isAllowed(BigDecimal rate) {
		return rate != null && RATES.stream().anyMatch(r -> r.compareTo(rate) == 0);
	}

}
