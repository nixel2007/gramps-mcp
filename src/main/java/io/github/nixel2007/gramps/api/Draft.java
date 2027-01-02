package io.github.nixel2007.gramps.api;

import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * A record as Gramps Web stores it, to be changed and sent back. A record is always saved
 * as a whole, so everything that has no field here is kept in {@link DraftPart#other}.
 * <p>
 * A list is null if records of this kind do not have it.
 */
public abstract class Draft extends DraftPart {

	@JsonProperty("_class")
	public String kind;

	public String handle;

	public String grampsId;

	public List<String> citationList;

	public List<String> noteList;

	public List<Ref> mediaList;

	public List<EventRef> eventRefList;

	public List<Attribute> attributeList;

	public List<Link> urls;

	public static class Person extends Draft {

		public Integer gender;

		public Name primaryName;

		public List<Name> alternateNames;

		/**
		 * The position of the birth among the events, -1 if there is none. Gramps Web finds
		 * it itself when a person is changed, but not when one is created.
		 */
		public Integer birthRefIndex;

		/**
		 * The same for the death.
		 */
		public Integer deathRefIndex;

	}

	public static class Family extends Draft {

		public String type;

		public String fatherHandle;

		public String motherHandle;

		public List<ChildRef> childRefList;

	}

	public static class Event extends Draft {

		public String type;

		public Date date;

		public String place;

		public String description;

	}

	public static class Place extends Draft {

		public PlaceName name;

		public String placeType;

		public List<PlaceRef> placerefList;

		public String lat;

		@JsonProperty("long")
		public String longitude;

	}

	public static class Source extends Draft {

		public String title;

		public String author;

		public String pubinfo;

		public List<RepositoryRef> reporefList;

	}

	public static class Citation extends Draft {

		public String sourceHandle;

		public String page;

		public Date date;

		public Integer confidence;

	}

	public static class Repository extends Draft {

		public String name;

		public String type;

	}

	public static class Note extends Draft {

		public String type;

		public Text text;

	}

	public static class Media extends Draft {

		public String desc;

		public Date date;

	}

	public static class Name extends DraftPart {

		public String type;

		public String firstName;

		public List<Surname> surnameList;

		public String suffix;

		public List<String> citationList;

		public String given() {
			return (this.firstName != null) ? this.firstName : "";
		}

		public String surname() {
			return (this.surnameList != null && !this.surnameList.isEmpty()) ? this.surnameList.getFirst().surname : "";
		}

		/**
		 * Other surnames of a name that has several are left alone.
		 */
		public void setSurname(String surname) {
			if (this.surnameList == null || this.surnameList.isEmpty()) {
				this.surnameList = new ArrayList<>(List.of(new Surname()));
			}
			this.surnameList.getFirst().surname = surname;
		}

	}

	public static class Surname extends DraftPart {

		public String surname;

	}

	/**
	 * @see io.github.nixel2007.gramps.edit.DateText
	 */
	public static class Date extends DraftPart {

		@JsonProperty("_class")
		public String kind;

		public Integer calendar;

		public Integer modifier;

		public Integer quality;

		public List<Object> dateval;

		public String text;

	}

	public static class Text extends DraftPart {

		public String string;

		public List<Object> tags;

	}

	public static class PlaceName extends DraftPart {

		public String value;

	}

	public static class Attribute extends DraftPart {

		public String type;

		public String value;

	}

	public static class Link extends DraftPart {

		public String type;

		public String path;

		public String desc;

	}

	/**
	 * @see Gramps.Entry#handle()
	 */
	public static class Ref extends DraftPart {

		public String ref;

		public Ref() {
		}

		public Ref(String ref) {
			this.ref = ref;
		}

	}

	public static class EventRef extends Ref {

		public String role;

		public EventRef() {
		}

		public EventRef(String ref, String role) {
			super(ref);
			this.role = role;
		}

	}

	public static class ChildRef extends Ref {

		/**
		 * The relation to the father.
		 */
		public String frel;

		/**
		 * The relation to the mother.
		 */
		public String mrel;

	}

	public static class PlaceRef extends Ref {

		public Date date;

	}

	public static class RepositoryRef extends Ref {

		public String callNumber;

	}

}
