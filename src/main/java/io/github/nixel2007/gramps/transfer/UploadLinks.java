package io.github.nixel2007.gramps.transfer;

import java.util.List;

import io.github.nixel2007.gramps.api.Draft;
import io.github.nixel2007.gramps.view.TreeReader.Known;

import org.springframework.stereotype.Component;

/**
 * Links that let one file into the tree.
 */
@Component
public class UploadLinks extends SingleUseLinks<UploadLinks.Upload> {

	/**
	 * @param owners records to attach the file to
	 */
	public record Upload(String description, Draft.Date date, List<Known> owners) {
	}

}
