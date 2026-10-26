package dev.ledgerline.product;

import java.util.List;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import dev.ledgerline.vat.MoroccanVat;

// shortcut: pas encore de service ni de DTO, ils arrivent à l'étape 3 avec les règles et la validation.
@RestController
@RequestMapping("/api/products")
public class ProductController {

	private final ProductRepository products;

	public ProductController(ProductRepository products) {
		this.products = products;
	}

	@GetMapping
	public List<Product> list() {
		return products.findAllByOrderByReferenceAsc();
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public Product create(@RequestBody Product product) {
		if (product.getVatRate() != null && !MoroccanVat.isAllowed(product.getVatRate())) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, MoroccanVat.MESSAGE);
		}
		return products.save(product);
	}

	// Champ manquant, prix négatif ou référence déjà prise : la base refuse, on répond 400 au lieu de 500.
	@ExceptionHandler(DataIntegrityViolationException.class)
	@ResponseStatus(HttpStatus.BAD_REQUEST)
	public void rejected() {
	}

}
