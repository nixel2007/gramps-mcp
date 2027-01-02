package io.github.nixel2007.gramps.api;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Objects;

import io.github.nixel2007.gramps.account.CurrentAccount;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.HttpClientErrorException;

/**
 * Takes files of media records with the rights of the signed-in person.
 */
public class GrampsFiles {

	private final GrampsFilesApi api;

	private final CurrentAccount account;

	GrampsFiles(GrampsFilesApi api, CurrentAccount account) {
		this.api = api;
		this.account = account;
	}

	/**
	 * Saves the file without holding it in memory.
	 * @param handle of the media record
	 * @return the type of the file
	 */
	public MediaType download(String handle, Path to) throws IOException {
		ResponseEntity<InputStream> answer = request(handle);
		try (InputStream content = answer.getBody()) {
			Files.copy(content, to, StandardCopyOption.REPLACE_EXISTING);
		}
		return Objects.requireNonNullElse(answer.getHeaders().getContentType(), MediaType.APPLICATION_OCTET_STREAM);
	}

	private ResponseEntity<InputStream> request(String handle) throws IOException {
		try {
			return this.account.ask((authorization) -> this.api.file(authorization, handle));
		}
		catch (HttpClientErrorException.NotFound ex) {
			throw new IOException("Gramps Web does not have the file", ex);
		}
	}

}
