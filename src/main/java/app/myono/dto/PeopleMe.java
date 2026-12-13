package app.myono.dto;

/** The athlete's own name in the people page: the user name, if chosen, and the code of their link. */
public record PeopleMe(String handle, String code, int followers, int following, int blocked) {
}
