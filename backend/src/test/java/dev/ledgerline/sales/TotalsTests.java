package dev.ledgerline.sales;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.Test;

import dev.ledgerline.product.Product;

// Test pur, sans base ni Spring : le calcul d'argent doit être exact au centime.
class TotalsTests {

	private static QuoteLine line(String quantity, String unitPrice, String vatRate) {
		Product p = new Product();
		p.setUnitPrice(new BigDecimal(unitPrice));
		p.setVatRate(new BigDecimal(vatRate));
		return new QuoteLine(p, new BigDecimal(quantity));
	}

	@Test
	void addsRoundedLines() {
		Totals t = Totals.of(List.of(line("3", "0.35", "20"), line("2.5", "85.00", "20")));
		assertThat(t.exclVat()).isEqualByComparingTo("213.55");
		assertThat(t.vat()).isEqualByComparingTo("42.71");
		assertThat(t.inclVat()).isEqualByComparingTo("256.26");
	}

	@Test
	void roundsHalfUpToTheCent() {
		// 1.333 × 9.99 = 13.31667 → 13.32 ; TVA 20 % de 13.32 = 2.664 → 2.66
		Totals t = Totals.of(List.of(line("1.333", "9.99", "20")));
		assertThat(t.exclVat()).isEqualByComparingTo("13.32");
		assertThat(t.vat()).isEqualByComparingTo("2.66");
		assertThat(t.inclVat()).isEqualByComparingTo("15.98");
	}

	@Test
	void avoidsTheDoubleTrap() {
		// En double, 0.1 + 0.2 = 0.30000000000000004 ; en BigDecimal c'est exactement 0.30.
		Totals t = Totals.of(List.of(line("1", "0.10", "0"), line("1", "0.20", "0")));
		assertThat(t.inclVat().toPlainString()).isEqualTo("0.30");
	}

	@Test
	void emptyQuoteIsZero() {
		assertThat(Totals.of(List.of()).inclVat().toPlainString()).isEqualTo("0.00");
	}

}
