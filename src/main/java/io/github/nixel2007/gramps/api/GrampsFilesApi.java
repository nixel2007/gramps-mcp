package io.github.nixel2007.gramps.api;

import java.io.InputStream;

import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.HttpExchange;

@HttpExchange("/api/media")
interface GrampsFilesApi {

	/**
	 * @return the file as it was uploaded. The stream has to be closed
	 */
	@GetExchange("/{handle}/file")
	ResponseEntity<InputStream> file(@RequestHeader(HttpHeaders.AUTHORIZATION) String authorization,
			@PathVariable String handle);

}
