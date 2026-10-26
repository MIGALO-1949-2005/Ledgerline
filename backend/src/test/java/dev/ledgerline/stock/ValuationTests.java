package dev.ledgerline.stock;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

// Tests purs, sans base ni Spring : le coût moyen pondéré calculé au dix-millième près.
class ValuationTests {

	private static BigDecimal d(String value) {
		return new BigDecimal(value);
	}

	@Test
	void averageMixesOldAndNewStock() {
		// 10 vis à 0.20 en stock, on en reçoit 30 à 0.16 → (2.00 + 4.80) / 40 = 0.17
		assertThat(Valuation.averageAfterEntry(d("10"), d("0.20"), d("30"), d("0.16"))).isEqualByComparingTo("0.1700");
	}

	@Test
	void anEmptyStockTakesTheNewCost() {
		assertThat(Valuation.averageAfterEntry(d("0"), d("99"), d("5"), d("12.50"))).isEqualByComparingTo("12.5000");
	}

	@Test
	void averageIsRoundedHalfUpToFourDecimals() {
		// (3 × 0.1 + 7 × 0.2333) / 10 = 0.19331 → 0.1933
		assertThat(Valuation.averageAfterEntry(d("3"), d("0.1"), d("7"), d("0.2333")).toPlainString()).isEqualTo("0.1933");
	}

	@Test
	void manufacturedUnitCostSharesTheComponentsCost() {
		assertThat(Valuation.unitCostOf(d("10.00"), d("3")).toPlainString()).isEqualTo("3.3333");
	}

	@Test
	void valueIsRoundedToTheCent() {
		// 2.5 × 0.3333 = 0.83325 → 0.83
		assertThat(Valuation.value(d("2.5"), d("0.3333")).toPlainString()).isEqualTo("0.83");
	}

}
