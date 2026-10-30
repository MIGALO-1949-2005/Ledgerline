package dev.ledgerline.assets;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

import dev.ledgerline.assets.DepreciationPlan.Annuity;

class DepreciationPlanTests {

	private static List<String> amounts(List<Annuity> plan) {
		return plan.stream().map(a -> a.year() + ":" + a.amount().toPlainString()).toList();
	}

	@Test
	void boughtInAprilTheFirstYearCountsNineMonthsAndTheRestComesAtTheEnd() {
		List<Annuity> plan = DepreciationPlan.of(new BigDecimal("12000.00"), LocalDate.of(2026, 4, 10), 3);
		assertThat(amounts(plan)).containsExactly("2026:3000.00", "2027:4000.00", "2028:4000.00", "2029:1000.00");
		assertThat(plan.getLast().accumulated()).isEqualByComparingTo("12000.00");
		assertThat(plan.getLast().netValue()).isEqualByComparingTo("0");
		assertThat(plan.get(1).netValue()).isEqualByComparingTo("5000.00"); // VNC fin 2027 : 12000 − 3000 − 4000
	}

	@Test
	void boughtInJanuaryItIsFullYearsOnly() {
		assertThat(amounts(DepreciationPlan.of(new BigDecimal("10000.00"), LocalDate.of(2026, 1, 31), 5)))
			.containsExactly("2026:2000.00", "2027:2000.00", "2028:2000.00", "2029:2000.00", "2030:2000.00");
	}

	@Test
	void theLastYearCatchesTheRoundingCents() {
		assertThat(amounts(DepreciationPlan.of(new BigDecimal("1000.00"), LocalDate.of(2026, 1, 1), 3)))
			.containsExactly("2026:333.33", "2027:333.33", "2028:333.34");
	}

	@Test
	void boughtInDecemberOneMonthTheFirstYear() {
		assertThat(amounts(DepreciationPlan.of(new BigDecimal("1200.00"), LocalDate.of(2026, 12, 5), 1)))
			.containsExactly("2026:100.00", "2027:1100.00");
	}

}
