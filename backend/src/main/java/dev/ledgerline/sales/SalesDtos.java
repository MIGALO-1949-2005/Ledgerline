package dev.ledgerline.sales;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.util.List;

import dev.ledgerline.invoicing.Invoice;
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

	public record QuoteResponse(Long id, String number, Long partnerId, String partnerName, String partnerIce, Quote.Status status,
			OffsetDateTime createdAt, List<LineResponse> lines, String totalExclVat, String totalVat,
			String totalInclVat, String orderNumber) {

		static QuoteResponse from(Quote q, SalesOrder order) {
			Totals t = Totals.of(q.getLines());
			return new QuoteResponse(q.getId(), q.number(), q.getPartner().getId(), q.getPartner().getName(),
					q.getPartner().getIce(), q.getStatus(), q.getCreatedAt(), q.getLines().stream().map(LineResponse::from).toList(),
					t.exclVat().toPlainString(), t.vat().toPlainString(), t.inclVat().toPlainString(),
					order == null ? null : order.number());
		}
	}

	// Marge = ventes HT - coût des marchandises vendues. costOfGoods, margin et marginRate sont null
	// quand le coût est inconnu (commande passée avant le calcul des coûts).
	public record OrderResponse(Long id, String number, Long quoteId, String quoteNumber, String partnerName,
			OffsetDateTime createdAt, String totalInclVat, String totalExclVat, String costOfGoods, String margin,
			String marginRate, Long invoiceId, String invoiceNumber) {

		static OrderResponse from(SalesOrder o, BigDecimal costOfGoods, Long invoiceId) {
			Quote q = o.getQuote();
			Totals t = Totals.of(q.getLines());
			BigDecimal margin = costOfGoods == null ? null : t.exclVat().subtract(costOfGoods);
			// Taux de marge en % des ventes HT, à 1 décimale (ex. 23.4).
			BigDecimal rate = margin == null || t.exclVat().signum() == 0 ? null
					: margin.multiply(BigDecimal.valueOf(100)).divide(t.exclVat(), 1, RoundingMode.HALF_UP);
			return new OrderResponse(o.getId(), o.number(), q.getId(), q.number(), q.getPartner().getName(),
					o.getCreatedAt(), t.inclVat().toPlainString(), t.exclVat().toPlainString(), text(costOfGoods), text(margin),
					text(rate), invoiceId, invoiceId == null ? null : Invoice.number(invoiceId));
		}

		private static String text(BigDecimal value) {
			return value == null ? null : value.toPlainString();
		}
	}

}
