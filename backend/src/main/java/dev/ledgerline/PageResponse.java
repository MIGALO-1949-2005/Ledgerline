package dev.ledgerline;

import java.util.List;
import java.util.function.Function;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

// Une page de résultats : les lignes demandées + de quoi afficher « page 2 sur 7 (134 résultats) ».
public record PageResponse<T>(List<T> content, int page, int size, long totalElements, int totalPages) {

	public static final int MAX_SIZE = 100;

	public static <E, T> PageResponse<T> of(Page<E> page, Function<E, T> mapper) {
		return new PageResponse<>(page.getContent().stream().map(mapper).toList(), page.getNumber(), page.getSize(),
				page.getTotalElements(), page.getTotalPages());
	}

	// Vérifie ce que le client demande : pas de page négative, pas de « size=1000000 » qui ferait tout charger.
	public static PageRequest request(int page, int size, Sort sort) {
		if (page < 0 || size < 1 || size > MAX_SIZE) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
					"Pagination invalide : page ≥ 0 et taille entre 1 et %d.".formatted(MAX_SIZE));
		}
		return PageRequest.of(page, size, sort);
	}

}
