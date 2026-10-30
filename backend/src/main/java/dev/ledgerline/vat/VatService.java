package dev.ledgerline.vat;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import dev.ledgerline.assets.FixedAsset;
import dev.ledgerline.assets.FixedAssetRepository;
import dev.ledgerline.invoicing.Invoice;
import dev.ledgerline.invoicing.InvoiceRepository;
import dev.ledgerline.invoicing.Payment;
import dev.ledgerline.purchasing.SupplierInvoice;
import dev.ledgerline.purchasing.SupplierInvoiceRepository;
import dev.ledgerline.purchasing.SupplierPayment;
import dev.ledgerline.sales.PricedLine;
import dev.ledgerline.sales.Totals;
import dev.ledgerline.sales.Totals.VatLine;

// État de TVA d'une période : TVA collectée sur les ventes − TVA récupérable sur les achats.
// Régime de l'encaissement (le régime par défaut au Maroc, CGI art. 95) : la TVA d'une vente est due quand le
// client paie, et la TVA d'un achat n'est récupérable que quand on a payé le fournisseur. Les deux côtés
// suivent donc l'argent, paiement par paiement.
@Service
public class VatService {

	public record VatRow(String rate, String base, String vat) {
	}

	// toPay > 0 : à verser à l'État ; credit > 0 : crédit de TVA, reporté sur la période suivante.
	public record VatReport(LocalDate from, LocalDate to, List<VatRow> collected, String totalCollected,
			List<VatRow> deductible, String totalDeductible, String toPay, String credit) {
	}

	// De l'argent qui passe de main en main un jour donné (paiement client encaissé, ou paiement à un fournisseur).
	record Settlement(LocalDate on, BigDecimal amount) {
	}

	private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2);

	private final InvoiceRepository invoices;

	private final SupplierInvoiceRepository supplierInvoices;

	private final FixedAssetRepository fixedAssets;

	public VatService(InvoiceRepository invoices, SupplierInvoiceRepository supplierInvoices, FixedAssetRepository fixedAssets) {
		this.invoices = invoices;
		this.supplierInvoices = supplierInvoices;
		this.fixedAssets = fixedAssets;
	}

	@Transactional(readOnly = true)
	public VatReport report(LocalDate from, LocalDate to) {
		SortedMap<BigDecimal, VatLine> collected = new TreeMap<>();
		for (Invoice invoice : invoices.withPaymentsBetween(from, to)) {
			collectedOn(invoice, from, to).forEach((rate, line) -> add(collected, rate, line));
		}
		SortedMap<BigDecimal, VatLine> deductible = new TreeMap<>();
		for (SupplierInvoice f : supplierInvoices.withPaymentsBetween(from, to)) {
			deductibleOn(f, from, to).forEach((rate, line) -> add(deductible, rate, line));
		}
		// Une immobilisation est payée le jour de l'achat : toute sa TVA est récupérable ce jour-là.
		for (FixedAsset a : fixedAssets.findByAcquiredOnBetween(from, to)) {
			if (a.getVat().signum() > 0) {
				add(deductible, a.getVatRate(), new VatLine(a.getCost(), a.getVat()));
			}
		}

		BigDecimal totalCollected = sumVat(collected);
		BigDecimal totalDeductible = sumVat(deductible);
		BigDecimal balance = totalCollected.subtract(totalDeductible);
		return new VatReport(from, to, rows(collected), totalCollected.toPlainString(), rows(deductible),
				totalDeductible.toPlainString(), balance.max(ZERO).toPlainString(), balance.negate().max(ZERO).toPlainString());
	}

	// TVA collectée : seul l'argent vraiment reçu compte, dans l'ordre où il est arrivé (un chèque à son encaissement).
	static SortedMap<BigDecimal, VatLine> collectedOn(Invoice invoice, LocalDate from, LocalDate to) {
		List<Settlement> encashed = invoice.getPayments().stream()
			.filter(p -> p.encashedOn() != null)
			.sorted(Comparator.comparing(Payment::encashedOn).thenComparing(Payment::getId, Comparator.nullsLast(Comparator.naturalOrder())))
			.map(p -> new Settlement(p.encashedOn(), p.getAmount()))
			.toList();
		return shareOf(invoice.getLines(), invoice.getTotalInclVat(), encashed, from, to);
	}

	// TVA récupérable : la part de TVA de chaque paiement fait au fournisseur.
	static SortedMap<BigDecimal, VatLine> deductibleOn(SupplierInvoice f, LocalDate from, LocalDate to) {
		List<Settlement> paid = f.getPayments().stream()
			.sorted(Comparator.comparing(SupplierPayment::getPaidOn).thenComparing(SupplierPayment::getId, Comparator.nullsLast(Comparator.naturalOrder())))
			.map(p -> new Settlement(p.getPaidOn(), p.getAmount()))
			.toList();
		// Sur la facture nette des avoirs : les paiements finissent par en couvrir le TTC net, et donc sa TVA exacte.
		// shortcut: un avoir sur une facture à plusieurs taux change un peu la répartition des paiements déjà faits.
		return shareOf(f.netLines(), f.getTotalInclVat().subtract(f.credited()), paid, from, to);
	}

	// Chaque paiement « porte » la part de TVA de ce qu'il paie. Calcul cumulé pour ne perdre aucun centime :
	// après les paiements 1..k, TVA payée = arrondi(total payé × TVA du taux / TTC) ; la part du paiement k
	// est ce cumul moins celui d'avant. Un document payé en entier donne ainsi exactement sa TVA.
	static SortedMap<BigDecimal, VatLine> shareOf(List<? extends PricedLine> lines, BigDecimal ttc,
			List<Settlement> settlements, LocalDate from, LocalDate to) {
		SortedMap<BigDecimal, VatLine> result = new TreeMap<>();
		if (ttc.signum() == 0) {
			return result;
		}
		SortedMap<BigDecimal, VatLine> byRate = Totals.vatByRate(lines);
		BigDecimal paidBefore = ZERO;
		for (Settlement s : settlements) {
			BigDecimal paidAfter = paidBefore.add(s.amount());
			if (!s.on().isBefore(from) && !s.on().isAfter(to)) {
				for (Map.Entry<BigDecimal, VatLine> e : byRate.entrySet()) {
					VatLine total = e.getValue();
					BigDecimal base = share(paidAfter, total.base(), ttc).subtract(share(paidBefore, total.base(), ttc));
					BigDecimal vat = share(paidAfter, total.vat(), ttc).subtract(share(paidBefore, total.vat(), ttc));
					add(result, e.getKey(), new VatLine(base, vat));
				}
			}
			paidBefore = paidAfter;
		}
		return result;
	}

	private static BigDecimal share(BigDecimal paid, BigDecimal part, BigDecimal ttc) {
		return paid.multiply(part).divide(ttc, 2, RoundingMode.HALF_UP);
	}

	private static void add(Map<BigDecimal, VatLine> byRate, BigDecimal rate, VatLine line) {
		byRate.merge(rate.stripTrailingZeros(), line,
				(a, b) -> new VatLine(a.base().add(b.base()), a.vat().add(b.vat())));
	}

	private static BigDecimal sumVat(Map<BigDecimal, VatLine> byRate) {
		return byRate.values().stream().map(VatLine::vat).reduce(ZERO, BigDecimal::add);
	}

	private static List<VatRow> rows(Map<BigDecimal, VatLine> byRate) {
		return byRate.entrySet().stream()
			.map(e -> new VatRow(e.getKey().toPlainString(), e.getValue().base().toPlainString(),
					e.getValue().vat().toPlainString()))
			.toList();
	}

}
