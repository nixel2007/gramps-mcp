package io.github.nixel2007.gramps.api;

import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import io.github.nixel2007.gramps.account.CurrentAccount;

import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.HttpClientErrorException;

/**
 * Changes the family tree with the rights of the signed-in person.
 */
public class GrampsEdits {

	private final GrampsEditApi api;

	private final CurrentAccount account;

	GrampsEdits(GrampsEditApi api, CurrentAccount account) {
		this.api = api;
		this.account = account;
	}

	/**
	 * Reads the record, lets the edit change it and saves it.
	 */
	public void change(RecordType type, String handle, Consumer<Draft> edit) {
		ResponseEntity<? extends Draft> read = ask((authorization) -> read(type, authorization, handle));
		Draft draft = read.getBody();
		edit.accept(draft);
		try {
			ask((authorization) -> this.api.save(authorization, read.getHeaders().getETag(), type.collection(), handle,
					draft));
		}
		catch (HttpClientErrorException.PreconditionFailed ex) {
			throw new IllegalStateException(
					"Somebody has changed " + draft.grampsId + " at the same moment. Read it again and repeat the edit.");
		}
	}

	private ResponseEntity<? extends Draft> read(RecordType type, String authorization, String handle) {
		return switch (type) {
			case PERSON -> this.api.person(authorization, handle);
			case FAMILY -> this.api.family(authorization, handle);
			case EVENT -> this.api.event(authorization, handle);
			case PLACE -> this.api.place(authorization, handle);
			case SOURCE -> this.api.source(authorization, handle);
			case CITATION -> this.api.citation(authorization, handle);
			case REPOSITORY -> this.api.repository(authorization, handle);
			case NOTE -> this.api.note(authorization, handle);
			case MEDIA -> this.api.media(authorization, handle);
		};
	}

	/**
	 * Creates all the records or none.
	 * @param drafts with handles, so that they can link to each other
	 * @return the ID of the last one
	 */
	public String create(List<? extends Draft> drafts) {
		String last = drafts.getLast().handle;
		return ask((authorization) -> this.api.create(authorization, drafts)).stream()
			.filter((saved) -> last.equals(saved.handle()) && saved.current() != null)
			.map((saved) -> saved.current().grampsId())
			.findFirst()
			.orElseThrow();
	}

	public void delete(RecordType type, String handle) {
		this.account.ask((authorization) -> {
			this.api.delete(authorization, type.collection(), handle);
			return null;
		});
	}

	/**
	 * @return the handle and the ID of the new record
	 */
	public Uploaded upload(MediaType type, Resource file) {
		GrampsEditApi.Saved saved = ask((authorization) -> this.api.upload(authorization, type, file)).getFirst();
		return new Uploaded(saved.handle(), saved.current().grampsId());
	}

	public record Uploaded(String handle, String grampsId) {
	}

	/**
	 * @return kinds of events, places and so on, by the names of the lists in Gramps Web:
	 * event_types, place_types
	 */
	public Map<String, List<String>> kinds() {
		GrampsEditApi.Types types = this.account.ask(this.api::types);
		return Stream.of(types.standard(), types.custom())
			.flatMap((kinds) -> kinds.entrySet().stream())
			.collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue,
					(standard, custom) -> Stream.concat(standard.stream(), custom.stream()).toList()));
	}

	private <T> T ask(Function<String, T> request) {
		try {
			return this.account.ask(request);
		}
		catch (HttpClientErrorException.Forbidden ex) {
			throw new IllegalStateException("This account may only read the tree, not change it.", ex);
		}
		catch (HttpClientErrorException.BadRequest ex) {
			throw new IllegalArgumentException("Gramps Web did not accept the record: " + ex.getResponseBodyAsString(),
					ex);
		}
	}

}
