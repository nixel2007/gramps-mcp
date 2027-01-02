package io.github.nixel2007.gramps.api;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;

import io.github.nixel2007.gramps.account.CurrentAccount;

import org.springframework.http.ResponseEntity;
import org.springframework.web.client.HttpClientErrorException;

/**
 * Reads the family tree with the rights of the signed-in person.
 */
public class GrampsTree {

	private static final int PEOPLE_AT_ONCE = 1000;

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

	/**
	 * @return records with this ID: nothing in Gramps itself prevents having several
	 */
	public List<Gramps.Entry> withId(RecordType type, String id) {
		return all((authorization) -> this.api.briefly(authorization, type.collection(), id));
	}

	private List<Gramps.Entry> all(Function<String, List<Gramps.Entry>> request) {
		try {
			return this.account.ask(request);
		}
		catch (HttpClientErrorException.NotFound ex) {
			return List.of();
		}
	}

	private Gramps.Entry one(RecordId record, Function<String, List<Gramps.Entry>> request) {
		List<Gramps.Entry> found = all(request);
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
	 * @return the records that are in the tree, by handle
	 */
	public Map<String, Gramps.Entry> read(RecordType type, Set<String> handles) {
		return read(handles, (authorization, part) -> this.api.byHandles(authorization, type.collection(), part));
	}

	/**
	 * @return the same with {@link Gramps.Entry#backlinks()}
	 */
	public Map<String, Gramps.Entry> readWithUsers(RecordType type, Set<String> handles) {
		return read(handles,
				(authorization, part) -> this.api.byHandlesWithUsers(authorization, type.collection(), part));
	}

	/**
	 * Tags are no records for Gramps itself, but Gramps Web gives them in the same way.
	 */
	public Map<String, Gramps.Entry> readTagsWithUsers(Set<String> handles) {
		return read(handles, (authorization, part) -> this.api.byHandlesWithUsers(authorization, "tags", part));
	}

	private Map<String, Gramps.Entry> read(Set<String> handles,
			BiFunction<String, String, List<Gramps.Entry>> request) {
		Map<String, Gramps.Entry> records = new LinkedHashMap<>();
		for (Collection<String> part : parts(List.copyOf(handles))) {
			this.account.ask((authorization) -> request.apply(authorization, String.join(",", part)))
				.forEach((record) -> records.put(record.handle(), record));
		}
		return records;
	}

	/**
	 * @return everybody in the tree, with names, dates and families of the parents only
	 */
	public List<Gramps.Entry> people() {
		// Somebody added meanwhile may move a person to the next page, who is then read twice
		Map<String, Gramps.Entry> people = new LinkedHashMap<>();
		int total;
		int page = 1;
		do {
			int current = page++;
			ResponseEntity<List<Gramps.Entry>> answer = this.account
				.ask((authorization) -> this.api.people(authorization, current, PEOPLE_AT_ONCE));
			total = total(answer);
			answer.getBody().forEach((person) -> people.putIfAbsent(person.handle(), person));
		}
		while ((page - 1) * PEOPLE_AT_ONCE < total);
		return List.copyOf(people.values());
	}

	/**
	 * @param list how Gramps Web calls the list, for example event_types
	 * @return names of the kinds by their numbers
	 */
	public Map<String, String> kinds(String list) {
		return this.account.ask((authorization) -> this.api.kinds(authorization, list));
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
		List<Gramps.Found> found = (answer.getBody() != null) ? answer.getBody() : List.of();
		return new Page(total(answer), found);
	}

	private static int total(ResponseEntity<? extends List<?>> answer) {
		String total = answer.getHeaders().getFirst("X-Total-Count");
		if (total != null) {
			return Integer.parseInt(total);
		}
		return (answer.getBody() != null) ? answer.getBody().size() : 0;
	}

	public record Page(int total, List<Gramps.Found> found) {
	}

}
