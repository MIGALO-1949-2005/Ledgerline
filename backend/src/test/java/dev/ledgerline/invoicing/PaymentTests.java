package dev.ledgerline.invoicing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;

import org.junit.jupiter.api.Test;

import dev.ledgerline.BusinessRuleException;
import dev.ledgerline.invoicing.Invoice.Status;
import dev.ledgerline.invoicing.Payment.EffectStatus;
import dev.ledgerline.invoicing.Payment.Method;
import dev.ledgerline.partner.Partner;
import dev.ledgerline.product.Product;
import dev.ledgerline.sales.Quote;
import dev.ledgerline.sales.QuoteLine;
import dev.ledgerline.sales.SalesOrder;

// Tests purs : le cycle de vie d'un chèque ou d'une LCN, et son effet sur la facture.
class PaymentTests {

	private static final LocalDate RECEIVED = LocalDate.of(2026, 10, 10);

	// Facture de 100 HT à 20 % = 120 TTC.
	private static Invoice invoice() {
		Product p = new Product();
		p.setReference("P-1");
		p.setName("Produit");
		p.setUnit(Product.Unit.PIECE);
		p.setUnitPrice(new BigDecimal("100.00"));
		p.setVatRate(new BigDecimal("20"));
		Quote q = new Quote(new Partner(Partner.Type.CLIENT, "Client Test", null, null, null));
		q.addLine(new QuoteLine(p, BigDecimal.ONE));
		return new Invoice(new SalesOrder(q), LocalDate.of(2026, 10, 1));
	}

	@Test
	void aDirectPaymentIsCashAtOnce() {
		Payment p = invoice().pay(new BigDecimal("120.00"), RECEIVED, Method.VIREMENT, null);
		assertThat(p.isEffect()).isFalse();
		assertThat(p.encashedOn()).isEqualTo(RECEIVED);
	}

	@Test
	void aChequeGoesFromTheDrawerToTheBank() {
		Invoice invoice = invoice();
		Payment cheque = invoice.pay(new BigDecimal("120.00"), RECEIVED, Method.CHEQUE, "CHQ-1");
		assertThat(cheque.getEffectStatus()).isEqualTo(EffectStatus.EN_PORTEFEUILLE);
		assertThat(cheque.getDueOn()).isEqualTo(RECEIVED); // payable à vue
		assertThat(invoice.status()).isEqualTo(Status.PAYEE); // le client a payé… sous réserve d'encaissement
		assertThat(cheque.encashedOn()).isNull();

		assertThatThrownBy(() -> cheque.clear(RECEIVED)).hasMessageContaining("doit être REMIS");
		cheque.deposit();
		cheque.clear(RECEIVED.plusDays(2));
		assertThat(cheque.getEffectStatus()).isEqualTo(EffectStatus.ENCAISSE);
		assertThat(cheque.encashedOn()).isEqualTo(RECEIVED.plusDays(2));
		assertThatThrownBy(() -> cheque.bounce(RECEIVED.plusDays(3))).isInstanceOf(BusinessRuleException.class);
	}

	@Test
	void aBouncedChequeMakesTheInvoiceDueAgain() {
		Invoice invoice = invoice();
		Payment cheque = invoice.pay(new BigDecimal("120.00"), RECEIVED, Method.CHEQUE, "CHQ-2");
		cheque.deposit();
		cheque.bounce(RECEIVED.plusDays(3));
		assertThat(invoice.status()).isEqualTo(Status.NON_PAYEE);
		assertThat(invoice.remaining()).isEqualByComparingTo("120.00");
		// Le client peut payer à nouveau, autrement.
		invoice.pay(new BigDecimal("120.00"), RECEIVED.plusDays(5), Method.VIREMENT, null);
		assertThat(invoice.status()).isEqualTo(Status.PAYEE);
	}

	@Test
	void anLcnNeedsADueDateAndWaitsForIt() {
		Invoice invoice = invoice();
		assertThatThrownBy(() -> invoice.pay(new BigDecimal("120.00"), RECEIVED, Method.LCN, "LCN-1"))
			.hasMessageContaining("date d'échéance");
		assertThatThrownBy(() -> invoice.pay(new BigDecimal("120.00"), RECEIVED, Method.LCN, "LCN-1", RECEIVED.minusDays(1)))
			.hasMessageContaining("précéder");

		Payment lcn = invoice.pay(new BigDecimal("120.00"), RECEIVED, Method.LCN, "LCN-1", RECEIVED.plusDays(60));
		lcn.deposit();
		assertThatThrownBy(() -> lcn.clear(RECEIVED.plusDays(30))).hasMessageContaining("avant l'échéance");
		lcn.clear(RECEIVED.plusDays(60));
		assertThat(lcn.encashedOn()).isEqualTo(RECEIVED.plusDays(60));
	}

}
