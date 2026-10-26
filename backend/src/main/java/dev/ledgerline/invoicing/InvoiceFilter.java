package dev.ledgerline.invoicing;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.format.annotation.DateTimeFormat.ISO;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import dev.ledgerline.invoicing.Invoice.Status;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;

// Les filtres de la liste des factures, transformés en une requête SQL construite à la demande :
// seuls les filtres remplis ajoutent une condition (WHERE ... AND ...).
// Spring remplit ce record directement depuis l'adresse : /api/invoices?q=alpha&status=PAYEE&from=2026-10-01
public record InvoiceFilter(String q, List<Status> status, @DateTimeFormat(iso = ISO.DATE) LocalDate from,
		@DateTimeFormat(iso = ISO.DATE) LocalDate to) {

	// Tri autorisé : nom affiché → champ de l'entité. Tout le reste est refusé (on ne trie pas sur n'importe quoi).
	private static final Map<String, String> SORTABLE = Map.of("number", "id", "partnerName", "partnerName",
			"issuedOn", "issuedOn", "dueOn", "dueOn", "totalInclVat", "totalInclVat");

	public static Sort sort(String field, String dir) {
		String property = SORTABLE.get(field);
		if (property == null || !(dir.equals("asc") || dir.equals("desc"))) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tri invalide : " + field + " " + dir + ".");
		}
		// Second critère : à date égale, l'ordre reste stable d'une page à l'autre.
		return Sort.by(Sort.Direction.fromString(dir), property).and(Sort.by(Sort.Direction.DESC, "id"));
	}

	public Specification<Invoice> toSpecification() {
		return (root, query, cb) -> {
			List<Predicate> where = new ArrayList<>();
			if (q != null && !q.isBlank()) {
				where.add(matches(root, cb, q.trim()));
			}
			if (status != null && !status.isEmpty()) {
				where.add(cb.or(status.stream().map(s -> hasStatus(root, query, cb, s)).toArray(Predicate[]::new)));
			}
			if (from != null) {
				where.add(cb.greaterThanOrEqualTo(root.get("issuedOn"), from));
			}
			if (to != null) {
				where.add(cb.lessThanOrEqualTo(root.get("issuedOn"), to));
			}
			return cb.and(where.toArray(Predicate[]::new));
		};
	}

	// « alpha » cherche dans le nom du client ; « FAC-00012 » ou « 12 » trouve aussi la facture n° 12.
	private static Predicate matches(Root<Invoice> root, CriteriaBuilder cb, String q) {
		Predicate byName = cb.like(cb.lower(root.get("partnerName")), "%" + q.toLowerCase() + "%");
		String digits = q.replaceAll("\\D", "");
		if (digits.isEmpty() || digits.length() > 18) {
			return byName;
		}
		return cb.or(byName, cb.equal(root.get("id"), Long.parseLong(digits)));
	}

	// Le statut n'est pas une colonne : il se déduit des paiements et de l'avoir, comme Invoice.status() en Java.
	private static Predicate hasStatus(Root<Invoice> root, CriteriaQuery<?> query, CriteriaBuilder cb, Status s) {
		Subquery<BigDecimal> paidSub = query.subquery(BigDecimal.class);
		Root<Payment> p = paidSub.from(Payment.class);
		paidSub.select(cb.sum(p.get("amount"))).where(cb.equal(p.get("invoice"), root),
				cb.or(cb.isNull(p.get("effectStatus")), cb.notEqual(p.get("effectStatus"), Payment.EffectStatus.IMPAYE)));
		Expression<BigDecimal> paid = cb.coalesce(paidSub, BigDecimal.ZERO);

		Subquery<Long> creditSub = query.subquery(Long.class);
		Root<CreditNote> c = creditSub.from(CreditNote.class);
		creditSub.select(c.get("id")).where(cb.equal(c.get("invoice"), root));
		Predicate credited = cb.exists(creditSub);

		Expression<BigDecimal> total = root.get("totalInclVat");
		return switch (s) {
			case ANNULEE -> credited;
			case PAYEE -> cb.and(cb.not(credited), cb.greaterThanOrEqualTo(paid, total));
			case PARTIELLE -> cb.and(cb.not(credited), cb.greaterThan(paid, BigDecimal.ZERO), cb.lessThan(paid, total));
			case NON_PAYEE -> cb.and(cb.not(credited), cb.equal(paid, BigDecimal.ZERO));
		};
	}

}
