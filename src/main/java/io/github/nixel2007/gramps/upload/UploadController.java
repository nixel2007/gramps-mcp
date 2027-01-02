package io.github.nixel2007.gramps.upload;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

import io.github.nixel2007.gramps.edit.ChangeView;
import io.github.nixel2007.gramps.edit.TreeEditor;
import io.github.nixel2007.gramps.upload.UploadLinks.UnknownUploadLinkException;

import org.springframework.boot.system.ApplicationTemp;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

/**
 * Takes a file by a single-use link: a model cannot pass a scan as a tool argument.
 */
@RestController
class UploadController {

	private static final long MAX_BYTES = 200L * 1024 * 1024;

	private static final Set<String> TYPES = Set.of("image", "audio", "video");

	private final UploadLinks links;

	private final TreeEditor editor;

	/**
	 * Only the server itself can look into it.
	 */
	private final Path folder = new ApplicationTemp().getDir("uploads").toPath();

	UploadController(UploadLinks links, TreeEditor editor) {
		this.links = links;
		this.editor = editor;
	}

	@RequestMapping(path = "/upload/{key}", method = { RequestMethod.PUT, RequestMethod.POST })
	ChangeView upload(@PathVariable String key,
			@RequestHeader(name = HttpHeaders.CONTENT_TYPE, required = false) MediaType type, InputStream body) {
		return this.links.use(key, (link) -> {
			requireKnownType(type);
			Path file = received(body);
			try {
				// The request itself is anonymous: the link tells whose it is
				SecurityContextHolder.setContext(new SecurityContextImpl(link.owner()));
				return this.editor.createMedia(type, new FileSystemResource(file), link.description(), link.date(),
						link.owners());
			}
			finally {
				SecurityContextHolder.clearContext();
				delete(file);
			}
		});
	}

	private static void requireKnownType(MediaType type) {
		if (type == null || !(TYPES.contains(type.getType()) || MediaType.APPLICATION_PDF.equalsTypeAndSubtype(type))) {
			throw new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE,
					"Name the type of the file in the Content-Type header, e.g. image/jpeg or application/pdf. "
							+ "Images, audio, video and PDF are accepted.");
		}
	}

	/**
	 * Scans are too large to hold in memory, and Gramps Web wants to know the size first.
	 */
	private Path received(InputStream body) {
		try {
			Path file = Files.createTempFile(this.folder, "upload", null);
			try (OutputStream out = Files.newOutputStream(file)) {
				long size = 0;
				byte[] buffer = new byte[64 * 1024];
				for (int read = body.read(buffer); read >= 0; read = body.read(buffer)) {
					size += read;
					if (size > MAX_BYTES) {
						throw new ResponseStatusException(HttpStatus.CONTENT_TOO_LARGE,
								"The file is larger than " + MAX_BYTES / 1024 / 1024 + " MB.");
					}
					out.write(buffer, 0, read);
				}
				if (size == 0) {
					throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The file is empty.");
				}
			}
			catch (IOException | RuntimeException ex) {
				delete(file);
				throw ex;
			}
			return file;
		}
		catch (IOException ex) {
			throw new UncheckedIOException("The file did not arrive in full. Send it again.", ex);
		}
	}

	private static void delete(Path file) {
		try {
			Files.deleteIfExists(file);
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

	@ExceptionHandler
	ProblemDetail unknownLink(UnknownUploadLinkException ex) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
	}

	/**
	 * Without this a client would see only the number of the error.
	 */
	@ExceptionHandler
	ProblemDetail refused(ResponseStatusException ex) {
		return ProblemDetail.forStatusAndDetail(ex.getStatusCode(), ex.getReason());
	}

	@ExceptionHandler({ RestClientException.class, IllegalStateException.class, IllegalArgumentException.class })
	ProblemDetail grampsFailed(RuntimeException ex) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_GATEWAY,
				"The file was not saved: " + ex.getMessage());
	}

}
