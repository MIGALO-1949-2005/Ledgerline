package dev.ledgerline;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

// Fichier CSV qu'Excel en français ouvre directement : séparateur « ; », UTF-8 avec BOM (sinon les accents cassent).
public final class Csv {

	private static final String BOM = "﻿";

	private Csv() {
	}

	public static byte[] of(List<String> header, List<List<String>> rows) {
		String text = Stream.concat(Stream.of(header), rows.stream())
			.map(row -> row.stream().map(Csv::cell).collect(Collectors.joining(";")))
			.collect(Collectors.joining("\r\n", BOM, "\r\n"));
		return text.getBytes(StandardCharsets.UTF_8);
	}

	static String cell(String value) {
		if (value == null) {
			return "";
		}
		// Injection de formule : « =HYPERLINK(...) » dans un nom de client serait exécuté par Excel. On le neutralise.
		if (!value.isEmpty() && "=+-@\t\r".indexOf(value.charAt(0)) >= 0) {
			value = "'" + value;
		}
		if (value.contains(";") || value.contains("\"") || value.contains("\n") || value.contains("\r")) {
			return '"' + value.replace("\"", "\"\"") + '"';
		}
		return value;
	}

}
