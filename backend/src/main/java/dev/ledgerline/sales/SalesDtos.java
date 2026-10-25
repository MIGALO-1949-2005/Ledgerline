package dev.ledgerline.sales;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

// Ce qui entre et sort de l'API des ventes. Les montants sortent en texte ("85.00") pour l'écran.
public final class SalesDtos {

	private SalesDtos() {
	}

	public record LineRequest(
			@NotNull(message = "Le produit est obligatoire.") Long productId,
			@NotNull(message = "La quantité est obligatoire.")
			@DecimalMin(value = "0", inclusive = false, message = "La quantité doit être positive.")
			@Digits(integer = 9, fraction = 3, message = "Quantité : 3 décimales au plus.")
			BigDecimal quantity) {
	}

	public record QuoteRequest(
			@NotNull(message = "Le client est obligatoire.") Long partnerId,
			@NotEmpty(message = "Ajoute au moins une ligne.") List<@Valid @NotNull LineRequest> lines) {
	}

	public record LineResponse(int position, Long productId, String reference, String name, String unit,
			String quantity, String unitPrice, String vatRate, String totalExclVat) {

		static LineResponse from(QuoteLine l) {
			return new LineResponse(l.getPosition(), l.getProduct().getId(), l.getProduct().getReference(),
					l.getProduct().getName(), l.getProduct().getUnit().name(), l.getQuantity().stripTrailingZeros().toPlainString(),
					l.getUnitPrice().toPlainString(), l.getVatRate().toPlainString(),
					Totals.lineExclVat(l.getQuantity(), l.getUnitPrice()).toPlainString());
		}
	}

	public record QuoteResponse(Long id, String number, Long partnerId, String partnerName, Quote.Status status,
			OffsetDateTime createdAt, List<LineResponse> lines, String totalExclVat, String totalVat,
			String totalInclVat, String orderNumber) {

		static QuoteResponse from(Quote q, SalesOrder order) {
			Totals t = Totals.of(q.getLines());
			return new QuoteResponse(q.getId(), q.number(), q.getPartner().getId(), q.getPartner().getName(),
					q.getStatus(), q.getCreatedAt(), q.getLines().stream().map(LineResponse::from).toList(),
					t.exclVat().toPlainString(), t.vat().toPlainString(), t.inclVat().toPlainString(),
					order == null ? null : order.number());
		}
	}

	public record OrderResponse(Long id, String number, Long quoteId, String quoteNumber, String partnerName,
			OffsetDateTime createdAt, String totalInclVat) {

		static OrderResponse from(SalesOrder o) {
			Quote q = o.getQuote();
			return new OrderResponse(o.getId(), o.number(), q.getId(), q.number(), q.getPartner().getName(),
					o.getCreatedAt(), Totals.of(q.getLines()).inclVat().toPlainString());
		}
	}

}
