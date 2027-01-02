package io.github.nixel2007.gramps.api;

import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Answers of the Gramps Web API. All kinds of records share one class: most fields mean
 * the same everywhere, and the ones that a kind does not have are null.
 */
public final class Gramps {

	private Gramps() {
	}

	/**
	 * @param type the kind of an event, a note or a repository
	 * @param desc the name of a media file
	 * @param profile what Gramps itself shows for the record, with names and dates as text
	 * @param backlinks handles of records that link to this one, by their kind
	 */
	public record Entry(String handle, String grampsId, String type, String title, String author, String pubinfo,
			String page, Integer confidence, String description, String desc, String mime, Text text, String lat,
			@JsonProperty("long") String longitude, List<String> citationList, List<String> noteList,
			List<MediaRef> mediaList, List<Attribute> attributeList, List<Url> urls, List<RepositoryRef> reporefList, List<Name> alternateNames, List<String> parentFamilyList,
			Profile profile, Extended extended, Map<String, List<String>> backlinks) {

		public Entry {
			parentFamilyList = orEmpty(parentFamilyList);
			backlinks = (backlinks != null) ? backlinks : Map.of();
			alternateNames = orEmpty(alternateNames);
			reporefList = orEmpty(reporefList);
			citationList = orEmpty(citationList);
			noteList = orEmpty(noteList);
			mediaList = orEmpty(mediaList);
			attributeList = orEmpty(attributeList);
			urls = orEmpty(urls);
			extended = (extended != null) ? extended : new Extended(null, null, null, null, null, null);
		}

	}

	/**
	 * @param ref the handle of the media file
	 */
	public record MediaRef(String ref) {
	}

	public record Name(String type, String firstName, List<Surname> surnameList, String suffix) {

		public Name {
			surnameList = orEmpty(surnameList);
		}

	}

	public record Surname(String prefix, String surname) {
	}

	public record Text(String string) {
	}

	public record Attribute(String type, String value) {
	}

	public record Url(String path, String desc) {
	}

	/**
	 * Records that the record links to.
	 *
	 * @param backlinks records that link to this one, by their kind
	 */
	public record Extended(List<Entry> events, List<Entry> citations, List<Entry> notes, List<Entry> media,
			List<Repository> repositories, Map<String, List<Entry>> backlinks) {

		public Extended {
			repositories = orEmpty(repositories);
			backlinks = (backlinks != null) ? backlinks : Map.of();
			events = orEmpty(events);
			citations = orEmpty(citations);
			notes = orEmpty(notes);
			media = orEmpty(media);
		}

	}

	/**
	 * @param name of a place or a repository
	 * @param place of an event
	 * @param summary of an event
	 * @param references the same records as in {@link Extended#backlinks()}, in the same order
	 */
	public record Profile(String handle, String grampsId, String nameGiven, String nameSurname, String nameSuffix,
			String sex, Profile birth, Profile death, List<Profile> events,
			Profile primaryParentFamily, List<Profile> otherParentFamilies, List<Profile> families, Profile father,
			Profile mother, List<Profile> children, String relationship, Profile marriage, String type, String date,
			String place, String role, String summary, String name, List<Profile> parentPlaces,
			List<ParentPlace> directParentPlaces, String page,
			SourceProfile source, Participants participants, Map<String, List<Profile>> references) {

		public Profile {
			events = orEmpty(events);
			otherParentFamilies = orEmpty(otherParentFamilies);
			families = orEmpty(families);
			children = orEmpty(children);
			parentPlaces = orEmpty(parentPlaces);
			directParentPlaces = orEmpty(directParentPlaces);
			references = (references != null) ? references : Map.of();
		}

	}

	public record Repository(String grampsId, String name) {
	}

	/**
	 * Where a source is kept.
	 */
	public record RepositoryRef(String callNumber) {
	}

	/**
	 * A larger place around a place, perhaps only for some years.
	 */
	public record ParentPlace(String dateStr, Profile place) {
	}

	public record SourceProfile(String grampsId, String title) {
	}

	public record Participants(List<Participant> people, List<Participant> families) {

		public Participants {
			people = orEmpty(people);
			families = orEmpty(families);
		}

	}

	public record Participant(Profile person, Profile family, String role) {
	}

	public record Found(String objectType, Entry object) {
	}

	private static <T> List<T> orEmpty(List<T> list) {
		return (list != null) ? list : List.of();
	}

}
