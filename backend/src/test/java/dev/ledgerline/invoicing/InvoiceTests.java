package dev.ledgerline.invoicing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;

import org.junit.jupiter.api.Test;

import dev.ledgerline.BusinessRuleException;
import dev.ledgerline.invoicing.Invoice.Status;
import dev.ledgerline.invoicing.Payment.Method;
import dev.ledgerline.partner.Partner;
import dev.ledgerline.product.Product;
import dev.ledgerline.sales.Quote;
import dev.ledgerline.sales.QuoteLine;
import dev.ledgerline.sales.SalesOrder;
import dev.ledgerline.sales.Totals;

// Tests purs, sans base ni Spring : la facture et ses paiements calculés au centime près.
class InvoiceTests {

	private static final LocalDate ISSUED = LocalDate.of(2026, 10, 1);

	private static Product product(String price, String vat) {
		Product p = new Product();
		p.setReference("P-" + price);
		p.setName("Produit " + price);
		p.setUnit(Product.Unit.PIECE);
		p.setUnitPrice(new BigDecimal(price));
		p.setVatRate(new BigDecimal(vat));
		return p;
	}

	private static Quote quote() {
		Quote q = new Quote(new Partner(Partner.Type.CLIENT, "Client Test", null, null, null));
		q.addLine(new QuoteLine(product("85.00", "20"), new BigDecimal("2.5")));   // 212.50 + 42.50
		q.addLine(new QuoteLine(product("0.35", "20"), new BigDecimal("3")));      //   1.05 +  0.21
		q.addLine(new QuoteLine(product("12.99", "7"), new BigDecimal("1.5")));    //  19.49 +  1.36
		return q;
	}

	private static Invoice invoice() {
		return new Invoice(new SalesOrder(quote()), ISSUED);
	}

	@Test
	void invoiceHasExactlyTheSameTotalsAsTheQuote() {
		Invoice invoice = invoice();
		Totals quoteTotals = Totals.of(quote().getLines());
		assertThat(invoice.getTotalExclVat()).isEqualByComparingTo(quoteTotals.exclVat()).isEqualByComparingTo("233.04");
		assertThat(invoice.getTotalVat()).isEqualByComparingTo(quoteTotals.vat()).isEqualByComparingTo("44.07");
		assertThat(invoice.getTotalInclVat()).isEqualByComparingTo("277.11");
	}

	@Test
	void vatIsShownRateByRate() {
		var byRate = Totals.vatByRate(invoice().getLines());
		assertThat(byRate.keySet()).extracting(BigDecimal::toPlainString).containsExactly("7", "20");
		assertThat(byRate.get(new BigDecimal("7")).base()).isEqualByComparingTo("19.49");
		assertThat(byRate.get(new BigDecimal("7")).vat()).isEqualByComparingTo("1.36");
		assertThat(byRate.get(new BigDecimal("20")).base()).isEqualByComparingTo("213.55");
		assertThat(byRate.get(new BigDecimal("20")).vat()).isEqualByComparingTo("42.71");
	}

	@Test
	void invoiceKeepsItsPricesWhenTheProductChanges() {
		Quote q = quote();
		Invoice invoice = new Invoice(new SalesOrder(q), ISSUED);
		q.getLines().get(0).getProduct().setUnitPrice(new BigDecimal("999.00"));
		q.getLines().get(0).getProduct().setName("Nouveau nom");
		assertThat(invoice.getLines().get(0).getUnitPrice()).isEqualByComparingTo("85.00");
		assertThat(invoice.getLines().get(0).getName()).isEqualTo("Produit 85.00");
	}

	@Test
	void paymentsMoveTheStatusUntilPaid() {
		Invoice invoice = invoice();
		assertThat(invoice.status()).isEqualTo(Status.NON_PAYEE);

		invoice.pay(new BigDecimal("100.00"), ISSUED, Method.VIREMENT, null);
		assertThat(invoice.status()).isEqualTo(Status.PARTIELLE);
		assertThat(invoice.remaining()).isEqualByComparingTo("177.11");

		invoice.pay(new BigDecimal("177.11"), ISSUED, Method.CHEQUE, "CHQ-1");
		assertThat(invoice.status()).isEqualTo(Status.PAYEE);
		assertThat(invoice.remaining()).isEqualByComparingTo("0");
	}

	@Test
	void cannotPayMoreThanWhatIsLeft() {
		Invoice invoice = invoice();
		invoice.pay(new BigDecimal("277.00"), ISSUED, Method.CARTE, null);
		assertThatThrownBy(() -> invoice.pay(new BigDecimal("0.12"), ISSUED, Method.CARTE, null))
			.isInstanceOf(BusinessRuleException.class)
			.hasMessageContaining("il reste 0.11 à payer");
	}

	@Test
	void overdueOnlyAfterTheDueDateAndWhileUnpaid() {
		Invoice invoice = invoice();
		assertThat(invoice.getDueOn()).isEqualTo(LocalDate.of(2026, 10, 31));
		assertThat(invoice.isOverdue(LocalDate.of(2026, 10, 31))).isFalse();
		assertThat(invoice.isOverdue(LocalDate.of(2026, 11, 1))).isTrue();

		invoice.pay(invoice.remaining(), ISSUED, Method.VIREMENT, null);
		assertThat(invoice.isOverdue(LocalDate.of(2026, 11, 1))).isFalse();
	}

	@Test
	void aCreditNoteCancelsAnUnpaidInvoice() {
		Invoice invoice = invoice();
		CreditNote credit = invoice.cancel(ISSUED.plusDays(40), "Erreur de quantité");
		assertThat(credit.getTotalInclVat()).isEqualByComparingTo("277.11");
		assertThat(invoice.status()).isEqualTo(Status.ANNULEE);
		assertThat(invoice.remaining()).isEqualByComparingTo("0");
		assertThat(invoice.isOverdue(ISSUED.plusDays(40))).isFalse(); // annulée : plus en retard
		assertThatThrownBy(() -> invoice.cancel(ISSUED, "encore")).hasMessageContaining("déjà annulée");
		assertThatThrownBy(() -> invoice.pay(new BigDecimal("1.00"), ISSUED, Method.CARTE, null))
			.hasMessageContaining("annulée par un avoir");
	}

	@Test
	void aPaidInvoiceCannotSimplyBeCancelled() {
		Invoice invoice = invoice();
		invoice.pay(new BigDecimal("10.00"), ISSUED, Method.ESPECES, null);
		assertThatThrownBy(() -> invoice.cancel(ISSUED, "Erreur"))
			.isInstanceOf(BusinessRuleException.class)
			.hasMessageContaining("rembourse le client");
	}

	@Test
	void remindersGoUpThreeLevelsOnlyWhenLate() {
		Invoice invoice = invoice();
		LocalDate late = ISSUED.plusDays(45);
		assertThatThrownBy(() -> invoice.remind(ISSUED.plusDays(10))).hasMessageContaining("pas en retard");

		assertThat(invoice.remind(late).getLevel()).isEqualTo(Reminder.Level.RAPPEL);
		assertThat(invoice.remind(late).getLevel()).isEqualTo(Reminder.Level.RELANCE);
		assertThat(invoice.remind(late).getLevel()).isEqualTo(Reminder.Level.MISE_EN_DEMEURE);
		assertThatThrownBy(() -> invoice.remind(late)).hasMessageContaining("mise en demeure");
		assertThat(invoice.lastReminder().getLevel()).isEqualTo(Reminder.Level.MISE_EN_DEMEURE);
	}

}
