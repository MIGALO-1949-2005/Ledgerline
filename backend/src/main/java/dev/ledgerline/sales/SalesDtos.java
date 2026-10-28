package dev.ledgerline.sales;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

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
	public record InvoiceRef(Long id, String number) {
	}

	// État de livraison d'une commande : rien de livré, livrée en partie, ou entièrement.
	public enum DeliveryState { AUCUNE, PARTIELLE, COMPLETE }

	// Une commande livrée en plusieurs fois peut avoir plusieurs factures (une par lot de livraisons).
	public record OrderResponse(Long id, String number, Long quoteId, String quoteNumber, String partnerName,
			OffsetDateTime createdAt, String totalInclVat, String totalExclVat, String costOfGoods, String margin,
			String marginRate, List<InvoiceRef> invoices, DeliveryState delivery, boolean stockAtDelivery) {

		static OrderResponse from(SalesOrder o, BigDecimal costOfGoods, List<Long> invoiceIds, Map<Long, BigDecimal> delivered) {
			Quote q = o.getQuote();
			DeliveryState state = Deliveries.state(q.getLines(), delivered);
			// Le coût des ventes ne se connaît qu'une fois tout sorti du stock : avant, la marge serait fausse.
			if (o.isStockAtDelivery() && state != DeliveryState.COMPLETE) {
				costOfGoods = null;
			}
			Totals t = Totals.of(q.getLines());
			BigDecimal margin = costOfGoods == null ? null : t.exclVat().subtract(costOfGoods);
			// Taux de marge en % des ventes HT, à 1 décimale (ex. 23.4).
			BigDecimal rate = margin == null || t.exclVat().signum() == 0 ? null
					: margin.multiply(BigDecimal.valueOf(100)).divide(t.exclVat(), 1, RoundingMode.HALF_UP);
			return new OrderResponse(o.getId(), o.number(), q.getId(), q.number(), q.getPartner().getName(),
					o.getCreatedAt(), t.inclVat().toPlainString(), t.exclVat().toPlainString(), text(costOfGoods), text(margin),
					text(rate), invoiceIds.stream().map(id -> new InvoiceRef(id, Invoice.number(id))).toList(),
					state, o.isStockAtDelivery());
		}

		private static String text(BigDecimal value) {
			return value == null ? null : value.toPlainString();
		}
	}

	// ---- Livraisons

	public record DeliveryLineRequest(
			@NotNull(message = "La ligne de commande est obligatoire.") Long quoteLineId,
			@NotNull(message = "La quantité est obligatoire.")
			@DecimalMin(value = "0", inclusive = false, message = "La quantité livrée doit être positive.")
			@Digits(integer = 9, fraction = 3, message = "Quantité : 3 décimales au plus.")
			BigDecimal quantity) {
	}

	public record DeliveryRequest(
			@NotEmpty(message = "Livre au moins une ligne.") List<@Valid @NotNull DeliveryLineRequest> lines) {
	}

	// Pour chaque ligne de la commande : commandé, déjà livré, reste à livrer.
	public record OrderLineStatus(Long quoteLineId, String reference, String name, String unit, String ordered,
			String delivered, String remaining) {
	}

	public record NoteLine(String reference, String name, String unit, String quantity) {
	}

	public record NoteResponse(Long id, String number, LocalDate deliveredOn, Long invoiceId, String invoiceNumber,
			List<NoteLine> lines) {
	}

	public record Deliveries(Long orderId, String orderNumber, String partnerName, List<OrderLineStatus> lines,
			List<NoteResponse> notes, DeliveryState state) {

		static Deliveries from(SalesOrder order, List<DeliveryNote> notes) {
			Map<Long, BigDecimal> delivered = deliveredByLine(notes);
			List<QuoteLine> lines = order.getQuote().getLines();
			return new Deliveries(order.getId(), order.number(), order.getQuote().getPartner().getName(),
					lines.stream().map(l -> {
						BigDecimal done = delivered.getOrDefault(l.getId(), BigDecimal.ZERO);
						return new OrderLineStatus(l.getId(), l.getProduct().getReference(), l.getProduct().getName(),
								l.getProduct().getUnit().name(), qty(l.getQuantity()), qty(done), qty(l.getQuantity().subtract(done)));
					}).toList(),
					notes.stream().map(n -> new NoteResponse(n.getId(), n.number(), n.getDeliveredOn(), n.getInvoiceId(),
							n.getInvoiceId() == null ? null : Invoice.number(n.getInvoiceId()),
							n.getLines().stream().map(dl -> new NoteLine(dl.getQuoteLine().getProduct().getReference(),
									dl.getQuoteLine().getProduct().getName(), dl.getQuoteLine().getProduct().getUnit().name(),
									qty(dl.getQuantity()))).toList()))
						.toList(),
					state(lines, delivered));
		}

		static Map<Long, BigDecimal> deliveredByLine(List<DeliveryNote> notes) {
			Map<Long, BigDecimal> delivered = new HashMap<>();
			for (DeliveryNote n : notes) {
				for (DeliveryLine dl : n.getLines()) {
					delivered.merge(dl.getQuoteLine().getId(), dl.getQuantity(), BigDecimal::add);
				}
			}
			return delivered;
		}

		static DeliveryState state(List<QuoteLine> lines, Map<Long, BigDecimal> delivered) {
			boolean any = lines.stream().anyMatch(l -> delivered.getOrDefault(l.getId(), BigDecimal.ZERO).signum() > 0);
			boolean all = lines.stream()
				.allMatch(l -> delivered.getOrDefault(l.getId(), BigDecimal.ZERO).compareTo(l.getQuantity()) >= 0);
			return all ? DeliveryState.COMPLETE : any ? DeliveryState.PARTIELLE : DeliveryState.AUCUNE;
		}

		private static String qty(BigDecimal q) {
			return q.stripTrailingZeros().toPlainString();
		}
	}

}
