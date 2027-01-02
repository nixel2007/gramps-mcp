package io.github.nixel2007.gramps.api;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import io.github.nixel2007.gramps.account.CurrentAccount;

import org.springframework.http.ResponseEntity;
import org.springframework.web.client.HttpClientErrorException;

/**
 * Reads the family tree with the rights of the signed-in person.
 */
public class GrampsTree {

	private final GrampsApi api;

	private final CurrentAccount account;

	GrampsTree(GrampsApi api, CurrentAccount account) {
		this.api = api;
		this.account = account;
	}

	public Gramps.Entry read(RecordId record) {
		return one(record, (authorization) -> this.api.byId(authorization, record.type().collection(), record.id()));
	}

	/**
	 * @return the record without the ones it links to, enough to know its handle and name
	 */
	public Gramps.Entry readBriefly(RecordId record) {
		return one(record,
				(authorization) -> this.api.briefly(authorization, record.type().collection(), record.id()));
	}

	private Gramps.Entry one(RecordId record, Function<String, List<Gramps.Entry>> request) {
		List<Gramps.Entry> found;
		try {
			found = this.account.ask(request);
		}
		catch (HttpClientErrorException.NotFound ex) {
			found = List.of();
		}
		if (found.isEmpty()) {
			throw new IllegalArgumentException("There is no " + record.type().label() + " " + record.id()
					+ " in the tree. " + hint(record));
		}
		return found.getFirst();
	}

	private static String hint(RecordId record) {
		RecordType usual = RecordType.ofUsualId(record.id());
		return (usual != null && usual != record.type()) ? "It looks like the ID of " + usual.withArticle() + "."
				: "Start with the ID, as in I0044 Lewis Garner. search_tree finds it by the name.";
	}

	/**
	 * @return citations with their sources, by handle
	 */
	public Map<String, Gramps.Entry> citations(Set<String> handles) {
		if (handles.isEmpty()) {
			return Map.of();
		}
		Map<String, Gramps.Entry> citations = new LinkedHashMap<>();
		for (Collection<String> part : parts(List.copyOf(handles))) {
			this.account
				.ask((authorization) -> this.api.byHandles(authorization, RecordType.CITATION.collection(),
						String.join(",", part)))
				.forEach((citation) -> citations.put(citation.handle(), citation));
		}
		return citations;
	}

	/**
	 * The handles are a part of the address, which cannot be endless.
	 */
	private static List<List<String>> parts(List<String> handles) {
		int size = 50;
		return java.util.stream.IntStream.iterate(0, (start) -> start < handles.size(), (start) -> start + size)
			.mapToObj((start) -> handles.subList(start, Math.min(start + size, handles.size())))
			.toList();
	}

	public Page search(String query, RecordType type, int page, int pageSize) {
		ResponseEntity<List<Gramps.Found>> answer = this.account.ask((authorization) -> this.api.search(authorization,
				query, (type != null) ? type.label() : null, page, pageSize));
		String total = answer.getHeaders().getFirst("X-Total-Count");
		List<Gramps.Found> found = (answer.getBody() != null) ? answer.getBody() : List.of();
		return new Page((total != null) ? Integer.parseInt(total) : found.size(), found);
	}

	public record Page(int total, List<Gramps.Found> found) {
	}

}
