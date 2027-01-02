package io.github.nixel2007.gramps.api;

import java.util.List;
import java.util.Map;

import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.HttpExchange;

@HttpExchange("/api")
interface GrampsApi {

	/**
	 * @return one record; 404 if there is none
	 */
	@GetExchange("/{collection}/?profile=all&extend=all&backlinks=1")
	List<Gramps.Entry> byId(@RequestHeader(HttpHeaders.AUTHORIZATION) String authorization,
			@PathVariable String collection, @RequestParam("gramps_id") String grampsId);

	/**
	 * @return the same without the records around it
	 */
	@GetExchange("/{collection}/?profile=self")
	List<Gramps.Entry> briefly(@RequestHeader(HttpHeaders.AUTHORIZATION) String authorization,
			@PathVariable String collection, @RequestParam("gramps_id") String grampsId);

	@GetExchange("/{collection}/?profile=self")
	List<Gramps.Entry> byHandles(@RequestHeader(HttpHeaders.AUTHORIZATION) String authorization,
			@PathVariable String collection, @RequestParam String handles);

	/**
	 * @return the same with handles of the records that link to them
	 */
	@GetExchange("/{collection}/?profile=self&backlinks=1")
	List<Gramps.Entry> byHandlesWithUsers(@RequestHeader(HttpHeaders.AUTHORIZATION) String authorization,
			@PathVariable String collection, @RequestParam String handles);

	/**
	 * @return people with as much as it takes to compare them
	 */
	@GetExchange("/people/?profile=self&keys=handle,gramps_id,alternate_names,parent_family_list,profile")
	ResponseEntity<List<Gramps.Entry>> people(@RequestHeader(HttpHeaders.AUTHORIZATION) String authorization,
			@RequestParam int page, @RequestParam int pagesize);

	/**
	 * @param list for example event_types
	 * @return the names of the kinds by the numbers that Gramps keeps instead of them
	 */
	@GetExchange("/types/default/{list}/map")
	Map<String, String> kinds(@RequestHeader(HttpHeaders.AUTHORIZATION) String authorization,
			@PathVariable String list);

	/**
	 * @param type null for all
	 */
	@GetExchange("/search/?profile=self")
	ResponseEntity<List<Gramps.Found>> search(@RequestHeader(HttpHeaders.AUTHORIZATION) String authorization,
			@RequestParam String query, @RequestParam(required = false) String type, @RequestParam int page,
			@RequestParam int pagesize);

}
