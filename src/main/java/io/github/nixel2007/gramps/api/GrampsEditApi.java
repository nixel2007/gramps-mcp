package io.github.nixel2007.gramps.api;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonProperty;

import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.service.annotation.DeleteExchange;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.HttpExchange;
import org.springframework.web.service.annotation.PostExchange;
import org.springframework.web.service.annotation.PutExchange;

/**
 * Every record comes with an ETag, which goes back with the changed record: if somebody
 * else has changed it in the meantime, Gramps Web refuses.
 * <p>
 * Compression changes the ETag. Gramps Web before 3.27 does not recognize such a one and
 * refuses every edit.
 */
@HttpExchange(url = "/api", headers = "Accept-Encoding=identity")
interface GrampsEditApi {

	@GetExchange("/people/{handle}")
	ResponseEntity<Draft.Person> person(@RequestHeader(HttpHeaders.AUTHORIZATION) String authorization,
			@PathVariable String handle);

	@GetExchange("/families/{handle}")
	ResponseEntity<Draft.Family> family(@RequestHeader(HttpHeaders.AUTHORIZATION) String authorization,
			@PathVariable String handle);

	@GetExchange("/events/{handle}")
	ResponseEntity<Draft.Event> event(@RequestHeader(HttpHeaders.AUTHORIZATION) String authorization,
			@PathVariable String handle);

	@GetExchange("/places/{handle}")
	ResponseEntity<Draft.Place> place(@RequestHeader(HttpHeaders.AUTHORIZATION) String authorization,
			@PathVariable String handle);

	@GetExchange("/sources/{handle}")
	ResponseEntity<Draft.Source> source(@RequestHeader(HttpHeaders.AUTHORIZATION) String authorization,
			@PathVariable String handle);

	@GetExchange("/citations/{handle}")
	ResponseEntity<Draft.Citation> citation(@RequestHeader(HttpHeaders.AUTHORIZATION) String authorization,
			@PathVariable String handle);

	@GetExchange("/repositories/{handle}")
	ResponseEntity<Draft.Repository> repository(@RequestHeader(HttpHeaders.AUTHORIZATION) String authorization,
			@PathVariable String handle);

	@GetExchange("/notes/{handle}")
	ResponseEntity<Draft.Note> note(@RequestHeader(HttpHeaders.AUTHORIZATION) String authorization,
			@PathVariable String handle);

	@GetExchange("/media/{handle}")
	ResponseEntity<Draft.Media> media(@RequestHeader(HttpHeaders.AUTHORIZATION) String authorization,
			@PathVariable String handle);

	@PutExchange("/{collection}/{handle}")
	List<Saved> save(@RequestHeader(HttpHeaders.AUTHORIZATION) String authorization,
			@RequestHeader(HttpHeaders.IF_MATCH) String etag, @PathVariable String collection,
			@PathVariable String handle, @RequestBody Draft draft);

	/**
	 * Creates all the records or none.
	 */
	@PostExchange("/objects/")
	List<Saved> create(@RequestHeader(HttpHeaders.AUTHORIZATION) String authorization,
			@RequestBody List<? extends Draft> drafts);

	@DeleteExchange("/{collection}/{handle}")
	void delete(@RequestHeader(HttpHeaders.AUTHORIZATION) String authorization, @PathVariable String collection,
			@PathVariable String handle);

	@PostExchange("/media/")
	List<Saved> upload(@RequestHeader(HttpHeaders.AUTHORIZATION) String authorization,
			@RequestHeader(HttpHeaders.CONTENT_TYPE) MediaType type, @RequestBody Resource file);

	@GetExchange("/types/")
	Types types(@RequestHeader(HttpHeaders.AUTHORIZATION) String authorization);

	@GetExchange("/users/-/")
	User me(@RequestHeader(HttpHeaders.AUTHORIZATION) String authorization);

	/**
	 * @param role the higher, the more the account may do
	 */
	record User(int role) {
	}

	/**
	 * One record in a transaction.
	 *
	 * @param old null for a new record
	 */
	record Saved(String handle, Map<String, Object> old, @JsonProperty("new") Map<String, Object> current) {

		/**
		 * Gramps Web saves a record with a new time even if nothing else has changed.
		 */
		boolean isDifferent() {
			return !withoutTime(this.old).equals(withoutTime(this.current));
		}

		private static Map<String, Object> withoutTime(Map<String, Object> record) {
			Map<String, Object> content = new HashMap<>((record != null) ? record : Map.of());
			content.remove("change");
			return content;
		}

		String grampsId() {
			return (String) this.current.get("gramps_id");
		}

	}

	/**
	 * @param standard the kinds that Gramps knows
	 * @param custom the ones that people have added to this tree
	 */
	record Types(@JsonProperty("default") Map<String, List<String>> standard, Map<String, List<String>> custom) {
	}

}
