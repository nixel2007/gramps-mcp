package io.github.nixel2007.gramps.transfer;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

import io.github.nixel2007.gramps.api.GrampsFiles;
import io.github.nixel2007.gramps.transfer.SingleUseLinks.UnknownLinkException;
import io.github.nixel2007.gramps.view.TreeReader.Known;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.boot.system.ApplicationTemp;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClientException;

/**
 * Gives a file by a single-use link: the answer of a tool can hold it only as text.
 */
@RestController
class DownloadController {

	private final DownloadLinks links;

	private final GrampsFiles files;

	/**
	 * Only the server itself can look into it.
	 */
	private final Path folder = new ApplicationTemp().getDir("downloads").toPath();

	DownloadController(DownloadLinks links, GrampsFiles files) {
		this.links = links;
		this.files = files;
	}

	/**
	 * The link is spent only when the whole file has been sent. Spring calls this for HEAD
	 * too, and that must not spend it.
	 */
	@GetMapping("/download/{key}")
	void download(@PathVariable String key, HttpMethod method, HttpServletResponse response) {
		if (method == HttpMethod.HEAD) {
			response.setStatus(HttpStatus.METHOD_NOT_ALLOWED.value());
			return;
		}
		this.links.use(key, (media) -> {
			send(media, response);
			return null;
		});
	}

	/**
	 * First takes the file from Gramps Web in full: it has limited time for that, and the
	 * agent may be slow.
	 */
	private void send(Known media, HttpServletResponse response) {
		try {
			Path file = Files.createTempFile(this.folder, "download", null);
			try {
				GrampsFiles.Saved saved = taken(media, file);
				response.setContentType(saved.type().toString());
				response.setContentLengthLong(Files.size(file));
				response.setHeader(HttpHeaders.CONTENT_DISPOSITION, saved.disposition());
				Files.copy(file, response.getOutputStream());
				response.flushBuffer();
			}
			finally {
				Files.deleteIfExists(file);
			}
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

	private GrampsFiles.Saved taken(Known media, Path file) {
		try {
			return this.files.download(media.handle(), file);
		}
		catch (IOException ex) {
			throw new IllegalStateException(media.record() + " cannot be read: " + ex.getMessage(), ex);
		}
	}

	@ExceptionHandler
	ProblemDetail unknownLink(UnknownLinkException ex) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
	}

	@ExceptionHandler({ RestClientException.class, IllegalStateException.class })
	ProblemDetail grampsFailed(RuntimeException ex) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_GATEWAY, ex.getMessage());
	}

}
