package dev.ledgerline.vat;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.SortedMap;

import org.junit.jupiter.api.Test;

import dev.ledgerline.invoicing.Invoice;
import dev.ledgerline.invoicing.Payment.Method;
import dev.ledgerline.partner.Partner;
import dev.ledgerline.product.Product;
import dev.ledgerline.sales.Quote;
import dev.ledgerline.sales.QuoteLine;
import dev.ledgerline.sales.SalesOrder;
import dev.ledgerline.sales.Totals.VatLine;

// Tests purs, sans base : la TVA encaissée suit les paiements, au centime près.
class VatServiceTests {

	private static final LocalDate ISSUED = LocalDate.of(2026, 10, 1);

	private static final LocalDate OCT_1 = LocalDate.of(2026, 10, 1);

	private static final LocalDate OCT_31 = LocalDate.of(2026, 10, 31);

	private static Product product(String price, String vat) {
		Product p = new Product();
		p.setReference("P-" + vat);
		p.setName("Produit " + vat);
		p.setUnit(Product.Unit.PIECE);
		p.setUnitPrice(new BigDecimal(price));
		p.setVatRate(new BigDecimal(vat));
		return p;
	}

	// 100 HT à 20 % + 100 HT à 7 % : TVA 20.00 + 7.00, TTC 227.00.
	private static Invoice invoice() {
		Quote q = new Quote(new Partner(Partner.Type.CLIENT, "Client Test", null, null, null));
		q.addLine(new QuoteLine(product("100.00", "20"), BigDecimal.ONE));
		q.addLine(new QuoteLine(product("100.00", "7"), BigDecimal.ONE));
		return new Invoice(new SalesOrder(q), ISSUED);
	}

	private static VatLine at(SortedMap<BigDecimal, VatLine> byRate, String rate) {
		return byRate.get(new BigDecimal(rate));
	}

	@Test
	void anUnpaidInvoiceCollectsNoVatYet() {
		assertThat(VatService.collectedOn(invoice(), OCT_1, OCT_31)).isEmpty();
	}

	@Test
	void halfPaidMeansHalfOfTheVatOfEachRate() {
		Invoice invoice = invoice();
		invoice.pay(new BigDecimal("113.50"), LocalDate.of(2026, 10, 10), Method.VIREMENT, null);
		var october = VatService.collectedOn(invoice, OCT_1, OCT_31);
		assertThat(at(october, "20").vat()).isEqualByComparingTo("10.00");
		assertThat(at(october, "20").base()).isEqualByComparingTo("50.00");
		assertThat(at(october, "7").vat()).isEqualByComparingTo("3.50");
	}

	@Test
	void roundingNeverLosesACentAcrossPayments() {
		Invoice invoice = invoice();
		invoice.pay(new BigDecimal("100.00"), LocalDate.of(2026, 10, 10), Method.VIREMENT, null);
		invoice.pay(new BigDecimal("127.00"), LocalDate.of(2026, 11, 5), Method.VIREMENT, null);

		var october = VatService.collectedOn(invoice, OCT_1, OCT_31);
		var november = VatService.collectedOn(invoice, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30));
		// 100 × 20 / 227 = 8.8105… → 8.81 ; 100 × 7 / 227 = 3.0837… → 3.08
		assertThat(at(october, "20").vat()).isEqualByComparingTo("8.81");
		assertThat(at(october, "7").vat()).isEqualByComparingTo("3.08");
		// Le second paiement porte le reste : octobre + novembre = exactement la TVA de la facture.
		assertThat(at(november, "20").vat()).isEqualByComparingTo("11.19");
		assertThat(at(november, "7").vat()).isEqualByComparingTo("3.92");
		assertThat(at(october, "20").base().add(at(november, "20").base())).isEqualByComparingTo("100.00");
	}

	@Test
	void aChequeCountsOnlyOnTheDayItIsCashed() {
		Invoice invoice = invoice();
		var cheque = invoice.pay(new BigDecimal("227.00"), LocalDate.of(2026, 10, 28), Method.CHEQUE, "CHQ-1");
		assertThat(VatService.collectedOn(invoice, OCT_1, OCT_31)).isEmpty(); // reçu, pas encore encaissé
		cheque.deposit();
		cheque.clear(LocalDate.of(2026, 11, 3));
		assertThat(VatService.collectedOn(invoice, OCT_1, OCT_31)).isEmpty();
		var november = VatService.collectedOn(invoice, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30));
		assertThat(at(november, "20").vat()).isEqualByComparingTo("20.00");
	}

	@Test
	void aBouncedChequeNeverCounts() {
		Invoice invoice = invoice();
		var cheque = invoice.pay(new BigDecimal("227.00"), LocalDate.of(2026, 10, 2), Method.CHEQUE, "CHQ-2");
		cheque.deposit();
		cheque.bounce(LocalDate.of(2026, 10, 5));
		assertThat(VatService.collectedOn(invoice, OCT_1, OCT_31)).isEmpty();
	}

	@Test
	void onlyTheRatesOfMorocco() {
		assertThat(MoroccanVat.isAllowed(new BigDecimal("20.00"))).isTrue();
		assertThat(MoroccanVat.isAllowed(new BigDecimal("0"))).isTrue();
		assertThat(MoroccanVat.isAllowed(new BigDecimal("5.5"))).isFalse();
		assertThat(MoroccanVat.isAllowed(null)).isFalse();
	}

}
