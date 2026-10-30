package dev.ledgerline.purchasing;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import dev.ledgerline.BusinessRuleException;
import dev.ledgerline.accounting.Bookkeeper;
import dev.ledgerline.partner.Partner;
import dev.ledgerline.partner.PartnerRepository;
import dev.ledgerline.product.Product;
import dev.ledgerline.product.ProductRepository;
import dev.ledgerline.purchasing.PurchaseDtos.CreditLineRequest;
import dev.ledgerline.purchasing.PurchaseDtos.LineRequest;
import dev.ledgerline.purchasing.PurchaseDtos.PurchaseRequest;
import dev.ledgerline.purchasing.PurchaseDtos.PurchaseResponse;
import dev.ledgerline.purchasing.PurchaseDtos.SupplierCreditRequest;
import dev.ledgerline.purchasing.PurchaseDtos.SupplierInvoiceRequest;
import dev.ledgerline.purchasing.PurchaseDtos.SupplierLedger;
import dev.ledgerline.purchasing.PurchaseDtos.SupplierPaymentRequest;
import dev.ledgerline.purchasing.PurchaseDtos.SupplierInvoiceResponse;
import dev.ledgerline.stock.StockService;

@Service
@Transactional
public class PurchaseService {

	private final PurchaseOrderRepository purchases;

	private final PartnerRepository partners;

	private final ProductRepository products;

	private final Bookkeeper bookkeeper;

	private final StockService stock;

	private final SupplierInvoiceRepository supplierInvoices;

	private final Clock clock;

	public PurchaseService(PurchaseOrderRepository purchases, PartnerRepository partners, ProductRepository products,
			StockService stock, Bookkeeper bookkeeper, SupplierInvoiceRepository supplierInvoices, Clock clock) {
		this.supplierInvoices = supplierInvoices;
		this.clock = clock;
		this.purchases = purchases;
		this.partners = partners;
		this.products = products;
		this.stock = stock;
		this.bookkeeper = bookkeeper;
	}

	// shortcut: une requête par achat pour ses lignes (N+1), comme pour les devis ; JOIN FETCH si la liste grossit.
	@Transactional(readOnly = true)
	public List<PurchaseResponse> list() {
		return purchases.findAllByOrderByIdDesc().stream().map(PurchaseResponse::from).toList();
	}

	@Transactional(readOnly = true)
	public PurchaseResponse get(Long id) {
		PurchaseOrder purchase = purchases.findById(id).orElseThrow(PurchaseService::notFound);
		return PurchaseResponse.from(purchase, supplierInvoices.findByPurchaseOrder(purchase)
			.map(f -> SupplierInvoiceResponse.from(f, LocalDate.now(clock)))
			.orElse(null));
	}

