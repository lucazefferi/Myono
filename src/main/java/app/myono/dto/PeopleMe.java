package app.myono.dto;

/** The athlete's own line in the people page: the name others find them by, and the code of their link. */
public record PeopleMe(String name, String code, int followers, int following, int blocked) {
}
