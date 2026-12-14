package app.myono.dto;

/** The new flames and the new followers since «Notifiche» was last opened: they light the top bar's flame and fill its bubble. */
public record NoticeCounts(int flames, int followers) {

    public static final NoticeCounts NONE = new NoticeCounts(0, 0);

    public int total() {
        return flames + followers;
    }
}