	public PurchaseResponse create(PurchaseRequest r) {
		Partner supplier = partners.findById(r.supplierId())
			.orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Fournisseur introuvable."));
		if (supplier.getType() != Partner.Type.SUPPLIER) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Un achat se fait auprès d'un fournisseur, pas d'un client.");
		}
		PurchaseOrder purchase = new PurchaseOrder(supplier);
		for (LineRequest line : r.lines()) {
			Product product = products.findById(line.productId())
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Produit introuvable."));
			purchase.addLine(product, line.quantity(), line.unitCost().setScale(2));
		}
		return PurchaseResponse.from(purchases.save(purchase));
	}

	public PurchaseResponse send(Long id) {
		PurchaseOrder purchase = lock(id);
		purchase.moveTo(PurchaseOrder.Status.ENVOYEE);
		return PurchaseResponse.from(purchase);
	}

	// Tout ou rien : l'achat passe à RECUE ET le stock entre, ou rien ne change.
	public PurchaseResponse receive(Long id) {
		PurchaseOrder purchase = lock(id);
		purchase.moveTo(PurchaseOrder.Status.RECUE);
		stock.receive(purchase);
		bookkeeper.purchaseReceived(purchase);
		return PurchaseResponse.from(purchase);
	}

	// Saisir la facture reçue du fournisseur. Verrou sur l'achat : un double clic ne la saisit pas deux fois.
	public SupplierInvoiceResponse registerInvoice(Long purchaseId, SupplierInvoiceRequest r) {
		PurchaseOrder purchase = lock(purchaseId);
		supplierInvoices.findByPurchaseOrder(purchase).ifPresent(existing -> {
			throw new BusinessRuleException("La facture de l'achat %s est déjà saisie (%s, n° fournisseur %s)."
				.formatted(purchase.number(), existing.number(), existing.getSupplierRef()));
		});
		String ref = r.supplierRef().trim();
		if (supplierInvoices.existsByPartnerAndSupplierRefIgnoreCase(purchase.getPartner(), ref)) {
			throw new BusinessRuleException("La facture n° %s de %s est déjà saisie sur un autre achat."
				.formatted(ref, purchase.getPartner().getName()));
		}
		SupplierInvoice saved = supplierInvoices.save(new SupplierInvoice(purchase, ref, r.issuedOn(), r.dueOn()));
		return SupplierInvoiceResponse.from(saved, LocalDate.now(clock));
	}

	// shortcut: toutes les factures fournisseurs d'un coup ; la pagination viendra si la liste grossit.
	@Transactional(readOnly = true)
	public SupplierLedger supplierInvoices() {
		LocalDate today = LocalDate.now(clock);
		List<SupplierInvoice> all = supplierInvoices.allByDueDate();
		BigDecimal toPay = all.stream().map(SupplierInvoice::remaining).reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add);
		BigDecimal overdue = all.stream().filter(f -> f.isOverdue(today)).map(SupplierInvoice::remaining)
			.reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add);
		return new SupplierLedger(all.stream().map(f -> SupplierInvoiceResponse.from(f, today)).toList(),
				toPay.toPlainString(), overdue.toPlainString());
	}

	// Payer une facture fournisseur. Verrou : deux paiements simultanés ne dépassent pas le reste dû.
	public SupplierInvoiceResponse paySupplier(Long supplierInvoiceId, SupplierPaymentRequest r) {
		SupplierInvoice f = supplierInvoices.findByIdForUpdate(supplierInvoiceId)
			.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Facture fournisseur introuvable."));
		LocalDate paidOn = r.paidOn() != null ? r.paidOn() : LocalDate.now(clock);
		String reference = r.reference() == null || r.reference().isBlank() ? null : r.reference().trim();
		SupplierPayment payment = f.pay(r.amount().setScale(2), paidOn, r.method(), reference);
		supplierInvoices.flush(); // le paiement reçoit son id, dont l'écriture a besoin
		bookkeeper.supplierPaid(payment);
		return SupplierInvoiceResponse.from(f, LocalDate.now(clock));
	}

	// Saisir un avoir du fournisseur : les articles retournés sortent du stock, la dette baisse, l'écriture est passée.
	// Verrou sur la facture : deux avoirs en même temps ne dépassent pas le reste à payer.
	public SupplierInvoiceResponse creditNote(Long supplierInvoiceId, SupplierCreditRequest r) {
		SupplierInvoice f = supplierInvoices.findByIdForUpdate(supplierInvoiceId)
			.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Facture fournisseur introuvable."));
		String ref = r.supplierRef().trim();
		if (f.getCreditNotes().stream().anyMatch(c -> c.getSupplierRef().equalsIgnoreCase(ref))) {
			throw new BusinessRuleException("L'avoir n° %s est déjà saisi sur cette facture.".formatted(ref));
		}
		Map<Integer, BigDecimal> quantities = new java.util.TreeMap<>();
		for (CreditLineRequest l : r.lines()) {
			if (quantities.put(l.position(), l.quantity()) != null) {
				throw new BusinessRuleException("Une ligne ne se retourne qu'une fois par avoir.");
			}
		}
		SupplierCreditNote note = f.creditNote(ref, r.issuedOn(), r.reason().trim(), quantities);
		Map<Product, BigDecimal> back = new java.util.HashMap<>();
		note.getLines().forEach(l -> back.merge(l.getPurchaseLine().getProduct(), l.getQuantity(), BigDecimal::add));
		stock.returnToSupplier(back, "Retour fournisseur %s (%s)".formatted(ref, f.getPurchaseOrder().number()));
		supplierInvoices.flush(); // l'avoir reçoit son id, dont l'écriture a besoin
		bookkeeper.supplierCredited(note);
		return SupplierInvoiceResponse.from(f, LocalDate.now(clock));
	}

	private PurchaseOrder lock(Long id) {
		return purchases.findByIdForUpdate(id).orElseThrow(PurchaseService::notFound);
	}

	private static ResponseStatusException notFound() {
		return new ResponseStatusException(HttpStatus.NOT_FOUND, "Achat introuvable.");
	}

}
